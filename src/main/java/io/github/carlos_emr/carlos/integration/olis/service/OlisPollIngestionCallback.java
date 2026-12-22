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
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;

/**
 * Ingestion callback seam invoked by {@link OlisPollingOrchestrator} for each HL7 v2.5.1 response
 * payload fetched during a {@code Z04} (practitioner) or {@code Z06} (facility) polling cycle.
 *
 * <p>Batch 10b binds the full OLIS HL7 ingestion and OSCAR 19 inbox routing service to this
 * interface without coupling Batch 10a transport/polling classes to downstream parser internals.</p>
 *
 * @since 2026-12-20
 */
@FunctionalInterface
public interface OlisPollIngestionCallback {

    /**
     * Summary returned after ingesting a single polled HL7 v2.5.1 response page.
     *
     * @param reportsReceived     int total reports contained in the response page
     * @param reportsIngested     int new reports ingested into the lab inbox
     * @param reportsDuplicate    int duplicate reports skipped idempotently
     * @param continuationPointer String HL7 {@code DSC-1} continuation pointer if more pages follow (nullable)
     */
    record IngestionPageSummary(
            int reportsReceived,
            int reportsIngested,
            int reportsDuplicate,
            String continuationPointer) {

        /** Empty summary for zero-report responses. */
        public static final IngestionPageSummary EMPTY = new IngestionPageSummary(0, 0, 0, null);
    }

    /**
     * Ingests an HL7 v2.5.1 ER7 response payload inside the caller's transaction boundary.
     *
     * @param hl7ResponsePayload String raw HL7 v2.5.1 response payload
     * @param target             OlisProviderPollState polling target metadata
     * @param actor              String operator or {@code SYSTEM}
     * @return IngestionPageSummary counts and optional {@code DSC} continuation pointer
     */
    IngestionPageSummary ingestResponsePage(String hl7ResponsePayload, OlisProviderPollState target, String actor);
}
