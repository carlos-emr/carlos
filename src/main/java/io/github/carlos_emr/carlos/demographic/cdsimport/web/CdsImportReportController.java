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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Authorized durable run-ID download; no temporary basename or caller-controlled path is accepted. */
@PageController
public class CdsImportReportController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsWebService web;
    private final transient CdsImportService imports;
    @FormField
    private String runId, type;

    public CdsImportReportController(
            CdsWebService web, CdsImportService imports, SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.imports = imports;
    }

    @RequestMapping(path = "/form/cdsImportReport", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()))) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo =
                request.getSession(false) == null
                        ? null
                        : LoggedInInfo.getLoggedInInfoFromSession(request.getSession(false));
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", (String) null)
                && !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_cds_import", "w", (String) null)) {
            throw new SecurityException("missing required sec object (_cds_import)");
        }
        try {
            var actor = web.authorize(request);
            web.readOnlyParameters(request, Set.of("runId", "type"));
            if (runId == null
                    || !runId.matches("[0-9a-f-]{36}")
                    || type == null
                    || !Set.of("event", "error", "receipt", "units").contains(type))
                throw new CdsUploadException("IMPORT_REPORT_INVALID", 400);
            var path = imports.report(actor, runId, type);
            response.setContentType("application/octet-stream");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Security-Policy", "sandbox");
            response.setHeader(
                    "Content-Disposition",
                    "attachment; filename=\"cds-import-" + runId + "-" + type + ".log\"");
            response.setContentLengthLong(Files.size(path));
            if (!"HEAD".equals(request.getMethod())) {
                try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    input.transferTo(response.getOutputStream());
                }
            }
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }

    public void setRunId(String value) {
        runId = value;
    }

    public void setType(String value) {
        type = value;
    }
}
