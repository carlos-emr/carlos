/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.app.mvc.NoHead;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportAccessService;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportClinicSettings;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/** A current administrator may configure an installer-managed clinic from the export page. */
@Controller
public final class CdsExportSettingsController {
    private static final Set<String> POST_PARAMETERS = Set.of("enabled", "namespace", "clinic", "contact",
            "audit", "recipient", "certificate", "allowUnprotected");
    private final CdsExportWebService web;
    private final CdsExportConfigurationService configuration;
    private final CdsExportAccessService access;
    private final CdsExportService exports;
    private final SecurityInfoManager security;

    public CdsExportSettingsController(CdsExportWebService web, CdsExportConfigurationService configuration,
            CdsExportAccessService access, CdsExportService exports, SecurityInfoManager security) {
        this.web = web;
        this.configuration = configuration;
        this.access = access;
        this.exports = exports;
        this.security = security;
    }

    @GetMapping("/form/cdsExportSettings")
    @NoHead
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String show(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        headers(response);
        // Keep the same refusal for direct callers and for changes submitted in a URL.
        if (!"GET".equals(request.getMethod())
                || !Collections.disjoint(POST_PARAMETERS, request.getParameterMap().keySet())) {
            response.setHeader("Allow", "GET, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return null;
        }
        try {
            var settings = managedClinic(web.authorize(request, security));
            web.parameters(request, Set.of(), true);
            var policy = settings.current();
            if (policy != null) {
                model.addAttribute("enabled", policy.enabled());
                model.addAttribute("namespace", policy.namespace());
                model.addAttribute("clinic", policy.clinic());
                model.addAttribute("contact", policy.contact());
                model.addAttribute("audit", policy.audit());
                model.addAttribute("recipient", policy.recipient());
                model.addAttribute("certificate", policy.certificate());
                model.addAttribute("allowUnprotected", policy.allowUnprotected());
            }
            return "demographic/cdsExportSettings";
        } catch (SecurityException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } catch (IOException | IllegalArgumentException invalid) {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        }
        return null;
    }

    @PostMapping("/form/cdsExportSettings")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void save(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute CdsExportSettingsForm form) throws IOException {
        headers(response);
        try {
            var actor = web.authorize(request, security);
            var settings = managedClinic(actor);
            web.parameters(request, POST_PARAMETERS, false);
            var policy = form.policy();
            settings.save(policy);
            configuration.refresh();
            LogAction.addLog(actor, LogConst.UPDATE, "CDS_EXPORT_SETTINGS", null, null,
                    "enabled=" + policy.enabled() + " allowUnprotected=" + policy.allowUnprotected());
            if (policy.enabled()) exports.start();
            // Return to the deployed application even when the request arrived through a context alias.
            response.sendRedirect(request.getServletContext().getContextPath() + "/form/cdsExport");
        } catch (SecurityException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } catch (IOException | IllegalArgumentException invalid) {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    private CdsExportClinicSettings managedClinic(LoggedInInfo actor) {
        access.requireSettingsAdministrator(actor);
        var settings = configuration.clinic();
        if (!settings.managed()) throw new SecurityException();
        return settings;
    }

    private static void headers(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }
}
