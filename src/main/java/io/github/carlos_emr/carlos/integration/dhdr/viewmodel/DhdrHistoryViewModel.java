/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.List;
import java.util.Locale;

/**
 * The DHDR page as it first opens for one patient: the shell the search results are put into.
 *
 * @param demographicNo        int the patient
 * @param locale               Locale the language the page is written in
 * @param serviceLabel         String the service's name as the clinic configured it
 * @param patientName          String the patient as "Last, First"
 * @param identity             DhdrIdentityComparison the CARLOS side of the identity, the DHDR side not yet searched
 * @param setUp                boolean whether DHDR is set up; when not, nothing can be searched
 * @param missingSetup         List&lt;String&gt; what an administrator must still set up, each worded
 * @param defaultMode          String the default period's mode
 * @param defaultDays          String the default days back, or the clinic's when the default is a range
 * @param defaultFrom          String the default range's first day, {@code yyyy-MM-dd}
 * @param defaultTo            String the default range's last day, {@code yyyy-MM-dd}
 * @param today                String today, {@code yyyy-MM-dd}
 * @param latestDate           String the latest last day a range may have, {@code yyyy-MM-dd}
 * @param earliestDate         String the earliest first day a range may have, {@code yyyy-MM-dd}
 * @param maxDaysBack          int the most days back a search may ask for
 * @param canSaveDefault       boolean whether the user may save their own default
 * @param disclaimerBeforeLink String DHDR03.03 up to the link
 * @param disclaimerUrl        String the address the link opens, or empty when none is configured
 * @param disclaimerAfterLink  String DHDR03.03 after the link
 * @param labelsJson           String the page's script labels as a JSON object
 * @since 2026-12-08
 */
public record DhdrHistoryViewModel(
        int demographicNo,
        Locale locale,
        String serviceLabel,
        String patientName,
        DhdrIdentityComparison identity,
        boolean setUp,
        List<String> missingSetup,
        String defaultMode,
        String defaultDays,
        String defaultFrom,
        String defaultTo,
        String today,
        String latestDate,
        String earliestDate,
        int maxDaysBack,
        boolean canSaveDefault,
        String disclaimerBeforeLink,
        String disclaimerUrl,
        String disclaimerAfterLink,
        String labelsJson) {

    /** Copies the list. */
    public DhdrHistoryViewModel {
        missingSetup = missingSetup == null ? List.of() : List.copyOf(missingSetup);
    }
}
