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
package io.github.carlos_emr.carlos.integration.olis.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollLock;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Persistence DAO for cluster-safe distributed lease locks in {@code olis_poll_lock}.
 *
 * @since 2026-12-20
 */
public class OlisPollLockDao extends AbstractDaoImpl<OlisPollLock> {

    /**
     * Leaves room for a routine NTP backward correction of the clock while a poll is running
     * without stealing an active lease, while still reclaiming leases stranded far in the future.
     */
    private static final Duration CLOCK_CORRECTION = Duration.ofHours(1);

    /** Constructs the DAO bound to {@link OlisPollLock}. */
    public OlisPollLockDao() {
        super(OlisPollLock.class);
    }

    /**
     * Finds the lock record by name.
     *
     * @param lockName String lock identifier
     * @return Optional containing {@link OlisPollLock} if present
     */
    public Optional<OlisPollLock> findLock(String lockName) {
        if (lockName == null || lockName.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(OlisPollLock.class, lockName));
    }

    /**
     * Atomically attempts to acquire a time-bounded lease lock for {@code ownerNode}.
     *
     * <p>Succeeds when no lock row exists, when {@code owner_node} is blank, when the prior lease
     * has expired ({@code expires_at <= now}), or when its expiry lies further ahead than any live
     * lease plus {@link #CLOCK_CORRECTION} (indicating a lease stranded by a clock jump).</p>
     *
     * @param lockName      String lock name (e.g. {@link OlisPollLock#DEFAULT_LOCK_NAME})
     * @param ownerNode     String per-run lease token acquiring the lock
     * @param now           Instant current UTC timestamp
     * @param leaseDuration Duration positive lease TTL
     * @param auditUser     String audit user identifier
     * @return boolean {@code true} iff the lease was acquired
     */
    public boolean tryAcquireLease(
            String lockName,
            String ownerNode,
            Instant now,
            Duration leaseDuration,
            String auditUser) {
        if (lockName == null || lockName.isBlank()
                || ownerNode == null || ownerNode.isBlank()
                || now == null
                || leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            return false;
        }
        Instant expiresAt = now.plus(leaseDuration);
        OlisPollLock lock = entityManager.find(OlisPollLock.class, lockName, LockModeType.PESSIMISTIC_WRITE);
        if (lock == null) {
            OlisPollLock created = new OlisPollLock();
            created.setLockName(lockName);
            created.setOwnerNode(ownerNode);
            created.setAcquiredAt(now);
            created.setExpiresAt(expiresAt);
            created.setLastUpdateUser(auditUser);
            created.setLastUpdateDate(now);
            entityManager.persist(created);
            entityManager.flush();
            return true;
        }

        boolean unowned = lock.getOwnerNode() == null || lock.getOwnerNode().isBlank();
        boolean expired = lock.getExpiresAt() == null || !lock.getExpiresAt().isAfter(now);
        boolean fromTheFuture = !expired && lock.getExpiresAt().isAfter(expiresAt.plus(CLOCK_CORRECTION));
        if (!unowned && !expired && !fromTheFuture) {
            return false;
        }

        lock.setOwnerNode(ownerNode);
        lock.setAcquiredAt(now);
        lock.setExpiresAt(expiresAt);
        lock.setLastUpdateUser(auditUser);
        lock.setLastUpdateDate(now);
        entityManager.flush();
        return true;
    }

    /**
     * Renews an active lease lock only if it is still owned by {@code ownerNode} and unexpired.
     *
     * @param lockName      String lock name
     * @param ownerNode     String owning lease token
     * @param now           Instant current UTC timestamp
     * @param leaseDuration Duration new lease extension
     * @param auditUser     String audit user identifier
     * @return boolean {@code true} iff the lease was still owned and successfully renewed
     */
    public boolean renewLease(
            String lockName,
            String ownerNode,
            Instant now,
            Duration leaseDuration,
            String auditUser) {
        if (lockName == null || lockName.isBlank()
                || ownerNode == null || ownerNode.isBlank()
                || now == null
                || leaseDuration == null || leaseDuration.isZero() || leaseDuration.isNegative()) {
            return false;
        }
        Instant newExpiresAt = now.plus(leaseDuration);
        Query query = entityManager.createQuery(
                "UPDATE OlisPollLock l "
                        + "SET l.expiresAt = :expiresAt, "
                        + "l.lastUpdateUser = :auditUser, l.lastUpdateDate = :now "
                        + "WHERE l.lockName = :lockName AND l.ownerNode = :ownerNode "
                        + "AND l.expiresAt > :now");
        query.setParameter("expiresAt", newExpiresAt);
        query.setParameter("auditUser", auditUser);
        query.setParameter("now", now);
        query.setParameter("lockName", lockName);
        query.setParameter("ownerNode", ownerNode);
        return query.executeUpdate() > 0;
    }

    /**
     * Releases a lease lock only if currently owned by {@code ownerNode}.
     *
     * @param lockName  String lock name
     * @param ownerNode String releasing lease token
     * @param now       Instant current UTC timestamp
     * @param auditUser String audit user identifier
     * @return boolean {@code true} iff the lease was released
     */
    public boolean releaseLease(String lockName, String ownerNode, Instant now, String auditUser) {
        if (lockName == null || lockName.isBlank() || ownerNode == null || ownerNode.isBlank() || now == null) {
            return false;
        }
        Query query = entityManager.createQuery(
                "UPDATE OlisPollLock l "
                        + "SET l.ownerNode = NULL, l.acquiredAt = NULL, l.expiresAt = NULL, "
                        + "l.lastUpdateUser = :auditUser, l.lastUpdateDate = :now "
                        + "WHERE l.lockName = :lockName AND l.ownerNode = :ownerNode");
        query.setParameter("auditUser", auditUser);
        query.setParameter("now", now);
        query.setParameter("lockName", lockName);
        query.setParameter("ownerNode", ownerNode);
        return query.executeUpdate() > 0;
    }
}
