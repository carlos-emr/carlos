/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Conditional-POST gate for {@code lab/CA/BC/report.jsp}. The JSP's scriptlet
 * performs DB mutations (linkDao.merge/persist or LabRequestReportLink save/update/delete) when a submit/action parameter is present. Enforces
 * {@code _lab} w privilege always, plus POST-only when the mutation
 * trigger is supplied (CSRF hardening). GET without trigger params is
 * allowed so the initial form renders via popup/navigation.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewLabBcReportController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final Hl7LinkDao hl7LinkDao;

    public ViewLabBcReportController(SecurityInfoManager securityInfoManager, Hl7LinkDao hl7LinkDao) {
        this.securityInfoManager = securityInfoManager;
        this.hl7LinkDao = hl7LinkDao;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/lab/CA/BC/ViewReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/lab/CA/BC/report.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        // Require POST when mutation-trigger params are present. report.jsp
        // writes Hl7Message.notes when cmd_save is supplied, updates Hl7Link
        // status/provider/signedOn on cmd_sign, and flips Hl7Link.status to
        // "A" when viewed is supplied — gate those alongside conventional
        // submit/action names.
        boolean hasMutationTrigger = request.getParameter("submit") != null
                || request.getParameter("action") != null
                || request.getParameter("method") != null
                || request.getParameter("linkChoice") != null
                || request.getParameter("buttonAction") != null
                || request.getParameter("cmd_save") != null
                || request.getParameter("cmd_sign") != null
                || request.getParameter("viewed") != null;
        if (hasMutationTrigger && !"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String pid = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("pid"));
        if (pid == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        var link = hl7LinkDao.find(Integer.parseInt(pid));
        if (link == null || link.getDemographicNo() < 0) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // PathNet creates a link with patient zero until matching. The global lab
        // write check above applies to that queue.
        if (link.getDemographicNo() > 0) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, String.valueOf(link.getDemographicNo()), "_lab", "w");
        }
        return SUCCESS;
    }
}
