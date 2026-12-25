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
package io.github.carlos_emr.carlos.integration.hrm.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for {@link HrmAlertEvent} outage and ingestion failure alerts ({@code hrm_alert_event}).
 *
 * @since 2026-12-20
 */
public class HrmAlertEventDao extends AbstractDaoImpl<HrmAlertEvent> {

    /**
     * Constructs the DAO bound to {@link HrmAlertEvent}.
     */
    public HrmAlertEventDao() {
        super(HrmAlertEvent.class);
    }

    /**
     * Finds an alert event by primary key.
     *
     * @param id Long alert event ID
     * @return Optional containing {@link HrmAlertEvent} if present
     */
    public Optional<HrmAlertEvent> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(HrmAlertEvent.class, id));
    }

    /**
     * Lists unacknowledged alert events ordered newest first ({@code createdAt DESC, id DESC}).
     *
     * @param limit int maximum number of rows (defaults to 50 when non-positive)
     * @return List of unacknowledged {@link HrmAlertEvent} rows
     */
    public List<HrmAlertEvent> findUnacknowledged(int limit) {
        int safeLimit = limit <= 0 ? 50 : Math.min(limit, 500);
        TypedQuery<HrmAlertEvent> query = entityManager.createQuery(
                "SELECT a FROM HrmAlertEvent a WHERE a.acknowledgedAt IS NULL ORDER BY a.createdAt DESC, a.id DESC",
                HrmAlertEvent.class);
        query.setMaxResults(safeLimit);
        return query.getResultList();
    }

    /**
     * @param type AlertType kind of alert
     * @return boolean whether an alert of this kind waits for acknowledgement
     */
    public boolean hasUnacknowledged(HrmAlertEvent.AlertType type) {
        return entityManager.createQuery(
                        "SELECT COUNT(a) FROM HrmAlertEvent a WHERE a.acknowledgedAt IS NULL AND a.alertType = :type",
                        Long.class)
                .setParameter("type", type.name())
                .getSingleResult() > 0;
    }

    /**
     * Lists recent alert events (acknowledged and unacknowledged) ordered newest first.
     *
     * @param limit int maximum number of rows (defaults to 50 when non-positive)
     * @return List of recent {@link HrmAlertEvent} rows
     */
    public List<HrmAlertEvent> findRecent(int limit) {
        int safeLimit = limit <= 0 ? 50 : Math.min(limit, 500);
        TypedQuery<HrmAlertEvent> query = entityManager.createQuery(
                "SELECT a FROM HrmAlertEvent a ORDER BY a.createdAt DESC, a.id DESC",
                HrmAlertEvent.class);
        query.setMaxResults(safeLimit);
        return query.getResultList();
    }

    /**
     * Acknowledges an alert event by ID if it exists and has not already been acknowledged.
     *
     * @param id         Long alert event ID
     * @param providerNo String acknowledging administrator's provider number
     * @param now        Instant current UTC timestamp
     * @return boolean {@code true} if the alert was found and acknowledged
     */
    public boolean acknowledge(Long id, String providerNo, Instant now) {
        if (id == null || providerNo == null || providerNo.isBlank() || now == null) {
            return false;
        }
        HrmAlertEvent alert = entityManager.find(HrmAlertEvent.class, id);
        if (alert == null) {
            return false;
        }
        if (alert.getAcknowledgedAt() == null) {
            alert.setAcknowledgedBy(providerNo.trim());
            alert.setAcknowledgedAt(now);
            alert.setLastUpdateUser(providerNo.trim());
            alert.setLastUpdateDate(now);
        }
        return true;
    }
}
