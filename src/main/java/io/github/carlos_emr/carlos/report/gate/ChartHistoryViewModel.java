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
 * Immutable view model for {@code report/reportecharthistory.jsp}.
 *
 * @param demographicNo String patient demographic number
 * @param splitSize     String carried split-chart size parameter
 * @param rows          List&lt;HistoryRow&gt; historical eChart entries for the current page
 * @param hasPrev       boolean whether a previous-page link should render
 * @param prevOffset    int offset for the previous page
 * @param hasNext       boolean whether a next-page link should render
 * @param nextOffset    long offset for the next page
 * @param pageSize      int maximum rows per page
 * @since 2027-01-01
 */
public record ChartHistoryViewModel(
        String demographicNo,
        String splitSize,
        List<HistoryRow> rows,
        boolean hasPrev,
        int prevOffset,
        boolean hasNext,
        long nextOffset,
        int pageSize) {

    public ChartHistoryViewModel {
        demographicNo = demographicNo == null ? "0" : demographicNo;
        splitSize = splitSize == null ? "-" : splitSize;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One historical eChart row rendered on the chart history page.
     *
     * @param id           String chart row identifier
     * @param timestampText String formatted timestamp (or id fallback when null)
     * @param subject      String chart subject line
     * @param providerName String resolved provider display name
     * @param rowColor     String row background color ({@code gold}, {@code #EEEEFF}, or {@code white})
     */
    public record HistoryRow(
            String id,
            String timestampText,
            String subject,
            String providerName,
            String rowColor) {
    }
}
