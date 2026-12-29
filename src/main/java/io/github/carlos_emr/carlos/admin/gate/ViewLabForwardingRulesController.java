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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for {@code admin/labforwardingrules.jsp}. The page edits lab
 * forwarding configuration, so the read view uses the same {@code _lab w}
 * privilege as the submit action. The administrative view also reads other
 * providers' rules, so it requires administrative write access.
 *
 * @since 2026-05-19
 */
@PageController
public final class ViewLabForwardingRulesController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewLabForwardingRulesController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping("/admin/labForwardingRules")
    @RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/admin/labforwardingrules.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "w", null)) {
            throw new SecurityException("missing required sec object (_admin or _admin.misc)");
        }

        return SUCCESS;
    }
}
