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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import java.time.Instant;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Separate Spring-managed {@code REQUIRES_NEW} transaction boundary for security-critical
 * OAuth2 replay revocations and single-use {@code private_key_jwt} {@code jti} recording.
 *
 * <p>Because {@link SmartAuthorizationService#exchangeToken} runs inside an outer
 * {@code @Transactional} boundary and throws unchecked {@code SmartProtocolException} on
 * protocol errors (replay detection, bad PKCE verifier, expired code, etc.), executing replay
 * revocations and {@code jti} consumption in {@link Propagation#REQUIRES_NEW} ensures those
 * persistent security state transitions commit independently and are never rolled back.</p>
 *
 * @since 2026-12-21
 */
public class SmartReplayProtectionService {

    private final SmartAuthorizationDao authorizationDao;
    private final SmartJtiReplayDao jtiReplayDao;

    /**
     * Constructs the independent replay-protection transactional helper.
     *
     * @param authorizationDao SmartAuthorizationDao SMART authorization persistence DAO
     * @param jtiReplayDao     SmartJtiReplayDao client assertion {@code jti} replay DAO
     */
    public SmartReplayProtectionService(
            SmartAuthorizationDao authorizationDao,
            SmartJtiReplayDao jtiReplayDao) {
        this.authorizationDao = authorizationDao;
        this.jtiReplayDao = jtiReplayDao;
    }

    /**
     * Revokes a SMART authorization grant and its entire refresh-token family (if present) in an
     * independent {@code REQUIRES_NEW} transaction so subsequent unchecked exceptions cannot roll
     * back the revocation.
     *
     * @param grantId         String SMART grant identifier
     * @param refreshFamilyId String optional refresh-token family identifier
     * @param reason          String non-PHI revocation reason code
     * @param now             Instant revocation UTC timestamp
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void revokeGrantAndFamily(
            String grantId,
            String refreshFamilyId,
            String reason,
            Instant now) {
        if (authorizationDao == null) {
            return;
        }
        if (grantId != null && !grantId.isBlank()) {
            authorizationDao.revokeByGrantId(grantId, reason, now);
        }
        if (refreshFamilyId != null && !refreshFamilyId.isBlank()) {
            authorizationDao.revokeByRefreshFamilyId(refreshFamilyId, reason, now);
        }
    }

    /**
     * Atomically records a client assertion {@code jti} hash in an independent
     * {@code REQUIRES_NEW} transaction so failed downstream token-exchange checks never un-consume
     * the {@code jti}.
     *
     * @param clientId  String OAuth client identifier
     * @param jtiHash   String SHA-256 hex digest of the {@code jti} claim
     * @param expiresAt Instant assertion expiration timestamp
     * @param now       Instant current UTC timestamp
     * @return boolean {@code true} if the {@code jti} was fresh and recorded, {@code false} on replay
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordJtiIfFresh(
            String clientId,
            String jtiHash,
            Instant expiresAt,
            Instant now) {
        if (jtiReplayDao == null) {
            return false;
        }
        return jtiReplayDao.recordIfFresh(clientId, jtiHash, expiresAt, now);
    }

    /**
     * Atomically consumes an authorization code in an independent {@code REQUIRES_NEW} transaction
     * so the outer token-exchange transaction never holds a row lock on {@code fhir_smart_authorization}
     * if a concurrent race or downstream check subsequently invokes {@link #revokeGrantAndFamily}.
     *
     * @param authorizationId Long SMART authorization row primary key
     * @param now             Instant current UTC timestamp
     * @return int {@code 1} if claimed, {@code 0} if already consumed, revoked, or expired
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int consumeCodeAtomically(Long authorizationId, Instant now) {
        if (authorizationDao == null || authorizationId == null) {
            return 0;
        }
        return authorizationDao.consumeCodeAtomically(authorizationId, now);
    }

    /**
     * Atomically consumes an active refresh token for rotation in an independent
     * {@code REQUIRES_NEW} transaction so the outer token-exchange transaction never holds a row
     * lock on {@code fhir_smart_authorization} if {@link #revokeGrantAndFamily} must run on reuse.
     *
     * @param authorizationId Long SMART authorization row primary key
     * @param now             Instant current UTC timestamp
     * @return int {@code 1} if consumed for rotation, {@code 0} if already rotated, revoked, or expired
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int consumeRefreshAtomically(Long authorizationId, Instant now) {
        if (authorizationDao == null || authorizationId == null) {
            return 0;
        }
        return authorizationDao.consumeRefreshAtomically(authorizationId, now);
    }
}
