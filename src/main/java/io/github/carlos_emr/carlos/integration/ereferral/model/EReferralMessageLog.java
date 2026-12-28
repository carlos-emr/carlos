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
import jakarta.persistence.UniqueConstraint;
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
@Table(name = "ereferral_message_log", uniqueConstraints = @UniqueConstraint(
        name = "uq_ereferral_msg_stream",
        columnNames = {"direction", "client_id", "source_endpoint", "message_header_id"}))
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
    /** A report on a Task or an appointment that arrived after a newer one and was not applied, or not in full. */
    public static final String OUTCOME_OVERTAKEN = "OVERTAKEN";
    /** The sender withdrew a referral that CARLOS does not hold, or does not hold for that sender. */
    public static final String OUTCOME_WITHDRAWAL_RECORDED = "WITHDRAWAL_RECORDED";

    /**
     * Start of the message id of the notice that a clinician here turned the eConsult into an eReferral. The entry exists
     * for every such conversion, with {@link #OUTCOME_CANCELLED} when there was no address to send the notice to.
     */
    public static final String CONVERSION_HEADER_PREFIX = "mh-conv-";

    private static final int SOURCE_ENDPOINT_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "message_header_id", nullable = false, length = 128)
    private String messageHeaderId;

    /** The app that sent an inbound message, else empty. */
    @Column(name = "client_id", nullable = false, length = 128)
    private String clientId = "";

    /**
     * The partner whose message an inbound one is, since one app can carry the messages of several. For a revocation
     * notice of this clinic, the partner address it is for. Else empty.
     */
    @Column(name = "source_endpoint", nullable = false, length = SOURCE_ENDPOINT_LENGTH)
    private String sourceEndpoint = "";

    /** The id of one transmission of an inbound message: a message that is sent again gets a new one. */
    @Column(name = "bundle_id", length = 128)
    private String bundleId;

    /** The resource an inbound message is about, as type and id. */
    @Column(name = "focus_ref", length = 255)
    private String focusRef;

    /** The reply to an inbound message, for a sender that asks again. It names no patient. */
    @Column(name = "response_json", columnDefinition = "MEDIUMTEXT")
    private String responseJson;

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

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getSourceEndpoint() {
        return sourceEndpoint;
    }

    public void setSourceEndpoint(String sourceEndpoint) {
        this.sourceEndpoint = sourceEndpoint;
    }

    /** Records the partner address a message of this clinic is for, cut to the length of the column. */
    public void setPartnerAddress(String address) {
        this.sourceEndpoint = cutToColumn(address);
    }

    /** Whether a message of this clinic is for the partner at the given address. */
    public boolean isForPartnerAt(String address) {
        return address != null && !address.isEmpty() && cutToColumn(address).equals(sourceEndpoint);
    }

    private static String cutToColumn(String address) {
        return address.length() > SOURCE_ENDPOINT_LENGTH ? address.substring(0, SOURCE_ENDPOINT_LENGTH) : address;
    }

    public String getBundleId() {
        return bundleId;
    }

    public void setBundleId(String bundleId) {
        this.bundleId = bundleId;
    }

    public String getFocusRef() {
        return focusRef;
    }

    public void setFocusRef(String focusRef) {
        this.focusRef = focusRef;
    }

    public String getResponseJson() {
        return responseJson;
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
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
