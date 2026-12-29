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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code rx/RenalDosing.jsp} (formerly reachable at
 * {@code /rx/RenalDosing.jsp}). Enforces {@code _rx} {@code r}
 * privilege before forwarding to the JSP at its {@code /WEB-INF/jsp/rx/}
 * location. Part of the oscarRx -> rx rebrand migration.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege("_rx")
public final class ViewRenalDosingController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewRenalDosingController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/carlosrx/ViewRenalDosing")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/RenalDosing.jsp")
    public String viewRenalDosing(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/rx/ViewRenalDosing")
    @Outcome(view = "/WEB-INF/jsp/rx/RenalDosing.jsp")
    public String rxViewRenalDosing(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // RenalDosing.jsp renders the weight, creatinine and lab values of the patient the request
        // names (demographicNo); authorise that patient, not only the module (#3908).
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");

        return SUCCESS;
    }
}
