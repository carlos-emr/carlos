/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import java.util.List;
import java.util.Objects;

/**
 * Immutable summary returned by {@link OlisInboxIngestionService} after ingesting a single OLIS
 * laboratory report into CARLOS clinical inbox tables.
 *
 * @param status                             Status ingestion disposition ({@code INGESTED}, {@code DUPLICATE_SKIPPED})
 * @param labNumber                          Integer persisted (or existing deduplicated) {@code hl7TextMessage.lab_id}
 * @param contentFingerprint                 String deterministic SHA-256 deduplication fingerprint
 * @param matchedDemographicNo               Integer matched patient demographic number, or {@code null} if unmatched
 * @param routedProviderNos                  List&lt;String&gt; provider numbers this call routed under {@code lab_type = "HL7"}
 * @param priorVersionLabNumbers             List&lt;Integer&gt; prior version lab numbers chained on the same order
 * @param reopenedForAmendmentOrCancellation boolean {@code true} if an acknowledged prior version was reopened unread
 * @param measurementsFiled                  int count of measurements handed over for filing after the commit
 * @param labAttachmentReference             LabAttachmentReference {@code HL7:<labNumber>} attachment reference (#857)
 * @since 2026-12-20
 */
public record OlisIngestionResult(
        Status status,
        Integer labNumber,
        String contentFingerprint,
        Integer matchedDemographicNo,
        List<String> routedProviderNos,
        List<Integer> priorVersionLabNumbers,
        boolean reopenedForAmendmentOrCancellation,
        int measurementsFiled,
        LabAttachmentReference labAttachmentReference) {

    /** Ingestion outcome status. */
    public enum Status {
        /** New report version persisted and routed to clinical inbox. */
        INGESTED,
        /** Identical report content already stored: not stored again, only delivered to whoever fetched it. */
        DUPLICATE_SKIPPED
    }

    /** Defensive copies. */
    public OlisIngestionResult {
        status = Objects.requireNonNull(status, "status");
        contentFingerprint = contentFingerprint == null ? "" : contentFingerprint;
        routedProviderNos = routedProviderNos == null ? List.of() : List.copyOf(routedProviderNos);
        priorVersionLabNumbers = priorVersionLabNumbers == null ? List.of() : List.copyOf(priorVersionLabNumbers);
    }
}
