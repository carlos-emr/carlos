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
import jakarta.servlet.http.HttpSession;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the pages that change a schedule read from a request in the same way. */
final class ScheduleRequest {
    /** Year, month and day; month and day may have one digit. */
    private static final Pattern CALENDAR_DATE = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");

    private ScheduleRequest() {
    }

    /** The name that is stored with a change of a schedule. */
    static String creator(HttpServletRequest request) {
        HttpSession session = request.getSession();
        return session.getAttribute("userlastname") + "," + session.getAttribute("userfirstname");
    }

    /**
     * A {@code year-month-day} as a date, or {@code null} unless it names a real calendar day.
     * February 30 is refused and not taken as March 2.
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
}
