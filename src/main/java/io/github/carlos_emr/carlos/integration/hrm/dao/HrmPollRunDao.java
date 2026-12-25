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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for {@link HrmPollRun} execution audit rows ({@code hrm_poll_run}).
 *
 * @since 2026-12-20
 */
public class HrmPollRunDao extends AbstractDaoImpl<HrmPollRun> {

    /**
     * Constructs the DAO bound to {@link HrmPollRun}.
     */
    public HrmPollRunDao() {
        super(HrmPollRun.class);
    }

    /**
     * Finds a poll run by primary key.
     *
     * @param id Long poll run ID
     * @return Optional containing {@link HrmPollRun} if present
     */
    public Optional<HrmPollRun> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(HrmPollRun.class, id));
    }

    /**
     * Lists the most recent poll runs ordered by {@code startedAt DESC, id DESC}.
     *
     * @param limit int maximum number of rows (defaults to 20 when non-positive)
     * @return List of recent {@link HrmPollRun} rows
     */
    public List<HrmPollRun> findRecent(int limit) {
        int safeLimit = limit <= 0 ? 20 : Math.min(limit, 500);
        TypedQuery<HrmPollRun> query = entityManager.createQuery(
                "SELECT r FROM HrmPollRun r ORDER BY r.startedAt DESC, r.id DESC",
                HrmPollRun.class);
        query.setMaxResults(safeLimit);
        return query.getResultList();
    }

    /** @return long ID of the last run in which the server answered, or 0 */
    public long findLastThatReachedServer() {
        return findLastId("r.status IN ('SUCCESS', 'PARTIAL') OR r.filesDiscovered > 0");
    }

    /** @return long ID of the last completed run in which no report failed, or 0 */
    public long findLastWithoutFailure() {
        return findLastId("r.status IN ('SUCCESS', 'PARTIAL') AND r.filesFailed = 0");
    }

    /** @return long ID of the last run that received a report, or 0 */
    public long findLastWithReports() {
        return findLastId("r.filesIngested > 0 OR r.filesDuplicate > 0");
    }

    private long findLastId(String condition) {
        return entityManager.createQuery(
                        "SELECT r.id FROM HrmPollRun r WHERE " + condition + " ORDER BY r.id DESC", Long.class) // NOSONAR java:S2077 - one of the three fixed conditions above
                .setMaxResults(1).getResultStream().findFirst().orElse(0L);
    }

    /**
     * @param runId Long run ID
     * @return long number of later runs that failed, wholly or in part, or that the schedule had to skip
     */
    public long countFailuresAfter(Long runId) {
        return entityManager.createQuery(
                        "SELECT COUNT(r) FROM HrmPollRun r WHERE r.id > :runId"
                                + " AND (r.status = 'FAILED' OR (r.status = 'PARTIAL' AND r.filesFailed > 0)"
                                + " OR (r.status = 'SKIPPED_LOCKED' AND r.triggerType = 'SCHEDULED'))", Long.class)
                .setParameter("runId", runId)
                .getSingleResult();
    }

    /**
     * @param after Instant start of the period, not included
     * @param until Instant end of the period, included
     * @return Optional containing the last run started by hand in that period; an attempt that found polling
     *         switched off or another poll at work does not count
     */
    public Optional<HrmPollRun> findLastManualBetween(Instant after, Instant until) {
        return entityManager.createQuery(
                        "SELECT r FROM HrmPollRun r WHERE r.startedAt > :after AND r.startedAt <= :until"
                                + " AND r.triggerType = :manual AND r.status NOT IN (:idle)"
                                + " ORDER BY r.startedAt DESC, r.id DESC", HrmPollRun.class)
                .setParameter("after", after)
                .setParameter("until", until)
                .setParameter("manual", HrmPollRun.TriggerType.MANUAL.name())
                .setParameter("idle", List.of(
                        HrmPollRun.RunStatus.SKIPPED_LOCKED.name(), HrmPollRun.RunStatus.DISABLED.name()))
                .setMaxResults(1).getResultStream().findFirst();
    }

    /**
     * @param status RunStatus state of the runs wanted
     * @return List of {@link HrmPollRun} rows in that state, oldest first
     */
    public List<HrmPollRun> findByStatus(HrmPollRun.RunStatus status) {
        return entityManager.createQuery(
                        "SELECT r FROM HrmPollRun r WHERE r.status = :status ORDER BY r.id", HrmPollRun.class)
                .setParameter("status", status.name())
                .getResultList();
    }
}
