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
 * Prepared view model for {@code oscarReport/oscarReportFluBilling.jsp}.
 *
 * @param selectedYear         active four-digit report year
 * @param yearOptions          clamped selectable years around {@code selectedYear}
 * @param allProvidersSelected whether the all-providers option is active
 * @param providers            active providers for filtering
 * @param rows                 eligible patient rows with latest claim date
 * @since 2027-01-01
 */
public record FluBillingReportViewModel(
        String selectedYear,
        List<YearOption> yearOptions,
        boolean allProvidersSelected,
        List<ProviderOption> providers,
        List<Row> rows) {

    public FluBillingReportViewModel {
        yearOptions = List.copyOf(yearOptions);
        providers = List.copyOf(providers);
        rows = List.copyOf(rows);
    }

    /**
     * One selectable year in the flu billing report dropdown.
     *
     * @param yearValue four-digit year string
     * @param selected  whether this year is currently selected
     */
    public record YearOption(String yearValue, boolean selected) {
    }

    /**
     * One selectable provider in the flu billing report dropdown.
     *
     * @param providerNo    provider identifier
     * @param formattedName formatted provider name
     * @param selected      whether this provider is currently selected
     */
    public record ProviderOption(String providerNo, String formattedName, boolean selected) {
    }

    /**
     * One patient row in the flu billing recall worklist.
     *
     * @param demoName      patient name
     * @param demoDob       patient date of birth
     * @param demoAge       patient age
     * @param rosterStatus  patient roster status
     * @param patientStatus patient status
     * @param demoPhone     patient phone number
     * @param billingDate   latest G590A/G591A claim date, or blank when none exists
     */
    public record Row(
            String demoName,
            String demoDob,
            String demoAge,
            String rosterStatus,
            String patientStatus,
            String demoPhone,
            String billingDate) {
    }
}
