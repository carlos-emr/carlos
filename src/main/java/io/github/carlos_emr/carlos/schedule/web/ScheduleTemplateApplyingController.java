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

import java.io.IOException;
import java.sql.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The week setting of a provider: which template each day of the week has during a period, and Delete for a period.
 * The page sends its form to {@link ScheduleCreateDateController}.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleTemplateApplyingController {

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleTemplateService templates;

    public ScheduleTemplateApplyingController(SecurityInfoManager rights, SiteDao sites, ScheduleTemplateService templates) {
        this.rights = rights;
        this.sites = sites;
        this.templates = templates;
    }

    @GetMapping(value = "/schedule/TemplateApplying", params = "!delete")
    public String show(@RequestParam(name = "provider_no", required = false) String providerNo, LoggedInInfo user) {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        return "schedule/scheduletemplateapplying";
    }

    /** @param start the first date of the period that is chosen in the list */
    @PostMapping("/schedule/TemplatePeriodDelete")
    public String deletePeriod(@RequestParam("provider_no") String providerNo,
                               @RequestParam(name = "provider_name", defaultValue = "") String providerName,
                               @RequestParam("sdate") String start, LoggedInInfo user,
                               HttpServletRequest request, HttpServletResponse response) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        Date date = ScheduleDateSaveController.calendarDate(start);
        if (date == null) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.scheduleDateInvalid", "The schedule date is not a calendar date.");
            return null;
        }
        templates.deletePeriod(providerNo, date);
        return "redirect:" + LocalAddress.of("/schedule/TemplateApplying").with("provider_no", providerNo)
                .with("provider_name", providerName);
    }
}
