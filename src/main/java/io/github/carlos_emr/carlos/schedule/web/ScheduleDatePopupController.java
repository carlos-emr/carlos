/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.schedule.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Gate action for the individual schedule date popup editor.
 * Launched from both the schedule admin flow (CreateDate, requires _admin.schedule w)
 * and the appointment flow, so either _admin.schedule w or _appointment w is accepted
 * to avoid breaking schedule admins who lack direct appointment privileges.
 *
 * @since 2026-04-05
 */
@PageController
public final class ScheduleDatePopupController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ScheduleDatePopupController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates that the caller holds either _admin.schedule w or _appointment w.
     *
     * @return String {@link #SUCCESS} when access is allowed
     * @since 2026-04-05
     */
    @GetOrPostMapping("/schedule/DatePopup")
    @RequiresPrivilege(value = {"_admin.schedule", "_appointment"}, level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/schedule/scheduledatepopup.jsp")
    public String execute(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        ScheduleSiteAccessValidator.requireProviderAccess(
                securityInfoManager, loggedInInfo, request.getParameter("provider_no"), false);

        return SUCCESS;
    }
}
