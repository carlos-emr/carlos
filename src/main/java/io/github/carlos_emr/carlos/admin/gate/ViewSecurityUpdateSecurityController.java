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
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.commons.lang3.StringUtils;

/**
 * View gate for {@code admin/securityupdatesecurity.jsp}. Requires {@code r} on {@code _admin}
 * or {@code _admin.userAdmin}, requires a positive {@code keyword} (security record ID), and
 * enforces {@link UserAdminTargetValidator#mayAdministerLogin} on it before publishing the checked
 * ID to the page as the {@code securityEditId} request attribute.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewSecurityUpdateSecurityController extends PageSupport {

    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the controller with its collaborators.
     *
     * @param targetValidator     UserAdminTargetValidator target login scope validator
     */
    ViewSecurityUpdateSecurityController(UserAdminTargetValidator targetValidator) {
        this.targetValidator = targetValidator;
    }

    @GetOrPostMapping("/admin/ViewSecurityUpdateSecurity")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    @Outcome(view = "/WEB-INF/jsp/admin/securityupdatesecurity.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer securityNo = parseSecurityNo(request.getParameter("keyword"));
        if (securityNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid security record identifier");
            return NONE;
        }
        if (!targetValidator.mayAdministerLogin(loggedInInfo, securityNo)) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }
        // The page reads this checked identifier, never the raw parameter, so it shows only this login.
        request.setAttribute("securityEditId", securityNo);
        return SUCCESS;
    }

    private static Integer parseSecurityNo(String raw) {
        String trimmed = StringUtils.trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
