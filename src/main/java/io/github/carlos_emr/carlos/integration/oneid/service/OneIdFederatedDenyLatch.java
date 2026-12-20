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
package io.github.carlos_emr.carlos.integration.oneid.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Node-local bounded deny-latch for Ontario ONE ID federated sessions and gateway calls during
 * CDS maintenance/chart holds or transient MariaDB failures (§7.2).
 *
 * <p>When a clinician logs out, unlinks, or has their account revoked while MariaDB writes to
 * {@code oneid_*} are unavailable or blocked by {@code CdsImportMaintenanceService}, latching the
 * grant handle SHA-256 and/or {@code security_no} ensures this JVM immediately denies any further
 * federated requests or gateway calls (even across replicated sessions) while queueing the grant
 * handle for post-maintenance DB reconciliation inside {@link OneIdCleanupScheduler}.</p>
 *
 * @since 2026-12-05
 */
public class OneIdFederatedDenyLatch {

    /** Bounded latch retention matching the 12-hour maximum ONE ID grant lifetime. */
    private static final Duration LATCH_TTL = Duration.ofHours(12);
    private static final long MAX_LATCH_ENTRIES = 10_000L;

    private final Cache<String, Instant> deniedGrantHandles;
    private final Cache<Integer, Long> deniedSecurityMaxGeneration;
    private final Set<String> pendingDbReconciliationHandles = ConcurrentHashMap.newKeySet();
    private final Set<Integer> pendingDbReconciliationSecurityNos = ConcurrentHashMap.newKeySet();

    /** Creates the node-local federated deny-latch. */
    public OneIdFederatedDenyLatch() {
        this.deniedGrantHandles = Caffeine.newBuilder()
                .maximumSize(MAX_LATCH_ENTRIES)
                .expireAfterWrite(LATCH_TTL)
                .build();
        this.deniedSecurityMaxGeneration = Caffeine.newBuilder()
                .maximumSize(MAX_LATCH_ENTRIES)
                .expireAfterWrite(LATCH_TTL)
                .build();
    }

    /**
     * Latches a specific grant handle SHA-256 as denied on this node.
     *
     * @param grantHandleSha256   String 64-hex SHA-256 of the grant handle
     * @param needsReconciliation boolean {@code true} when DB revocation must be reconciled after maintenance
     */
    public void denyGrantHandle(String grantHandleSha256, boolean needsReconciliation) {
        if (grantHandleSha256 == null || grantHandleSha256.isBlank()) {
            return;
        }
        deniedGrantHandles.put(grantHandleSha256, Instant.now());
        if (needsReconciliation && pendingDbReconciliationHandles.size() < MAX_LATCH_ENTRIES) {
            pendingDbReconciliationHandles.add(grantHandleSha256);
        }
    }

    /**
     * Latches all federated grants for {@code securityNo} across all generations (used when exact
     * invalidated generation is unavailable, e.g., during emergency DB outage or hard deletion).
     *
     * @param securityNo          Integer CARLOS {@code security.security_no}
     * @param needsReconciliation boolean {@code true} when DB revocation must be reconciled after maintenance
     */
    public void denySecurityNo(Integer securityNo, boolean needsReconciliation) {
        denySecurityNoUpToGeneration(securityNo, Long.MAX_VALUE, needsReconciliation);
    }

    /**
     * Latches all federated grants for {@code securityNo} whose {@code accountGeneration} is at or
     * below {@code invalidatedAccountGeneration}, allowing fresh post-recovery grants with a
     * strictly higher {@code accountGeneration} to succeed immediately on this node.
     *
     * @param securityNo                   Integer CARLOS {@code security.security_no}
     * @param invalidatedAccountGeneration long maximum {@code account_generation} to deny
     * @param needsReconciliation          boolean {@code true} when DB revocation must be reconciled after maintenance
     */
    public void denySecurityNoUpToGeneration(
            Integer securityNo, long invalidatedAccountGeneration, boolean needsReconciliation) {
        if (securityNo == null) {
            return;
        }
        deniedSecurityMaxGeneration.asMap().merge(securityNo, invalidatedAccountGeneration, Math::max);
        if (needsReconciliation && pendingDbReconciliationSecurityNos.size() < MAX_LATCH_ENTRIES) {
            pendingDbReconciliationSecurityNos.add(securityNo);
        }
    }

    /**
     * Returns whether a grant handle SHA-256 is currently denied on this node.
     *
     * @param grantHandleSha256 String 64-hex SHA-256 of the grant handle
     * @return boolean {@code true} if latched denied
     */
    public boolean isGrantHandleDenied(String grantHandleSha256) {
        return grantHandleSha256 != null && deniedGrantHandles.getIfPresent(grantHandleSha256) != null;
    }

    /**
     * Returns whether a {@code security_no} currently has any deny latch entry on this node.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return boolean {@code true} if latched denied
     */
    public boolean isSecurityNoDenied(Integer securityNo) {
        return securityNo != null && deniedSecurityMaxGeneration.getIfPresent(securityNo) != null;
    }

    /**
     * Returns whether a grant belonging to {@code securityNo} at {@code grantAccountGeneration} is
     * denied by this node's latch (grants minted after epoch advancement with a strictly higher
     * generation are permitted immediately).
     *
     * @param securityNo             Integer CARLOS {@code security.security_no}
     * @param grantAccountGeneration long grant's recorded {@code account_generation}
     * @return boolean {@code true} if denied
     */
    public boolean isSecurityNoDeniedForGeneration(Integer securityNo, long grantAccountGeneration) {
        if (securityNo == null) {
            return false;
        }
        Long maxDeniedGen = deniedSecurityMaxGeneration.getIfPresent(securityNo);
        return maxDeniedGen != null && grantAccountGeneration <= maxDeniedGen;
    }

    /**
     * Snapshots grant handle digests awaiting deferred MariaDB revocation reconciliation.
     *
     * @return List&lt;String&gt; pending grant handle SHA-256 digests
     */
    public List<String> snapshotPendingGrantReconciliations() {
        return new ArrayList<>(pendingDbReconciliationHandles);
    }

    /**
     * Marks a grant handle digest as reconciled in MariaDB (keeping the local deny latch active).
     *
     * @param grantHandleSha256 String reconciled grant handle SHA-256
     */
    public void markGrantReconciled(String grantHandleSha256) {
        if (grantHandleSha256 != null) {
            pendingDbReconciliationHandles.remove(grantHandleSha256);
        }
    }

    /**
     * Snapshots {@code security_no} identifiers awaiting deferred MariaDB revocation reconciliation.
     *
     * @return List&lt;Integer&gt; pending security numbers
     */
    public List<Integer> snapshotPendingSecurityReconciliations() {
        return new ArrayList<>(pendingDbReconciliationSecurityNos);
    }

    /**
     * Marks a {@code security_no} as reconciled in MariaDB.
     *
     * @param securityNo Integer reconciled security number
     */
    public void markSecurityReconciled(Integer securityNo) {
        if (securityNo != null) {
            pendingDbReconciliationSecurityNos.remove(securityNo);
        }
    }

    /**
     * Clears a {@code security_no} deny latch only after an explicit fresh post-recovery authentication
     * (never cleared automatically on broker redirect arrival).
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     */
    public void clearSecurityNoLatch(Integer securityNo) {
        if (securityNo != null) {
            deniedSecurityMaxGeneration.invalidate(securityNo);
            pendingDbReconciliationSecurityNos.remove(securityNo);
        }
    }

    /** Returns total pending deferred reconciliations across grants and accounts. */
    public int pendingReconciliationCount() {
        return pendingDbReconciliationHandles.size() + pendingDbReconciliationSecurityNos.size();
    }

    @Override
    public String toString() {
        return "OneIdFederatedDenyLatch[pendingReconciliations=" + pendingReconciliationCount() + "]";
    }
}
