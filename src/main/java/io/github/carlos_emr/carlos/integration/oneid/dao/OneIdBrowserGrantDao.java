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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdBrowserGrant} ({@code oneid_browser_grant}).
 *
 * @since 2026-12-05
 */
public interface OneIdBrowserGrantDao extends AbstractDao<OneIdBrowserGrant> {

    /**
     * Looks up a browser grant by the SHA-256 hash of its grant handle.
     *
     * @param grantHandleSha256 String lowercase hex SHA-256 grant handle hash
     * @return Optional&lt;OneIdBrowserGrant&gt; matching grant if present
     */
    Optional<OneIdBrowserGrant> findByGrantHandleSha256(String grantHandleSha256);

    /**
     * Finds all currently active grants for a {@code security_no}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return List&lt;OneIdBrowserGrant&gt; active grants
     */
    List<OneIdBrowserGrant> findActiveBySecurityNo(Integer securityNo);

    /**
     * Finds the grants of a byte-exact broker session id ({@code sid}) that have not ended: the
     * {@code ACTIVE} ones and every pending one. A sign-in that still waits for the local proof,
     * the UAO or the facility becomes a session without a new sign-in at ONE ID, so a logout
     * notice has to end it too.
     *
     * @param deploymentId   byte[] UTF-8 deployment id
     * @param brokerSidExact byte[] UTF-8 broker {@code sid}
     * @return List&lt;OneIdBrowserGrant&gt; matching grants that are neither revoked nor disconnected
     */
    List<OneIdBrowserGrant> findActiveByBrokerSid(byte[] deploymentId, byte[] brokerSidExact);

    /**
     * Finds the grants of a byte-exact ONE ID identity that have not ended, pending ones included
     * (see {@link #findActiveByBrokerSid}).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param issuerExact  byte[] UTF-8 issuer URI
     * @param subjectExact byte[] UTF-8 subject id
     * @return List&lt;OneIdBrowserGrant&gt; matching grants that are neither revoked nor disconnected
     */
    List<OneIdBrowserGrant> findActiveByIdentity(
            byte[] deploymentId, byte[] issuerExact, byte[] subjectExact);

    /**
     * Revokes all non-revoked grants (including {@code ACTIVE}, {@code PENDING_FACILITY},
     * {@code PENDING_UAO}, and {@code PENDING_PROOF}) for {@code securityNo} and wipes their
     * encrypted access tokens.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param now        Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeActiveBySecurityNo(Integer securityNo, Instant now);

    /**
     * Revokes all non-revoked grants for {@code securityNo} strictly within {@code deploymentId}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer CARLOS {@code security.security_no}
     * @param now          Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo, Instant now);

    /**
     * Revokes all non-revoked grants for {@code securityNo} strictly within {@code deploymentId}, except one.
     *
     * @param deploymentId          byte[] UTF-8 deployment id
     * @param securityNo            Integer CARLOS {@code security.security_no}
     * @param keptGrantHandleSha256 String SHA-256 of the handle of the grant that stays as it is
     * @param now                   Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeOthersByDeploymentAndSecurityNo(
            byte[] deploymentId, Integer securityNo, String keptGrantHandleSha256, Instant now);

    /**
     * Moves an {@code ACTIVE} grant of {@code securityNo} from one account generation to a later one, so
     * that it outlives the invalidation of the generation it belongs to. A grant that ended meanwhile, or
     * that belongs to another login, deployment or generation, is left alone.
     *
     * @param deploymentId      byte[] UTF-8 deployment id
     * @param securityNo        Integer CARLOS {@code security.security_no} the grant must belong to
     * @param grantHandleSha256 String SHA-256 of the grant's handle
     * @param fromGeneration    long account generation the grant must have
     * @param toGeneration      long account generation it gets
     * @param now               Instant update timestamp
     * @return int {@code 1} if moved, {@code 0} otherwise
     */
    int moveActiveGrantToAccountGeneration(byte[] deploymentId, Integer securityNo, String grantHandleSha256,
            long fromGeneration, long toGeneration, Instant now);

    /**
     * Revokes all non-revoked grants for a deployment (e.g., on profile rotation or mode disablement).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param now          Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeAllNonRevokedByDeployment(byte[] deploymentId, Instant now);

    /**
     * Revokes all non-revoked grants of a specific {@code flowMode} within {@code deploymentId}
     * (e.g., revoking only {@code STEP_UP_SUPPLEMENT} grants when step-up mode is turned off while
     * leaving {@code DIRECT_LOGIN} grants active).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param flowMode     String grant flow mode ({@code DIRECT_LOGIN} or {@code STEP_UP_SUPPLEMENT})
     * @param now          Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeAllNonRevokedByDeploymentAndFlowMode(byte[] deploymentId, String flowMode, Instant now);

    /**
     * Revokes the non-revoked grants of one provider that are bound to an organisation the
     * provider's assignment to has just been deactivated, within {@code deploymentId}.
     *
     * <p>Only that provider's grants are touched: an assignment is one provider's, and other
     * providers who still hold the same organisation keep their sessions.</p>
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param providerNo   String the provider whose assignment was deactivated
     * @param uaoUpi       String the organisation of the deactivated assignment, as the row stores it
     * @param now          Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeByDeploymentProviderAndUao(byte[] deploymentId, String providerNo, String uaoUpi, Instant now);

    /**
     * Atomically advances {@code idle_expires_at} ONLY if the grant is still {@code ACTIVE} and the
     * proposed deadline strictly exceeds the stored deadline (never overwriting concurrent revocation
     * or shortening idle time).
     *
     * @param grantId          Long grant primary key
     * @param newIdleExpiresAt Instant proposed extended idle deadline
     * @param now              Instant update timestamp
     * @return int {@code 1} if updated, {@code 0} otherwise
     */
    int advanceIdleExpiryIfActive(Long grantId, Instant newIdleExpiresAt, Instant now);

    /**
     * Atomically promotes a {@code PENDING_FACILITY} grant to {@code ACTIVE} ONLY while still
     * {@code PENDING_FACILITY} and unexpired across idle, absolute, and broker deadlines.
     *
     * <p>The facility is not stored on the grant, which has no column for it: it stays in the
     * HTTP session, and the caller records it in the audit row.</p>
     *
     * @param grantId    Long grant primary key
     * @param facilityId int confirmed CARLOS facility id; not written to the grant
     * @param now        Instant current UTC timestamp
     * @return int {@code 1} if promoted, {@code 0} if already revoked/expired/active
     */
    int promotePendingFacilityIfValid(Long grantId, int facilityId, Instant now);

    /**
     * Atomically revokes a staged {@code PENDING_FACILITY} grant on facility-selection failure
     * without affecting an already-{@code ACTIVE} grant.
     *
     * @param grantId Long grant primary key
     * @param now     Instant revocation timestamp
     * @return int {@code 1} if revoked, {@code 0} otherwise
     */
    int revokePendingFacilityGrant(Long grantId, Instant now);

    /**
     * Atomically transitions a grant from {@code expectedStatus} to {@code newStatus} without
     * overwriting concurrent revocations or double-activating staged grants.
     *
     * @param grantId        Long grant primary key
     * @param expectedStatus String required current status
     * @param newStatus      String target status
     * @param now            Instant update timestamp
     * @return int {@code 1} if transitioned, {@code 0} otherwise
     */
    int transitionStatusConditionally(Long grantId, String expectedStatus, String newStatus, Instant now);

    /**
     * Clears the sealed access token, its expiry and the sealed launch context that belongs to
     * it ({@code encrypted_access_token}, {@code access_token_expires_at},
     * {@code encrypted_launch_context}) on HTTP 401, and nothing else, so a concurrent status
     * change such as a logout revocation is not overwritten.
     *
     * @param grantId Long grant primary key
     * @param now     Instant update timestamp
     * @return int {@code 1} if updated, {@code 0} otherwise
     */
    int clearGatewayAccessTokenOn401(Long grantId, Instant now);

    /**
     * Clears encrypted access tokens on all grants for a deployment (e.g., when gateway is disabled).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param now          Instant update timestamp
     * @return int number of updated grants
     */
    int clearAccessTokensByDeployment(byte[] deploymentId, Instant now);

    /**
     * Purges expired non-active grants whose {@code absolute_expires_at} is earlier than {@code cutoff}.
     *
     * @param cutoff Instant expiration cutoff
     * @return int number of deleted rows
     */
    int deleteExpiredBefore(Instant cutoff);
}
