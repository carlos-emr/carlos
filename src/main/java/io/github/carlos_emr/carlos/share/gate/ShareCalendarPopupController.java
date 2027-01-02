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

package io.github.carlos_emr.carlos.share.gate;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.DateInMonthTable;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.share.gate.ShareCalendarPopupViewModel.DayCell;
import io.github.carlos_emr.carlos.share.gate.ShareCalendarPopupViewModel.MonthLink;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * The calendar that the pages of several modules open to choose a day. The one of the schedule is
 * {@code calendar.CalendarPopupController}.
 */
@Controller
public class ShareCalendarPopupController {

    private static final String[] MONTH_KEYS = {
            "share.CalendarPopUp.msgJan",
            "share.CalendarPopUp.msgFeb",
            "share.CalendarPopUp.msgMar",
            "share.CalendarPopUp.msgApr",
            "share.CalendarPopUp.msgMay",
            "share.CalendarPopUp.msgJun",
            "share.CalendarPopUp.msgJul",
            "share.CalendarPopUp.msgAug",
            "share.CalendarPopUp.msgSep",
            "share.CalendarPopUp.msgOct",
            "share.CalendarPopUp.msgNov",
            "share.CalendarPopUp.msgDec"
    };

    /**
     * Validates calendar parameters and assembles the popup view model.
     *
     * @param urlfrom the address of this server to which the calendar goes with the day
     * @param param   what is added to that address, or the field of the opening page that gets the day; see
     *                {@link CalendarPopupParameters}
     * @param year    optional calendar year (defaults to the current year when absent)
     * @param month   optional calendar month 1-12 (defaults to the current month when absent)
     * @param delta   optional month offset to add (defaults to 0 when absent)
     * @param request current HTTP request (used with {@code getSession(false)} for mobile viewport flag)
     * @param locale  requested response locale
     * @param model   Spring MVC model
     * @return view name {@code share/CalendarPopup}
     */
    @GetMapping("/share/CalendarPopup")
    @RequiresPrivilege({"_appointment", "_report", "_admin.reporting", "_billing", "_admin.billing", "_admin"})
    public String show(@RequestParam(required = false) String urlfrom,
            @RequestParam(required = false) String param,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String delta,
            HttpServletRequest request,
            Locale locale,
            Model model) {
        if (!CalendarPopupParameters.isValidUrlFrom(urlfrom)) {
            throw refused("Invalid redirect target");
        }
        Optional<CalendarPopupParameters.FormDateBoxTarget> target = Optional.empty();
        if (param != null && param.startsWith(CalendarPopupParameters.FORM_DATE_BOX_PREFIX)) {
            CalendarPopupParameters.FormDateBoxTarget parsed = CalendarPopupParameters.parseFormDateBoxTarget(param)
                    .orElseThrow(() -> refused("Invalid target field"));
            model.addAttribute("calendarFormDateBoxTarget", parsed);
            target = Optional.of(parsed);
        } else if (!CalendarPopupParameters.isValidQueryTail(param)) {
            throw refused("Invalid calendar parameter");
        }

        GregorianCalendar today = new GregorianCalendar();
        int parsedYear = parseIntOrDefault(year, today.get(Calendar.YEAR), "Invalid year");
        int parsedMonth = parseIntOrDefault(month, today.get(Calendar.MONTH) + 1, "Invalid month");
        int parsedDelta = parseIntOrDefault(delta, 0, "Invalid delta");

        GregorianCalendar current = new GregorianCalendar(parsedYear, parsedMonth - 1, 1);
        current.add(Calendar.MONTH, parsedDelta);
        int displayYear = current.get(Calendar.YEAR);
        int displayMonth = current.get(Calendar.MONTH) + 1;

        Locale safeLocale = locale != null ? locale : Locale.getDefault();
        ResourceBundle bundle = LocaleUtils.getBundle(safeLocale);
        List<MonthLink> months = new ArrayList<>(MONTH_KEYS.length);
        for (int i = 0; i < MONTH_KEYS.length; i++) {
            int monthNumber = i + 1;
            months.add(new MonthLink(monthNumber, bundle.getString(MONTH_KEYS[i]), monthNumber == displayMonth));
        }

        int todayDate = today.get(Calendar.DATE);
        int todayMonth = today.get(Calendar.MONTH);
        int todayYear = today.get(Calendar.YEAR);
        int[][] dateGrid = new DateInMonthTable(displayYear, displayMonth - 1, 1).getMonthDateGrid();
        List<List<DayCell>> weeks = new ArrayList<>(dateGrid.length);
        for (int[] row : dateGrid) {
            List<DayCell> cells = new ArrayList<>(row.length);
            for (int day : row) {
                if (day == 0) {
                    cells.add(new DayCell(0, false));
                } else {
                    boolean isToday = day == todayDate && (displayMonth - 1) == todayMonth && displayYear == todayYear;
                    cells.add(new DayCell(day, isToday));
                }
            }
            weeks.add(cells);
        }

        HttpSession session = request.getSession(false);
        boolean mobileOptimized = session != null && session.getAttribute("mobileOptimized") != null;
        model.addAttribute("page", new ShareCalendarPopupViewModel(
                urlfrom == null ? "" : urlfrom,
                param == null ? "" : param,
                target.map(value -> Integer.toString(value.formIndex())).orElse(""),
                target.map(CalendarPopupParameters.FormDateBoxTarget::fieldName).orElse(""),
                displayYear,
                displayMonth,
                months.get(displayMonth - 1).label(),
                mobileOptimized,
                months,
                weeks));
        return "share/CalendarPopup";
    }

    private static int parseIntOrDefault(String raw, int fallback, String reason) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException invalid) {
            throw refused(reason);
        }
    }

    private static ResponseStatusException refused(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
