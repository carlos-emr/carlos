/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;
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
 * protection, generation-stamped invalidation locking, and cached decorator instances.
 *
 * <p>Spring's standard {@link TransactionAwareCacheDecorator} defers {@code put}, {@code evict},
 * and {@code clear} until {@code afterCommit} (preventing uncommitted or rolled-back writes from
 * polluting shared caches). However, plain deferred operations have two concurrency hazards:</p>
 * <ol>
 *   <li>If a transaction writes to a table (scheduling a deferred {@code evict}/{@code clear}) and
 *       reads that same table again before committing, it would still see the stale cached value.</li>
 *   <li>If a concurrent transaction or a nested {@code PROPAGATION_REQUIRES_NEW} transaction commits
 *       an invalidation while another reader has a database read in flight (or queued for
 *       {@code afterCommit}), the older reader's {@code put} would re-populate stale or revoked
 *       state (including negative {@code NULL_SENTINEL} hits) after the invalidation already ran.</li>
 * </ol>
 *
 * <p>Each decorated cache guards committed invalidations with a per-cache
 * {@link ReentrantReadWriteLock} and monotonically increasing {@code invalidationGeneration}:</p>
 * <ul>
 *   <li>Cache reads ({@code get}) remain completely lock-free and record the cache's generation
 *       prior to querying the database (pinned to the transaction's baseline generation for active
 *       Spring transactions).</li>
 *   <li>Committed invalidations ({@code clear}/{@code evict}/{@code invalidate}) acquire the write
 *       lock, increment {@code invalidationGeneration}, and clear the underlying store.</li>
 *   <li>Cache writes ({@code put}/{@code putIfAbsent}) acquire the read lock and store only if
 *       {@code invalidationGeneration} still equals the generation captured before the database
 *       read, discarding any stale read that raced with a committed invalidation.</li>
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
        getOrCreateSynchronization().dirtyCaches.add(cacheName);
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
        TransactionCacheSynchronization sync = findSynchronization();
        return sync != null && sync.dirtyCaches.contains(cacheName);
    }

    private static TransactionCacheSynchronization getOrCreateSynchronization() {
        TransactionCacheSynchronization sync = findSynchronization();
        if (sync == null) {
            sync = new TransactionCacheSynchronization();
            TransactionSynchronizationManager.registerSynchronization(sync);
        }
        return sync;
    }

    private static TransactionCacheSynchronization findSynchronization() {
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            if (sync instanceof TransactionCacheSynchronization txSync) {
                return txSync;
            }
        }
        return null;
    }

    private record StampedPut(Object value, long expectedGeneration, boolean ifAbsent) {
    }

    private static final class PendingInvalidation {
        boolean clearAll;
        final Set<Object> evictedKeys = new LinkedHashSet<>();

        void markClearAll() {
            clearAll = true;
            evictedKeys.clear();
        }

        void addKey(Object key) {
            if (!clearAll) {
                evictedKeys.add(key);
            }
        }
    }

    private static final class TransactionCacheSynchronization implements TransactionSynchronization {
        private final Set<String> dirtyCaches = new HashSet<>();
        private final Map<String, Long> baselineGenerations = new HashMap<>();
        private final Set<ReadYourWritesTransactionAwareCache> touchedCaches = new LinkedHashSet<>();
        private final Map<ReadYourWritesTransactionAwareCache, PendingInvalidation> pendingInvalidations =
                new LinkedHashMap<>();
        private final Map<ReadYourWritesTransactionAwareCache, Map<Object, StampedPut>> pendingPuts =
                new LinkedHashMap<>();

        long baselineGenerationFor(ReadYourWritesTransactionAwareCache cache) {
            touchedCaches.add(cache);
            return baselineGenerations.computeIfAbsent(
                    cache.getName(), ignored -> cache.currentInvalidationGeneration());
        }

        void recordPut(
                ReadYourWritesTransactionAwareCache cache,
                Object key,
                Object value,
                long expectedGeneration,
                boolean ifAbsent) {
            touchedCaches.add(cache);
            pendingPuts.computeIfAbsent(cache, ignored -> new LinkedHashMap<>())
                    .put(key, new StampedPut(value, expectedGeneration, ifAbsent));
        }

        void recordClear(ReadYourWritesTransactionAwareCache cache) {
            touchedCaches.add(cache);
            dirtyCaches.add(cache.getName());
            pendingPuts.remove(cache);
            pendingInvalidations.computeIfAbsent(cache, ignored -> new PendingInvalidation()).markClearAll();
        }

        void recordEvict(ReadYourWritesTransactionAwareCache cache, Object key) {
            touchedCaches.add(cache);
            dirtyCaches.add(cache.getName());
            pendingPuts.remove(cache);
            pendingInvalidations.computeIfAbsent(cache, ignored -> new PendingInvalidation()).addKey(key);
        }

        @Override
        public void afterCommit() {
            for (Map.Entry<ReadYourWritesTransactionAwareCache, PendingInvalidation> entry
                    : pendingInvalidations.entrySet()) {
                ReadYourWritesTransactionAwareCache cache = entry.getKey();
                PendingInvalidation inv = entry.getValue();
                if (inv.clearAll) {
                    cache.clearWithWriteLock();
                } else {
                    for (Object key : inv.evictedKeys) {
                        cache.evictWithWriteLock(key);
                    }
                }
            }
            for (Map.Entry<ReadYourWritesTransactionAwareCache, Map<Object, StampedPut>> entry
                    : pendingPuts.entrySet()) {
                ReadYourWritesTransactionAwareCache cache = entry.getKey();
                if (dirtyCaches.contains(cache.getName())) {
                    continue;
                }
                for (Map.Entry<Object, StampedPut> putEntry : entry.getValue().entrySet()) {
                    StampedPut stamped = putEntry.getValue();
                    cache.putIfGenerationMatches(
                            putEntry.getKey(),
                            stamped.value(),
                            stamped.expectedGeneration(),
                            stamped.ifAbsent());
                }
            }
        }

        @Override
        public void afterCompletion(int status) {
            for (ReadYourWritesTransactionAwareCache cache : touchedCaches) {
                cache.clearLastMissGeneration();
            }
            dirtyCaches.clear();
            baselineGenerations.clear();
            touchedCaches.clear();
            pendingInvalidations.clear();
            pendingPuts.clear();
        }
    }

    static final class ReadYourWritesTransactionAwareCache extends TransactionAwareCacheDecorator {

        private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        private final AtomicLong invalidationGeneration = new AtomicLong();
        private final ThreadLocal<Long> lastMissGeneration = new ThreadLocal<>();

        ReadYourWritesTransactionAwareCache(Cache targetCache) {
            super(targetCache);
        }

        long currentInvalidationGeneration() {
            return invalidationGeneration.get();
        }

        long captureGeneration() {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                return getOrCreateSynchronization().baselineGenerationFor(this);
            }
            return invalidationGeneration.get();
        }

        void clearLastMissGeneration() {
            lastMissGeneration.remove();
        }

        void putWithGeneration(Object key, Object value, long expectedGeneration) {
            lastMissGeneration.remove();
            putWithGeneration(key, value, expectedGeneration, false);
        }

        private void putWithGeneration(Object key, Object value, long expectedGeneration, boolean ifAbsent) {
            if (isDirtyInCurrentTransaction(getName())) {
                return;
            }
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                getOrCreateSynchronization().recordPut(this, key, value, expectedGeneration, ifAbsent);
                return;
            }
            putIfGenerationMatches(key, value, expectedGeneration, ifAbsent);
        }

        private long consumeMissOrCurrentGeneration() {
            Long captured = lastMissGeneration.get();
            lastMissGeneration.remove();
            if (captured != null) {
                return captured;
            }
            return captureGeneration();
        }

        void putIfGenerationMatches(Object key, Object value, long expectedGeneration, boolean ifAbsent) {
            lock.readLock().lock();
            try {
                if (invalidationGeneration.get() == expectedGeneration) {
                    if (ifAbsent) {
                        getTargetCache().putIfAbsent(key, value);
                    } else {
                        getTargetCache().put(key, value);
                    }
                }
            } finally {
                lock.readLock().unlock();
            }
        }

        void clearWithWriteLock() {
            lock.writeLock().lock();
            try {
                invalidationGeneration.incrementAndGet();
                getTargetCache().clear();
            } finally {
                lock.writeLock().unlock();
            }
        }

        boolean invalidateWithWriteLock() {
            lock.writeLock().lock();
            try {
                invalidationGeneration.incrementAndGet();
                return getTargetCache().invalidate();
            } finally {
                lock.writeLock().unlock();
            }
        }

        void evictWithWriteLock(Object key) {
            lock.writeLock().lock();
            try {
                invalidationGeneration.incrementAndGet();
                getTargetCache().evict(key);
            } finally {
                lock.writeLock().unlock();
            }
        }

        boolean evictIfPresentWithWriteLock(Object key) {
            lock.writeLock().lock();
            try {
                invalidationGeneration.incrementAndGet();
                return getTargetCache().evictIfPresent(key);
            } finally {
                lock.writeLock().unlock();
            }
        }

        @Override
        public ValueWrapper get(Object key) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            long gen = captureGeneration();
            ValueWrapper wrapper = getTargetCache().get(key);
            if (wrapper == null) {
                lastMissGeneration.set(gen);
            } else {
                lastMissGeneration.remove();
            }
            return wrapper;
        }

        @Override
        public <T> T get(Object key, Class<T> type) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            long gen = captureGeneration();
            ValueWrapper wrapper = getTargetCache().get(key);
            if (wrapper == null) {
                lastMissGeneration.set(gen);
                return null;
            }
            lastMissGeneration.remove();
            return getTargetCache().get(key, type);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(Object key, Callable<T> valueLoader) {
            if (isDirtyInCurrentTransaction(getName())) {
                try {
                    return valueLoader.call();
                } catch (Exception ex) {
                    throw new ValueRetrievalException(key, valueLoader, ex);
                }
            }
            long gen = captureGeneration();
            ValueWrapper existing = getTargetCache().get(key);
            if (existing != null) {
                return (T) existing.get();
            }
            T loaded;
            try {
                loaded = valueLoader.call();
            } catch (Exception ex) {
                throw new ValueRetrievalException(key, valueLoader, ex);
            }
            putWithGeneration(key, loaded, gen, false);
            return loaded;
        }

        @Override
        public CompletableFuture<?> retrieve(Object key) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            return getTargetCache().retrieve(key);
        }

        @Override
        public <T> CompletableFuture<T> retrieve(Object key, Supplier<CompletableFuture<T>> valueLoader) {
            if (isDirtyInCurrentTransaction(getName())) {
                return valueLoader.get();
            }
            return getTargetCache().retrieve(key, valueLoader);
        }

        @Override
        public void put(Object key, Object value) {
            long gen = consumeMissOrCurrentGeneration();
            putWithGeneration(key, value, gen, false);
        }

        @Override
        public ValueWrapper putIfAbsent(Object key, Object value) {
            if (isDirtyInCurrentTransaction(getName())) {
                return null;
            }
            long gen = consumeMissOrCurrentGeneration();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                ValueWrapper existing = getTargetCache().get(key);
                if (existing != null) {
                    return existing;
                }
                putWithGeneration(key, value, gen, true);
                return null;
            }
            lock.readLock().lock();
            try {
                if (invalidationGeneration.get() == gen) {
                    return getTargetCache().putIfAbsent(key, value);
                }
                return null;
            } finally {
                lock.readLock().unlock();
            }
        }

        @Override
        public void evict(Object key) {
            lastMissGeneration.remove();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                getOrCreateSynchronization().recordEvict(this, key);
                return;
            }
            evictWithWriteLock(key);
        }

        @Override
        public boolean evictIfPresent(Object key) {
            lastMissGeneration.remove();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                getOrCreateSynchronization().recordEvict(this, key);
                return false;
            }
            return evictIfPresentWithWriteLock(key);
        }

        @Override
        public void clear() {
            lastMissGeneration.remove();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                getOrCreateSynchronization().recordClear(this);
                return;
            }
            clearWithWriteLock();
        }

        @Override
        public boolean invalidate() {
            lastMissGeneration.remove();
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                getOrCreateSynchronization().recordClear(this);
                return false;
            }
            return invalidateWithWriteLock();
        }
    }
}
