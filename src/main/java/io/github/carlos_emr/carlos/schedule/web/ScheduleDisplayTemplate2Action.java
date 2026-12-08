/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Gate action for the schedule template display preview popup.
 * Invoked via async fetch from TemplateApplying (guarded by _admin.schedule w),
 * so either _admin.schedule w or _appointment r is accepted to avoid breaking
 * schedule admins who lack direct appointment privileges.
 *
 * @since 2026-04-05
 */
public final class ScheduleDisplayTemplate2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ScheduleDisplayTemplate2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ScheduleDisplayTemplate2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates that the caller holds either _admin.schedule w or _appointment r.
     *
     * @return String {@link #SUCCESS} when access is allowed
     * @throws SecurityException when neither privilege is held
     * @since 2026-04-05
     */
    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasScheduleAdmin = securityInfoManager.hasPrivilege(loggedInInfo, "_admin.schedule", "w", null);
        boolean hasAppointment = securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null);
        if (!hasScheduleAdmin && !hasAppointment) {
            throw new SecurityException("missing required sec object (_admin.schedule or _appointment)");
        }

        ScheduleSiteAccessValidator.requireProviderAccess(
                securityInfoManager, loggedInInfo, request.getParameter("providerid"), true);

        return SUCCESS;
    }
}
