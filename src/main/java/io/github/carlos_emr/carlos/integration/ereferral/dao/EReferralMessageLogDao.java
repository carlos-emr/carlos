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
     * Writes how a delivery attempt ended, but only while the message is still reserved for it. A message that was
     * cancelled meanwhile, or taken over by another server after the reservation ran out, stays as it is. One the partner
     * accepted is recorded as sent also when it was cancelled meanwhile, because the partner has it.
     *
     * @param attempted     EReferralMessageLog the message with the result of the attempt
     * @param reservedUntil LocalDateTime the {@code leaseUntil} the attempt claimed the message with
     * @return int 1 if written, 0 if the message changed meanwhile
     */
    public int finishDelivery(EReferralMessageLog attempted, LocalDateTime reservedUntil) {
        return entityManager.createQuery(
                "UPDATE EReferralMessageLog m SET m.outcome = :outcome, m.httpStatus = :httpStatus, "
                        + "m.retryCount = :retryCount, m.nextRetryAt = :nextRetryAt, "
                        + "m.deadLettered = :deadLettered, m.errorCategory = :errorCategory, "
                        + "m.lastUpdateUser = :lastUpdateUser, m.lastUpdateDate = :lastUpdateDate "
                        + "WHERE m.id = :id AND ((m.outcome = :inFlight AND m.nextRetryAt = :reservedUntil) "
                        + "OR (m.outcome = :cancelled AND :accepted = TRUE))")
                .setParameter("outcome", attempted.getOutcome())
                .setParameter("httpStatus", attempted.getHttpStatus())
                .setParameter("retryCount", attempted.getRetryCount())
                .setParameter("nextRetryAt", attempted.getNextRetryAt())
                .setParameter("deadLettered", attempted.isDeadLettered())
                .setParameter("errorCategory", attempted.getErrorCategory())
                .setParameter("lastUpdateUser", attempted.getLastUpdateUser())
                .setParameter("lastUpdateDate", attempted.getLastUpdateDate())
                .setParameter("id", attempted.getId())
                .setParameter("inFlight", EReferralMessageLog.OUTCOME_IN_FLIGHT)
                .setParameter("reservedUntil", reservedUntil)
                .setParameter("cancelled", EReferralMessageLog.OUTCOME_CANCELLED)
                .setParameter("accepted", EReferralMessageLog.OUTCOME_SENT.equals(attempted.getOutcome()))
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
