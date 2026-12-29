/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
package io.github.carlos_emr.carlos.schedule.workspace;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Who may open the schedule in the Schedule Workspace.
 *
 * @since 2026-12-29
 */
public final class ScheduleWorkspaceAccess {

    private ScheduleWorkspaceAccess() {
    }

    /**
     * Whether this login's rights let its schedule open in the workspace: it reads appointments, as every
     * schedule needs, and the schedule asked for. An ER clerk's never does: that role has its own landing
     * page. The Preferences page asks this too, so that it offers the choice only
     * where the choice is followed.
     *
     * @param securityInfoManager the login's rights and roles
     * @param loggedInInfo        the login
     * @param scheduleObject      {@code _day} or {@code _month}, the schedule asked for
     * @return {@code true} when the schedule may open there
     */
    public static boolean mayOpenWorkspace(SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo,
                                           String scheduleObject) {
        return !ScheduleViewRoute.erClerk(securityInfoManager, loggedInInfo)
                && securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)
                && securityInfoManager.hasPrivilege(loggedInInfo, scheduleObject, "r", null);
    }
}
