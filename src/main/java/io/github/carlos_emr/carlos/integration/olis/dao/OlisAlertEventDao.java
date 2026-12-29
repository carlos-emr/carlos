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
package io.github.carlos_emr.carlos.integration.olis.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for OLIS operational alert events in {@code olis_alert_event}.
 *
 * @since 2026-12-20
 */
public class OlisAlertEventDao extends AbstractDaoImpl<OlisAlertEvent> {

    /** Constructs the DAO bound to {@link OlisAlertEvent}. */
    public OlisAlertEventDao() {
        super(OlisAlertEvent.class);
    }

    /**
     * Persists a new operational alert event.
     *
     * @param alert OlisAlertEvent entity
     * @return OlisAlertEvent persisted entity
     */
    public OlisAlertEvent save(OlisAlertEvent alert) {
        entityManager.persist(alert);
        entityManager.flush();
        return alert;
    }

    /**
     * Returns unacknowledged alerts ordered newest-first.
     *
     * @param maxResults int maximum number of rows (bounded to 1..200)
     * @return List&lt;OlisAlertEvent&gt; active alerts
     */
    public List<OlisAlertEvent> findUnacknowledged(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 200));
        TypedQuery<OlisAlertEvent> query = entityManager.createQuery(
                "SELECT a FROM OlisAlertEvent a WHERE a.acknowledged = false "
                        + "ORDER BY a.createdAt DESC, a.id DESC",
                OlisAlertEvent.class);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Tells whether the same alert was raised before, acknowledged or not.
     *
     * @param alertType String alert category
     * @param message   String alert text
     * @return boolean {@code true} if an alert with this category and text is stored
     */
    public boolean exists(String alertType, String message) {
        return entityManager.createQuery(
                "SELECT COUNT(a) FROM OlisAlertEvent a WHERE a.alertType = :alertType AND a.message = :message",
                Long.class)
                .setParameter("alertType", alertType)
                .setParameter("message", message)
                .getSingleResult() > 0;
    }

    /**
     * Acknowledges an alert event by ID. The first acknowledgement stays; a later one changes nothing.
     *
     * @param alertId    Long alert primary key
     * @param providerNo String acknowledging administrator provider number
     * @param now        Instant acknowledgment UTC timestamp
     * @return Optional containing the acknowledged alert if found
     */
    public Optional<OlisAlertEvent> acknowledge(Long alertId, String providerNo, Instant now) {
        if (alertId == null) {
            return Optional.empty();
        }
        OlisAlertEvent alert = entityManager.find(OlisAlertEvent.class, alertId);
        if (alert == null) {
            return Optional.empty();
        }
        if (alert.isAcknowledged()) {
            return Optional.of(alert);
        }
        alert.setAcknowledged(true);
        alert.setAcknowledgedBy(providerNo);
        alert.setAcknowledgedAt(now);
        alert.setLastUpdateUser(providerNo);
        alert.setLastUpdateDate(now);
        OlisAlertEvent merged = entityManager.merge(alert);
        entityManager.flush();
        return Optional.of(merged);
    }
}
