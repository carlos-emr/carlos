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
package io.github.carlos_emr.carlos.admin.gate;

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
 * Opens the schedule group list for users with administration or schedule administration read
 * access. The view scopes the displayed memberships when site privacy applies. Changes use the
 * group creation privilege on the receiving action.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAdminDisplayMyGroupController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewAdminDisplayMyGroupController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/admin/ViewAdminDisplayMyGroup", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/admindisplaymygroup.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.schedule)");
        }

        return SUCCESS;
    }
}
