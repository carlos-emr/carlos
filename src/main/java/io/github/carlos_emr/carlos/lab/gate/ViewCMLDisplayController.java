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
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.MDSResultsData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code lab/CA/ON/CMLDisplay.jsp}. Enforces {@code _lab}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/lab/} location. Part of the lab module
 * security-hardening migration (2Action gate pattern from #1109, #1629,
 * #1632, #1644, #1662, #1663, #1665, #1666).
 *
 * <p>Global {@code _lab} read does not override a patient lock ({@code _demographic$N} or
 * {@code _eChart$N}): the report's actual CML routing owner, and the owner of every version the
 * JSP reads beside it, must be open to the caller. A non-numeric {@code segmentID} is a 400.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewCMLDisplayController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public ViewCMLDisplayController(SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @GetOrPostMapping("/lab/CA/ON/ViewCMLDisplay")
    @RequiresPrivilege("_lab")
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ON/CMLDisplay.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String segment = request.getParameter("segmentID");
        Integer labNo = LabPatientAccess.positiveIdentity(segment);
        if (labNo == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "CML");
        // CMLDisplay.jsp also links the report's other versions and renders their acknowledgement
        // comments. Authorize the same server-resolved chain (CMLLabTest.populateLab) up front.
        String versions = new MDSResultsData().getCmlVersionChain(segment).ids();
        if (!LabPatientAccess.requireOtherVersions(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, versions, "CML")) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        return SUCCESS;
    }
}
