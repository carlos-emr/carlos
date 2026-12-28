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
package io.github.carlos_emr.carlos.integration.ereferral.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * JPA DAO for {@link EReferralMessageLog} rows stored in {@code ereferral_message_log}.
 *
 * @since 2026-12-21
 */
public class EReferralMessageLogDao extends AbstractDaoImpl<EReferralMessageLog> {

    public EReferralMessageLogDao() {
        super(EReferralMessageLog.class);
    }

    /** Finds the entry of a message this clinic sends, whichever partner it is for. */
    public Optional<EReferralMessageLog> findOutbound(String messageHeaderId) {
        if (messageHeaderId == null || messageHeaderId.isBlank()) {
            return Optional.empty();
        }
        return entityManager.createQuery(
                        "SELECT m FROM EReferralMessageLog m WHERE m.direction = :direction AND m.clientId = ''"
                                + " AND m.messageHeaderId = :mhId ORDER BY m.id",
                        EReferralMessageLog.class)
                .setParameter("direction", EReferralMessageLog.DIRECTION_OUTBOUND)
                .setParameter("mhId", messageHeaderId)
                .setMaxResults(1)
                .getResultStream().findFirst();
    }

    /**
     * Finds the entry of a received message. A header id is unique only among the messages of one sender, and one
     * app can carry the messages of several.
     */
    public Optional<EReferralMessageLog> findInbound(
            String clientId, String sourceEndpoint, String messageHeaderId) {
        return findInStream(EReferralMessageLog.DIRECTION_INBOUND, clientId, sourceEndpoint, messageHeaderId);
    }

    /** Whether a sender withdrew a referral that this clinic did not hold for it. */
    public boolean hasWithdrawal(String clientId, String sourceEndpoint, String serviceRequestRef) {
        return entityManager.createQuery(
                        "SELECT COUNT(m) FROM EReferralMessageLog m WHERE m.serviceRequestRef = :srRef"
                                + " AND m.outcome = :outcome AND m.direction = :direction"
                                + " AND m.clientId = :clientId AND m.sourceEndpoint = :sourceEndpoint",
                        Long.class)
                .setParameter("srRef", serviceRequestRef)
                .setParameter("outcome", EReferralMessageLog.OUTCOME_WITHDRAWAL_RECORDED)
                .setParameter("direction", EReferralMessageLog.DIRECTION_INBOUND)
                .setParameter("clientId", clientId)
                .setParameter("sourceEndpoint", sourceEndpoint)
                .getSingleResult() > 0;
    }

    private Optional<EReferralMessageLog> findInStream(
            String direction, String clientId, String sourceEndpoint, String messageHeaderId) {
        if (messageHeaderId == null || messageHeaderId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m WHERE m.direction = :direction AND m.clientId = :clientId"
                        + " AND m.sourceEndpoint = :sourceEndpoint AND m.messageHeaderId = :mhId",
                EReferralMessageLog.class);
        query.setParameter("direction", direction);
        query.setParameter("clientId", clientId);
        query.setParameter("sourceEndpoint", sourceEndpoint);
        query.setParameter("mhId", messageHeaderId);
        List<EReferralMessageLog> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralMessageLog> findByServiceRequestRef(String serviceRequestRef) {
        if (serviceRequestRef == null || serviceRequestRef.isBlank()) {
            return List.of();
        }
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m WHERE m.serviceRequestRef = :srRef ORDER BY m.createdAt DESC",
                EReferralMessageLog.class);
        query.setParameter("srRef", serviceRequestRef);
        return query.getResultList();
    }

    public List<EReferralMessageLog> findDueRetries(LocalDateTime now, int maxResults) {
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m "
                        + "WHERE m.deadLettered = FALSE "
                        + "AND (m.outcome = :pending OR m.outcome = :inFlight) "
                        + "AND m.nextRetryAt IS NOT NULL AND m.nextRetryAt <= :now "
                        + "ORDER BY m.nextRetryAt ASC",
                EReferralMessageLog.class);
        query.setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING);
        query.setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT);
        query.setParameter("now", now);
        query.setMaxResults(Math.max(1, Math.min(maxResults, 100)));
        List<EReferralMessageLog> due = query.getResultList();
        // The delivery works on copies. What it learns reaches the table only through finishDelivery.
        due.forEach(entityManager::detach);
        return due;
    }

    /**
     * Atomically claims a due retry row for delivery across cluster nodes via compare-and-set.
     *
     * @param id         Long message log row id
     * @param now        LocalDateTime current UTC timestamp
     * @param leaseUntil LocalDateTime lease expiry timestamp for crash recovery
     * @return int 1 if claimed by this worker, 0 if already claimed or modified concurrently
     */
    public int claimForDelivery(Long id, LocalDateTime now, LocalDateTime leaseUntil) {
        if (id == null) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.outcome = :inFlight, m.nextRetryAt = :leaseUntil, "
                        + "m.lastUpdateUser = 'retry-worker', m.lastUpdateDate = :now "
                        + "WHERE m.id = :id AND m.deadLettered = FALSE "
                        + "AND (m.outcome = :pending OR m.outcome = :inFlight) "
                        + "AND m.nextRetryAt IS NOT NULL AND m.nextRetryAt <= :now")
                .setParameter("id", id)
                .setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING)
                .setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT)
                .setParameter("now", now)
                .setParameter("leaseUntil", leaseUntil)
                .executeUpdate();
    }

    /**
     * Records a delivery under the current worker's lease. If revocation cancelled a send
     * already accepted by the partner, record that terminal success for the audit trail.
     * A cancellation can never schedule a retry or overwrite a correction.
     *
     * @param id             Long message log row id
     * @param leaseUntil     LocalDateTime lease timestamp acquired by {@link #claimForDelivery}
     * @param httpStatus     int partner HTTP status code
     * @param retryCount     int updated retry attempt counter
     * @param newOutcome     String next outcome ({@code SENT}, {@code RETRY_PENDING}, or {@code DEAD_LETTER})
     * @param deadLettered   boolean updated dead-letter flag
     * @param nextRetryAt    LocalDateTime next retry timestamp (null for terminal states)
     * @param errorCategory  String optional non-PHI error category
     * @param now            LocalDateTime current UTC timestamp
     * @return int {@code 1} if updated, {@code 0} if concurrently cancelled or superseded
     */
    public int completeInFlightAttempt(
            Long id,
            LocalDateTime leaseUntil,
            int httpStatus,
            int retryCount,
            String newOutcome,
            boolean deadLettered,
            LocalDateTime nextRetryAt,
            String errorCategory,
            LocalDateTime now) {
        if (id == null || leaseUntil == null) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.httpStatus = :httpStatus, m.retryCount = :retryCount, "
                        + "m.outcome = :newOutcome, m.deadLettered = :deadLettered, m.nextRetryAt = :nextRetryAt, "
                        + "m.errorCategory = :errorCategory, m.lastUpdateUser = 'retry-worker', "
                        + "m.lastUpdateDate = :now "
                        + "WHERE m.id = :id AND ((m.outcome = :inFlight AND m.nextRetryAt = :leaseUntil) "
                        + "OR (:accepted = true AND m.outcome = :cancelled "
                        + "AND m.errorCategory = 'SERVICE_REQUEST_REVOKED'))")
                .setParameter("accepted", EReferralMessageLog.OUTCOME_SENT.equals(newOutcome)
                        && httpStatus >= 200 && httpStatus < 300 && nextRetryAt == null && !deadLettered)
                .setParameter("cancelled", EReferralMessageLog.OUTCOME_CANCELLED)
                .setParameter("httpStatus", httpStatus)
                .setParameter("retryCount", retryCount)
                .setParameter("newOutcome", newOutcome)
                .setParameter("deadLettered", deadLettered)
                .setParameter("nextRetryAt", nextRetryAt)
                .setParameter("errorCategory", errorCategory)
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT)
                .setParameter("leaseUntil", leaseUntil)
                .executeUpdate();
    }

    /**
     * Cancels all pending outbound retry rows (other than {@code revoke-service-request}) when a
     * referral is revoked so revoked PHI is never retransmitted.
     *
     * @param serviceRequestRef String FHIR ServiceRequest id
     * @param actor             String revoking user/actor
     * @param now               LocalDateTime current UTC timestamp
     * @return int number of pending outbound rows cancelled
     */
    public int cancelPendingByServiceRequestRef(String serviceRequestRef, String actor, LocalDateTime now) {
        if (serviceRequestRef == null || serviceRequestRef.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.outcome = :cancelled, m.nextRetryAt = NULL, "
                        + "m.errorCategory = 'SERVICE_REQUEST_REVOKED', m.lastUpdateUser = :actor, "
                        + "m.lastUpdateDate = :now "
                        + "WHERE m.serviceRequestRef = :srRef AND m.direction = :outbound "
                        + "AND m.eventCode <> 'revoke-service-request' "
                        + "AND (m.outcome = :pending OR m.outcome = :inFlight)")
                .setParameter("cancelled", EReferralMessageLog.OUTCOME_CANCELLED)
                .setParameter("actor", actor != null ? actor : "system")
                .setParameter("now", now)
                .setParameter("srRef", serviceRequestRef)
                .setParameter("outbound", EReferralMessageLog.DIRECTION_OUTBOUND)
                .setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING)
                .setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT)
                .executeUpdate();
    }

    /**
     * Retires undelivered reconciliation notifications under the referral lock. Each notification
     * is rebuilt from the referral's current payload, which now belongs to a different correction.
     */
    public int cancelSupersededReconciliations(String serviceRequestRef, String actor, LocalDateTime now) {
        if (serviceRequestRef == null || serviceRequestRef.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.outcome = :cancelled, m.nextRetryAt = NULL, "
                        + "m.deadLettered = FALSE, m.errorCategory = 'RECONCILIATION_SUPERSEDED', "
                        + "m.lastUpdateUser = :actor, m.lastUpdateDate = :now "
                        + "WHERE m.serviceRequestRef = :srRef AND m.direction = :outbound "
                        + "AND m.eventCode = :event AND m.messageHeaderId LIKE :prefix "
                        + "AND m.outcome IN (:pending, :inFlight, :deadLetter)")
                .setParameter("cancelled", EReferralMessageLog.OUTCOME_CANCELLED)
                .setParameter("actor", actor != null ? actor : "system")
                .setParameter("now", now)
                .setParameter("srRef", serviceRequestRef)
                .setParameter("outbound", EReferralMessageLog.DIRECTION_OUTBOUND)
                .setParameter("event", EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode())
                .setParameter("prefix", EReferralMessageLog.RECONCILIATION_HEADER_PREFIX + "%")
                .setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING)
                .setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT)
                .setParameter("deadLetter", EReferralMessageLog.OUTCOME_DEAD_LETTER)
                .executeUpdate();
    }

    /** Only requeue a row that is still a dead letter after acquiring the referral lock. */
    public int requeueDeadLetterIfCurrent(long id, String actor, LocalDateTime now) {
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.outcome = :pending, m.nextRetryAt = :now, "
                        + "m.deadLettered = FALSE, m.retryCount = 0, m.errorCategory = NULL, "
                        + "m.lastUpdateUser = :actor, m.lastUpdateDate = :now "
                        + "WHERE m.id = :id AND m.direction = :outbound "
                        + "AND m.deadLettered = TRUE AND m.outcome = :deadLetter")
                .setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING)
                .setParameter("now", now)
                .setParameter("actor", actor)
                .setParameter("id", id)
                .setParameter("outbound", EReferralMessageLog.DIRECTION_OUTBOUND)
                .setParameter("deadLetter", EReferralMessageLog.OUTCOME_DEAD_LETTER)
                .executeUpdate();
    }

    public List<EReferralMessageLog> findDeadLettered(int maxResults) {
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m WHERE m.deadLettered = TRUE ORDER BY m.lastUpdateDate DESC",
                EReferralMessageLog.class);
        query.setMaxResults(Math.max(1, Math.min(maxResults, 200)));
        return query.getResultList();
    }

    public List<EReferralMessageLog> findRecent(int maxResults) {
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m ORDER BY m.createdAt DESC",
                EReferralMessageLog.class);
        query.setMaxResults(Math.max(1, Math.min(maxResults, 200)));
        return query.getResultList();
    }
}
