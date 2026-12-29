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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdNotificationOutboxDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdNotificationOutboxDaoImpl extends AbstractDaoImpl<OneIdNotificationOutbox>
        implements OneIdNotificationOutboxDao {

    private static final String STATUS_PENDING = "PENDING";

    public OneIdNotificationOutboxDaoImpl() {
        super(OneIdNotificationOutbox.class);
    }

    @Override
    public Optional<OneIdNotificationOutbox> findByIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<OneIdNotificationOutbox> query = entityManager.createQuery(
                "SELECT o FROM OneIdNotificationOutbox o WHERE o.idempotencyKey = :key",
                OneIdNotificationOutbox.class);
        query.setParameter("key", idempotencyKey);
        List<OneIdNotificationOutbox> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private static final String STATUS_DELIVERING = "DELIVERING";

    @Override
    public List<OneIdNotificationOutbox> findDueForDelivery(Instant now, int limit) {
        if (now == null || limit <= 0) {
            return List.of();
        }
        TypedQuery<OneIdNotificationOutbox> query = entityManager.createQuery(
                "SELECT o FROM OneIdNotificationOutbox o "
                        + "WHERE (o.status = :pending AND (o.nextRetryAt IS NULL OR o.nextRetryAt <= :now)) "
                        + "OR (o.status = :delivering AND o.nextRetryAt IS NOT NULL AND o.nextRetryAt <= :now) "
                        + "ORDER BY o.createdAt ASC, o.id ASC",
                OneIdNotificationOutbox.class);
        query.setParameter("pending", STATUS_PENDING);
        query.setParameter("delivering", STATUS_DELIVERING);
        query.setParameter("now", now);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public int claimForDelivery(Long id, Instant now, Instant leaseExpiresAt) {
        if (id == null || now == null || leaseExpiresAt == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE OneIdNotificationOutbox o "
                                + "SET o.status = :delivering, o.nextRetryAt = :leaseExpiresAt, o.updatedAt = :now "
                                + "WHERE o.id = :id "
                                + "AND ((o.status = :pending AND (o.nextRetryAt IS NULL OR o.nextRetryAt <= :now)) "
                                + "OR (o.status = :delivering AND o.nextRetryAt IS NOT NULL AND o.nextRetryAt <= :now))")
                .setParameter("delivering", STATUS_DELIVERING)
                .setParameter("leaseExpiresAt", leaseExpiresAt)
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("pending", STATUS_PENDING)
                .executeUpdate();
    }

    @Override
    public List<OneIdNotificationOutbox> findByDeploymentAndStatus(
            byte[] deploymentId, String status, int limit) {
        if (deploymentId == null || status == null || status.isBlank() || limit <= 0) {
            return List.of();
        }
        TypedQuery<OneIdNotificationOutbox> query = entityManager.createQuery(
                "SELECT o FROM OneIdNotificationOutbox o "
                        + "WHERE o.deploymentId = :deploymentId AND o.status = :status "
                        + "ORDER BY o.updatedAt DESC, o.id DESC",
                OneIdNotificationOutbox.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("status", status);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countByDeploymentAndStatus(byte[] deploymentId, String status) {
        if (deploymentId == null || status == null || status.isBlank()) {
            return 0L;
        }
        Long count = entityManager.createQuery(
                        "SELECT COUNT(o) FROM OneIdNotificationOutbox o "
                                + "WHERE o.deploymentId = :deploymentId AND o.status = :status",
                        Long.class)
                .setParameter("deploymentId", OneIdExactBytes.copy(deploymentId))
                .setParameter("status", status)
                .getSingleResult();
        return count != null ? count : 0L;
    }
}
