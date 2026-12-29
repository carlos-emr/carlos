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
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;

/**
 * Persistence DAO for OLIS poll execution history in {@code olis_poll_run}.
 *
 * @since 2026-12-20
 */
public class OlisPollRunDao extends AbstractDaoImpl<OlisPollRun> {

    /** Constructs the DAO bound to {@link OlisPollRun}. */
    public OlisPollRunDao() {
        super(OlisPollRun.class);
    }

    /**
     * Persists a new or updates an existing poll run record.
     *
     * @param run OlisPollRun entity
     * @return OlisPollRun persisted entity
     */
    public OlisPollRun saveOrUpdate(OlisPollRun run) {
        if (run.getId() == null) {
            entityManager.persist(run);
            entityManager.flush();
            return run;
        }
        OlisPollRun merged = entityManager.merge(run);
        entityManager.flush();
        return merged;
    }

    /**
     * Returns recent poll runs ordered newest-first.
     *
     * @param maxResults int maximum number of rows to return (bounded to 1..200)
     * @return List&lt;OlisPollRun&gt; recent poll executions
     */
    public List<OlisPollRun> findRecent(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 200));
        TypedQuery<OlisPollRun> query = entityManager.createQuery(
                "SELECT r FROM OlisPollRun r ORDER BY r.startedAt DESC, r.id DESC",
                OlisPollRun.class);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Counts the polls that began after the given moment and could read some of their targets, but not all. A poll that
     * read none, or that lost its lease, is a failure of the connection and is counted there.
     *
     * @param moment Instant the moment
     * @return long number of polls
     */
    public long countPartialPollsStartedAfter(Instant moment) {
        TypedQuery<Long> query;
        if (moment == null) {
            query = entityManager.createQuery(
                    "SELECT COUNT(r) FROM OlisPollRun r WHERE r.status = :partial"
                            + " AND (r.errorCategory IS NULL OR r.errorCategory <> :leaseLost)",
                    Long.class);
        } else {
            query = entityManager.createQuery(
                    "SELECT COUNT(r) FROM OlisPollRun r WHERE r.startedAt > :moment AND r.status = :partial"
                            + " AND (r.errorCategory IS NULL OR r.errorCategory <> :leaseLost)",
                    Long.class)
                    .setParameter("moment", moment);
        }
        return query
                .setParameter("partial", OlisPollRun.RunStatus.PARTIAL.name())
                .setParameter("leaseLost", OlisPollRun.LEASE_LOST)
                .getSingleResult();
    }

    /**
     * Returns the runs that never ended, oldest first: a server that stops during a poll leaves them behind.
     *
     * @return List&lt;OlisPollRun&gt; runs still listed as {@code RUNNING}
     */
    public List<OlisPollRun> findRunning() {
        TypedQuery<OlisPollRun> query = entityManager.createQuery(
                "SELECT r FROM OlisPollRun r WHERE r.status = :running ORDER BY r.id",
                OlisPollRun.class);
        query.setParameter("running", OlisPollRun.RunStatus.RUNNING.name());
        return query.getResultList();
    }
}
