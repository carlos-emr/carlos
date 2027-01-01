/*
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/UsageReport.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

/**
 * Immutable view model for the provider usage report ({@code admin/UsageReport.jsp}).
 *
 * @param providers            List&lt;ProviderOption&gt; active providers for the selector
 * @param selectedProviderNo   String requested provider number, or empty string
 * @param startDate            String requested start date text
 * @param endDate              String requested end date text
 * @param reportAvailable      boolean whether a provider was selected and report metrics are shown
 * @param practiceSize         int number of patients assigned to the selected provider
 * @param ageBands             List&lt;AgeBandRow&gt; age and gender percentage distribution rows
 * @param scheduledAppointments int appointments count for the date range
 * @param billingCount         Integer distinct patients billed in Ontario, or {@code null} outside Ontario
 * @param encounterNoteCount   int encounter notes count for the date range
 * @param problemListCount     int CPP problem list notes count for the date range
 * @param storedDocumentsCount int stored documents count for the date range
 * @param rxNewRenewalsCount   int patients with new/renewed prescriptions
 * @param remindersAlertsCount int reminders notes plus ticklers count
 * @param labsCount            long labs received count for the date range
 * @since 2026-12-31
 */
public record UsageReportViewModel(
        List<ProviderOption> providers,
        String selectedProviderNo,
        String startDate,
        String endDate,
        boolean reportAvailable,
        int practiceSize,
        List<AgeBandRow> ageBands,
        int scheduledAppointments,
        Integer billingCount,
        int encounterNoteCount,
        int problemListCount,
        int storedDocumentsCount,
        int rxNewRenewalsCount,
        int remindersAlertsCount,
        long labsCount) {

    public UsageReportViewModel {
        providers = List.copyOf(providers);
        ageBands = List.copyOf(ageBands);
    }

    /**
     * One provider option in the report selector.
     *
     * @param providerNo    String provider number
     * @param formattedName String provider display name
     * @param selected      boolean whether this option is currently selected
     */
    public record ProviderOption(String providerNo, String formattedName, boolean selected) {
    }

    /**
     * One formatted age-band row in the demographic breakdown table.
     *
     * @param label         String age-band label (e.g. {@code "0 -19"})
     * @param totalPercent  String percentage of practice without {@code %} sign
     * @param malePercent   String male percentage within the band without {@code %} sign
     * @param femalePercent String female percentage within the band without {@code %} sign
     */
    public record AgeBandRow(String label, String totalPercent, String malePercent, String femalePercent) {
    }
}
