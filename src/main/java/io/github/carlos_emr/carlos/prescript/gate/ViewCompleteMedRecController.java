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
package io.github.carlos_emr.carlos.prescript.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code rx/completeMedRec.jsp}. Enforces {@code _measurement} w
 * privilege AND POST-only before forwarding to the JSP. GET returns 405.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.WRITE)
public final class ViewCompleteMedRecController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewCompleteMedRecController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @PostMapping("/carlosrx/ViewCompleteMedRec")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/completeMedRec.jsp")
    public String viewCompleteMedRec(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @PostMapping("/rx/ViewCompleteMedRec")
    @Outcome(view = "/WEB-INF/jsp/rx/completeMedRec.jsp")
    public String rxViewCompleteMedRec(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // completeMedRec.jsp records a measurement for the patient the request names
        // (demographicNo); authorise a write on that patient, not only the module (#3908).
        String rawPatient = request.getParameter("demographicNo");
        int patient = io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver.requestedDemographicNo(request);
        if (rawPatient == null || !rawPatient.matches("[0-9]{1,10}") || patient <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, patient, "_measurement", "w");

        return SUCCESS;
    }
}
