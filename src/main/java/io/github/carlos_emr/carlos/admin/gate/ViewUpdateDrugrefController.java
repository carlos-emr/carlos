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
import io.github.carlos_emr.carlos.prescript.pageUtil.RxUpdateDrugrefController;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code admin/updateDrugref.jsp}. Requires {@code r} on {@code _admin} or {@code _admin.misc} (matches the source JSP's {@code <security:oscarSec>} OR-list) before forwarding
 * to the JSP at its {@code /WEB-INF/jsp/admin/} location. Part of the admin module
 * security-hardening migration (defense in depth; matches the 2Action
 * gate pattern from #1109, #1629, #1632, #1644, #1662, #1663).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewUpdateDrugrefController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewUpdateDrugrefController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/admin/ViewUpdateDrugref", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/updateDrugref.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean authorized = securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null);

        if (!authorized) {
            throw new SecurityException("missing required sec object (_admin or _admin.misc)");
        }

        // Read opens the page; only write may start a rebuild. The two are deliberately
        // different, so the page has to know which one it is looking at: rendering an Update
        // button for a view-only administrator would produce a trigger that RxUpdateDrugrefController
        // then refuses with an HTML 500, which is exactly the broken state this page exists to
        // report on. Server-side, and advisory only -- the refusal in the action is the control.
        request.setAttribute("canTriggerUpdate",
                RxUpdateDrugrefController.canTriggerUpdate(securityInfoManager, loggedInInfo));

        return SUCCESS;
    }
}
