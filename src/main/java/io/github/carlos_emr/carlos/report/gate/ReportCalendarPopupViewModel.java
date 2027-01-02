/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Immutable view model for {@code oscarReport/oscarReportCalendarPopup.jsp}.
 *
 * @param year      int resolved four-digit calendar year
 * @param month     int resolved 1-based month number (1–12)
 * @param fieldType String opener form field name receiving the picked date
 * @param formName  String opener form name containing {@code fieldType}
 * @param weeks     List&lt;List&lt;Integer&gt;&gt; calendar rows where {@code 0} denotes an empty slot
 * @since 2027-01-01
 */
public record ReportCalendarPopupViewModel(
        int year,
        int month,
        String fieldType,
        String formName,
        List<List<Integer>> weeks) {

    public ReportCalendarPopupViewModel {
        fieldType = fieldType == null ? "" : fieldType;
        formName = formName == null ? "" : formName;
        weeks = weeks == null ? List.of() : weeks.stream().map(List::copyOf).toList();
    }
}
