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

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideService;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Saves or deletes a provider's schedule override for one date: the targets of the
 * scheduledatepopup.jsp form.
 *
 * <p>The whole command is validated before anything is written, and the current override is
 * retired and its replacement inserted in one transaction ({@link ScheduleDateOverrideService}).</p>
 *
 * <p>The popup works on the calendar open in the session: its rule schedule supplies Delete's
 * fallback, and {@link ScheduleCalendarCache} holds the days the month view draws. When either now
 * belongs to another provider, the request is refused with 409 before anything is written. After
 * the commit the day is refreshed from the database, and a failed refresh leaves the calendar to
 * reload rather than failing a save that has already committed. The result JSP only redisplays the
 * calendar and closes the popup.</p>
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class ScheduleDateSaveController {

    /** The popup's hidden {@code date} field: {@code year-month-day}, month and day unpadded. */
    private static final Pattern CALENDAR_DATE = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");

    private final SecurityInfoManager rights;
    private final SiteDao sites;
    private final ScheduleDateOverrideService overrides;

    public ScheduleDateSaveController(SecurityInfoManager rights, SiteDao sites, ScheduleDateOverrideService overrides) {
        this.rights = rights;
        this.sites = sites;
        this.overrides = overrides;
    }

    /** Replaces what the rule says for the date. The parameter of a popup that names its button may mean Delete. */
    @PostMapping(value = "/schedule/DateSave", params = "!Submit")
    public String save(@ModelAttribute ScheduleDateForm form, LoggedInInfo user, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        RscheduleBean rule = ruleOfTheOpenCalendar(form, user, request, response);
        if (rule == null) {
            return null;
        }
        if (!"1".equals(form.available()) && !"0".equals(form.available())) {
            return badRequest(request, response, "error.refusal.scheduleAvailability",
                    "Choose whether the provider is available on this date.");
        }
        ScheduleSiteAccessValidator.requireSiteNameAccess(rights, sites, user, form.provider_no(), form.reason());
        return replace(form, override(calendarDate(form.date()), form.provider_no(), form.available().charAt(0), 'c',
                form.reason(), form.hour(), creator(request), rule.active.charAt(0)), request, response);
    }

    /** Falls back to the provider's rule schedule for the date, when it has one. */
    @PostMapping("/schedule/DateDelete")
    public String delete(@ModelAttribute ScheduleDateForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        RscheduleBean rule = ruleOfTheOpenCalendar(form, user, request, response);
        if (rule == null) {
            return null;
        }
        java.sql.Date date = calendarDate(form.date());
        // The date as the month view keys it (year-MM-dd), not the popup's unpadded year-month-day.
        String day = ConversionUtils.toDateString(date);
        String creator = creator(request);
        ScheduleDate replacement = rule.getDateAvail(day)
                ? override(date, form.provider_no(), '1', 'b', "", rule.getDateAvailHour(day), creator, rule.active.charAt(0))
                : null;
        return replace(form, replacement, request, response);
    }

    /**
     * Checks the provider and the date of the request.
     *
     * @return the rule schedule of the calendar that the popup was opened from; null if the request is refused
     */
    private RscheduleBean ruleOfTheOpenCalendar(ScheduleDateForm form, LoggedInInfo user, HttpServletRequest request,
                                                HttpServletResponse response) throws IOException {
        if (StringUtils.isAnyBlank(form.provider_no(), form.date())) {
            badRequest(request, response,
                    "error.refusal.scheduleDateIncomplete", "The schedule date or provider is missing.");
            return null;
        }
        ScheduleSiteAccessValidator.requireProviderAccess(rights, sites, user, form.provider_no(), false);
        if (calendarDate(form.date()) == null) {
            badRequest(request, response,
                    "error.refusal.scheduleDateInvalid", "The schedule date is not a calendar date.");
            return null;
        }
        RscheduleBean rule = ScheduleCalendarCache.openRule(request.getSession(), form.provider_no());
        if (rule == null) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT, "error.refusal.scheduleCalendarChanged",
                    "The calendar open in this session is for another provider.");
        }
        return rule;
    }

    private String replace(ScheduleDateForm form, ScheduleDate replacement, HttpServletRequest request,
                           HttpServletResponse response) throws IOException {
        java.sql.Date date = calendarDate(form.date());
        if (!overrides.replaceOverride(form.provider_no(), date, replacement)) {
            return badRequest(request, response,
                    "error.refusal.scheduleDateIncomplete", "The schedule's provider does not exist.");
        }
        // Committed. If the date cannot be read back, the calendar's copy is marked for the month view to reload,
        // and the save is still acknowledged.
        ScheduleCalendarCache.refreshDay(request.getSession(), form.provider_no(), date,
                () -> overrides.currentOverride(form.provider_no(), date));
        return "schedule/scheduledatesave";
    }

    private static String creator(HttpServletRequest request) {
        HttpSession session = request.getSession();
        return session.getAttribute("userlastname") + "," + session.getAttribute("userfirstname");
    }

    /**
     * The popup's {@code year-month-day} as a date, or {@code null} unless it names a real calendar
     * day. February 30 is refused and not taken as March 2.
     */
    static java.sql.Date calendarDate(String value) {
        Matcher parts = CALENDAR_DATE.matcher(value.trim());
        if (!parts.matches()) {
            return null;
        }
        try {
            return java.sql.Date.valueOf(LocalDate.of(Integer.parseInt(parts.group(1)),
                    Integer.parseInt(parts.group(2)), Integer.parseInt(parts.group(3))));
        } catch (DateTimeException impossible) {
            return null;
        }
    }

    private static ScheduleDate override(java.sql.Date date, String providerNo, char available, char priority,
                                         String reason, String hour, String creator, char status) {
        ScheduleDate replacement = new ScheduleDate();
        replacement.setDate(date);
        replacement.setProviderNo(providerNo);
        replacement.setAvailable(available);
        replacement.setPriority(priority);
        replacement.setReason(reason);
        replacement.setHour(hour);
        replacement.setCreator(creator);
        replacement.setStatus(status);
        return replacement;
    }

    /** @return null, because the answer is written */
    private static String badRequest(HttpServletRequest request, HttpServletResponse response,
                                     String messageKey, String message) throws IOException {
        RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST, messageKey, message);
        return null;
    }
}
