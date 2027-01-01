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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CumulativeLabValues3.jsp} (dated measurement grid).
 *
 * @since 2027-01-01
 */
public record CumulativeLabValuesGridViewModel(
        String patientNameAge,
        int columnCount,
        List<DateHeader> dateHeaders,
        List<Row> rows) {

    /** Creates an immutable view model. */
    public CumulativeLabValuesGridViewModel {
        dateHeaders = dateHeaders == null ? List.of() : List.copyOf(dateHeaders);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /** One dated lab report column header. */
    public record DateHeader(String id, String rawDate, String formattedDate, String reportUrl) {
    }

    /** One value cell. */
    public record Cell(String value, String abn, boolean unknownFlag) {
    }

    /** One section-header or measurement row. */
    public record Row(
            boolean section,
            boolean blankSection,
            String testName,
            String latestValue,
            String latestDate,
            String latestAbn,
            boolean latestUnknownFlag,
            List<Cell> cells) {

        /** Creates an immutable row record. */
        public Row {
            cells = cells == null ? List.of() : List.copyOf(cells);
        }
    }
}
