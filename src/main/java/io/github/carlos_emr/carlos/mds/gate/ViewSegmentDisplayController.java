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
package io.github.carlos_emr.carlos.mds.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.MDSResultsData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code oscarMDS/SegmentDisplay.jsp}. Enforces {@code _lab}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/oscarMDS/} location. Part of the oscarMDS (multi-
 * vendor lab inbox) security-hardening migration (2Action gate pattern
 * from #1109, #1629, #1632, #1644, #1662, #1663, #1665, #1666, #1667, #1668).
 *
 * <p>HTTP method is not enforced. Global {@code _lab} read does not override a patient lock
 * ({@code _demographic$N} or {@code _eChart$N}): the report's actual MDS routing owner, and the
 * owner of every version the JSP reads beside it, must be open to the caller. A non-numeric
 * {@code segmentID} is a 400.
 *
 * @since 2026-04-14
 */
@PageController
public final class ViewSegmentDisplayController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public ViewSegmentDisplayController(SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @RequestMapping(path = "/oscarMDS/ViewSegmentDisplay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/SegmentDisplay.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String segment = request.getParameter("segmentID");
        Integer labNo = LabPatientAccess.positiveIdentity(segment);
        if (labNo == null) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "MDS");
        // SegmentDisplay.jsp loads every matching version and renders the acknowledgement comments
        // of the selected and older ones. Authorize the same server-resolved chain it uses
        // (CommonLabResultData.getMatchingLabs(segmentID, "MDS")) before forwarding.
        String versions = new MDSResultsData().getMatchingLabs(segment);
        if (!LabPatientAccess.requireOtherVersions(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, versions, "MDS")) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        return SUCCESS;
    }
}
