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
 * Prepared view model for {@code oscarReport/oscarReportVisitControl.jsp} and its included fragments.
 *
 * @param reportAction        selected report mode ({@code lk}, {@code vr}, or empty)
 * @param larryKainSelected   whether the Larry Kain radio button is checked
 * @param visitReportSelected whether the Visit Report radio button is checked
 * @param xmlVdate            begin date text
 * @param xmlAppointmentDate  end date text
 * @param printProviderLabel  provider label printed when filter form is hidden
 * @param reportShown         whether a report fragment should render
 * @param providers           eligible active providers for the dropdown
 * @param larryKain           Larry Kain summary when {@code reportAction == "lk"}
 * @param visitReport         Visit Report table when {@code reportAction == "vr"}
 * @since 2027-01-01
 */
public record VisitReportViewModel(
        String reportAction,
        boolean larryKainSelected,
        boolean visitReportSelected,
        String xmlVdate,
        String xmlAppointmentDate,
        String printProviderLabel,
        boolean reportShown,
        List<ProviderOption> providers,
        LarryKainSummary larryKain,
        VisitSummary visitReport) {

    public VisitReportViewModel {
        providers = List.copyOf(providers);
    }

    /**
     * Active report provider option.
     *
     * @param providerNo    provider identifier
     * @param formattedName formatted provider name
     */
    public record ProviderOption(String providerNo, String formattedName) {
    }

    /**
     * Summary counts for {@code oscarReportVisit_lk.jspf}.
     *
     * @param clinic      clinic visit location name
     * @param dateBegin   inclusive report begin date
     * @param dateEnd     inclusive report end date
     * @param runOn       date the report was run
     * @param clinicTotal clinic visits count
     * @param hhsTotal    hospital visits count
     * @param otherTotal  all other visits count
     * @param grandTotal  sum of all categories
     */
    public record LarryKainSummary(
            String clinic,
            String dateBegin,
            String dateEnd,
            String runOn,
            String clinicTotal,
            String hhsTotal,
            String otherTotal,
            String grandTotal) {
    }

    /**
     * Table rows and column totals for {@code oscarReportVisit_vr.jspf}.
     *
     * @param rows          per-provider visit count rows
     * @param creatorTotals six summed billing-creator visit counts
     * @param apptTotals    six summed appointment-provider visit counts
     */
    public record VisitSummary(List<VisitRow> rows, List<String> creatorTotals, List<String> apptTotals) {

        public VisitSummary {
            rows = List.copyOf(rows);
            creatorTotals = List.copyOf(creatorTotals);
            apptTotals = List.copyOf(apptTotals);
        }
    }

    /**
     * One provider row in the Visit Report table.
     *
     * @param shaded        whether alternating team shading applies
     * @param teamDisplay   team name shown on the first row of each team block
     * @param providerNo    provider identifier
     * @param lastName      provider last name
     * @param firstName     provider first name
     * @param creatorCounts six visit-type counts billed by creator
     * @param apptCounts    six visit-type counts billed by appointment provider
     */
    public record VisitRow(
            boolean shaded,
            String teamDisplay,
            String providerNo,
            String lastName,
            String firstName,
            List<String> creatorCounts,
            List<String> apptCounts) {

        public VisitRow {
            creatorCounts = List.copyOf(creatorCounts);
            apptCounts = List.copyOf(apptCounts);
        }
    }
}
