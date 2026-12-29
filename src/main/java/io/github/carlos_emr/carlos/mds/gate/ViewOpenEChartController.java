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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code oscarMDS/OpenEChart.jsp}. Enforces {@code _lab}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/oscarMDS/} location. Used by {@code SearchPatientController}
 * and {@code PatientMatchController} as the post-match redirect target so those
 * actions do not redirect to themselves. Part of the oscarMDS security-
 * hardening migration (2Action gate pattern from #1109, #1629, #1632, #1644,
 * #1662, #1663, #1665, #1666, #1667, #1668).
 *
 * <p>HTTP method is not enforced; only {@code _lab} read privilege is required.
 *
 * @since 2026-04-14
 */
@PageController
public final class ViewOpenEChartController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewOpenEChartController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/oscarMDS/ViewOpenEChart", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/OpenEChart.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        return SUCCESS;
    }
}
