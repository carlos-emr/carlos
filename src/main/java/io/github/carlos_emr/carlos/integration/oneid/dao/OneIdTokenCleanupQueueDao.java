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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdTokenCleanupQueue} ({@code oneid_token_cleanup_queue}).
 *
 * @since 2026-12-05
 */
public interface OneIdTokenCleanupQueueDao extends AbstractDao<OneIdTokenCleanupQueue> {

    /**
     * Looks up the cleanup queue record associated with a browser grant.
     *
     * @param grantId Long browser grant id
     * @return Optional&lt;OneIdTokenCleanupQueue&gt; matching row if present
     */
    Optional<OneIdTokenCleanupQueue> findByGrantId(Long grantId);

    /**
     * Finds cleanup rows due for access-token or refresh-token RFC 7009 revocation retry.
     *
     * @param now   Instant current UTC timestamp
     * @param limit int maximum rows to return
     * @return List&lt;OneIdTokenCleanupQueue&gt; due rows ordered by retry timestamp
     */
    List<OneIdTokenCleanupQueue> findDueForRevocation(Instant now, int limit);

    /**
     * Transitions {@code HELD_BY_ACTIVE_GRANT} access tokens to {@code PENDING_REVOKE} for a grant.
     *
     * @param grantId Long browser grant id
     * @param now     Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingByGrantId(Long grantId, Instant now);

    /**
     * Transitions all {@code HELD_BY_ACTIVE_GRANT} access tokens for a {@code security_no} to {@code PENDING_REVOKE}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param now        Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingBySecurityNo(Integer securityNo, Instant now);

    /**
     * Transitions all {@code HELD_BY_ACTIVE_GRANT} access tokens for a {@code security_no} within
     * {@code deploymentId} to {@code PENDING_REVOKE}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer CARLOS {@code security.security_no}
     * @param now          Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo, Instant now);

    /**
     * Transitions to {@code PENDING_REVOKE} the {@code HELD_BY_ACTIVE_GRANT} access tokens of one
     * provider's revoked grants for one organisation. Call it after
     * {@link OneIdBrowserGrantDao#revokeByDeploymentProviderAndUao}: it selects the grants by
     * the same three values and by their revoked status, so the tokens of other providers, and
     * of this provider's grants for other organisations, are left alone.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param providerNo   String CARLOS {@code provider_no} the grants belong to
     * @param uaoUpi       String the organisation selected on the grants, as stored
     * @param now          Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingByRevokedProviderAndUao(
            byte[] deploymentId, String providerNo, String uaoUpi, Instant now);

    /**
     * Transitions all {@code HELD_BY_ACTIVE_GRANT} access tokens for a deployment to {@code PENDING_REVOKE}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param now          Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingByDeployment(byte[] deploymentId, Instant now);

    /**
     * Transitions {@code HELD_BY_ACTIVE_GRANT} access tokens belonging to grants of {@code flowMode}
     * within {@code deploymentId} to {@code PENDING_REVOKE}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param flowMode     String grant flow mode ({@code DIRECT_LOGIN} or {@code STEP_UP_SUPPLEMENT})
     * @param now          Instant transition timestamp
     * @return int number of updated rows
     */
    int transitionHeldToPendingByDeploymentAndFlowMode(byte[] deploymentId, String flowMode, Instant now);

    /**
     * Transitions to {@code PENDING_REVOKE} the {@code HELD_BY_ACTIVE_GRANT} access tokens whose
     * grant has ended without a logout or disconnect: it passed its idle, absolute or broker limit,
     * was revoked, or is no longer stored. Oldest rows first.
     *
     * @param now   Instant transition timestamp; a grant whose limit is this instant has ended
     * @param limit int the most rows to change in one call
     * @return int number of updated rows
     */
    int transitionHeldToPendingByEndedGrant(Instant now, int limit);

    /**
     * Erases the encrypted access, refresh and ID tokens of rows that need no more revocation and
     * whose {@code retain_until} is before {@code cutoff}. The rows stay, with their statuses: an
     * {@code EXHAUSTED} row still tells the operator that a revocation failed. A row that still
     * waits for a revocation or for the end of its grant keeps its tokens. Oldest rows first.
     *
     * @param cutoff    Instant so long after {@code retain_until} that no token can be valid any more
     * @param updatedAt Instant update timestamp
     * @param limit     int the most rows to change in one call
     * @return int number of updated rows
     */
    int eraseTokensRetainedBefore(Instant cutoff, Instant updatedAt, int limit);

    /**
     * Atomically updates ONLY {@code access_token_status} (plus attempt/retry metadata) while still
     * in {@code expectedStatus}, preventing background cleanup from overwriting a concurrent
     * {@code HELD_BY_ACTIVE_GRANT -> PENDING_REVOKE} transition. The encrypted access token is
     * erased with the change to {@code ACKNOWLEDGED} or {@code NONE}.
     *
     * @param id             Long cleanup row id
     * @param expectedStatus String required current {@code access_token_status}
     * @param newStatus      String new {@code access_token_status}
     * @param attemptCount   int updated attempt counter
     * @param nextRetryAt    Instant next retry timestamp (nullable)
     * @param updatedAt      Instant update timestamp
     * @return int {@code 1} if updated, {@code 0} otherwise
     */
    int updateAccessTokenOutcomeConditionally(
            Long id, String expectedStatus, String newStatus, int attemptCount, Instant nextRetryAt, Instant updatedAt);

    /**
     * Atomically updates ONLY {@code refresh_token_status} (plus attempt/retry metadata) while still
     * in {@code expectedStatus}, leaving {@code access_token_status} untouched.
     *
     * @param id             Long cleanup row id
     * @param expectedStatus String required current {@code refresh_token_status}
     * @param newStatus      String new {@code refresh_token_status}
     * @param attemptCount   int updated attempt counter
     * @param nextRetryAt    Instant next retry timestamp (nullable)
     * @param updatedAt      Instant update timestamp
     * @return int {@code 1} if updated, {@code 0} otherwise
     */
    int updateRefreshTokenOutcomeConditionally(
            Long id, String expectedStatus, String newStatus, int attemptCount, Instant nextRetryAt, Instant updatedAt);

    /**
     * Counts rows currently pending revocation (for admin health metrics).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @return long count of rows with pending access or refresh token revocation
     */
    long countPendingRevocations(byte[] deploymentId);

    /**
     * Purges rows whose {@code retain_until} has passed and all revocations are acknowledged or
     * absent (never purging {@code PENDING_REVOKE}, {@code HELD_BY_ACTIVE_GRANT}, or {@code EXHAUSTED}).
     *
     * @param cutoff Instant retention cutoff timestamp
     * @return int number of deleted rows
     */
    int deleteCompletedRetainedBefore(Instant cutoff);
}
