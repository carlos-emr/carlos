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
 * Immutable view model for {@code report/reportonbilledphcp.jsp}.
 *
 * @param calendarLang        String allowlisted JSCalendar script filename
 * @param startDate           String requested start date string
 * @param endDate             String requested end date string
 * @param doctors             List&lt;ProviderOption&gt; providers with role {@code doctor}
 * @param residents           List&lt;ProviderOption&gt; providers with role {@code resident}
 * @param nurses              List&lt;ProviderOption&gt; providers with role {@code nurse}
 * @param socialWorkers       List&lt;ProviderOption&gt; providers with role {@code social worker}
 * @param hasReport           boolean whether report results are displayed
 * @param diagnosisMode       boolean {@code true} for DxCode mode, {@code false} for ServiceCode mode
 * @param providerDisplayName String resolved display name of the selected provider
 * @param rows                List&lt;ReportRow&gt; ordered category header and code metric rows
 * @param subTotals           List&lt;Long&gt; 22 subtotal columns matching the table header order
 * @since 2027-01-01
 */
public record BilledPhcpReportViewModel(
        String calendarLang,
        String startDate,
        String endDate,
        List<ProviderOption> doctors,
        List<ProviderOption> residents,
        List<ProviderOption> nurses,
        List<ProviderOption> socialWorkers,
        boolean hasReport,
        boolean diagnosisMode,
        String providerDisplayName,
        List<ReportRow> rows,
        List<Long> subTotals) {

    public BilledPhcpReportViewModel {
        calendarLang = calendarLang == null ? "calendar-en.js" : calendarLang;
        startDate = startDate == null ? "" : startDate;
        endDate = endDate == null ? "" : endDate;
        doctors = doctors == null ? List.of() : List.copyOf(doctors);
        residents = residents == null ? List.of() : List.copyOf(residents);
        nurses = nurses == null ? List.of() : List.copyOf(nurses);
        socialWorkers = socialWorkers == null ? List.of() : List.copyOf(socialWorkers);
        providerDisplayName = providerDisplayName == null ? "" : providerDisplayName;
        rows = rows == null ? List.of() : List.copyOf(rows);
        subTotals = subTotals == null ? List.of() : List.copyOf(subTotals);
    }

    /**
     * One selectable provider option grouped by clinical role.
     *
     * @param providerNo  String provider number
     * @param displayName String full display name
     */
    public record ProviderOption(String providerNo, String displayName) {
        public ProviderOption {
            providerNo = providerNo == null ? "" : providerNo;
            displayName = displayName == null ? "" : displayName;
        }
    }

    /**
     * Either a diagnosis category banner row or a code metric row.
     *
     * @param categoryRow   boolean {@code true} for a category banner row
     * @param rowColor      String legacy row background color ({@code gold} only for unmapped diagnoses)
     * @param categoryLabel String category heading text when {@code categoryRow} is {@code true}
     * @param code          String diagnosis or service code
     * @param description   String code description
     * @param metrics       List&lt;String&gt; 22 formatted patient/visit counts
     */
    public record ReportRow(
            boolean categoryRow,
            String rowColor,
            String categoryLabel,
            String code,
            String description,
            List<String> metrics) {

        public ReportRow {
            rowColor = rowColor == null ? "" : rowColor;
            categoryLabel = categoryLabel == null ? "" : categoryLabel;
            code = code == null ? "" : code;
            description = description == null ? "" : description;
            metrics = metrics == null ? List.of() : List.copyOf(metrics);
        }
    }
}
