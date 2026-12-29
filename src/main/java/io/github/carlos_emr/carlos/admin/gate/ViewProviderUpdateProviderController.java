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

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code admin/providerupdateprovider.jsp}. Requires {@code r} on {@code _admin}
 * or {@code _admin.userAdmin} and enforces {@link UserAdminTargetValidator#mayAdministerProvider}
 * for the requested {@code keyword} provider number.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderUpdateProviderController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewProviderUpdateProviderController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(UserAdminTargetValidator.class));
    }

    /**
     * Creates the action with explicit collaborators for testing.
     *
     * @param securityInfoManager SecurityInfoManager the privilege checker
     * @param targetValidator     UserAdminTargetValidator target provider scope validator
     */
    ViewProviderUpdateProviderController(SecurityInfoManager securityInfoManager,
                                      UserAdminTargetValidator targetValidator) {
        this.securityInfoManager = securityInfoManager;
        this.targetValidator = targetValidator;
    }

    @RequestMapping(path = "/admin/ViewProviderUpdateProvider", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/providerupdateprovider.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean authorized = securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.userAdmin", "r", null);

        if (!authorized) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        String keyword = request.getParameter("keyword");
        if (keyword != null && !keyword.isBlank()
                && !targetValidator.mayAdministerProvider(loggedInInfo, keyword.trim())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        return SUCCESS;
    }
}
