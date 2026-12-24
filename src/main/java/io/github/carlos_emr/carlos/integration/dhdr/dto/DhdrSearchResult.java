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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * The result of one DHDR search, whatever became of it. The presentation layer turns it into
 * what the page shows; nothing here is display text except what DHDR itself returned.
 *
 * @param outcome             DhdrSearchOutcome how the search ended
 * @param period              DhdrSearchPeriod the period as the user chose it, or {@code null}
 *                            when the request itself was not acceptable
 * @param from                LocalDate the first day sent to DHDR, or {@code null}
 * @param to                  LocalDate the last day sent to DHDR, or {@code null} when none was sent
 * @param events              List&lt;DhdrDispenseEvent&gt; every event collected, most recent first
 * @param dhdrPatient         DhdrPatientIdentity the Patient of the most recent event's document, or {@code null}
 * @param patientsDiffer      boolean whether two documents of this result described different patients
 * @param issues              List&lt;DhdrOutcomeIssue&gt; every issue DHDR returned
 * @param truncation          Truncation why the list is incomplete, or {@link Truncation#NONE}
 * @param missingPatientItems List&lt;DhdrPatientIdentity.Item&gt; for {@link DhdrSearchOutcome#MISSING_PATIENT_DATA}
 * @param missingSetup        List&lt;String&gt; names of what is not set up, for {@link DhdrSearchOutcome#NOT_SET_UP}
 * @param invalidFields       List&lt;String&gt; validation codes, for {@link DhdrSearchOutcome#INVALID_REQUEST}
 * @param pageFailure         DhdrSearchOutcome how the later page failed, for
 *                            {@link Truncation#PAGE_FAILED}; else {@code null}
 * @param reasonCode          String the fixed code of why CARLOS itself sent nothing or stopped,
 *                            when it has one; else {@code null}
 * @param connectUnasked      boolean for a result whose remedy is to connect ONE ID: whether the
 *                            session already holds an active ONE ID grant with an organisation,
 *                            so the page may submit the connect by itself, once (SSO01.01)
 * @param httpStatus          Integer the HTTP status of the call that decided the outcome, or {@code null}
 * @param supportRef          String the support reference to quote: the failed call's when a
 *                            call failed, else that of the row that records the outcome
 * @param transactionId       Long the id of the transaction log row that records the outcome, or
 *                            {@code null} when nothing was logged
 * @param organisationName    String the ONE ID organisation the search ran under, or {@code null}
 * @param completedAt         Instant when the search ended
 * @param printToken          String the key of the cached result for printing, or {@code null}
 * @param newestFirst         boolean whether DHDR was asked for the most recent events first; when
 *                            it was not, a truncated list may be missing recent events
 * @param unreadEntries       int the records DHDR returned that CARLOS could not read as events
 * @since 2026-12-08
 */
public record DhdrSearchResult(
        DhdrSearchOutcome outcome,
        DhdrSearchPeriod period,
        LocalDate from,
        LocalDate to,
        List<DhdrDispenseEvent> events,
        DhdrPatientIdentity dhdrPatient,
        boolean patientsDiffer,
        List<DhdrOutcomeIssue> issues,
        Truncation truncation,
        List<DhdrPatientIdentity.Item> missingPatientItems,
        List<String> missingSetup,
        List<String> invalidFields,
        DhdrSearchOutcome pageFailure,
        String reasonCode,
        boolean connectUnasked,
        Integer httpStatus,
        String supportRef,
        Long transactionId,
        String organisationName,
        Instant completedAt,
        String printToken,
        boolean newestFirst,
        int unreadEntries) {

    /** Why a list of events is incomplete. A truncated result is always labelled. */
    public enum Truncation {
        /** The list is complete. */
        NONE,
        /** The configured event limit was reached. */
        EVENT_LIMIT,
        /** The search's deadline, or the request's time budget, left no time for another page. */
        DEADLINE,
        /** A further page was offered at an address CARLOS does not follow. */
        NEXT_LINK_REFUSED,
        /** A further page was offered at the address of a page this search had already read. */
        NEXT_LINK_REPEATED,
        /** A later page failed; the events of the earlier pages are shown. */
        PAGE_FAILED
    }

    /** Requires the outcome and copies the lists. */
    public DhdrSearchResult {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(completedAt, "completedAt");
        events = events == null ? List.of() : List.copyOf(events);
        issues = issues == null ? List.of() : List.copyOf(issues);
        truncation = truncation == null ? Truncation.NONE : truncation;
        missingPatientItems = missingPatientItems == null ? List.of() : List.copyOf(missingPatientItems);
        missingSetup = missingSetup == null ? List.of() : List.copyOf(missingSetup);
        invalidFields = invalidFields == null ? List.of() : List.copyOf(invalidFields);
    }

    /**
     * A result whose events, if any, came newest first, and whose every record was read: every
     * result but a search on a query profile that names no sort, or one with unreadable records.
     */
    @SuppressWarnings("java:S107") // the record's own components, less the two it defaults
    public DhdrSearchResult(DhdrSearchOutcome outcome, DhdrSearchPeriod period, LocalDate from, LocalDate to,
            List<DhdrDispenseEvent> events, DhdrPatientIdentity dhdrPatient, boolean patientsDiffer,
            List<DhdrOutcomeIssue> issues, Truncation truncation, List<DhdrPatientIdentity.Item> missingPatientItems,
            List<String> missingSetup, List<String> invalidFields, DhdrSearchOutcome pageFailure, String reasonCode,
            boolean connectUnasked, Integer httpStatus, String supportRef, Long transactionId,
            String organisationName, Instant completedAt, String printToken) {
        this(outcome, period, from, to, events, dhdrPatient, patientsDiffer, issues, truncation,
                missingPatientItems, missingSetup, invalidFields, pageFailure, reasonCode, connectUnasked,
                httpStatus, supportRef, transactionId, organisationName, completedAt, printToken, true, 0);
    }

    /**
     * A search whose period was not accepted: nothing was sent and nothing is logged.
     *
     * @param invalidFields List&lt;String&gt; the validator's codes for what was not accepted
     * @param completedAt   Instant when the request was answered
     * @return DhdrSearchResult the result, with outcome {@link DhdrSearchOutcome#INVALID_REQUEST}
     */
    public static DhdrSearchResult invalidRequest(List<String> invalidFields, Instant completedAt) {
        return new DhdrSearchResult(DhdrSearchOutcome.INVALID_REQUEST, null, null, null, List.of(), null,
                false, List.of(), Truncation.NONE, List.of(), List.of(), invalidFields,
                null, null, false, null, null, null, null, completedAt, null);
    }

    /**
     * @param printToken String the key under which this result was cached
     * @return DhdrSearchResult this result with the key
     */
    public DhdrSearchResult withPrintToken(String printToken) {
        return new DhdrSearchResult(outcome, period, from, to, events, dhdrPatient, patientsDiffer, issues,
                truncation, missingPatientItems, missingSetup, invalidFields, pageFailure, reasonCode,
                connectUnasked, httpStatus, supportRef, transactionId, organisationName, completedAt, printToken,
                newestFirst, unreadEntries);
    }

    /**
     * @return boolean whether the list of events is incomplete
     */
    public boolean isTruncated() {
        return truncation != Truncation.NONE;
    }

    /** Events and the patient hold patient data, so they are never printed. */
    @Override
    public String toString() {
        return "DhdrSearchResult[outcome=" + outcome + ", events=" + events.size()
                + ", issues=" + issues.size() + ", unreadEntries=" + unreadEntries + ", truncation=" + truncation
                + ", httpStatus=" + httpStatus + ", supportRef=" + supportRef + "]";
    }
}
