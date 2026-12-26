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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdTokenCleanupQueueDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdTokenCleanupQueueDaoImpl extends AbstractDaoImpl<OneIdTokenCleanupQueue>
        implements OneIdTokenCleanupQueueDao {

    private static final String HELD = "HELD_BY_ACTIVE_GRANT";
    private static final String PENDING = "PENDING_REVOKE";
    /** The status of a revoked {@code oneid_browser_grant} row. */
    private static final String GRANT_STATUS_REVOKED = "REVOKED";
    /** The status of a {@code oneid_browser_grant} row whose user disconnected ONE ID. */
    private static final String GRANT_STATUS_DISCONNECTED = "DISCONNECTED";

    public OneIdTokenCleanupQueueDaoImpl() {
        super(OneIdTokenCleanupQueue.class);
    }

    @Override
    public Optional<OneIdTokenCleanupQueue> findByGrantId(Long grantId) {
        if (grantId == null) {
            return Optional.empty();
        }
        TypedQuery<OneIdTokenCleanupQueue> query = entityManager.createQuery(
                "SELECT q FROM OneIdTokenCleanupQueue q WHERE q.grantId = :grantId ORDER BY q.id DESC",
                OneIdTokenCleanupQueue.class);
        query.setParameter("grantId", grantId);
        query.setMaxResults(1);
        List<OneIdTokenCleanupQueue> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public List<OneIdTokenCleanupQueue> findDueForRevocation(Instant now, int limit) {
        if (now == null || limit <= 0) {
            return List.of();
        }
        TypedQuery<OneIdTokenCleanupQueue> query = entityManager.createQuery(
                "SELECT q FROM OneIdTokenCleanupQueue q "
                        + "WHERE (q.accessTokenStatus = :pending OR q.refreshTokenStatus = :pending) "
                        + "AND (q.nextRetryAt IS NULL OR q.nextRetryAt <= :now) "
                        + "ORDER BY q.updatedAt ASC, q.id ASC",
                OneIdTokenCleanupQueue.class);
        query.setParameter("pending", PENDING);
        query.setParameter("now", now);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public int transitionHeldToPendingByGrantId(Long grantId, Instant now) {
        if (grantId == null || now == null) {
            return 0;
        }
        int updated = entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.grantId = :grantId AND q.accessTokenStatus = :held")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("grantId", grantId)
                .setParameter("held", HELD)
                .executeUpdate();
        if (updated > 0) {
            entityManager.flush();
            entityManager.clear();
        }
        return updated;
    }

    @Override
    public int transitionHeldToPendingBySecurityNo(Integer securityNo, Instant now) {
        if (securityNo == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.securityNo = :securityNo AND q.accessTokenStatus = :held")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("securityNo", securityNo)
                .setParameter("held", HELD)
                .executeUpdate();
    }

    @Override
    public int transitionHeldToPendingByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo, Instant now) {
        if (deploymentId == null || securityNo == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.deploymentId = :deploymentId "
                                + "AND q.securityNo = :securityNo AND q.accessTokenStatus = :held")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("securityNo", securityNo)
                .setParameter("held", HELD)
                .executeUpdate();
    }

    @Override
    public int transitionHeldToPendingByRevokedProviderAndUao(
            byte[] deploymentId, String providerNo, String uaoUpi, Instant now) {
        if (deploymentId == null || providerNo == null || providerNo.isBlank()
                || uaoUpi == null || uaoUpi.isBlank() || now == null) {
            return 0;
        }
        java.util.List<String> uaoForms =
                io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier.equivalentForms(uaoUpi);
        if (uaoForms.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.deploymentId = :deploymentId AND q.accessTokenStatus = :held "
                                + "AND q.grantId IN (SELECT g.id FROM OneIdBrowserGrant g "
                                + "WHERE g.deploymentId = :deploymentId "
                                + "AND g.expectedProviderNo = :providerNo "
                                + "AND g.selectedUaoUpi IN :uaoForms AND g.status = :revoked)")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("held", HELD)
                .setParameter("providerNo", providerNo.trim())
                .setParameter("uaoForms", uaoForms)
                .setParameter("revoked", GRANT_STATUS_REVOKED)
                .executeUpdate();
    }

    @Override
    public int transitionHeldToPendingByDeployment(byte[] deploymentId, Instant now) {
        if (deploymentId == null || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.deploymentId = :deploymentId AND q.accessTokenStatus = :held")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("held", HELD)
                .executeUpdate();
    }

    @Override
    public int transitionHeldToPendingByDeploymentAndFlowMode(byte[] deploymentId, String flowMode, Instant now) {
        if (deploymentId == null || flowMode == null || flowMode.isBlank() || now == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.deploymentId = :deploymentId AND q.accessTokenStatus = :held "
                                + "AND q.grantId IN (SELECT g.id FROM OneIdBrowserGrant g "
                                + "WHERE g.deploymentId = :deploymentId AND g.flowMode = :flowMode)")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("held", HELD)
                .setParameter("flowMode", flowMode)
                .executeUpdate();
    }

    @Override
    public int transitionHeldToPendingByEndedGrant(Instant now, int limit) {
        if (now == null || limit <= 0) {
            return 0;
        }
        // Read first, then update by id: an UPDATE with this condition would lock the rows it
        // compares, in both tables, against the sign-ins and logouts of that moment.
        List<Long> ended = entityManager.createQuery(
                        "SELECT q.id FROM OneIdTokenCleanupQueue q WHERE q.accessTokenStatus = :held "
                                + "AND NOT EXISTS (SELECT g.id FROM OneIdBrowserGrant g WHERE g.id = q.grantId "
                                + "AND g.status NOT IN :endedStatuses AND g.idleExpiresAt > :now "
                                + "AND g.absoluteExpiresAt > :now AND g.brokerExpiresAt > :now) "
                                + "ORDER BY q.id", Long.class)
                .setParameter("held", HELD)
                .setParameter("endedStatuses", List.of(GRANT_STATUS_REVOKED, GRANT_STATUS_DISCONNECTED))
                .setParameter("now", now)
                .setMaxResults(limit)
                .getResultList();
        if (ended.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.accessTokenStatus = :pending, q.nextRetryAt = :now, q.updatedAt = :now "
                                + "WHERE q.id IN :ended AND q.accessTokenStatus = :held")
                .setParameter("pending", PENDING)
                .setParameter("now", now)
                .setParameter("ended", ended)
                .setParameter("held", HELD)
                .executeUpdate();
    }

    @Override
    public int eraseTokensRetainedBefore(Instant cutoff, Instant updatedAt, int limit) {
        if (cutoff == null || updatedAt == null || limit <= 0) {
            return 0;
        }
        // Read first, then update by id, for the same reason as in transitionHeldToPendingByEndedGrant.
        List<Long> old = entityManager.createQuery(
                        "SELECT q.id FROM OneIdTokenCleanupQueue q WHERE q.retainUntil < :cutoff "
                                + "AND q.accessTokenStatus NOT IN :unfinished "
                                + "AND q.refreshTokenStatus NOT IN :unfinished "
                                + "AND (q.encryptedAccessToken IS NOT NULL OR q.encryptedRefreshToken IS NOT NULL "
                                + "OR q.encryptedIdTokenHint IS NOT NULL) ORDER BY q.id", Long.class)
                .setParameter("cutoff", cutoff)
                .setParameter("unfinished", List.of(HELD, PENDING))
                .setMaxResults(limit)
                .getResultList();
        if (old.isEmpty()) {
            return 0;
        }
        // Nothing takes a row back to an unfinished status, so the condition need not be repeated.
        return entityManager.createQuery(
                        "UPDATE OneIdTokenCleanupQueue q "
                                + "SET q.encryptedAccessToken = NULL, q.encryptedRefreshToken = NULL, "
                                + "q.encryptedIdTokenHint = NULL, q.updatedAt = :updatedAt WHERE q.id IN :old")
                .setParameter("updatedAt", updatedAt)
                .setParameter("old", old)
                .executeUpdate();
    }

    @Override
    public int updateAccessTokenOutcomeConditionally(
            Long id, String expectedStatus, String newStatus, int attemptCount, Instant nextRetryAt, Instant updatedAt) {
        if (id == null || expectedStatus == null || newStatus == null || updatedAt == null) {
            return 0;
        }
        String jpql = "ACKNOWLEDGED".equals(newStatus) || "NONE".equals(newStatus)
                ? "UPDATE OneIdTokenCleanupQueue q "
                        + "SET q.accessTokenStatus = :newStatus, q.encryptedAccessToken = NULL, "
                        + "q.attemptCount = :attemptCount, q.nextRetryAt = :nextRetryAt, q.updatedAt = :updatedAt "
                        + "WHERE q.id = :id AND q.accessTokenStatus = :expectedStatus"
                : "UPDATE OneIdTokenCleanupQueue q "
                        + "SET q.accessTokenStatus = :newStatus, q.attemptCount = :attemptCount, "
                        + "q.nextRetryAt = :nextRetryAt, q.updatedAt = :updatedAt "
                        + "WHERE q.id = :id AND q.accessTokenStatus = :expectedStatus";
        return entityManager.createQuery(jpql)
                .setParameter("newStatus", newStatus)
                .setParameter("attemptCount", attemptCount)
                .setParameter("nextRetryAt", nextRetryAt)
                .setParameter("updatedAt", updatedAt)
                .setParameter("id", id)
                .setParameter("expectedStatus", expectedStatus)
                .executeUpdate();
    }

    @Override
    public int updateRefreshTokenOutcomeConditionally(
            Long id, String expectedStatus, String newStatus, int attemptCount, Instant nextRetryAt, Instant updatedAt) {
        if (id == null || expectedStatus == null || newStatus == null || updatedAt == null) {
            return 0;
        }
        String jpql = "ACKNOWLEDGED".equals(newStatus)
                ? "UPDATE OneIdTokenCleanupQueue q "
                        + "SET q.refreshTokenStatus = :newStatus, q.encryptedRefreshToken = NULL, "
                        + "q.attemptCount = :attemptCount, q.nextRetryAt = :nextRetryAt, q.updatedAt = :updatedAt "
                        + "WHERE q.id = :id AND q.refreshTokenStatus = :expectedStatus"
                : "UPDATE OneIdTokenCleanupQueue q "
                        + "SET q.refreshTokenStatus = :newStatus, q.attemptCount = :attemptCount, "
                        + "q.nextRetryAt = :nextRetryAt, q.updatedAt = :updatedAt "
                        + "WHERE q.id = :id AND q.refreshTokenStatus = :expectedStatus";
        return entityManager.createQuery(jpql)
                .setParameter("newStatus", newStatus)
                .setParameter("attemptCount", attemptCount)
                .setParameter("nextRetryAt", nextRetryAt)
                .setParameter("updatedAt", updatedAt)
                .setParameter("id", id)
                .setParameter("expectedStatus", expectedStatus)
                .executeUpdate();
    }

    @Override
    public long countPendingRevocations(byte[] deploymentId) {
        if (deploymentId == null) {
            return 0L;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(q) FROM OneIdTokenCleanupQueue q "
                                + "WHERE q.deploymentId = :deploymentId "
                                + "AND (q.accessTokenStatus = :pending OR q.refreshTokenStatus = :pending)",
                        Long.class)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("pending", PENDING)
                .getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public int deleteCompletedRetainedBefore(Instant cutoff) {
        if (cutoff == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "DELETE FROM OneIdTokenCleanupQueue q "
                                + "WHERE q.retainUntil < :cutoff "
                                + "AND q.accessTokenStatus IN ('ACKNOWLEDGED', 'NONE') "
                                + "AND q.refreshTokenStatus IN ('ACKNOWLEDGED', 'NONE')")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}
