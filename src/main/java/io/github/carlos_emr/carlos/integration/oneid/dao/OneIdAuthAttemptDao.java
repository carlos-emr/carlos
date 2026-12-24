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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdAuthAttempt} ({@code oneid_auth_attempt}).
 *
 * @since 2026-12-05
 */
public interface OneIdAuthAttemptDao extends AbstractDao<OneIdAuthAttempt> {

    /**
     * Looks up an authorization attempt by the SHA-256 hash of its {@code state} parameter.
     *
     * @param stateSha256 String lowercase hex SHA-256 of OIDC {@code state}
     * @return Optional&lt;OneIdAuthAttempt&gt; matching attempt if present
     */
    Optional<OneIdAuthAttempt> findByStateSha256(String stateSha256);

    /**
     * Looks up a staged {@code form_post} attempt by the SHA-256 hash of its continuation token.
     *
     * @param continuationTokenSha256 String lowercase hex SHA-256 of continuation token
     * @return Optional&lt;OneIdAuthAttempt&gt; matching attempt if present
     */
    Optional<OneIdAuthAttempt> findByContinuationTokenSha256(String continuationTokenSha256);

    /**
     * Lists the unexpired attempts of one deployment, flow and status, oldest first.
     *
     * @param deploymentId byte[] server-owned deployment id
     * @param flowType     String flow type
     * @param status       String current status
     * @param now          Instant current UTC timestamp
     * @return List&lt;OneIdAuthAttempt&gt; matching attempts, possibly empty
     */
    List<OneIdAuthAttempt> findUnexpired(byte[] deploymentId, String flowType, String status, Instant now);

    /**
     * Reads one attempt and locks its row until the caller's transaction ends.
     *
     * @param id Long attempt primary key
     * @return Optional&lt;OneIdAuthAttempt&gt; the attempt if present
     */
    Optional<OneIdAuthAttempt> findForUpdate(Long id);

    /**
     * Atomically transitions an unexpired attempt from {@code expectedStatus} to {@code nextStatus}.
     *
     * @param id             Long attempt primary key
     * @param expectedStatus String required current status
     * @param nextStatus     String target status
     * @param now            Instant current UTC timestamp
     * @return int {@code 1} if this caller won the atomic claim, {@code 0} otherwise
     */
    int claimAtomically(Long id, String expectedStatus, String nextStatus, Instant now);

    /**
     * Purges expired authorization attempts older than {@code cutoff}.
     *
     * @param cutoff Instant expiration cutoff timestamp
     * @return int number of deleted rows
     */
    int deleteExpiredBefore(Instant cutoff);
}
