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
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Persistence DAO for {@link HrmAlertEvent} outage and ingestion failure alerts ({@code hrm_alert_event}).
 *
 * @since 2026-12-20
 */
public class HrmAlertEventDao extends AbstractDaoImpl<HrmAlertEvent> {

    /** Kinds of alert that say the same each time, without naming a file. */
    private static final Set<String> REPEATED_TYPES = Set.of(
            HrmAlertEvent.AlertType.SFTP_OUTAGE.name(), HrmAlertEvent.AlertType.HOST_KEY_MISMATCH.name(),
            HrmAlertEvent.AlertType.ACK_FAILURE.name());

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
        return findUnacknowledged(0, limit);
    }

    /**
     * Lists one page of the unacknowledged alert events, newest first.
     *
     * @param offset int number of newer rows to leave out
     * @param limit  int maximum number of rows (defaults to 50 when non-positive)
     * @return List of unacknowledged {@link HrmAlertEvent} rows
     */
    public List<HrmAlertEvent> findUnacknowledged(int offset, int limit) {
        int safeLimit = limit <= 0 ? 50 : Math.min(limit, 500);
        TypedQuery<HrmAlertEvent> query = entityManager.createQuery(
                "SELECT a FROM HrmAlertEvent a WHERE a.acknowledgedAt IS NULL ORDER BY a.createdAt DESC, a.id DESC",
                HrmAlertEvent.class);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(safeLimit);
        return query.getResultList();
    }

    /** @return long number of alerts that wait for acknowledgement */
    public long countUnacknowledged() {
        return entityManager.createQuery(
                "SELECT COUNT(a) FROM HrmAlertEvent a WHERE a.acknowledgedAt IS NULL", Long.class).getSingleResult();
    }

    /**
     * Locks the last alert of a kind, so that bringing it up to date does not undo an acknowledgement given
     * meanwhile. Needs a transaction.
     *
     * @param type AlertType kind of alert
     * @return Optional containing the last alert raised of this kind, acknowledged or not
     */
    public Optional<HrmAlertEvent> findLastForUpdate(HrmAlertEvent.AlertType type) {
        return entityManager.createQuery(
                        "SELECT a FROM HrmAlertEvent a WHERE a.alertType = :type ORDER BY a.id DESC", HrmAlertEvent.class)
                .setParameter("type", type.name())
                .setMaxResults(1).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst();
    }

    /**
     * @param type            AlertType kind of alert
     * @param errorCategories Set of the reasons for which a run fails
     * @return long ID of the last run that an alert of this kind told of and that failed for one of these reasons,
     *         or 0
     */
    public long findLastRunTold(HrmAlertEvent.AlertType type, Set<String> errorCategories) {
        return entityManager.createQuery(
                        "SELECT r.id FROM HrmAlertEvent a, HrmPollRun r WHERE r.id = a.pollRunId"
                                + " AND a.alertType = :type AND r.errorCategory IN (:categories)"
                                + " ORDER BY r.id DESC", Long.class)
                .setParameter("type", type.name())
                .setParameter("categories", errorCategories)
                .setMaxResults(1).getResultStream().findFirst().orElse(0L);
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
     * Acknowledges an alert event by ID if it exists and has not already been acknowledged. For an alert about an
     * outage or a refused deletion this closes every open alert of its kind, because each poll used to raise one.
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
            if (REPEATED_TYPES.contains(alert.getAlertType())) {
                entityManager.createQuery(
                                "UPDATE HrmAlertEvent a SET a.acknowledgedBy = :provider, a.acknowledgedAt = :now,"
                                        + " a.lastUpdateUser = :provider, a.lastUpdateDate = :now"
                                        + " WHERE a.acknowledgedAt IS NULL AND a.alertType = :type")
                        .setParameter("provider", providerNo.trim())
                        .setParameter("now", now)
                        .setParameter("type", alert.getAlertType())
                        .executeUpdate();
            }
        }
        return true;
    }
}
