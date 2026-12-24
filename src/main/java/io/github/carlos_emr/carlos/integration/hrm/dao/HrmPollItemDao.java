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

/**
 * Persistence DAO for {@link HrmPollItem} per-file audit rows ({@code hrm_poll_item}).
 *
 * @since 2026-12-20
 */
public class HrmPollItemDao extends AbstractDaoImpl<HrmPollItem> {

    /** Failures blamed on the file itself, unless a retry was requested after them. */
    private static final String QUARANTINED =
            "i.remoteDeleted = false "
                    + "AND i.remoteFilenameSha256 IS NOT NULL "
                    + "AND (i.outcome IN (:poisonOutcomes) OR i.errorCode IN (:poisonErrorCodes)) "
                    + "AND NOT EXISTS (SELECT r.id FROM HrmPollItem r "
                    + "WHERE r.remoteFilenameSha256 = i.remoteFilenameSha256 "
                    + "AND r.outcome = :retryRequested AND r.id > i.id) ";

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
     * Returns SHA-256 hashes of remote filenames that were successfully committed
     * ({@code INGESTED}, {@code DUPLICATE_EXACT}, or {@code ROUTED_EXISTING}) and intentionally
     * remained on the remote server ({@code remoteDeleted = false}), bounded by {@code maxCount}.
     * Failed ingestion attempts ({@code STORAGE_FAILED}, {@code PERSIST_FAILED}, etc.) and
     * {@code COMMITTED_ACK_FAILED} items are explicitly excluded so retries remain intact.
     *
     * @param maxCount int maximum number of distinct filename hashes to return
     * @return List of lowercase hex SHA-256 filename hashes
     */
    public List<String> findRetainedProcessedFilenameHashes(int maxCount) {
        TypedQuery<String> query = entityManager.createQuery(
                "SELECT i.remoteFilenameSha256 FROM HrmPollItem i "
                        + "WHERE i.remoteDeleted = false "
                        + "AND i.remoteFilenameSha256 IS NOT NULL "
                        + "AND i.outcome IN (:committedOutcomes) "
                        + "GROUP BY i.remoteFilenameSha256 "
                        + "ORDER BY MAX(i.id) DESC",
                String.class);
        query.setParameter("committedOutcomes", List.of(
                HrmPollItem.Outcome.INGESTED.name(),
                HrmPollItem.Outcome.DUPLICATE_EXACT.name(),
                HrmPollItem.Outcome.ROUTED_EXISTING.name()));
        if (maxCount > 0) {
            query.setMaxResults(maxCount);
        }
        return query.getResultList();
    }

    /**
     * Returns SHA-256 hashes of remote filenames that failed with a terminal non-transient poison
     * outcome ({@code DECRYPT_FAILED}, {@code SCHEMA_INVALID}) or terminal size/filename rejection
     * ({@code FILE_TOO_LARGE}, {@code INVALID_FILENAME}) while retained on the remote server so
     * subsequent poll cycles quarantine them instead of repeatedly triggering alert storms or
     * starving valid reports. {@link #releaseQuarantinedFiles} ends the quarantine.
     *
     * @param maxCount int maximum number of hashes to return ({@code <= 0} returns all)
     * @return List of lowercase hex SHA-256 filename hashes ordered most-recently-seen first
     */
    public List<String> findQuarantinedPoisonFilenameHashes(int maxCount) {
        TypedQuery<String> query = entityManager.createQuery(
                "SELECT i.remoteFilenameSha256 FROM HrmPollItem i "
                        + "WHERE " + QUARANTINED
                        + "GROUP BY i.remoteFilenameSha256 "
                        + "ORDER BY MAX(i.id) DESC",
                String.class);
        bindQuarantineParameters(query);
        if (maxCount > 0) {
            query.setMaxResults(maxCount);
        }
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
        TypedQuery<Tuple> query = entityManager.createQuery(
                "SELECT i.remoteFilenameSha256 AS filenameHash, MAX(i.pollRunId) AS lastRunId FROM HrmPollItem i "
                        + "WHERE " + QUARANTINED
                        + "GROUP BY i.remoteFilenameSha256",
                Tuple.class);
        bindQuarantineParameters(query);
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
        query.setParameter("retryRequested", HrmPollItem.Outcome.RETRY_REQUESTED.name());
    }
}
