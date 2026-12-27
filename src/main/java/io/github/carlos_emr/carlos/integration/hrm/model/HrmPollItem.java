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
package io.github.carlos_emr.carlos.integration.hrm.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Per-file audit entry linked to {@link HrmPollRun}, mapped to {@code hrm_poll_item}.
 *
 * <p>Records only SHA-256 digests of remote filenames and payloads, never raw filenames
 * or clinical document content.</p>
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "hrm_poll_item")
public class HrmPollItem extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Processing outcome for a single remote HRM file. */
    public enum Outcome {
        INGESTED,
        DUPLICATE_EXACT,
        ROUTED_EXISTING,
        COMMITTED_ACK_FAILED,
        DECRYPT_FAILED,
        SCHEMA_INVALID,
        STORAGE_FAILED,
        PERSIST_FAILED,
        /** Not a result: from here on, earlier failures of the file no longer keep it from being fetched. */
        RETRY_REQUESTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "poll_run_id", nullable = false)
    private Long pollRunId;

    @Column(name = "remote_filename_sha256", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String remoteFilenameSha256;

    /** As listed by the server when the file was fetched; {@code null} in rows from before this was recorded. */
    @Column(name = "remote_size_bytes")
    private Long remoteSizeBytes;

    /** As listed by the server when the file was fetched; {@code null} in rows from before this was recorded. */
    @Column(name = "remote_modified_epoch_seconds")
    private Long remoteModifiedEpochSeconds;

    @Column(name = "payload_sha256", length = 64, columnDefinition = "CHAR(64)")
    private String payloadSha256;

    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "hrm_document_id")
    private Integer hrmDocumentId;

    @Column(name = "remote_deleted", nullable = false)
    private boolean remoteDeleted;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /**
     * Default JPA constructor.
     */
    public HrmPollItem() {
        // Required by JPA
    }

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPollRunId() {
        return pollRunId;
    }

    public void setPollRunId(Long pollRunId) {
        this.pollRunId = pollRunId;
    }

    public String getRemoteFilenameSha256() {
        return remoteFilenameSha256;
    }

    public void setRemoteFilenameSha256(String remoteFilenameSha256) {
        this.remoteFilenameSha256 = remoteFilenameSha256;
    }

    public Long getRemoteSizeBytes() {
        return remoteSizeBytes;
    }

    public void setRemoteSizeBytes(Long remoteSizeBytes) {
        this.remoteSizeBytes = remoteSizeBytes;
    }

    public Long getRemoteModifiedEpochSeconds() {
        return remoteModifiedEpochSeconds;
    }

    public void setRemoteModifiedEpochSeconds(Long remoteModifiedEpochSeconds) {
        this.remoteModifiedEpochSeconds = remoteModifiedEpochSeconds;
    }

    public String getPayloadSha256() {
        return payloadSha256;
    }

    public void setPayloadSha256(String payloadSha256) {
        this.payloadSha256 = payloadSha256;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public Integer getHrmDocumentId() {
        return hrmDocumentId;
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        this.hrmDocumentId = hrmDocumentId;
    }

    public boolean isRemoteDeleted() {
        return remoteDeleted;
    }

    public void setRemoteDeleted(boolean remoteDeleted) {
        this.remoteDeleted = remoteDeleted;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(Instant processedAt) {
        this.processedAt = processedAt;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public Instant getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Instant lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }
}
