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
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.util.List;
import java.util.Map;

/**
 * Immutable view model for {@code report/ClinicalReports.jsp}.
 *
 * @param calendarLang              String allowlisted JSCalendar script filename
 * @param reportName                String display name of the evaluated report
 * @param historyItems              List&lt;HistoryItem&gt; saved reports in the session sidebar
 * @param unknownReport             boolean whether the requested numerator/denominator id was unknown
 * @param invalidValue              boolean whether replaceable numerator criteria were invalid
 * @param numeratorOptions          List&lt;SelectOption&gt; primary numerator choices
 * @param measurementOptions        List&lt;SelectOption&gt; full measurement choices for numerator criteria
 * @param measurementOptionsShort   List&lt;SelectOption&gt; abbreviated measurement choices for result columns
 * @param primaryNumeratorValue     String echoed {@code numerator_value}
 * @param primaryNumeratorStartDate String echoed {@code numerator_startDate}
 * @param primaryNumeratorEndDate   String echoed {@code numerator_endDate}
 * @param extraNumerators           List&lt;ExtraNumerator&gt; extra numerator blocks (0..10)
 * @param denominatorOptions        List&lt;SelectOption&gt; denominator choices
 * @param providerOptions           List&lt;SelectOption&gt; denominator provider choices
 * @param patientSetOptions         List&lt;CheckboxOption&gt; denominator patient-set choices
 * @param showLastName              boolean whether {@code lastName} column checkbox is checked
 * @param showFirstName             boolean whether {@code firstName} column checkbox is checked
 * @param showSex                   boolean whether {@code sex} column checkbox is checked
 * @param showPhone                 boolean whether {@code phone} column checkbox is checked
 * @param showAddress               boolean whether {@code address} column checkbox is checked
 * @param reportMeasurement0        List&lt;SelectOption&gt; choices for {@code report_measurement0}
 * @param reportMeasurement1        List&lt;SelectOption&gt; choices for {@code report_measurement1}
 * @param reportMeasurement2        List&lt;SelectOption&gt; choices for {@code report_measurement2}
 * @param includeNonPositiveResults boolean whether false numerator results are included
 * @param hasSummary                boolean whether result counts summary should render
 * @param summaryNumerator          String numerator count text
 * @param summaryDenominator        String denominator count text
 * @param summaryPercentage         String percentage text
 * @param summaryCsv                String inline summary CSV text
 * @param hasResults                boolean whether the results table should render
 * @param restrictedPatientsOmitted boolean whether one or more patients were hidden by access rights
 * @param headers                   List&lt;String&gt; table header labels
 * @param resultRows                List&lt;ResultRow&gt; table body rows
 * @param exportToken               String scoped download token for CSV/XLS export, or empty
 * @param exportOversized           boolean whether the generated CSV exceeded the download size limit
 * @param clientConfig              ClientConfig JSON payload driving dynamic field visibility
 * @since 2027-01-01
 */
public record ClinicalReportsViewModel(
        String calendarLang,
        String reportName,
        List<HistoryItem> historyItems,
        boolean unknownReport,
        boolean invalidValue,
        List<SelectOption> numeratorOptions,
        List<SelectOption> measurementOptions,
        List<SelectOption> measurementOptionsShort,
        String primaryNumeratorValue,
        String primaryNumeratorStartDate,
        String primaryNumeratorEndDate,
        List<ExtraNumerator> extraNumerators,
        List<SelectOption> denominatorOptions,
        List<SelectOption> providerOptions,
        List<CheckboxOption> patientSetOptions,
        boolean showLastName,
        boolean showFirstName,
        boolean showSex,
        boolean showPhone,
        boolean showAddress,
        List<SelectOption> reportMeasurement0,
        List<SelectOption> reportMeasurement1,
        List<SelectOption> reportMeasurement2,
        boolean includeNonPositiveResults,
        boolean hasSummary,
        String summaryNumerator,
        String summaryDenominator,
        String summaryPercentage,
        String summaryCsv,
        boolean hasResults,
        boolean restrictedPatientsOmitted,
        List<String> headers,
        List<ResultRow> resultRows,
        String exportToken,
        boolean exportOversized,
        ClientConfig clientConfig) {

    /**
     * One saved report item in the left-hand history sidebar.
     *
     * @param name             String report name tooltip
     * @param numeratorCount   int matching patient count
     * @param denominatorCount int total evaluated patient count
     * @param key              String opaque session key for export and deletion
     */
    public record HistoryItem(String name, int numeratorCount, int denominatorCount, String key) {
    }

    /**
     * One HTML {@code <option>} entry.
     *
     * @param value    String option value
     * @param label    String visible option text
     * @param selected boolean whether selected
     */
    public record SelectOption(String value, String label, boolean selected) {
    }

    /**
     * One HTML checkbox entry.
     *
     * @param value   String checkbox value
     * @param label   String visible label text
     * @param checked boolean whether checked
     */
    public record CheckboxOption(String value, String label, boolean checked) {
    }

    /**
     * State for one collapsible extra numerator block (indices 0..10).
     *
     * @param index              int zero-based block index
     * @param numeratorOptions   List&lt;SelectOption&gt; numerator choices for this block
     * @param measurementOptions List&lt;SelectOption&gt; measurement choices for this block
     * @param criteriaValue      String echoed {@code numerator<index>_value}
     * @param startDate          String echoed {@code numerator<index>_startDate}
     * @param endDate            String echoed {@code numerator<index>_endDate}
     */
    public record ExtraNumerator(
            int index,
            List<SelectOption> numeratorOptions,
            List<SelectOption> measurementOptions,
            String criteriaValue,
            String startDate,
            String endDate) {
    }

    /**
     * One cell in the clinical report results table.
     *
     * @param text      String displayed text
     * @param sortType  String optional sort type attribute (empty for demographic columns)
     * @param sortValue String optional sort value attribute (empty for demographic columns)
     * @param sortable  boolean whether {@code data-sort-type} and {@code data-sort-value} are emitted
     */
    public record ResultCell(String text, String sortType, String sortValue, boolean sortable) {
    }

    /**
     * One row in the clinical report results table.
     *
     * @param failed boolean whether {@code _report_result} evaluated to {@code false}
     * @param cells  List&lt;ResultCell&gt; ordered cells matching {@code headers}
     */
    public record ResultRow(boolean failed, List<ResultCell> cells) {
    }

    /**
     * Client-side JSON configuration passed via {@code data-clinical-config}.
     *
     * @param denominatorReplaceableKeys Map&lt;String, List&lt;String&gt;&gt; denominator id to extra field keys
     * @param numeratorReplaceableKeys   Map&lt;String, List&lt;String&gt;&gt; numerator id to extra field keys
     * @param maxNumerator               Integer highest active extra numerator index, or {@code null}
     * @param extraNumeratorCount        int total number of extra numerator slots (11)
     */
    public record ClientConfig(
            Map<String, List<String>> denominatorReplaceableKeys,
            Map<String, List<String>> numeratorReplaceableKeys,
            Integer maxNumerator,
            int extraNumeratorCount) {
    }
}
