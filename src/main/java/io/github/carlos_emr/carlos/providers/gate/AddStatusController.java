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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.web.bind.annotation.PostMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Mutation gate for {@code provider/provideraddstatus.jsp}. The JSP scriptlet
 * performs {@code appointmentDao.merge()}. Enforces POST-only (GET returns 405)
 * and {@code _appointment} {@code w} privilege.
 *
 * @since 2026-04-13
 */
@PageController
public final class AddStatusController extends BaseProviderViewGateController {

    public AddStatusController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @PostMapping("/provider/AddStatus")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/provider/provideraddstatus.jsp")
    public String addStatus(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
