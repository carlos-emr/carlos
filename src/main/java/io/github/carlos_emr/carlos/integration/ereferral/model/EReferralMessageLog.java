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
package io.github.carlos_emr.carlos.integration.ereferral.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serial;
import java.time.LocalDateTime;

/**
 * JPA entity mapped to {@code ereferral_message_log} storing strictly non-PHI operational
 * metadata for inbound and outbound FHIR {@code $process-message} exchanges, idempotency
 * deduplication ({@code message_header_id}), and outbound retry/dead-letter scheduling.
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "ereferral_message_log")
public class EReferralMessageLog extends AbstractModel<Long> {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String DIRECTION_INBOUND = "INBOUND";
    public static final String DIRECTION_OUTBOUND = "OUTBOUND";

    /** Identifies locally staged status updates whose stored payload is the incoming correction. */
    public static final String RECONCILIATION_HEADER_PREFIX = "mh-rec-";

    public static final String OUTCOME_PROCESSED = "PROCESSED";
    public static final String OUTCOME_SENT = "SENT";
    public static final String OUTCOME_RETRY_PENDING = "RETRY_PENDING";
    public static final String OUTCOME_IN_FLIGHT = "IN_FLIGHT";
    public static final String OUTCOME_DEAD_LETTER = "DEAD_LETTER";
    public static final String OUTCOME_REJECTED = "REJECTED";
    public static final String OUTCOME_CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_header_id", nullable = false, length = 128, unique = true)
    private String messageHeaderId;

    @Column(name = "event_code", nullable = false, length = 64)
    private String eventCode;

    @Column(name = "direction", nullable = false, length = 16)
    private String direction;

    @Column(name = "service_request_ref", length = 128)
    private String serviceRequestRef;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "dead_lettered", nullable = false)
    private boolean deadLettered;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private LocalDateTime lastUpdateDate;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMessageHeaderId() {
        return messageHeaderId;
    }

    public void setMessageHeaderId(String messageHeaderId) {
        this.messageHeaderId = messageHeaderId;
    }

    public String getEventCode() {
        return eventCode;
    }

    public void setEventCode(String eventCode) {
        this.eventCode = eventCode;
    }

    /** Distinguishes a locally staged reconciliation from other ServiceRequest updates. */
    public boolean isReconciliationNotification() {
        return messageHeaderId != null && messageHeaderId.startsWith(RECONCILIATION_HEADER_PREFIX)
                && EReferralEventCode.fromCode(eventCode).orElse(null) == EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }

    public String getServiceRequestRef() {
        return serviceRequestRef;
    }

    public void setServiceRequestRef(String serviceRequestRef) {
        this.serviceRequestRef = serviceRequestRef;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public int getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(int retryCount) {
        this.retryCount = retryCount;
    }

    public LocalDateTime getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(LocalDateTime nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public boolean isDeadLettered() {
        return deadLettered;
    }

    public void setDeadLettered(boolean deadLettered) {
        this.deadLettered = deadLettered;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public LocalDateTime getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(LocalDateTime lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    @Override
    public String toString() {
        return "EReferralMessageLog{id=" + id
                + ", messageHeaderId='" + messageHeaderId + '\''
                + ", eventCode='" + eventCode + '\''
                + ", direction='" + direction + '\''
                + ", outcome='" + outcome + '\''
                + ", retryCount=" + retryCount
                + ", deadLettered=" + deadLettered
                + '}';
    }
}
