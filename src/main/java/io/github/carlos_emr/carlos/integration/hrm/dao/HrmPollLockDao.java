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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollLock;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Persistence DAO for cluster-safe distributed lease locks in {@code hrm_poll_lock}.
 *
 * @since 2026-12-20
 */
public class HrmPollLockDao extends AbstractDaoImpl<HrmPollLock> {

    /**
     * Constructs the DAO bound to {@link HrmPollLock}.
     */
    public HrmPollLockDao() {
        super(HrmPollLock.class);
    }

    /**
     * Finds the lock record by name.
     *
     * @param lockName String lock identifier
     * @return Optional containing {@link HrmPollLock} if present
     */
    public Optional<HrmPollLock> findLock(String lockName) {
        if (lockName == null || lockName.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(HrmPollLock.class, lockName));
    }

    /**
     * Atomically attempts to acquire a time-bounded lease lock for {@code ownerNode}.
     *
     * <p>Succeeds strictly when the lock row does not exist yet (creating it), when {@code owner_node}
     * is null/blank, or when the prior lease has expired ({@code expires_at <= now}). Active
     * non-expired leases are always rejected, even from the same node, so concurrent scheduled
     * and manual polls on the same node cannot overlap.</p>
     *
     * @param lockName      String lock name (e.g. {@link HrmPollLock#DEFAULT_LOCK_NAME})
     * @param ownerNode     String per-run lease token ({@code ownerNodeId:UUID}) acquiring the lease
     * @param now           Instant current UTC timestamp
     * @param leaseDuration Duration positive lease TTL
     * @param auditUser     String audit user identifier (e.g. provider number or {@code "SYSTEM"})
     * @return boolean {@code true} if the lease was acquired by {@code ownerNode}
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
        HrmPollLock lock = entityManager.find(HrmPollLock.class, lockName, LockModeType.PESSIMISTIC_WRITE);
        if (lock == null) {
            HrmPollLock created = new HrmPollLock();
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
        if (!unowned && !expired) {
            return false;
        }

        lock.setOwnerNode(ownerNode);
        lock.setAcquiredAt(now);
        lock.setExpiresAt(expiresAt);
        lock.setLastUpdateUser(auditUser);
        lock.setLastUpdateDate(now);
        entityManager.merge(lock);
        entityManager.flush();
        return true;
    }

    /**
     * Renews an active lease lock only if it is currently owned by {@code ownerNode} and has not
     * expired or been reclaimed by another worker.
     *
     * @param lockName      String lock name
     * @param ownerNode     String owning lease token
     * @param now           Instant current UTC timestamp
     * @param leaseDuration Duration new lease extension from {@code now}
     * @param auditUser     String audit user identifier
     * @return boolean {@code true} if the lease was still owned by {@code ownerNode} and renewed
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
                "UPDATE HrmPollLock l "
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
     * Releases a lease lock only if it is currently owned by {@code ownerNode}.
     *
     * @param lockName  String lock name
     * @param ownerNode String releasing node identifier
     * @param now       Instant current UTC timestamp
     * @param auditUser String audit user identifier
     * @return boolean {@code true} if the lease was released
     */
    public boolean releaseLease(String lockName, String ownerNode, Instant now, String auditUser) {
        if (lockName == null || lockName.isBlank() || ownerNode == null || ownerNode.isBlank() || now == null) {
            return false;
        }
        Query query = entityManager.createQuery(
                "UPDATE HrmPollLock l "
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
