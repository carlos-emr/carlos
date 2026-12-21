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

    public Optional<EReferralMessageLog> findByMessageHeaderId(String messageHeaderId) {
        if (messageHeaderId == null || messageHeaderId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralMessageLog> query = entityManager.createQuery(
                "SELECT m FROM EReferralMessageLog m WHERE m.messageHeaderId = :mhId",
                EReferralMessageLog.class);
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
                        + "WHERE m.deadLettered = FALSE AND m.outcome = :pending "
                        + "AND m.nextRetryAt IS NOT NULL AND m.nextRetryAt <= :now "
                        + "ORDER BY m.nextRetryAt ASC",
                EReferralMessageLog.class);
        query.setParameter("pending", EReferralMessageLog.OUTCOME_RETRY_PENDING);
        query.setParameter("now", now);
        query.setMaxResults(Math.max(1, Math.min(maxResults, 100)));
        return query.getResultList();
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
