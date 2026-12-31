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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The window in which the holidays of the clinic are entered in the calendar of a month.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege(value = "_admin.schedule", level = SecurityInfoManager.WRITE)
public class ScheduleHolidaySettingController {
    /** The session's copy of the holidays, which the calendars of the schedule fill when it is missing. */
    private static final String SESSION_COPY = "scheduleHolidayBean";

    private final ScheduleHolidayService holidays;

    public ScheduleHolidaySettingController(ScheduleHolidayService holidays) {
        this.holidays = holidays;
    }

    /** @param delta the months to go on from the given one, or back if it is negative */
    @GetMapping(value = "/schedule/HolidaySetting", params = "!dboperation")
    public String show(@RequestParam(name = "year", required = false) Integer year,
                       @RequestParam(name = "month", required = false) Integer month,
                       @RequestParam(name = "delta", defaultValue = "0") int delta, HttpServletRequest request, Model model) {
        YearMonth start = year == null || month == null ? YearMonth.now() : month(year, month);
        return page(start.plusMonths(delta), request, model);
    }

    /** Gives the ticked days this name. */
    @PostMapping("/schedule/HolidaySettingSave")
    public String save(@RequestParam(name = "holiday_name", defaultValue = "") String name,
                       @RequestParam(name = "day", required = false) List<String> days,
                       @RequestParam("year") int year, @RequestParam("month") int month,
                       HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        List<LocalDate> dates = dates(days);
        if (dates == null || name.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        holidays.save(dates, name);
        return page(month(year, month), request, model);
    }

    @PostMapping("/schedule/HolidaySettingDelete")
    public String delete(@RequestParam(name = "day", required = false) List<String> days,
                         @RequestParam("year") int year, @RequestParam("month") int month,
                         HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        List<LocalDate> dates = dates(days);
        if (dates == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        holidays.delete(dates);
        return page(month(year, month), request, model);
    }

    private static YearMonth month(int year, int month) {
        return YearMonth.of(year, 1).plusMonths(month - 1L);
    }

    /** @return null if one of them is no date */
    private static List<LocalDate> dates(List<String> days) {
        try {
            return days == null ? List.of() : days.stream().map(LocalDate::parse).toList();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private String page(YearMonth month, HttpServletRequest request, Model model) {
        request.getSession().removeAttribute(SESSION_COPY);
        model.addAttribute("month", month);
        model.addAttribute("weeks", MonthCalendar.weeksOf(month));
        model.addAttribute("names", holidays.names());
        return "schedule/scheduleholidaysetting";
    }
}
