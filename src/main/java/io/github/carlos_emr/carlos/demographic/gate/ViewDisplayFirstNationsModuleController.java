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
package io.github.carlos_emr.carlos.demographic.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * View gate for {@code demographic/displayFirstNationsModule.jsp}. Enforces {@code _demographic}
 * {@code r} privilege before forwarding to the JSP. This JSP is
 * both directly-linked from encounter/form callers AND used as a
 * {@code <%@ include>} target; the gate handles the direct-link case.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewDisplayFirstNationsModuleController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewDisplayFirstNationsModuleController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/demographic/ViewDisplayFirstNationsModule")
    @RequiresSignIn("checks _demographic for the patient")
    @Outcome(view = "/WEB-INF/jsp/demographic/displayFirstNationsModule.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        PatientRecordAccess.require(securityInfoManager, loggedInInfo, request.getParameter("demo"),
                "_demographic", "r");
        return SUCCESS;
    }
}
