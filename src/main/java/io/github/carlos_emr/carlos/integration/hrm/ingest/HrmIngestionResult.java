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
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;

/**
 * Immutable PHI-free result of processing one remote HRM file through
 * {@link HrmIngestionPipelineService}.
 *
 * @param outcome              HrmPollItem.Outcome final per-file processing outcome
 * @param committedOutcome     HrmPollItem.Outcome underlying local commit outcome (useful when remote ack fails)
 * @param hrmDocumentId        Integer committed or matched {@code HRMDocument.id}, or {@code null} on failure
 * @param remoteFilenameSha256 String 64-char SHA-256 hex digest of the remote filename
 * @param payloadSha256        String 64-char SHA-256 hex digest of decrypted XML payload (nullable on pre-decrypt failure)
 * @param remoteDeleted        boolean {@code true} iff remote SFTP {@code rm} succeeded after DB commit
 * @param errorCode            String fixed PHI-free error code, or {@code null} on success
 * @param convertedFrom        String character encoding the report was converted to UTF-8 from, or {@code null}
 *                             when it was UTF-8 already
 *
 * @since 2026-12-20
 */
public record HrmIngestionResult(
        HrmPollItem.Outcome outcome,
        HrmPollItem.Outcome committedOutcome,
        Integer hrmDocumentId,
        String remoteFilenameSha256,
        String payloadSha256,
        boolean remoteDeleted,
        String errorCode,
        String convertedFrom) {

    /** The result for a file that needed no conversion, or did not get that far. */
    public HrmIngestionResult(
            HrmPollItem.Outcome outcome,
            HrmPollItem.Outcome committedOutcome,
            Integer hrmDocumentId,
            String remoteFilenameSha256,
            String payloadSha256,
            boolean remoteDeleted,
            String errorCode) {
        this(outcome, committedOutcome, hrmDocumentId, remoteFilenameSha256, payloadSha256, remoteDeleted, errorCode,
                null);
    }
}
