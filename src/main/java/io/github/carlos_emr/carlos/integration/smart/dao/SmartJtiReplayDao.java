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
package io.github.carlos_emr.carlos.integration.smart.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.smart.model.SmartJtiReplay;
import jakarta.persistence.PersistenceException;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Persistence DAO for single-use {@code private_key_jwt} {@code jti} replay prevention
 * ({@code fhir_smart_jti_replay}).
 *
 * @since 2026-12-21
 */
public class SmartJtiReplayDao extends AbstractDaoImpl<SmartJtiReplay> {

    /** Constructs the DAO bound to {@link SmartJtiReplay}. */
    public SmartJtiReplayDao() {
        super(SmartJtiReplay.class);
    }

    /**
     * Atomically records a {@code (clientId, jtiHash)} pair, returning {@code false} if already
     * seen (replay detected).
     *
     * @param clientId  String OAuth2 client id
     * @param jtiHash   String 64-char hex SHA-256 of the assertion {@code jti}
     * @param expiresAt Instant assertion expiration timestamp
     * @param now       Instant current UTC instant
     * @return boolean {@code true} if newly recorded, {@code false} on replay
     */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public boolean recordIfFresh(String clientId, String jtiHash, Instant expiresAt, Instant now) {
        Long existing = entityManager.createQuery(
                "SELECT COUNT(j) FROM SmartJtiReplay j WHERE j.clientId = :clientId AND j.jtiHash = :jtiHash",
                Long.class)
                .setParameter("clientId", clientId)
                .setParameter("jtiHash", jtiHash)
                .getSingleResult();
        if (existing != null && existing > 0L) {
            return false;
        }
        SmartJtiReplay row = new SmartJtiReplay();
        row.setClientId(clientId);
        row.setJtiHash(jtiHash);
        row.setExpiresAt(expiresAt);
        row.setCreatedAt(now);
        try {
            entityManager.persist(row);
            entityManager.flush();
            return true;
        } catch (DataIntegrityViolationException | PersistenceException duplicate) {
            return false;
        }
    }

    /**
     * Purges expired {@code jti} replay cache entries.
     *
     * @param cutoff Instant expiry cutoff
     * @return int number of deleted rows
     */
    public int deleteExpiredBefore(Instant cutoff) {
        return entityManager.createQuery(
                "DELETE FROM SmartJtiReplay j WHERE j.expiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }
}
