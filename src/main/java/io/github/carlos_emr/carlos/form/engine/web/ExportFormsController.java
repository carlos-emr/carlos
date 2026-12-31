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
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.app.mvc.NoHead;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.ExportPatientSets;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Select an installed form or download its records. The CDS export gate checks the session grants
 * and the current account before either the form catalog or the saved patient sets are read.
 *
 * @since 2026-12-29
 */
@Controller
public class ExportFormsController {
    private static final Set<String> POST_PARAMETERS = Set.of("choice", "patient", "patientSet", "acknowledged",
            "includeIncompleteXml", "includeSourceFhir");
    private final CdsExportWebService web;
    private final SecurityInfoManager security;
    private final ExportPatientSets sets;
    private final FormExportService exports;

    public ExportFormsController(CdsExportWebService web, SecurityInfoManager security, ExportPatientSets sets,
                                 FormExportService exports) {
        this.web = web;
        this.security = security;
        this.sets = sets;
        this.exports = exports;
    }

    @GetMapping("/form/exportForms")
    @NoHead
    @RequiresSignIn("CDS export checks _demographic read and _admin or _cds_export write and the current operator")
    public String selection(HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        JsonReply.noStore(response);
        // The export protocol refuses HEAD and any attempt to put a disclosure request in the URL.
        if (!"GET".equals(request.getMethod()) || !Collections.disjoint(POST_PARAMETERS, request.getParameterMap().keySet())) {
            response.setHeader("Allow", "GET, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return null;
        }
        try {
            web.authorize(request, security);
            web.parameters(request, Set.of(), true);
            model.addAttribute("plans", exports.plans());
            model.addAttribute("patientSets", sets.names());
            return "form/engine/export-forms";
        } catch (RuntimeException failure) {
            refuse(response, failure);
            return null;
        }
    }

    @PostMapping("/form/exportForms")
    @RequiresSignIn("CDS export checks the current operator and export grants, then the lifecycle checks each record")
    public void download(HttpServletRequest request, HttpServletResponse response) throws IOException {
        JsonReply.noStore(response);
        try {
            var user = web.authorize(request, security);
            // The versioned API rejects unknown or repeated fields before reading any scalar.
            web.parameters(request, POST_PARAMETERS, false);
            if (!"yes".equals(request.getParameter("acknowledged"))) throw new IllegalArgumentException();
            var selection = exports.select(request.getParameter("choice"),
                    selected(request.getParameter("includeIncompleteXml")), selected(request.getParameter("includeSourceFhir")));
            var ids = sets.patients(request.getParameter("patient"), request.getParameter("patientSet"));
            response.setLocale(request.getLocale());
            response.setContentType("application/zip");
            response.setHeader("Content-Disposition", "attachment; filename=exports.zip");
            exports.write(user, selection, ids, response.getLocale(), response.getOutputStream());
        } catch (RuntimeException failure) {
            refuse(response, failure);
        }
    }

    private static boolean selected(String value) {
        if (value == null) return false;
        if (!"yes".equals(value)) throw new IllegalArgumentException();
        return true;
    }

    private static void refuse(HttpServletResponse response, RuntimeException failure) throws IOException {
        if (response.isCommitted()) return;
        if (failure instanceof SecurityException) response.sendError(HttpServletResponse.SC_FORBIDDEN);
        else if (failure instanceof IllegalArgumentException) response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        else response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }
}
