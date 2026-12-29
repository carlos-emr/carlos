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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportReviewCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportService;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Explicit POST controls and versioned review; a click alone can never clear a clinical blocker. */
@PageController
public class CdsImportControlController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsWebService web;
    private final transient CdsImportService imports;
    @FormField
    private String operation,
            runId,
            kind,
            patientKey,
            unitKey,
            sourceXPath,
            replacementValue,
            reason;
    @FormField
    private Long diagnosticId;
    @FormField
    private long expectedVersion = -1;

    public CdsImportControlController(
            CdsWebService web, CdsImportService imports, SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.imports = imports;
    }

    @RequestMapping(path = "/form/cdsImportControl", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", status = 400)
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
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
            web.parameters(
                    request,
                    Set.of(
                            "operation",
                            "runId",
                            "kind",
                            "diagnosticId",
                            "patientKey",
                            "unitKey",
                            "expectedVersion",
                            "sourceXPath",
                            "replacementValue",
                            "reason"));
            if ("cancel".equals(operation)) imports.cancel(actor, runId);
            else if ("resume".equals(operation)) imports.resume(actor, runId);
            else if ("review".equals(operation))
                imports.resolveReview(
                        actor,
                        runId,
                        new CdsImportReviewCommand(
                                kind,
                                diagnosticId,
                                patientKey,
                                unitKey,
                                expectedVersion,
                                sourceXPath,
                                replacementValue,
                                reason));
            else throw new CdsUploadException("IMPORT_CONTROL_INVALID", 400);
            web.json(
                    response,
                    200,
                    Map.of("ok", true, "job", web.job(imports.status(actor, runId))));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }

    public void setOperation(String value) {
        operation = value;
    }

    public void setRunId(String value) {
        runId = value;
    }

    public void setKind(String value) {
        kind = value;
    }

    public void setDiagnosticId(Long value) {
        diagnosticId = value;
    }

    public void setPatientKey(String value) {
        patientKey = value;
    }

    public void setUnitKey(String value) {
        unitKey = value;
    }

    public void setExpectedVersion(long value) {
        expectedVersion = value;
    }

    public void setSourceXPath(String value) {
        sourceXPath = value;
    }

    public void setReplacementValue(String value) {
        replacementValue = value;
    }

    public void setReason(String value) {
        reason = value;
    }
}
