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

import java.util.concurrent.atomic.AtomicLong;

import com.github.benmanes.caffeine.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;

/**
 * {@link CaffeineCache} specialization with a per-cache invalidation generation counter.
 *
 * <p>Prevents stale cache repopulation under concurrent reads and writes: a reader captures
 * {@link #currentGeneration()} before querying the database on a cache miss and writes back
 * through {@link #putIfGenerationMatches(Object, Object, long)}. If any eviction or clear
 * ran between the miss and the write-back (including deferred {@code afterCommit} evictions
 * triggered by a committing writer), the generation has advanced and the stale put is dropped.</p>
 *
 * @since 2026-12-25
 */
public class GuardedCaffeineCache extends CaffeineCache {

    private final Object invalidationLock = new Object();
    private final AtomicLong invalidationGeneration = new AtomicLong();

    /**
     * Creates a new generation-guarded Caffeine cache.
     *
     * @param name String the logical cache name
     * @param cache Cache&lt;Object, Object&gt; the backing Caffeine cache
     */
    public GuardedCaffeineCache(String name, Cache<Object, Object> cache) {
        super(name, cache);
    }

    /**
     * Returns the current invalidation generation for this cache.
     *
     * @return long monotonically increasing invalidation generation
     */
    public long currentGeneration() {
        return invalidationGeneration.get();
    }

    /**
     * Stores {@code value} under {@code key} only if no invalidation has executed since
     * {@code expectedGeneration} was captured.
     *
     * @param key Object cache key
     * @param value Object value to cache (may be {@code null} when null caching is enabled)
     * @param expectedGeneration long generation captured before the backing store query
     * @return boolean {@code true} if the value was written, {@code false} if dropped due to concurrent invalidation
     */
    public boolean putIfGenerationMatches(Object key, Object value, long expectedGeneration) {
        synchronized (invalidationLock) {
            if (invalidationGeneration.get() != expectedGeneration) {
                return false;
            }
            super.put(key, value);
            return true;
        }
    }

    @Override
    public void evict(Object key) {
        synchronized (invalidationLock) {
            invalidationGeneration.incrementAndGet();
            super.evict(key);
        }
    }

    @Override
    public boolean evictIfPresent(Object key) {
        synchronized (invalidationLock) {
            invalidationGeneration.incrementAndGet();
            return super.evictIfPresent(key);
        }
    }

    @Override
    public void clear() {
        synchronized (invalidationLock) {
            invalidationGeneration.incrementAndGet();
            super.clear();
        }
    }

    @Override
    public boolean invalidate() {
        synchronized (invalidationLock) {
            invalidationGeneration.incrementAndGet();
            return super.invalidate();
        }
    }
}
