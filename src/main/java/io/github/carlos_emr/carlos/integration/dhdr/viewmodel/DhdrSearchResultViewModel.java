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

/**
 * The reply to one DHDR search, as the page's results region shows it. It is serialised to JSON
 * by Jackson, with {@code <}, {@code >} and {@code &} escaped, and every text in it is written
 * into the page as text.
 *
 * <p>Events are most recent first, drug dispenses and pharmacy services apart. The page forms the
 * groups of the summary views from each event's group key, after its filters have removed
 * events, so a group always describes the events still listed.</p>
 *
 * @param outcome          String how the search ended (a {@code DhdrSearchOutcome} name)
 * @param status           String SUCCESS, FAILURE or NOT_SENT
 * @param periodMode       String the period's mode as posted
 * @param periodDays       Integer the days back, for a days-back period
 * @param periodFrom       String the first day searched, or empty when the search did not run
 * @param periodTo         String the last day searched (today for an open period), or empty
 * @param periodText       String the period searched, worded, for display beside the results
 * @param searchedAt       String when the reply came, {@code yyyy-MM-dd HH:mm}
 * @param organisationName String the ONE ID organisation the search went out under, or empty
 * @param notices          List&lt;DhdrNotice&gt; what to tell the user, most important first
 * @param identity         DhdrIdentityComparison CARLOS's patient beside DHDR's
 * @param drugEvents       List&lt;DhdrEventRow&gt; the drug dispenses
 * @param serviceEvents    List&lt;DhdrEventRow&gt; the pharmacy services
 * @param drugFilters      DhdrFilterOptions the filter values of the drug dispenses
 * @param serviceFilters   DhdrFilterOptions the filter values of the pharmacy services
 * @param emrMedications   List&lt;EmrMedicationRow&gt; the patient's CARLOS prescriptions, most recent first
 * @param drugTotal        int the number of drug dispenses, without the reversed or uncompleted ones
 * @param serviceTotal     int the number of pharmacy services, without the reversed or uncompleted ones
 * @param partial          boolean whether the result is incomplete
 * @param consentBlocked   boolean whether the patient has blocked access
 * @param connectRequired  boolean whether ONE ID must be connected before the search can run
 * @param connectUnasked   boolean whether the page may make that connect by itself, once
 * @param printToken       String the token that prints this result, or empty when there is nothing to print
 * @param searchRef        String the logged search a consent step continues, or empty
 * @param invalidFields    List&lt;String&gt; the period values that were not accepted
 * @since 2026-12-08
 */
public record DhdrSearchResultViewModel(
        String outcome,
        String status,
        String periodMode,
        Integer periodDays,
        String periodFrom,
        String periodTo,
        String periodText,
        String searchedAt,
        String organisationName,
        List<DhdrNotice> notices,
        DhdrIdentityComparison identity,
        List<DhdrEventRow> drugEvents,
        List<DhdrEventRow> serviceEvents,
        DhdrFilterOptions drugFilters,
        DhdrFilterOptions serviceFilters,
        List<EmrMedicationRow> emrMedications,
        int drugTotal,
        int serviceTotal,
        boolean partial,
        boolean consentBlocked,
        boolean connectRequired,
        boolean connectUnasked,
        String printToken,
        String searchRef,
        List<String> invalidFields) {

    /** Copies the lists. */
    public DhdrSearchResultViewModel {
        notices = notices == null ? List.of() : List.copyOf(notices);
        drugEvents = drugEvents == null ? List.of() : List.copyOf(drugEvents);
        serviceEvents = serviceEvents == null ? List.of() : List.copyOf(serviceEvents);
        emrMedications = emrMedications == null ? List.of() : List.copyOf(emrMedications);
        invalidFields = invalidFields == null ? List.of() : List.copyOf(invalidFields);
    }
}
