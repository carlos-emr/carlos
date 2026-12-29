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
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code lab/DemographicLab.jsp}. Enforces {@code _lab}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/lab/} location. Part of the lab module
 * security-hardening migration (2Action gate pattern from #1109, #1629,
 * #1632, #1644, #1662, #1663, #1665, #1666).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDemographicLabController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewDemographicLabController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/lab/ViewDemographicLab")
    @RequiresPrivilege("_lab")
    @Outcome(view = "/WEB-INF/jsp/lab/DemographicLab.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String demographic = request.getParameter("demographicNo");
        if (demographic != null && !demographic.isEmpty() && !"0".equals(demographic)) {
            Integer demographicNo = LabPatientAccess.positiveIdentity(demographic);
            if (demographicNo == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            LabPatientAccess.requirePatient(securityInfoManager, loggedInInfo, demographicNo);
        }

        return SUCCESS;
    }
}
