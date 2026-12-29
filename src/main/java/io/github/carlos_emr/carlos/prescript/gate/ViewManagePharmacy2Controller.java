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
 * View gate for {@code ManagePharmacy2.jsp}. The JSP is opened in an iframe
 * (GET) to render the add/edit pharmacy form; the form itself POSTs to the
 * mutation endpoint. This gate enforces {@code _rx} write privilege before
 * forwarding to the JSP and allows GET rendering.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public final class ViewManagePharmacy2Controller extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewManagePharmacy2Controller(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/carlosrx/ViewManagePharmacy2")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/ManagePharmacy2.jsp")
    public String viewManagePharmacy2(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/rx/ViewManagePharmacy2")
    @Outcome(view = "/WEB-INF/jsp/rx/ManagePharmacy2.jsp")
    public String rxViewManagePharmacy2(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    /**
     * Admits the request to its view only with global {@code _rx} write and, when the request names a
     * patient ({@code demographicNo} / {@code demographic_no}), the same privilege for that patient plus access to
     * the patient's record ({@link RxRequestedPatientAccess#require}). A malformed or conflicting patient is refused.
     *
     * @return {@code success} to render the view
     * @throws SecurityException when the caller may not view the module or the named patient
     */
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // The JSP renders the patient the request names; authorise that patient too (#3875).
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "w");

        return SUCCESS;
    }
}
