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
 * Operational alert event raised for OntarioMD HRM SFTP outages, host-key mismatches,
 * decryption failures, schema validation failures, or post-commit acknowledgement failures,
 * mapped to {@code hrm_alert_event}.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "hrm_alert_event")
public class HrmAlertEvent extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Classification of HRM transport/ingestion alerts. */
    public enum AlertType {
        SFTP_OUTAGE,
        HOST_KEY_MISMATCH,
        DECRYPT_FAILURE,
        SCHEMA_FAILURE,
        ACK_FAILURE,
        /** A file CARLOS does not fetch: too large, or a name it cannot use. */
        FILE_REFUSED,
        /** A report that was not UTF-8 and has been converted. */
        ENCODING_CONVERTED
    }

    /** Operational severity level. */
    public enum Severity {
        INFO,
        WARNING,
        CRITICAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "alert_type", nullable = false, length = 32)
    private String alertType;

    @Column(name = "severity", nullable = false, length = 16)
    private String severity;

    @Column(name = "poll_run_id")
    private Long pollRunId;

    @Column(name = "message", nullable = false, length = 255)
    private String message;

    @Column(name = "acknowledged_by", length = 16)
    private String acknowledgedBy;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /**
     * Default JPA constructor.
     */
    public HrmAlertEvent() {
        // Required by JPA
    }

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getAlertType() {
        return alertType;
    }

    public void setAlertType(String alertType) {
        this.alertType = alertType;
    }

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public Long getPollRunId() {
        return pollRunId;
    }

    public void setPollRunId(Long pollRunId) {
        this.pollRunId = pollRunId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getAcknowledgedBy() {
        return acknowledgedBy;
    }

    public void setAcknowledgedBy(String acknowledgedBy) {
        this.acknowledgedBy = acknowledgedBy;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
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
