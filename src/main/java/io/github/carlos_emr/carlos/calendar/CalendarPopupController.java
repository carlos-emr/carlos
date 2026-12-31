/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.calendar;

import java.util.Calendar;
import java.util.GregorianCalendar;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.DateInMonthTable;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;

/**
 * A month to pick a day from, for a field of the window that opened it.
 *
 * @since 2026-04-14
 */
@Controller
public class CalendarPopupController {

    /** @param delta how many months later than the named one, or earlier if it is negative */
    @GetMapping("/calendar/oscarCalendarPopup")
    @RequiresSignIn("a calendar to pick a date from")
    public String showMonth(@RequestParam int year, @RequestParam int month,
                            @RequestParam(defaultValue = "0") int delta, Model model) {
        Calendar shown = new GregorianCalendar(year, month - 1, 1);
        shown.add(Calendar.MONTH, delta);
        int shownYear = shown.get(Calendar.YEAR);
        int shownMonth = shown.get(Calendar.MONTH);
        model.addAttribute("year", shownYear);
        model.addAttribute("month", shownMonth + 1);
        model.addAttribute("weeks", new DateInMonthTable(shownYear, shownMonth, 1).getMonthDateGrid());
        return "calendar/oscarCalendarPopup";
    }
}
