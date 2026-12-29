/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Map;
import java.util.Set;

import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Authorized bounded technical evidence by run/diagnostic identity; never a caller-selected file. */
@PageController
public class CdsImportDiagnosticController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsWebService web;
    private final transient CdsImportService imports;

    public CdsImportDiagnosticController(CdsWebService web, CdsImportService imports, SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.imports = imports;
    }

    @RequestMapping(path = "/form/cdsImportDiagnostic", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute CdsImportDiagnosticForm form, BindingResult problems, PageMessages messages) throws Exception {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        if (!Set.of("GET", "HEAD").contains(request.getMethod())) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(405);
            return NONE;
        }
        LoggedInInfo loggedInInfo = request.getSession(false) == null ? null
                : LoggedInInfo.getLoggedInInfoFromSession(request.getSession(false));
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", (String) null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_cds_import", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_cds_import)");
        }
        try {
            var actor = web.authorize(request);
            web.parameters(request, Set.of("runId", "diagnosticId"));
            if (form.getRunId() == null
                    || !form.getRunId().matches(
                            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                    || form.getDiagnosticId() < 1)
                throw new CdsUploadException("IMPORT_DIAGNOSTIC_INVALID", 400);
            var evidence = web.summary(imports.diagnosticEvidence(actor, form.getRunId(), form.getDiagnosticId()));
            if ("HEAD".equals(request.getMethod())) {
                response.setStatus(200);
                response.setContentType("application/json");
                response.setCharacterEncoding("UTF-8");
                response.setHeader("Cache-Control", "no-store");
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader(CdsWebService.API_VERSION_HEADER, Integer.toString(CdsWebService.API_VERSION));
            } else web.json(response, 200, Map.of("ok", true, "evidence", evidence));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }
}
