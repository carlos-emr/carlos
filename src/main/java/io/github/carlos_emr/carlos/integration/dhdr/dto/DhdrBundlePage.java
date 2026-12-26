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

import java.util.List;

/**
 * What one DHDR response body held: one page of a search, or an OperationOutcome on its own.
 *
 * @param readable     boolean whether the body was a FHIR Bundle or OperationOutcome CARLOS could read
 * @param bundleId     String the result Bundle's id, or {@code null}
 * @param documentIds  List&lt;String&gt; each document's id and identifier, for the transaction log
 * @param dispenseRefs List&lt;String&gt; each dispense's id, or its entry address, for the transaction log
 * @param events       List&lt;DhdrDispenseEvent&gt; the events of this page, in the order returned
 * @param issues       List&lt;DhdrOutcomeIssue&gt; every OperationOutcome issue, wherever it was found
 * @param nextLink     String the Bundle's {@code next} link exactly as returned, or {@code null}
 * @param unreadEntries int the entries that should have given an event and gave none
 * @since 2026-12-08
 */
public record DhdrBundlePage(
        boolean readable,
        String bundleId,
        List<String> documentIds,
        List<String> dispenseRefs,
        List<DhdrDispenseEvent> events,
        List<DhdrOutcomeIssue> issues,
        String nextLink,
        int unreadEntries) {

    /** A body that was not readable FHIR. */
    public static final DhdrBundlePage UNREADABLE =
            new DhdrBundlePage(false, null, List.of(), List.of(), List.of(), List.of(), null, 0);

    /** Copies the lists so the value stays immutable. */
    public DhdrBundlePage {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
        dispenseRefs = dispenseRefs == null ? List.of() : List.copyOf(dispenseRefs);
        events = events == null ? List.of() : List.copyOf(events);
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    /**
     * @return boolean whether any issue says the patient has blocked access
     */
    public boolean hasConsentBlock() {
        return issues.stream().anyMatch(issue -> issue.kind() == DhdrOutcomeIssue.Kind.CONSENT_BLOCK);
    }

    /**
     * @return boolean whether the service reported an error or a fatal error of its own
     */
    public boolean hasErrorIssue() {
        return issues.stream().anyMatch(DhdrOutcomeIssue::isError);
    }

    /**
     * @return boolean whether the service reported, as an error, that it could not find what was asked for
     */
    public boolean hasNotFoundError() {
        return issues.stream().anyMatch(issue -> issue.isError() && "not-found".equals(issue.code()));
    }

    /** Events hold patient data, so they are never printed. */
    @Override
    public String toString() {
        return "DhdrBundlePage[readable=" + readable + ", events=" + events.size()
                + ", issues=" + issues.size() + ", unreadEntries=" + unreadEntries + ", hasNext=" + (nextLink != null) + "]";
    }
}
