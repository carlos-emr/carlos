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
 * The transaction log page (plan section 11.5): the filters as entered, their problems, and one
 * page of each list, DHDR interactions (DHDR15.01) and Context Management interactions
 * (CM07.01), each with the identifiers OAG04.01 asks to be visible. Every text is ready to show
 * and is encoded by the page.
 *
 * @param filters      Map&lt;String, String&gt; each filter's value as entered, by name; empty
 *                     text for a filter left blank
 * @param filterErrors Map&lt;String, String&gt; the message for each filter that could not be read
 * @param notice       DhdrNotice a message above the lists, or {@code null}; when a filter
 *                     could not be read, or the log could not be, both lists are empty
 * @param outcomeNote  String a note that the outcome filter narrows the DHDR list only, or
 *                     empty when no outcome filter is in force
 * @param dhdrRows     List&lt;DhdrRow&gt; the DHDR interactions on the page shown
 * @param dhdrPager    DhdrPager the DHDR list's paging
 * @param cmsRows      List&lt;CmsRow&gt; the Context Management interactions on the page shown
 * @param cmsPager     DhdrPager the Context Management list's paging
 * @since 2026-12-08
 */
public record DhdrTransactionLogViewModel(
        Map<String, String> filters,
        Map<String, String> filterErrors,
        DhdrNotice notice,
        String outcomeNote,
        List<DhdrRow> dhdrRows,
        DhdrPager dhdrPager,
        List<CmsRow> cmsRows,
        DhdrPager cmsPager) {

    /** Copies the collections and requires both pagers. */
    public DhdrTransactionLogViewModel {
        filters = filters == null ? Map.of() : Map.copyOf(filters);
        filterErrors = filterErrors == null ? Map.of() : Map.copyOf(filterErrors);
        outcomeNote = outcomeNote == null ? "" : outcomeNote;
        dhdrRows = dhdrRows == null ? List.of() : List.copyOf(dhdrRows);
        cmsRows = cmsRows == null ? List.of() : List.copyOf(cmsRows);
        Objects.requireNonNull(dhdrPager, "dhdrPager");
        Objects.requireNonNull(cmsPager, "cmsPager");
    }

    /**
     * One labelled value of a row's details, shown only when it has a value.
     *
     * @param label String the label
     * @param value String the value
     */
    public record Detail(String label, String value) {

        /** Requires both. */
        public Detail {
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * One DHDR interaction. Text that is unknown is empty, never {@code null}.
     *
     * @param started     String when it started
     * @param user        String the user's name and provider number
     * @param patientNo   String the patient's number in CARLOS
     * @param type        String the transaction type
     * @param status      String SUCCESS, FAILURE or NOT_SENT
     * @param statusLevel String the Bootstrap colour of the status
     * @param httpStatus  String the HTTP status
     * @param outcome     String the outcome code
     * @param results     String how many results the call returned
     * @param requestId   String the {@code X-Request-Id} CARLOS sent
     * @param details     List&lt;Detail&gt; the other identifiers and the messages
     */
    public record DhdrRow(
            String started,
            String user,
            String patientNo,
            String type,
            String status,
            String statusLevel,
            String httpStatus,
            String outcome,
            String results,
            String requestId,
            List<Detail> details) {

        /** Turns missing text into empty text and copies the details. */
        public DhdrRow {
            started = text(started);
            user = text(user);
            patientNo = text(patientNo);
            type = text(type);
            status = text(status);
            statusLevel = statusLevel == null ? "secondary" : statusLevel;
            httpStatus = text(httpStatus);
            outcome = text(outcome);
            results = text(results);
            requestId = text(requestId);
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    /**
     * One Context Management interaction. Text that is unknown is empty, never {@code null}.
     *
     * @param at          String when it was attempted
     * @param user        String the user's name and provider number
     * @param patientNo   String the patient's number in CARLOS, for a patient event
     * @param action      String the event or transaction
     * @param attempt     String the attempt, counted from one
     * @param status      String how the attempt ended
     * @param statusLevel String the Bootstrap colour of the status
     * @param httpStatus  String the HTTP status
     * @param requestId   String the {@code X-Request-Id} CARLOS sent
     * @param details     List&lt;Detail&gt; the other identifiers and the messages
     */
    public record CmsRow(
            String at,
            String user,
            String patientNo,
            String action,
            String attempt,
            String status,
            String statusLevel,
            String httpStatus,
            String requestId,
            List<Detail> details) {

        /** Turns missing text into empty text and copies the details. */
        public CmsRow {
            at = text(at);
            user = text(user);
            patientNo = text(patientNo);
            action = text(action);
            attempt = text(attempt);
            status = text(status);
            statusLevel = statusLevel == null ? "secondary" : statusLevel;
            httpStatus = text(httpStatus);
            requestId = text(requestId);
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
