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
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for SMART-on-FHIR v2.0 authorization codes, bearer tokens, refresh families,
 * and cross-lifecycle revocations ({@code fhir_smart_authorization}).
 *
 * @since 2026-12-21
 */
public class SmartAuthorizationDao extends AbstractDaoImpl<SmartAuthorization> {

    /** Constructs the DAO bound to {@link SmartAuthorization}. */
    public SmartAuthorizationDao() {
        super(SmartAuthorization.class);
    }

    public Optional<SmartAuthorization> findByGrantId(String grantId) {
        return singleResult("SELECT a FROM SmartAuthorization a WHERE a.grantId = :val", grantId);
    }

    public Optional<SmartAuthorization> findByCodeHash(String codeHash) {
        return singleResult("SELECT a FROM SmartAuthorization a WHERE a.codeHash = :val", codeHash);
    }

    public Optional<SmartAuthorization> findByAccessTokenHash(String accessTokenHash) {
        return singleResult("SELECT a FROM SmartAuthorization a WHERE a.accessTokenHash = :val", accessTokenHash);
    }

    public Optional<SmartAuthorization> findByRefreshTokenHash(String refreshTokenHash) {
        return singleResult("SELECT a FROM SmartAuthorization a WHERE a.refreshTokenHash = :val", refreshTokenHash);
    }

    /**
     * Atomically claims an unconsumed, non-expired authorization code via compare-and-set.
     *
     * @param id  Long row primary key
     * @param now Instant current UTC instant
     * @return int 1 if claimed, 0 if already consumed, revoked, or expired
     */
    public int consumeCodeAtomically(Long id, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.codeConsumedAt = :now, a.lastUpdateDate = :now "
                        + "WHERE a.id = :id AND a.status = :issued AND a.codeConsumedAt IS NULL "
                        + "AND a.codeExpiresAt > :now")
                .setParameter("id", id)
                .setParameter("issued", SmartAuthorization.STATUS_CODE_ISSUED)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Atomically consumes an active refresh token during rotation via compare-and-set.
     *
     * @param id  Long row primary key
     * @param now Instant current UTC instant
     * @return int 1 if consumed for rotation, 0 if already consumed, revoked, or expired
     */
    public int consumeRefreshAtomically(Long id, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.refreshConsumedAt = :now, a.status = :rotated, "
                        + "a.lastUpdateDate = :now "
                        + "WHERE a.id = :id AND a.status = :active AND a.refreshConsumedAt IS NULL "
                        + "AND a.expiresAt > :now")
                .setParameter("id", id)
                .setParameter("active", SmartAuthorization.STATUS_ACTIVE)
                .setParameter("rotated", SmartAuthorization.STATUS_ROTATED)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeByGrantId(String grantId, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.grantId = :grantId AND a.status <> :revoked")
                .setParameter("grantId", grantId)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeByRefreshFamilyId(String refreshFamilyId, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.refreshFamilyId = :familyId AND a.status <> :revoked")
                .setParameter("familyId", refreshFamilyId)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeBySecurityNo(Integer securityNo, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.securityNo = :secNo AND a.status <> :revoked")
                .setParameter("secNo", securityNo)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeByProviderNo(String providerNo, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.providerNo = :providerNo AND a.status <> :revoked")
                .setParameter("providerNo", providerNo)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeByOneIdBrowserGrantId(Long oneIdBrowserGrantId, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.oneIdBrowserGrantId = :grantId AND a.status <> :revoked")
                .setParameter("grantId", oneIdBrowserGrantId)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeAllOneIdBacked(String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE (a.oneIdBrowserGrantId IS NOT NULL OR a.authMethod = :oneIdDirect) "
                        + "AND a.status <> :revoked")
                .setParameter("oneIdDirect",
                        io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeOneIdBackedByProviderNo(String providerNo, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.providerNo = :providerNo "
                        + "AND (a.oneIdBrowserGrantId IS NOT NULL OR a.authMethod = :oneIdDirect) "
                        + "AND a.status <> :revoked")
                .setParameter("providerNo", providerNo)
                .setParameter("oneIdDirect",
                        io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int deleteExpiredBefore(Instant cutoff) {
        return entityManager.createQuery(
                "DELETE FROM SmartAuthorization a WHERE a.expiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }

    private Optional<SmartAuthorization> singleResult(String jpql, String val) {
        if (val == null || val.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<SmartAuthorization> query = entityManager.createQuery(jpql, SmartAuthorization.class);
        query.setParameter("val", val);
        List<SmartAuthorization> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }
}
