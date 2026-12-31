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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The popup in which one date of a provider's schedule is changed.
 *
 * @since 2026-04-05
 */
@Controller
public class ScheduleDatePopupController {

    private final SecurityInfoManager rights;
    private final SiteDao sites;

    public ScheduleDatePopupController(SecurityInfoManager rights, SiteDao sites) {
        this.rights = rights;
        this.sites = sites;
    }

    /** Opens for who sets up schedules as well as for who books appointments: both come from the calendar. */
    @GetMapping("/schedule/DatePopup")
    @RequiresPrivilege(value = {"_admin.schedule", "_appointment"}, level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(name = "provider_no", required = false) String providerNo, LoggedInInfo user) {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        return "schedule/scheduledatepopup";
    }
}
