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
import java.util.Map;
import java.util.Objects;

/**
 * The temporary consent unblock report (OntarioMD DHDR13.02, plan section 11.5): the filters as
 * entered, their problems, and one page of decisions. Every text is ready to show and is encoded
 * by the page.
 *
 * @param filters      Map&lt;String, String&gt; each filter's value as entered, by name; empty
 *                     text for a filter left blank
 * @param filterErrors Map&lt;String, String&gt; the message for each filter that could not be read
 * @param notice       DhdrNotice a message above the list, or {@code null}
 * @param filtered     boolean whether any filter is in force
 * @param rows         List&lt;Row&gt; the decisions on the page shown, most recent first
 * @param pager        DhdrPager the paging
 * @since 2026-12-08
 */
public record DhdrConsentReportViewModel(
        Map<String, String> filters,
        Map<String, String> filterErrors,
        DhdrNotice notice,
        boolean filtered,
        List<Row> rows,
        DhdrPager pager) {

    /** Copies the collections and requires the pager. */
    public DhdrConsentReportViewModel {
        filters = filters == null ? Map.of() : Map.copyOf(filters);
        filterErrors = filterErrors == null ? Map.of() : Map.copyOf(filterErrors);
        rows = rows == null ? List.of() : List.copyOf(rows);
        Objects.requireNonNull(pager, "pager");
    }

    /**
     * One decision. Text that is unknown is empty, never {@code null}.
     *
     * @param when         String the date and time of the decision (item a)
     * @param userName     String the user's first and last name (item b)
     * @param providerNo   String the user's provider number
     * @param patientNo    String the patient's unique identifier in CARLOS (item c)
     * @param patientName  String the patient's first and last name (item d)
     * @param healthCard   String the patient's health card number and version (item e)
     * @param choice       String what the user chose, in words (item f)
     * @param choiceCode   String what the user chose, as stored: {@code CONTINUE}, {@code REFUSE}
     *                     or {@code CANCEL}
     * @param reason       String the reason the user gave
     * @param outcome      String how the decision ended, in words
     * @param outcomeLevel String the Bootstrap colour of the outcome: success, secondary,
     *                     warning or danger
     * @param closeStatus  String what became of the patient context, in words
     * @param searchId     String the blocked search's transaction identifier (DHDR15.02 d)
     * @param searchType   String the blocked search's transaction type (DHDR15.02 e)
     * @param searchStatus String the blocked search's returned status (DHDR15.02 f)
     * @param resubmit     String the outcome of the search that followed the viewlet
     */
    public record Row(
            String when,
            String userName,
            String providerNo,
            String patientNo,
            String patientName,
            String healthCard,
            String choice,
            String choiceCode,
            String reason,
            String outcome,
            String outcomeLevel,
            String closeStatus,
            String searchId,
            String searchType,
            String searchStatus,
            String resubmit) {

        /** Turns missing text into empty text. */
        public Row {
            when = text(when);
            userName = text(userName);
            providerNo = text(providerNo);
            patientNo = text(patientNo);
            patientName = text(patientName);
            healthCard = text(healthCard);
            choice = text(choice);
            choiceCode = text(choiceCode);
            reason = text(reason);
            outcome = text(outcome);
            outcomeLevel = outcomeLevel == null ? "secondary" : outcomeLevel;
            closeStatus = text(closeStatus);
            searchId = text(searchId);
            searchType = text(searchType);
            searchStatus = text(searchStatus);
            resubmit = text(resubmit);
        }

        private static String text(String value) {
            return value == null ? "" : value;
        }
    }
}
