/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.config;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Shared transaction- and concurrency-safety helpers for reference-data DAO caches.
 *
 * <p>Enforces three invariants across cached DAOs:</p>
 * <ol>
 *   <li><strong>Read-write transaction bypass:</strong> Active read-write transactions never
 *       read from or write to reference-data caches, preserving JPA managed entity identity,
 *       Hibernate dirty-checking, {@code EntityManager.remove()}, and read-your-own-writes.</li>
 *   <li><strong>Rollback-safe deferred population:</strong> Inside an active read-only
 *       transaction, cache writes are deferred until {@code afterCommit()} so rolled-back
 *       transactions never publish entries.</li>
 *   <li><strong>Concurrent invalidation-generation guard:</strong> Readers capture the cache's
 *       generation prior to querying the database and drop the put if any writer evicted or
 *       cleared the cache in the meantime.</li>
 * </ol>
 *
 * @since 2026-12-25
 */
public final class ReferenceDataCacheSupport {

    private ReferenceDataCacheSupport() {
    }

    /**
     * Returns {@code true} when the current thread is eligible to serve reads from a detached
     * reference-data cache (no active transaction, or an active read-only transaction).
     *
     * <p>Returns {@code false} inside any active read-write transaction so callers always receive
     * live JPA-managed entities and observe uncommitted changes within the same transaction.</p>
     *
     * @return boolean {@code true} if cache lookup and population are safe
     */
    public static boolean isCacheableReadContext() {
        return !(TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly());
    }

    /**
     * Resolves a named cache from {@code cacheManager}, returning {@code null} when
     * {@code cacheManager} is {@code null} (for example in standalone unit tests without Spring).
     *
     * @param cacheManager CacheManager optional Spring cache manager
     * @param cacheName String cache name constant from {@link CacheConfig}
     * @return Cache the resolved cache, or {@code null} if caching is unavailable
     */
    public static Cache resolveCache(CacheManager cacheManager, String cacheName) {
        if (cacheManager == null) {
            return null;
        }
        return cacheManager.getCache(cacheName);
    }

    /**
     * Captures the invalidation generation of {@code cache} prior to executing a miss query.
     *
     * @param cache Cache the target cache (may be {@code null} or wrapped in {@link TransactionAwareCacheDecorator})
     * @return long the captured invalidation generation (or {@code 0L} when unguarded)
     */
    public static long captureGeneration(Cache cache) {
        GuardedCaffeineCache guarded = unwrapGuarded(cache);
        return guarded != null ? guarded.currentGeneration() : 0L;
    }

    /**
     * Populates {@code cache} with {@code key -> value} only if no invalidation occurred since
     * {@code capturedGeneration} was taken. When transaction synchronization is active, the write
     * is deferred until {@code afterCommit()} to preserve rollback safety.
     *
     * @param cache Cache target cache (no-op if {@code null})
     * @param key Object cache key
     * @param value Object detached value to store
     * @param capturedGeneration long generation captured via {@link #captureGeneration(Cache)} before the DB read
     */
    public static void putIfUnchanged(Cache cache, Object key, Object value, long capturedGeneration) {
        if (cache == null) {
            return;
        }
        GuardedCaffeineCache guarded = unwrapGuarded(cache);
        if (guarded == null) {
            cache.put(key, value);
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    guarded.putIfGenerationMatches(key, value, capturedGeneration);
                }
            });
        } else {
            guarded.putIfGenerationMatches(key, value, capturedGeneration);
        }
    }

    /**
     * Clears every named cache via {@code cacheManager}. Because {@link CacheConfig} wraps caches
     * in {@link org.springframework.cache.transaction.TransactionAwareCacheManagerProxy}, clearing
     * inside an active transaction automatically defers to {@code afterCommit()} while clearing
     * outside a transaction runs immediately.
     *
     * @param cacheManager CacheManager optional Spring cache manager (no-op if {@code null})
     * @param cacheNames String... cache names to clear
     */
    public static void clearCaches(CacheManager cacheManager, String... cacheNames) {
        if (cacheManager == null || cacheNames == null) {
            return;
        }
        for (String cacheName : cacheNames) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }

    private static GuardedCaffeineCache unwrapGuarded(Cache cache) {
        Cache current = cache;
        while (current instanceof TransactionAwareCacheDecorator decorator) {
            current = decorator.getTargetCache();
        }
        return current instanceof GuardedCaffeineCache guarded ? guarded : null;
    }
}
