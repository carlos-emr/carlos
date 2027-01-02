/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.share.gate;

import java.util.List;

/**
 * Prepared view model for {@code share/CalendarPopup.jsp}.
 *
 * @param urlFrom         validated same-origin relative target path, or empty string
 * @param param           validated query tail or form-field target parameter, or empty string
 * @param formIndex       opener form index when writing back to a form field, or empty string
 * @param fieldName       opener element name when writing back to a form field, or empty string
 * @param year            displayed calendar year after applying delta
 * @param month           displayed calendar month (1-12) after applying delta
 * @param monthLabel      localized label of the displayed month
 * @param mobileOptimized whether the mobile viewport meta tag should be emitted
 * @param months          localized month-shortcut entries (1-12)
 * @param weeks           week rows of day cells (0 denotes an empty out-of-month position)
 * @since 2027-01-01
 */
public record ShareCalendarPopupViewModel(
        String urlFrom,
        String param,
        String formIndex,
        String fieldName,
        int year,
        int month,
        String monthLabel,
        boolean mobileOptimized,
        List<MonthLink> months,
        List<List<DayCell>> weeks) {

    public ShareCalendarPopupViewModel {
        months = List.copyOf(months);
        weeks = weeks.stream().map(List::copyOf).toList();
    }

    /**
     * One month shortcut link in the popup header.
     *
     * @param month   month number (1-12)
     * @param label   localized abbreviated month label
     * @param current whether this month is currently displayed
     */
    public record MonthLink(int month, String label, boolean current) {
    }

    /**
     * One day cell inside the month grid.
     *
     * @param day   day of month (1-31), or {@code 0} for an empty out-of-month cell
     * @param today whether this cell represents the current local date
     */
    public record DayCell(int day, boolean today) {
    }
}
