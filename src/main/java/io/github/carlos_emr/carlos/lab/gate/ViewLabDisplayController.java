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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.LinkedHashSet;
import java.util.Set;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read gate for HL7 {@code lab/CA/ALL/labDisplay.jsp}. Enforces {@code _lab r}
 * so read-only providers (circle of care) can view HL7 lab results without
 * being routed through the write-gated {@code createLabLabel} action used
 * for label mutations.
 *
 * @since 2026-04-14
 */
@PageController
public final class ViewLabDisplayController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public ViewLabDisplayController(SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @RequestMapping(path = "/lab/CA/ALL/ViewLabDisplay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp")
    // FindSecBugs IMPROPER_UNICODE: "null".equalsIgnoreCase(all) matches the page's legacy literal sentinel, not an authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive match of the page's legacy 'null' sentinel; not a security or authorization decision")
    public String execute() throws Exception {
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
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "HL7");
        // The JSP can render supplied versions, the latest version, or comparison data from
        // matching versions. Authorize those actual lab identities before forwarding to it.
        String all = request.getParameter("all");
        boolean showAll = all != null && !"null".equalsIgnoreCase(all);
        String versions;
        if (showAll) {
            versions = request.getParameter("multiID");
        } else {
            Hl7textResultsData.DisplayLabVersions display = Hl7textResultsData.getMatchingLabsForDisplay(segment);
            versions = display.labIds();
            request.setAttribute("cmlVersionChainUnavailable", !display.reliable());
        }
        if (versions == null || versions.isEmpty()) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Set<Integer> checked = new LinkedHashSet<>();
        checked.add(labNo);
        for (String version : versions.split(",", -1)) {
            Integer versionNo = LabPatientAccess.positiveIdentity(version);
            if (versionNo == null) {
                CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (checked.add(versionNo)) {
                LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, versionNo, "HL7");
            }
        }
        if (showAll) {
            // Explicit comparison identities must be authorized before source parsing.
            Hl7textResultsData.DisplayLabVersions display = Hl7textResultsData.getMatchingLabsForDisplay(segment);
            request.setAttribute("cmlVersionChainUnavailable", !display.reliable());
        }

        return SUCCESS;
    }
}
