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
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * View gate for {@code provider/providernewgroup.jsp}. Enforces
 * {@code _admin} {@code w} privilege before forwarding to the JSP.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderNewGroupController extends BaseProviderViewGateController {

    public ViewProviderNewGroupController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @GetOrPostMapping("/provider/ViewProviderNewGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/provider/providernewgroup.jsp")
    public String viewProviderNewGroup(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
