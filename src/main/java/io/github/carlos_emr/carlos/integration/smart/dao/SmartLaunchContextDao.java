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
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for short-lived EHR launch context handles ({@code fhir_smart_launch_context}).
 *
 * @since 2026-12-21
 */
public class SmartLaunchContextDao extends AbstractDaoImpl<SmartLaunchContext> {

    /** Constructs the DAO bound to {@link SmartLaunchContext}. */
    public SmartLaunchContextDao() {
        super(SmartLaunchContext.class);
    }

    /**
     * Looks up a launch context by the SHA-256 hex digest of its opaque handle.
     *
     * @param launchTokenHash String 64-char hex SHA-256 digest
     * @return Optional&lt;SmartLaunchContext&gt; matching row if found
     */
    public Optional<SmartLaunchContext> findByLaunchTokenHash(String launchTokenHash) {
        if (launchTokenHash == null || launchTokenHash.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<SmartLaunchContext> query = entityManager.createQuery(
                "SELECT l FROM SmartLaunchContext l WHERE l.launchTokenHash = :hash", SmartLaunchContext.class);
        query.setParameter("hash", launchTokenHash);
        List<SmartLaunchContext> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Atomically marks an unexpired, unconsumed launch handle as consumed.
     *
     * @param id  Long launch context row id
     * @param now Instant current UTC instant
     * @return int 1 if consumed by this caller, 0 if already consumed or expired
     */
    public int consumeAtomically(Long id, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.id = :id AND l.consumedAt IS NULL AND l.expiresAt > :now")
                .setParameter("id", id)
                .setParameter("now", now)
                .executeUpdate();
    }

    /** Withdraws only the unconsumed launches issued in the departing session. */
    public int invalidateByTokenHashes(List<String> hashes, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.launchTokenHash IN (:hashes) AND l.consumedAt IS NULL")
                .setParameter("hashes", hashes)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed launch contexts for a {@code security_no}.
     *
     * @param securityNo Integer target security account id
     * @param now        Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateBySecurityNo(Integer securityNo, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.securityNo = :secNo AND l.consumedAt IS NULL")
                .setParameter("secNo", securityNo)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed launch contexts for a {@code provider_no}.
     *
     * @param providerNo String target CARLOS provider number
     * @param now        Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateByProviderNo(String providerNo, Instant now) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        return invalidateByProviderNos(List.of(providerNo.trim()), now);
    }

    /** Invalidates only unconsumed launches for one batch of providers. */
    public int invalidateByProviderNos(List<String> providerNos, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.providerNo IN (:providerNos) AND l.consumedAt IS NULL")
                .setParameter("providerNos", providerNos)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed launch contexts bound to a Direct ONE ID browser grant id.
     *
     * @param oneIdBrowserGrantId Long ONE ID browser grant id
     * @param now                 Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateByOneIdBrowserGrantId(Long oneIdBrowserGrantId, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.oneIdBrowserGrantId = :grantId AND l.consumedAt IS NULL")
                .setParameter("grantId", oneIdBrowserGrantId)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed launch contexts explicitly bound to a target OAuth2 {@code client_id}.
     *
     * @param clientId String OAuth2 client identifier
     * @param now      Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateByClientId(String clientId, Instant now) {
        if (clientId == null || clientId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.clientId = :clientId AND l.consumedAt IS NULL")
                .setParameter("clientId", clientId.trim())
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed launch contexts bound to a target patient {@code demographic_no}.
     *
     * @param demographicNo Integer target patient demographic number
     * @param now           Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateByDemographicNo(Integer demographicNo, Instant now) {
        if (demographicNo == null || demographicNo <= 0) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.demographicNo = :demoNo AND l.consumedAt IS NULL")
                .setParameter("demoNo", demographicNo)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates all unconsumed launch contexts across the deployment.
     *
     * @param now Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateAll(Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.consumedAt IS NULL")
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates all unconsumed ONE ID-backed launch contexts across the deployment.
     *
     * @param now Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateAllOneIdBacked(Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE (l.oneIdBrowserGrantId IS NOT NULL OR l.authMethod = :directMethod) "
                        + "AND l.consumedAt IS NULL")
                .setParameter("directMethod", SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Invalidates unconsumed ONE ID-backed launch contexts for a specific provider.
     *
     * @param providerNo String target CARLOS provider number
     * @param now        Instant current UTC instant
     * @return int number of invalidated rows
     */
    public int invalidateOneIdBackedByProviderNo(String providerNo, Instant now) {
        if (providerNo == null || providerNo.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE SmartLaunchContext l SET l.consumedAt = :now, l.lastUpdateDate = :now "
                        + "WHERE l.providerNo = :providerNo "
                        + "AND (l.oneIdBrowserGrantId IS NOT NULL OR l.authMethod = :directMethod) "
                        + "AND l.consumedAt IS NULL")
                .setParameter("providerNo", providerNo.trim())
                .setParameter("directMethod", SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Purges expired launch contexts older than {@code cutoff}.
     *
     * @param cutoff Instant expiry cutoff
     * @return int deleted row count
     */
    public int deleteExpiredBefore(Instant cutoff) {
        return entityManager.createQuery(
                "DELETE FROM SmartLaunchContext l WHERE l.expiresAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .executeUpdate();
    }

    /**
     * Deletes at most {@code batchSize} expired launch contexts older than {@code cutoff}.
     *
     * @param cutoff    Instant exclusive expiry cutoff
     * @param batchSize int maximum rows to delete in this batch
     * @return int deleted row count
     */
    public int deleteExpiredBeforeBatch(Instant cutoff, int batchSize) {
        if (batchSize <= 0) {
            return 0;
        }
        List<Long> ids = entityManager.createQuery(
                "SELECT l.id FROM SmartLaunchContext l WHERE l.expiresAt < :cutoff ORDER BY l.expiresAt ASC, l.id ASC",
                Long.class)
                .setParameter("cutoff", cutoff)
                .setMaxResults(batchSize)
                .getResultList();
        if (ids.isEmpty()) {
            return 0;
        }
        return entityManager.createQuery("DELETE FROM SmartLaunchContext l WHERE l.id IN (:ids)")
                .setParameter("ids", ids)
                .executeUpdate();
    }
}
