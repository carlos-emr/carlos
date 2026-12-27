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
import jakarta.persistence.LockModeType;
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
     * Atomically transitions a claimed authorization code row from {@code CODE_ISSUED} to
     * {@code ACTIVE} with its newly minted access/refresh token hashes, failing closed (returning 0)
     * if a concurrent revocation flipped {@code status} to {@code REVOKED}.
     *
     * @param id               Long row primary key
     * @param accessTokenHash  String SHA-256 hex digest of minted access token
     * @param accessExpiresAt  Instant access token expiration
     * @param refreshTokenHash String optional SHA-256 hex digest of minted refresh token
     * @param refreshFamilyId  String optional refresh family id
     * @param grantExpiresAt   Instant overall grant expiration
     * @param now              Instant current UTC instant
     * @return int 1 if activated, 0 if concurrently revoked or already activated
     */
    public int activateConsumedCodeAtomically(
            Long id,
            String accessTokenHash,
            Instant accessExpiresAt,
            String refreshTokenHash,
            String refreshFamilyId,
            Instant grantExpiresAt,
            Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.accessTokenHash = :accessHash, "
                        + "a.accessExpiresAt = :accessExp, a.refreshTokenHash = :refreshHash, "
                        + "a.refreshFamilyId = :familyId, a.status = :active, "
                        + "a.expiresAt = :grantExp, a.lastUpdateDate = :now "
                        + "WHERE a.id = :id AND a.status = :issued AND a.codeConsumedAt IS NOT NULL")
                .setParameter("id", id)
                .setParameter("issued", SmartAuthorization.STATUS_CODE_ISSUED)
                .setParameter("active", SmartAuthorization.STATUS_ACTIVE)
                .setParameter("accessHash", accessTokenHash)
                .setParameter("accessExp", accessExpiresAt)
                .setParameter("refreshHash", refreshTokenHash)
                .setParameter("familyId", refreshFamilyId)
                .setParameter("grantExp", grantExpiresAt)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Revokes what an application holds now: its authorization codes and the grants it can still use. The
     * refresh tokens it has used up are left out, so that the number counts connections.
     *
     * @param clientId String registered client identifier
     * @param reason   String bounded reason code
     * @param now      Instant current UTC instant
     * @return int number of revoked rows
     */
    public int revokeByClientId(String clientId, String reason, Instant now) {
        if (clientId == null || clientId.isBlank()) {
            return 0;
        }
        // Acquire row locks before filtering exact-case clientId in Java (utf8mb4_general_ci ignores case)
        // so concurrent refresh-token exchanges commit before the candidate set is finalized.
        List<SmartAuthorization> matched = entityManager.createQuery(
                "SELECT a FROM SmartAuthorization a "
                        + "WHERE a.clientId = :clientId AND a.status IN (:issued, :active) "
                        + "ORDER BY a.id ASC",
                SmartAuthorization.class)
                .setParameter("clientId", clientId)
                .setParameter("issued", SmartAuthorization.STATUS_CODE_ISSUED)
                .setParameter("active", SmartAuthorization.STATUS_ACTIVE)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .stream()
                .filter(a -> clientId.equals(a.getClientId()))
                .toList();
        if (matched.isEmpty()) {
            return 0;
        }
        List<Long> ids = matched.stream().map(SmartAuthorization::getId).toList();
        int updated = entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.id IN :ids AND a.status IN (:issued, :active)")
                .setParameter("ids", ids)
                .setParameter("issued", SmartAuthorization.STATUS_CODE_ISSUED)
                .setParameter("active", SmartAuthorization.STATUS_ACTIVE)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
        matched.forEach(entityManager::detach);
        return updated;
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

    /**
     * Atomically verifies via a locking InnoDB current-read ({@code SELECT ... FOR UPDATE}) that a
     * rotated refresh parent row was not concurrently flipped to {@code REVOKED} by an overlapping
     * revocation transaction, bypassing Hibernate L1 cache, MariaDB {@code REPEATABLE READ}
     * snapshots, and {@code useAffectedRows=true} sensitivities.
     *
     * @param id  Long parent refresh row primary key
     * @param now Instant current UTC instant (retained for signature compatibility)
     * @return int 1 if parent is still {@code ROTATED}, 0 if concurrently revoked
     */
    public int confirmRotatedNotRevokedAtomically(Long id, Instant now) {
        List<Long> rows = entityManager.createQuery(
                "SELECT a.id FROM SmartAuthorization a WHERE a.id = :id AND a.status = :rotated",
                Long.class)
                .setParameter("id", id)
                .setParameter("rotated", SmartAuthorization.STATUS_ROTATED)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        return rows.isEmpty() ? 0 : 1;
    }

    /**
     * Flushes pending entity inserts/updates to the database inside the current transaction so
     * subsequent locking queries serialize in ascending index order.
     */
    public void flush() {
        entityManager.flush();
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

    /**
     * Revokes active session-bound (non-{@code offline_access}) SMART grants owned by the departing session
     * on explicit CARLOS logout or session expiration while preserving explicitly consented
     * {@code offline_access} grants.
     *
     * @param grantIds opaque IDs issued in this session
     * @param reason     String non-PHI revocation reason token
     * @param now        Instant current UTC instant
     * @return int number of revoked rows
     */
    public int revokeNonOfflineByGrantIds(List<String> grantIds, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.grantId IN (:grantIds) AND a.status <> :revoked "
                        + "AND a.refreshTokenHash IS NULL AND a.refreshFamilyId IS NULL")
                .setParameter("grantIds", grantIds)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Revokes all active or issued SMART grants bound to a specific patient {@code demographic_no}.
     *
     * @param demographicNo Integer target patient demographic number
     * @param reason        String non-PHI revocation reason token
     * @param now           Instant current UTC instant
     * @return int number of revoked rows
     */
    public int revokeByDemographicNo(Integer demographicNo, String reason, Instant now) {
        if (demographicNo == null || demographicNo <= 0) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.demographicNo = :demoNo AND a.status <> :revoked")
                .setParameter("demoNo", demographicNo)
                .setParameter("revoked", SmartAuthorization.STATUS_REVOKED)
                .setParameter("reason", reason)
                .setParameter("now", now)
                .executeUpdate();
    }

    public int revokeByProviderNo(String providerNo, String reason, Instant now) {
        return providerNo == null ? 0 : revokeByProviderNos(List.of(providerNo), reason, now);
    }

    /** Revokes outstanding grants for one batch of providers, preserving earlier revocation records. */
    public int revokeByProviderNos(List<String> providerNos, String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.providerNo IN (:providerNos) AND a.status <> :revoked")
                .setParameter("providerNos", providerNos)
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

    public int revokeAll(String reason, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartAuthorization a SET a.status = :revoked, a.revokedAt = :now, "
                        + "a.revocationReason = :reason, a.lastUpdateDate = :now "
                        + "WHERE a.status <> :revoked")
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

    /**
     * Deletes at most {@code batchSize} expired SMART authorization rows to prevent InnoDB
     * next-key lock contention with live token issuance and revocation transactions.
     *
     * @param cutoff    Instant exclusive expiry threshold
     * @param batchSize int maximum rows to delete in this batch
     * @return int number of deleted rows
     */
    public int deleteExpiredBeforeBatch(Instant cutoff, int batchSize) {
        if (batchSize <= 0) {
            return 0;
        }
        List<Long> ids = entityManager.createQuery(
                "SELECT a.id FROM SmartAuthorization a WHERE a.expiresAt < :cutoff ORDER BY a.expiresAt ASC, a.id ASC",
                Long.class)
                .setParameter("cutoff", cutoff)
                .setMaxResults(batchSize)
                .getResultList();
        if (ids.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM SmartAuthorization a WHERE a.id IN (:ids)")
                .setParameter("ids", ids)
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
