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
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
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
     * seen (replay detected). Non-constraint database errors propagate so callers fail closed with
     * HTTP 503 rather than masking outages as replay.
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
        } catch (DataIntegrityViolationException duplicate) {
            return false;
        } catch (PersistenceException ex) {
            if (isIntegrityConstraintViolation(ex)) {
                return false;
            }
            throw ex;
        }
    }

    private static boolean isIntegrityConstraintViolation(Throwable throwable) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 16) {
            if (current instanceof DataIntegrityViolationException
                    || current instanceof ConstraintViolationException
                    || current instanceof SQLIntegrityConstraintViolationException) {
                return true;
            }
            if (current instanceof SQLException sqlEx) {
                String state = sqlEx.getSQLState();
                if (state != null && state.startsWith("23")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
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

    /**
     * Deletes at most {@code batchSize} expired {@code jti} replay rows to avoid large gap locks.
     *
     * @param cutoff    Instant exclusive expiry cutoff
     * @param batchSize int maximum rows to delete in this batch
     * @return int number of deleted rows
     */
    public int deleteExpiredBeforeBatch(Instant cutoff, int batchSize) {
        if (batchSize <= 0) {
            return 0;
        }
        List<Long> ids = entityManager.createQuery(
                "SELECT j.id FROM SmartJtiReplay j WHERE j.expiresAt < :cutoff ORDER BY j.id ASC",
                Long.class)
                .setParameter("cutoff", cutoff)
                .setMaxResults(batchSize)
                .getResultList();
        if (ids.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM SmartJtiReplay j WHERE j.id IN (:ids)")
                .setParameter("ids", ids)
                .executeUpdate();
    }
}
