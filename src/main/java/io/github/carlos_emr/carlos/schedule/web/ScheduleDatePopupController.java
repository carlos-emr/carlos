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

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ScheduleDatePopupController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ScheduleDatePopupController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates that the caller holds either _admin.schedule w or _appointment w.
     *
     * @return String {@link #SUCCESS} when access is allowed
     * @throws SecurityException when neither privilege is held
     * @since 2026-04-05
     */
    @RequestMapping(path = "/schedule/DatePopup", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/schedule/scheduledatepopup.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasScheduleAdmin = securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule", "w", null);
        boolean hasAppointment = securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null);
        if (!hasScheduleAdmin && !hasAppointment) {
            throw new SecurityException("missing required sec object (_admin.schedule or _appointment)");
        }

        ScheduleSiteAccessValidator.requireProviderAccess(
                securityInfoManager, loggedInInfo, request.getParameter("provider_no"), false);

        return SUCCESS;
    }
}
