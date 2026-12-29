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
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsUploadImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsUploadSubmissionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Converts only an owner-scoped complete upload token into shared import options; no server path parameter exists. */
@PageController
public class SubmitCdsImportController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsWebService web;
    private final transient CdsUploadSubmissionService submissions;
    @FormField
    private String uploadId, providerNo, sourceNamespace, sourceProfile;
    @FormField
    private Integer programId, facilityId, courseId;
    @FormField
    private boolean mergeExisting, dryRun, synthetic;
    @FormField
    private boolean matchProviderNames = true;
    @FormField
    private int timeshiftInDays;

    public SubmitCdsImportController(
            CdsWebService web,
            CdsUploadSubmissionService submissions,
            SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
        this.web = web;
        this.submissions = submissions;
    }

    @RequestMapping(path = "/form/cdsImportSubmit", method = {RequestMethod.GET, RequestMethod.POST})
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
                            "uploadId",
                            "providerNo",
                            "programId",
                            "facilityId",
                            "sourceNamespace",
                            "sourceProfile",
                            "mergeExisting",
                            "dryRun",
                            "matchProviderNames",
                            "timeshiftInDays",
                            "courseId",
                            "synthetic"));
            var command =
                    new CdsUploadImportCommand(
                            uploadId,
                            providerNo,
                            programId,
                            facilityId,
                            sourceNamespace,
                            sourceProfile,
                            mergeExisting,
                            dryRun,
                            matchProviderNames,
                            timeshiftInDays,
                            courseId,
                            synthetic);
            var job = submissions.submit(actor, command);
            web.json(response, 202, Map.of("ok", true, "accepted", true, "job", web.job(job)));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }

    public void setUploadId(String value) {
        uploadId = value;
    }

    public void setProviderNo(String value) {
        providerNo = value;
    }

    public void setProgramId(Integer value) {
        programId = value;
    }

    public void setFacilityId(Integer value) {
        facilityId = value;
    }

    public void setSourceNamespace(String value) {
        sourceNamespace = value;
    }

    public void setSourceProfile(String value) {
        sourceProfile = value;
    }

    public void setMergeExisting(boolean value) {
        mergeExisting = value;
    }

    public void setDryRun(boolean value) {
        dryRun = value;
    }

    public void setMatchProviderNames(boolean value) {
        matchProviderNames = value;
    }

    public void setTimeshiftInDays(int value) {
        timeshiftInDays = value;
    }

    public void setCourseId(Integer value) {
        courseId = value;
    }

    public void setSynthetic(boolean value) {
        synthetic = value;
    }
}
