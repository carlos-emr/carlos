/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code admin/securityupdatesecurity.jsp}. Requires {@code r} on {@code _admin}
 * or {@code _admin.userAdmin} and enforces {@link UserAdminTargetValidator#mayAdministerLogin}
 * when a {@code keyword} (security record ID) is supplied.
 *
 * @since 2026-04-13
 */
public final class ViewSecurityUpdateSecurity2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewSecurityUpdateSecurity2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator target login scope validator
     */
    ViewSecurityUpdateSecurity2Action(SecurityInfoManager securityInfoManager,
                                      UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean authorized = securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null);

        if (!authorized) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        String keyword = request.getParameter("keyword");
        if (StringUtils.isNotBlank(keyword)) {
            Integer securityNo = parseSecurityNo(keyword);
            if (securityNo == null) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid security record identifier");
                return NONE;
            }
            if (!targetValidator.mayAdministerLogin(loggedInInfo, securityNo)) {
                throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
            }
        }

        return SUCCESS;
    }

    private static Integer parseSecurityNo(String raw) {
        String trimmed = raw.trim();
        try {
            int parsed = Integer.parseInt(trimmed);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
