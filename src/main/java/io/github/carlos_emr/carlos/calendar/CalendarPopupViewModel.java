/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.calendar;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/calendar/oscarCalendarPopup.jsp}.
 *
 * @param year          int displayed year
 * @param month         int displayed month (1..12)
 * @param type          String picker mode ({@code admission}, {@code caisi}, or default service date)
 * @param openerForm    String optional opener form name for {@code caisi} mode
 * @param openerElement String optional opener element name for {@code caisi} mode
 * @param weeks         List&lt;List&lt;Integer&gt;&gt; immutable week rows ({@code 0} for empty cells)
 * @since 2027-01-01
 */
public record CalendarPopupViewModel(
        int year,
        int month,
        String type,
        String openerForm,
        String openerElement,
        List<List<Integer>> weeks) {

    /** Coalesces nullable strings and defensively copies all week rows. */
    public CalendarPopupViewModel {
        type = type == null ? "" : type;
        openerForm = openerForm == null ? "" : openerForm;
        openerElement = openerElement == null ? "" : openerElement;
        weeks = weeks == null ? List.of() : weeks.stream()
                .map(row -> row == null ? List.<Integer>of() : List.copyOf(row))
                .toList();
    }
}
