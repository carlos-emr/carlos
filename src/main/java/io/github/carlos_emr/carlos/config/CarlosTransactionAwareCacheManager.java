/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Transaction-aware {@link CacheManager} proxy extending Spring's
 * {@link TransactionAwareCacheManagerProxy} with intra-transaction read-your-own-writes
 * protection and cached decorator instances.
 *
 * <p>Spring's standard {@link TransactionAwareCacheDecorator} defers {@code put}, {@code evict},
 * and {@code clear} until {@code afterCommit} (preventing uncommitted or rolled-back writes from
 * polluting shared caches). However, if a transaction writes to a table (scheduling a deferred
 * {@code evict} or {@code clear}) and then reads that same table again before committing, a plain
 * decorator still serves the pre-transaction cached entry from the underlying store.</p>
 *
 * <p>This subclass tracks which cache names have been evicted or cleared within the current
 * Spring transaction synchronization (bound to {@link TransactionSynchronizationManager} so
 * {@code PROPAGATION_REQUIRES_NEW} suspension/resumption isolates inner and outer transactions
 * cleanly). While a cache is marked dirty for the current transaction:</p>
 * <ul>
 *   <li>Reads on that transaction bypass the shared cache (returning a miss so the caller reads
 *       from its own JPA/Hibernate persistence context and sees its uncommitted writes).</li>
 *   <li>Puts on that transaction are suppressed so an intermediate intra-transaction read cannot
 *       re-populate stale state after the deferred {@code clear()} runs on commit.</li>
 *   <li>Other concurrent threads/transactions continue seeing the clean committed snapshot until
 *       commit, and rollback discards all deferred evictions cleanly.</li>
 * </ul>
 *
 * @since 2026-12-24
 */
public class CarlosTransactionAwareCacheManager extends TransactionAwareCacheManagerProxy {

    private final CacheManager delegate;
    private final ConcurrentHashMap<String, Cache> decoratedCaches = new ConcurrentHashMap<>();

    /**
     * Creates a new transaction-aware cache manager wrapping the given target manager.
     *
     * @param targetCacheManager CacheManager the underlying cache manager to decorate
     */
    public CarlosTransactionAwareCacheManager(CacheManager targetCacheManager) {
        super(targetCacheManager);
        this.delegate = targetCacheManager;
    }

    @Override
    public Cache getCache(String name) {
        Cache cachedDecorator = decoratedCaches.get(name);
        if (cachedDecorator != null) {
            return cachedDecorator;
        }
        Cache targetCache = delegate.getCache(name);
        if (targetCache == null) {
            return null;
        }
        return decoratedCaches.computeIfAbsent(name,
                ignored -> new ReadYourWritesTransactionAwareCache(targetCache));
    }

    /**
     * Marks the given cache name as modified in the active Spring transaction synchronization.
     * Storing state on a {@link TransactionSynchronization} ensures Spring's
     * {@code PROPAGATION_REQUIRES_NEW} suspend/resume automatically isolates outer and inner
     * transaction dirty sets without leaking thread-bound resources.
     *
     * @param cacheName String the name of the cache being evicted or cleared
     */
    static void markDirtyInCurrentTransaction(String cacheName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        DirtyCachesSynchronization sync = findDirtyCachesSynchronization();
        if (sync == null) {
            sync = new DirtyCachesSynchronization();
            TransactionSynchronizationManager.registerSynchronization(sync);
        }
        sync.dirtyCaches.add(cacheName);
    }

    /**
     * Returns whether the given cache name has been evicted or cleared within the current
     * transaction synchronization.
     *
     * @param cacheName String the cache name to check
     * @return boolean {@code true} if an eviction or clear ran on this cache in the current tx
     */
    static boolean isDirtyInCurrentTransaction(String cacheName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return false;
        }
        DirtyCachesSynchronization sync = findDirtyCachesSynchronization();
        return sync != null && sync.dirtyCaches.contains(cacheName);
    }

    private static DirtyCachesSynchronization findDirtyCachesSynchronization() {
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            if (sync instanceof DirtyCachesSynchronization dirtySync) {
                return dirtySync;
            }
        }
        return null;
    }

    private static final class DirtyCachesSynchronization implements TransactionSynchronization {
        private final Set<String> dirtyCaches = new HashSet<>();

        @Override
        public void afterCompletion(int status) {
            dirtyCaches.clear();
        }
    }

    private static final class ReadYourWritesTransactionAwareCache extends TransactionAwareCacheDecorator {

        ReadYourWritesTransactionAwareCache(Cache targetCache) {
            super(targetCache);
        }

        @Override
        public ValueWrapper get(Object key) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            return super.get(key);
        }

        @Override
        public <T> T get(Object key, Class<T> type) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            return super.get(key, type);
        }

        @Override
        public <T> T get(Object key, Callable<T> valueLoader) {
            if (isDirtyInCurrentTransaction(getName())) {
                try {
                    return valueLoader.call();
                } catch (Exception ex) {
                    throw new ValueRetrievalException(key, valueLoader, ex);
                }
            }
            return super.get(key, valueLoader);
        }

        @Override
        public CompletableFuture<?> retrieve(Object key) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            return super.retrieve(key);
        }

        @Override
        public <T> CompletableFuture<T> retrieve(Object key, Supplier<CompletableFuture<T>> valueLoader) {
            if (isDirtyInCurrentTransaction(getName())) {
                return valueLoader.get();
            }
            return super.retrieve(key, valueLoader);
        }

        @Override
        public void put(Object key, Object value) {
            if (isDirtyInCurrentTransaction(getName())) {
                return;
            }
            super.put(key, value);
        }

        @Override
        public ValueWrapper putIfAbsent(Object key, Object value) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            return super.putIfAbsent(key, value);
        }

        @Override
        public void evict(Object key) {
            markDirtyInCurrentTransaction(getName());
            super.evict(key);
        }

        @Override
        public boolean evictIfPresent(Object key) {
            markDirtyInCurrentTransaction(getName());
            return super.evictIfPresent(key);
        }

        @Override
        public void clear() {
            markDirtyInCurrentTransaction(getName());
            super.clear();
        }

        @Override
        public boolean invalidate() {
            markDirtyInCurrentTransaction(getName());
            return super.invalidate();
        }
    }
}
