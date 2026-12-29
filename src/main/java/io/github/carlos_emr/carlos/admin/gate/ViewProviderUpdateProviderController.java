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
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code admin/providerupdateprovider.jsp}. Requires {@code r} on {@code _admin}
 * or {@code _admin.userAdmin} and enforces {@link UserAdminTargetValidator#mayAdministerProvider}
 * for the requested {@code keyword} provider number.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderUpdateProviderController extends PageSupport {

    private final transient UserAdminTargetValidator targetValidator;

    /**
     * Creates the controller with its collaborators.
     *
     * @param targetValidator     UserAdminTargetValidator target provider scope validator
     */
    ViewProviderUpdateProviderController(UserAdminTargetValidator targetValidator) {
        this.targetValidator = targetValidator;
    }

    @GetOrPostMapping("/admin/ViewProviderUpdateProvider")
    @RequiresPrivilege({"_admin", "_admin.userAdmin"})
    @Outcome(view = "/WEB-INF/jsp/admin/providerupdateprovider.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String keyword = request.getParameter("keyword");
        if (keyword != null && !keyword.isBlank()
                && !targetValidator.mayAdministerProvider(loggedInInfo, keyword.trim())) {
            throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        return SUCCESS;
    }
}
