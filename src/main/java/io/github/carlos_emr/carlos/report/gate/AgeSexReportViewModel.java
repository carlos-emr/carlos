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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Prepared view model for {@code oscarReport/oscarReportAgeSex.jsp}.
 *
 * @param curYear               current calendar year
 * @param curMonth              current calendar month (1-based)
 * @param reportDate            display date string ({@code YYYY-M-D})
 * @param clinic                visit location label
 * @param reportAction          selected report mode ({@code RO}, {@code NR}, {@code TO}, or empty)
 * @param providerview          selected provider number or {@code all}
 * @param allProvidersSelected  whether the default all-providers option is selected
 * @param xmlVdate              submitted start date text
 * @param xmlAppointmentDate    submitted end date text
 * @param unreadableDate        whether either entered date failed strict parsing
 * @param reportShown           whether the age-sex breakdown table should render
 * @param providers             active provider dropdown options
 * @param rows                  twenty age-band rows
 * @param totalFemale           total female count
 * @param totalFemalePercent    sum of female percentages
 * @param totalMale             total male count
 * @param totalMalePercent      sum of male percentages
 * @param grandTotal            total patients counted
 * @param grandTotalPercent     sum of row percentages
 * @param showWithoutDateJoined whether the missing date-joined notice should render
 * @param withoutDateJoined     count of patients omitted due to missing date joined
 * @since 2027-01-01
 */
public record AgeSexReportViewModel(
        int curYear,
        int curMonth,
        String reportDate,
        String clinic,
        String reportAction,
        String providerview,
        boolean allProvidersSelected,
        String xmlVdate,
        String xmlAppointmentDate,
        boolean unreadableDate,
        boolean reportShown,
        List<ProviderOption> providers,
        List<AgeBandRow> rows,
        String totalFemale,
        String totalFemalePercent,
        String totalMale,
        String totalMalePercent,
        String grandTotal,
        String grandTotalPercent,
        boolean showWithoutDateJoined,
        long withoutDateJoined) {

    public AgeSexReportViewModel {
        providers = List.copyOf(providers);
        rows = List.copyOf(rows);
    }

    /**
     * Active provider choice for the report dropdown.
     *
     * @param providerNo provider identifier
     * @param lastName   provider last name
     * @param firstName  provider first name
     * @param selected   whether this provider matches the current filter
     */
    public record ProviderOption(String providerNo, String lastName, String firstName, boolean selected) {
    }

    /**
     * One 5-year age band row with precomputed female and male histogram segments.
     *
     * @param label         band label (e.g. {@code 0-4})
     * @param femaleCount   female patient count
     * @param femalePercent female share formatted to one decimal place
     * @param femaleBar     ten histogram cells ordered from outer edge toward center
     * @param maleBar       ten histogram cells ordered from center toward outer edge
     * @param malePercent   male share formatted to one decimal place
     * @param maleCount     male patient count
     * @param lineTotal     combined count for the age band
     * @param linePercent   combined share formatted to one decimal place
     */
    public record AgeBandRow(
            String label,
            String femaleCount,
            String femalePercent,
            List<Boolean> femaleBar,
            List<Boolean> maleBar,
            String malePercent,
            String maleCount,
            String lineTotal,
            String linePercent) {

        public AgeBandRow {
            femaleBar = List.copyOf(femaleBar);
            maleBar = List.copyOf(maleBar);
        }
    }
}
