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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import java.util.Map;
import java.util.Set;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** POST records immutable disclosure intent before the worker can capture clinical data. */
@PageController
public class SubmitCdsExportController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final transient CdsExportWebService web;
    private final transient CdsExportWebCommandParser parser;
    private final transient CdsExportService exports;
    @FormField
    private String submissionKey,
            providerNo,
            facilityId,
            profile,
            selection,
            physicianNos,
            patientNos,
            categories,
            recipientId,
            auditPlanId;

    public SubmitCdsExportController(
            CdsExportWebService web,
            CdsExportWebCommandParser parser,
            CdsExportService exports,
            SecurityInfoManager securityInfoManager) {
        this.web = web;
        this.parser = parser;
        this.exports = exports;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/form/cdsExportSubmit", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        try {
            var actor = web.authorize(request, securityInfoManager);
            web.parameters(
                    request,
                    Set.of(
                            "submissionKey",
                            "providerNo",
                            "facilityId",
                            "profile",
                            "selection",
                            "physicianNos",
                            "patientNos",
                            "categories",
                            "recipientId",
                            "auditPlanId"),
                    false);
            var command =
                    parser.parse(
                            submissionKey,
                            providerNo,
                            facilityId,
                            profile,
                            selection,
                            physicianNos,
                            patientNos,
                            categories,
                            recipientId,
                            auditPlanId);
            var accepted = exports.submit(actor, command);
            web.json(
                    response,
                    202,
                    Map.of(
                            "ok",
                            true,
                            "submissionKey",
                            command.submissionKey(),
                            "job",
                            web.job(accepted)));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
        return NONE;
    }

    public void setSubmissionKey(String value) {
        submissionKey = value;
    }

    public void setProviderNo(String value) {
        providerNo = value;
    }

    public void setFacilityId(String value) {
        facilityId = value;
    }

    public void setProfile(String value) {
        profile = value;
    }

    public void setSelection(String value) {
        selection = value;
    }

    public void setPhysicianNos(String value) {
        physicianNos = value;
    }

    public void setPatientNos(String value) {
        patientNos = value;
    }

    public void setCategories(String value) {
        categories = value;
    }

    public void setRecipientId(String value) {
        recipientId = value;
    }

    public void setAuditPlanId(String value) {
        auditPlanId = value;
    }
}
