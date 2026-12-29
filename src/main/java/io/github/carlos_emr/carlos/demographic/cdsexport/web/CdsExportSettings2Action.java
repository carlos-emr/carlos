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

import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportAccessService;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportClinicSettings;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Set;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Let current administrators configure the installer-provisioned clinic. The page accepts
 * neither server paths nor private keys and is unavailable on file-policy installations.
 *
 * @since 2026-12-29
 */
@Component("cdsExportSettings2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class CdsExportSettings2Action extends ActionSupport {
    private static final Set<String> POST_PARAMETERS = Set.of("enabled", "namespace", "clinic", "contact",
            "audit", "recipient", "certificate", "allowUnprotected");
    private final transient CdsExportWebService web;
    private final transient CdsExportConfigurationService configuration;
    private final transient CdsExportAccessService access;
    private final transient CdsExportService exports;
    private final transient SecurityInfoManager security;

    /**
     * Build a per-request settings action.
     *
     * @param web CdsExportWebService enforcing session and parameter rules
     * @param configuration CdsExportConfigurationService owning the clinic settings
     * @param access CdsExportAccessService checking live administrator privileges
     * @param exports CdsExportService started after enabling an export policy
     * @param security SecurityInfoManager for the request privileges
     */
    public CdsExportSettings2Action(CdsExportWebService web, CdsExportConfigurationService configuration,
                                    CdsExportAccessService access, CdsExportService exports, SecurityInfoManager security) {
        this.web = web;
        this.configuration = configuration;
        this.access = access;
        this.exports = exports;
        this.security = security;
    }

    /**
     * Require administrator rights on GET and POST. GET displays the current policy.
     * POST validates, saves and audits the settings, then redirects to chart export.
     *
     * @return String SUCCESS for the view, NONE after redirect or a 400, 403 or 405 error
     * @throws IOException if the response error cannot be sent
     */
    @Override
    public String execute() throws IOException {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        boolean view = "GET".equals(request.getMethod())
                && Collections.disjoint(POST_PARAMETERS, request.getParameterMap().keySet());
        if (!view && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "GET, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        try {
            var actor = web.authorize(request, security);
            access.requireSettingsAdministrator(actor);
            var settings = configuration.clinic();
            if (!settings.managed()) throw new SecurityException();
            if (view) {
                web.parameters(request, Set.of(), true);
                var policy = settings.current();
                if (policy != null) {
                    request.setAttribute("enabled", policy.enabled());
                    request.setAttribute("namespace", policy.namespace());
                    request.setAttribute("clinic", policy.clinic());
                    request.setAttribute("contact", policy.contact());
                    request.setAttribute("audit", policy.audit());
                    request.setAttribute("recipient", policy.recipient());
                    request.setAttribute("certificate", policy.certificate());
                    request.setAttribute("allowUnprotected", policy.allowUnprotected());
                }
                return SUCCESS;
            }
            web.parameters(request, POST_PARAMETERS, false);
            String certificate = request.getParameter("certificate");
            if (certificate == null) throw new IllegalArgumentException();
            certificate = certificate.replace("-----BEGIN CERTIFICATE-----", "")
                    .replace("-----END CERTIFICATE-----", "").replaceAll("\\s", "");
            var policy = new CdsExportClinicSettings.Policy("yes".equals(request.getParameter("enabled")),
                    request.getParameter("namespace"), request.getParameter("clinic"), request.getParameter("contact"),
                    request.getParameter("audit"), request.getParameter("recipient"), certificate,
                    "yes".equals(request.getParameter("allowUnprotected")));
            settings.save(policy);
            configuration.refresh();
            LogAction.addLog(actor, LogConst.UPDATE, "CDS_EXPORT_SETTINGS", null, null,
                    "enabled=" + policy.enabled() + " allowUnprotected=" + policy.allowUnprotected());
            if (policy.enabled()) exports.start();
            // Use the deployed context even when the request arrived through a context alias.
            response.sendRedirect(request.getServletContext().getContextPath() + "/form/cdsExport");
        } catch (SecurityException denied) {
            response.sendError(403);
        } catch (IOException | IllegalArgumentException invalid) {
            if (!response.isCommitted()) response.sendError(400);
        }
        return NONE;
    }
}
