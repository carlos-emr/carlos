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
import java.time.YearMonth;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import io.github.carlos_emr.carlos.schedule.service.ScheduleRuleDays;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The calendar of a provider's schedule. The week setting is sent here and makes the scheduled dates; the calendar then
 * shows them month by month, from the copy that the session holds of the provider whose calendar is open.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleCreateDateController {

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleTemplateService templates;
    private final ScheduleDateDao dates;
    private final ScheduleHolidayService holidays;

    public ScheduleCreateDateController(SecurityInfoManager rights, SiteDao sites, ScheduleTemplateService templates,
                                        ScheduleDateDao dates, ScheduleHolidayService holidays) {
        this.rights = rights;
        this.sites = sites;
        this.templates = templates;
        this.dates = dates;
        this.holidays = holidays;
    }

    /** @param delta months to add to the month that is given */
    @GetMapping("/schedule/CreateDate")
    public String show(@RequestParam("provider_no") String providerNo,
                       @RequestParam(name = "provider_name", defaultValue = "") String providerName,
                       @RequestParam(name = "year", required = false) Integer year,
                       @RequestParam(name = "month", required = false) Integer month,
                       @RequestParam(name = "delta", defaultValue = "0") int delta, LoggedInInfo user,
                       HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, providerNo, false);
        ScheduleCalendarCache.Month open = ScheduleCalendarCache.readMonth(request.getSession(), providerNo, dates);
        if (open == null) {
            return refuse(request, response, HttpServletResponse.SC_CONFLICT, "error.refusal.scheduleCalendarChanged",
                    "The calendar open in this session is for another provider.");
        }
        return page(MonthCalendar.monthOf(year, month, delta), open, providerNo, providerName,
                request.getContextPath(), model);
    }

    /** Makes the scheduled dates of the week setting. The days that were set by hand stay as they are. */
    @PostMapping("/schedule/CreateDate")
    public String apply(@Valid @ModelAttribute WeekSettingForm form, BindingResult problems, LoggedInInfo user,
                        HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, form.provider_no(), false);
        ScheduleCalendarCache.TemplatePeriod opened = ScheduleCalendarCache.templateForApply(request, form.provider_no());
        if (opened == null) {
            return refuseChangedPeriod(request, response);
        }
        if (problems.hasErrors()) {
            return refuse(request, response, HttpServletResponse.SC_BAD_REQUEST, "error.refusal.scheduleDateInvalid",
                    "The schedule date is not a calendar date.");
        }
        RscheduleBean rule = form.rule(ScheduleRequest.creator(request));
        ScheduleTemplateService.Result result = templates.apply(period(rule), rule.sdate.equals(opened.start()),
                opened.end().isEmpty() ? null : MyDateFormat.getSysDate(opened.end()),
                ScheduleRuleDays.of(rule, form.start(), form.end()));
        if (!result.providerFound()) {
            return refuse(request, response, HttpServletResponse.SC_BAD_REQUEST, "error.refusal.scheduleDateIncomplete",
                    "The schedule's provider does not exist.");
        }
        if (result.stalePeriod()) {
            return refuseChangedPeriod(request, response);
        }
        // Only now: the calendar of the session shows what the database holds.
        Map<String, Object> days = ScheduleCalendarCache.openMonth(request.getSession(), rule, dates);
        model.addAttribute("overlaps", result.overlaps());
        return page(YearMonth.now(), new ScheduleCalendarCache.Month(rule, days), form.provider_no(),
                form.provider_name(), request.getContextPath(), model);
    }

    private static RSchedule period(RscheduleBean rule) {
        RSchedule period = new RSchedule();
        period.setProviderNo(rule.provider_no);
        period.setsDate(MyDateFormat.getSysDate(rule.sdate));
        period.seteDate(MyDateFormat.getSysDate(rule.edate));
        period.setAvailable(rule.available);
        period.setDayOfWeek(rule.day_of_week);
        period.setAvailHourB(rule.avail_hourB);
        period.setAvailHour(rule.avail_hour);
        period.setCreator(rule.creator);
        period.setStatus(rule.active);
        return period;
    }

    private String page(YearMonth month, ScheduleCalendarCache.Month open, String providerNo, String providerName,
                        String contextPath, Model model) {
        model.addAttribute("month", month);
        model.addAttribute("weeks", ScheduleMonth.weeksOf(month, open, holidays.names(),
                IsPropertiesOn.isMultisitesEnable() ? sites.getAllSites() : null));
        model.addAttribute("firstDate", open.rule().sdate);
        model.addAttribute("lastDate", open.rule().edate);
        model.addAttribute("providerNo", providerNo);
        model.addAttribute("providerName", providerName);
        model.addAttribute("shownMonthUrl", monthUrl(contextPath, providerNo, providerName, month, 0));
        model.addAttribute("prevMonthUrl", monthUrl(contextPath, providerNo, providerName, month, -1));
        model.addAttribute("nextMonthUrl", monthUrl(contextPath, providerNo, providerName, month, 1));
        return "schedule/schedulecreatedate";
    }

    private static String monthUrl(String contextPath, String providerNo, String providerName, YearMonth month,
                                   int delta) {
        return contextPath + LocalAddress.of("/schedule/CreateDate")
                .with("provider_no", providerNo)
                .with("provider_name", providerName)
                .with("year", month.getYear())
                .with("month", month.getMonthValue())
                .with("delta", delta);
    }

    private static String refuseChangedPeriod(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return refuse(request, response, HttpServletResponse.SC_CONFLICT, "error.refusal.scheduleTemplateChanged",
                "Reopen the schedule template for this provider and period, then try again.");
    }

    /** @return null, because the answer is written */
    private static String refuse(HttpServletRequest request, HttpServletResponse response, int status, String messageKey,
                                 String message) throws IOException {
        RefusalNotice.send(request, response, status, messageKey, message);
        return null;
    }
}
