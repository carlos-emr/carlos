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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Persistence DAO for {@link HrmPollItem} per-file audit rows ({@code hrm_poll_item}).
 *
 * @since 2026-12-20
 */
public class HrmPollItemDao extends AbstractDaoImpl<HrmPollItem> {

    /**
     * Failures blamed on the file itself, unless a retry was requested after them or the hospital replaced the file
     * by one that was received.
     */
    private static final String QUARANTINED =
            "i.remoteDeleted = false "
                    + "AND i.remoteFilenameSha256 IS NOT NULL "
                    + "AND (i.outcome IN (:poisonOutcomes) OR i.errorCode IN (:poisonErrorCodes)) "
                    + "AND NOT EXISTS (SELECT r.id FROM HrmPollItem r "
                    + "WHERE r.remoteFilenameSha256 = i.remoteFilenameSha256 "
                    + "AND r.outcome IN (:laterOutcomes) AND r.id > i.id) ";

    /** A file was not stored, and that had not happened to it up to the run {@code :earlierRunId}. */
    private static final String NEWLY_FAILED =
            notStored("i") + " AND NOT EXISTS (SELECT e.id FROM HrmPollItem e"
                    + " WHERE e.remoteFilenameSha256 = i.remoteFilenameSha256"
                    + " AND e.pollRunId <= :earlierRunId AND " + notStored("e") + ")";

    /**
     * Constructs the DAO bound to {@link HrmPollItem}.
     */
    public HrmPollItemDao() {
        super(HrmPollItem.class);
    }

    /**
     * Lists all per-file audit items for the specified poll run, ordered deterministically by {@code id ASC}.
     *
     * @param pollRunId Long parent poll run ID
     * @return List of {@link HrmPollItem} rows
     */
    public List<HrmPollItem> findByPollRunId(Long pollRunId) {
        if (pollRunId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HrmPollItem> query = entityManager.createQuery(
                "SELECT i FROM HrmPollItem i WHERE i.pollRunId = :pollRunId ORDER BY i.id ASC",
                HrmPollItem.class);
        query.setParameter("pollRunId", pollRunId);
        return query.getResultList();
    }

    /**
     * Returns files that were successfully committed ({@code INGESTED}, {@code DUPLICATE_EXACT}, or
     * {@code ROUTED_EXISTING}) and intentionally remained on the remote server
     * ({@code remoteDeleted = false}). Failed ingestion attempts ({@code STORAGE_FAILED},
     * {@code PERSIST_FAILED}, etc.) and {@code COMMITTED_ACK_FAILED} items are explicitly excluded: the
     * former are fetched again, and of the latter only the deletion is tried again.
     *
     * @return List of the last such item of every file name
     */
    public List<HrmPollItem> findRetainedProcessedFiles() {
        TypedQuery<HrmPollItem> query = entityManager.createQuery(
                "SELECT f FROM HrmPollItem f WHERE f.id IN (SELECT MAX(i.id) FROM HrmPollItem i "
                        + "WHERE i.remoteDeleted = false "
                        + "AND i.remoteFilenameSha256 IS NOT NULL "
                        + "AND i.outcome IN (:committedOutcomes) "
                        + "GROUP BY i.remoteFilenameSha256)",
                HrmPollItem.class);
        query.setParameter("committedOutcomes", List.of(
                HrmPollItem.Outcome.INGESTED.name(),
                HrmPollItem.Outcome.DUPLICATE_EXACT.name(),
                HrmPollItem.Outcome.ROUTED_EXISTING.name()));
        return query.getResultList();
    }

    /**
     * Returns the last result of every file that this result left on the server. A name whose last file was deleted
     * is not listed: a file of that name is another report.
     *
     * @return List of the last item of every such file name
     */
    public List<HrmPollItem> findLastResultsOfFilesLeftOnServer() {
        return entityManager.createQuery(
                "SELECT f FROM HrmPollItem f WHERE f.remoteDeleted = false "
                        + "AND f.id IN (SELECT MAX(i.id) FROM HrmPollItem i GROUP BY i.remoteFilenameSha256)",
                HrmPollItem.class).getResultList();
    }

    /**
     * Whether a run failed to store a file that had caused no trouble up to an earlier run. Counts only files that
     * are fetched again at every poll.
     *
     * @param pollRunId    Long the run
     * @param earlierRunId Long the earlier run; a file that failed in it or before does not count
     * @param times        int  how many times the file must have failed by now
     * @return boolean whether there is such a file
     */
    public boolean hasFileFailingSince(Long pollRunId, Long earlierRunId, int times) {
        return entityManager.createQuery(
                        "SELECT COUNT(i) FROM HrmPollItem i WHERE i.pollRunId = :pollRunId AND " + NEWLY_FAILED // NOSONAR java:S2077 - only fixed texts of this class; every value is bound
                                + " AND (SELECT COUNT(f) FROM HrmPollItem f"
                                + " WHERE f.remoteFilenameSha256 = i.remoteFilenameSha256"
                                + " AND " + notStored("f") + ") >= :times", Long.class)
                .setParameter("pollRunId", pollRunId)
                .setParameter("earlierRunId", earlierRunId)
                .setParameter("times", (long) times)
                .getSingleResult() > 0;
    }

    /**
     * Counts the runs of a period that failed to store a file which had caused no trouble up to an earlier run.
     *
     * @param afterRunId   long the last run before the period
     * @param untilRunId   long the last run of the period
     * @param earlierRunId long the earlier run; a file that failed in it or before does not count
     * @return long number of such runs
     */
    public long countRunsWithNewFailure(long afterRunId, long untilRunId, long earlierRunId) {
        return entityManager.createQuery(
                        "SELECT COUNT(DISTINCT i.pollRunId) FROM HrmPollItem i WHERE i.pollRunId > :afterRunId" // NOSONAR java:S2077 - only fixed texts of this class; every value is bound
                                + " AND i.pollRunId <= :untilRunId AND " + NEWLY_FAILED, Long.class)
                .setParameter("afterRunId", afterRunId)
                .setParameter("untilRunId", untilRunId)
                .setParameter("earlierRunId", earlierRunId)
                .getSingleResult();
    }

    /** Failures that are not blamed on the file itself; those raise an alert of their own. */
    private static String notStored(String item) {
        return ("(%1$s.outcome IN ('STORAGE_FAILED', 'PERSIST_FAILED') AND (%1$s.errorCode IS NULL"
                + " OR %1$s.errorCode NOT IN ('FILE_TOO_LARGE', 'INVALID_FILENAME')))").formatted(item);
    }

    /**
     * Returns files that failed with a terminal non-transient poison outcome ({@code DECRYPT_FAILED},
     * {@code SCHEMA_INVALID}) or terminal size/filename rejection ({@code FILE_TOO_LARGE},
     * {@code INVALID_FILENAME}) while retained on the remote server so subsequent poll cycles
     * quarantine them instead of repeatedly triggering alert storms or starving valid reports.
     * {@link #releaseQuarantinedFiles} ends the quarantine.
     *
     * @return List of the last such item of every file name
     */
    public List<HrmPollItem> findQuarantinedFiles() {
        TypedQuery<HrmPollItem> query = entityManager.createQuery(
                "SELECT f FROM HrmPollItem f WHERE f.id IN (SELECT MAX(i.id) FROM HrmPollItem i "
                        + "WHERE " + QUARANTINED
                        + "GROUP BY i.remoteFilenameSha256)",
                HrmPollItem.class);
        bindQuarantineParameters(query);
        return query.getResultList();
    }

    /**
     * Ends the quarantine of every file, so that the next poll fetches those still on the server. A file
     * that fails again is quarantined again. The failures stay on record: the release is a further
     * {@code RETRY_REQUESTED} row per file, attached to the run of its last failure.
     *
     * @param requestedBy String provider number or system tag for the audit column
     * @param now         Instant time of the request
     * @return int number of files released
     */
    public int releaseQuarantinedFiles(String requestedBy, Instant now) {
        return release("", query -> { }, requestedBy, now);
    }

    /**
     * As {@link #releaseQuarantinedFiles}, but only for files that were larger than the maximum file size.
     *
     * @param requestedBy String provider number or system tag for the audit column
     * @param now         Instant time of the request
     * @return int number of files released
     */
    public int releaseFilesRefusedForSize(String requestedBy, Instant now) {
        return release("AND i.errorCode IN (:sizeErrorCodes) ",
                query -> query.setParameter("sizeErrorCodes", List.of("FILE_TOO_LARGE", "PAYLOAD_TOO_LARGE")),
                requestedBy, now);
    }

    private int release(String condition, Consumer<TypedQuery<?>> binder, String requestedBy, Instant now) {
        TypedQuery<Tuple> query = entityManager.createQuery(
                "SELECT i.remoteFilenameSha256 AS filenameHash, MAX(i.pollRunId) AS lastRunId FROM HrmPollItem i " // NOSONAR java:S2077 - only fixed texts of this class; every value is bound
                        + "WHERE " + QUARANTINED + condition
                        + "GROUP BY i.remoteFilenameSha256",
                Tuple.class);
        bindQuarantineParameters(query);
        binder.accept(query);
        List<Tuple> files = query.getResultList();
        for (Tuple file : files) {
            HrmPollItem release = new HrmPollItem();
            release.setPollRunId(file.get("lastRunId", Long.class));
            release.setRemoteFilenameSha256(file.get("filenameHash", String.class));
            release.setOutcome(HrmPollItem.Outcome.RETRY_REQUESTED.name());
            release.setProcessedAt(now);
            release.setLastUpdateUser(requestedBy);
            release.setLastUpdateDate(now);
            persist(release);
        }
        return files.size();
    }

    private static void bindQuarantineParameters(TypedQuery<?> query) {
        query.setParameter("poisonOutcomes", List.of(
                HrmPollItem.Outcome.DECRYPT_FAILED.name(),
                HrmPollItem.Outcome.SCHEMA_INVALID.name()));
        query.setParameter("poisonErrorCodes", List.of(
                "FILE_TOO_LARGE",
                "INVALID_FILENAME"));
        query.setParameter("laterOutcomes", List.of(
                HrmPollItem.Outcome.RETRY_REQUESTED.name(),
                HrmPollItem.Outcome.INGESTED.name(),
                HrmPollItem.Outcome.DUPLICATE_EXACT.name(),
                HrmPollItem.Outcome.ROUTED_EXISTING.name(),
                HrmPollItem.Outcome.COMMITTED_ACK_FAILED.name()));
    }
}
