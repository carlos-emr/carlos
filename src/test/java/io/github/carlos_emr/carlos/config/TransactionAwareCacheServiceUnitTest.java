/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link TransactionAwareCacheService} and {@link DaoCacheSupport}.
 *
 * @since 2026-12-24
 */
@DisplayName("TransactionAwareCacheService and DaoCacheSupport")
@Tag("unit")
@Tag("fast")
@Tag("cache")
class TransactionAwareCacheServiceUnitTest {

    @AfterEach
    void cleanUpTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should share background authorization results only in explicit single-node mode")
    void shouldRequireSingleNodeOptIn_whenCachingAuthorizationOutsideRequests() {
        var defaults = new CacheConfig(new MockEnvironment()).cacheManager();
        var singleNode = new CacheConfig(new MockEnvironment()
                .withProperty("carlos.cache.singleNodeAuthorization", "true")).cacheManager();
        for (String name : List.of(CacheConfig.SEC_USER_ROLES, CacheConfig.SEC_OBJ_PRIVILEGES,
                CacheConfig.SEC_ROLES, CacheConfig.PROVIDERS,
                CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS)) {
            var cache = defaults.getCache(name);
            cache.put("role", "old");
            assertThat(cache.get("role")).as(name).isNull();
            var local = singleNode.getCache(name);
            local.put("role", "old");
            assertThat(local.get("role", String.class)).as(name).isEqualTo("old");
            try (var _ = DaoCacheSupport.openRequestScope()) {
                assertThat(local.get("role")).as(name).isNull();
                cache.put("role", "current");
                assertThat(cache.get("role", String.class)).as(name).isEqualTo("current");
            }
            assertThat(cache.get("role")).as(name).isNull();
        }
    }

    @Test
    @DisplayName("should keep sorted names unique, delimited by structure and scoped to a provider")
    void shouldCanonicalizeNames_whenBuildingBulkLookupKeys() {
        var key = DaoCacheSupport.sortedNamesKey("provider1", List.of("b", "a", "a"));
        assertThat(key).isEqualTo(DaoCacheSupport.sortedNamesKey("provider1", List.of("a", "b")))
                .isNotEqualTo(DaoCacheSupport.sortedNamesKey("provider2", List.of("a", "b")))
                .isNotEqualTo(DaoCacheSupport.sortedNamesKey("provider1", List.of("a\0b")));
        assertThat(DaoCacheSupport.sortedNamesKey("provider1", java.util.Arrays.asList("a", null))).isNull();
        assertThat(DaoCacheSupport.sortedNamesKey("provider1", List.of())).isNull();
        assertThat(DaoCacheSupport.sortedNamesKey("provider1", null)).isNull();
    }

    @Test
    @DisplayName("should expose only the first conditional insertion immediately, even on rollback")
    void shouldKeepFirstValue_whenPuttingIfAbsentInTransaction() {
        var backing = new ConcurrentMapCacheManager("properties");
        Cache cache = new TransactionAwareCacheService(backing).getCache("properties");
        for (boolean commit : List.of(true, false)) {
            TransactionSynchronizationManager.initSynchronization();
            assertThat(cache.putIfAbsent(commit, "first")).isNull();
            assertThat(backing.getCache("properties").get(commit, String.class)).isEqualTo("first");
            assertThat(cache.putIfAbsent(commit, "second").get()).isEqualTo("first");
            for (var sync : TransactionSynchronizationManager.getSynchronizations()) {
                if (commit) {
                    sync.afterCommit();
                }
                sync.afterCompletion(commit ? TransactionSynchronization.STATUS_COMMITTED
                        : TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            TransactionSynchronizationManager.clearSynchronization();
            assertThat(cache.get(commit, String.class)).isEqualTo("first");
        }
    }

    @Test
    @DisplayName("should discard a conditional insertion after a miss races with invalidation")
    void shouldDropStaleConditionalInsert_whenInvalidatedAfterMiss() {
        Cache cache = new TransactionAwareCacheService(new ConcurrentMapCacheManager("properties"))
                .getCache("properties");
        assertThat(cache.get("key")).isNull();
        CompletableFuture.runAsync(cache::clear).join();
        cache.putIfAbsent("key", "old");
        assertThat(cache.get("key")).isNull();
        cache.putIfAbsent("key", "new");
        assertThat(cache.get("key", String.class)).isEqualTo("new");
    }

    @Test
    @DisplayName("should invalidate immediately before independent batches even on rollback")
    void shouldInvalidateImmediately_whenOuterTransactionRollsBack() {
        var backing = new ConcurrentMapCacheManager("properties");
        var manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        Cache nativeStore = backing.getCache("properties");
        cache.put("key", "old");
        TransactionSynchronizationManager.initSynchronization();
        assertThat(cache.evictIfPresent("key")).isTrue();
        assertThat(nativeStore.get("key")).isNull();
        nativeStore.put("key", "refilled-during-batch");
        DaoCacheSupport.evictAll(manager, "properties");
        assertThat(nativeStore.get("key")).isNull();
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        TransactionSynchronizationManager.clearSynchronization();
        assertThat(cache.get("key")).isNull();
    }

    @Test
    @DisplayName("should discard async loads after invalidation and avoid publishing transactional loads")
    void shouldProtectAsyncLoads_whenInvalidatedOrInTransaction() {
        var manager = new TransactionAwareCacheService(new ConcurrentMapCacheManager("properties"));
        Cache cache = manager.getCache("properties");
        var pending = new CompletableFuture<String>();
        var result = cache.retrieve("key", () -> pending);
        cache.clear();
        pending.complete("old");
        assertThat(result.join()).isEqualTo("old");
        assertThat(cache.get("key")).isNull();
        cache.retrieve("key", () -> CompletableFuture.completedFuture("fresh")).join();
        assertThat(cache.get("key", String.class)).isEqualTo("fresh");
        TransactionSynchronizationManager.initSynchronization();
        cache.retrieve("other", () -> CompletableFuture.completedFuture("private")).join();
        TransactionSynchronizationManager.clearSynchronization();
        assertThat(cache.get("other")).isNull();
    }

    @Test
    @DisplayName("should bypass shared cache inside active transaction after evict or clear")
    void shouldBypassSharedCache_whenClearedInActiveTransaction() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();

        cache.put("k1", "committed-value");
        assertThat(cache.get("k1").get()).isEqualTo("committed-value");

        TransactionSynchronizationManager.initSynchronization();
        try {
            // Before any write in this tx, committed snapshot is visible.
            assertThat(cache.get("k1").get()).isEqualTo("committed-value");

            // After clear() in this tx, reads in the same tx must miss (read-your-own-writes),
            // while the underlying backing cache still keeps the committed value until commit.
            cache.clear();
            assertThat(cache.get("k1")).isNull();
            assertThat(backing.getCache("properties").get("k1").get()).isEqualTo("committed-value");

            // Puts while dirty in this tx are suppressed so uncommitted state cannot leak.
            cache.put("k1", "uncommitted-value");
            assertThat(cache.get("k1")).isNull();

            // Simulate transaction commit: afterCommit clears the backing store, then afterCompletion runs.
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        // After commit, backing cache was evicted cleanly and new puts work normally.
        assertThat(backing.getCache("properties").get("k1")).isNull();
        cache.put("k1", "new-committed-value");
        assertThat(cache.get("k1").get()).isEqualTo("new-committed-value");
    }

    @Test
    @DisplayName("should preserve committed entry when transaction rolls back after clear")
    void shouldPreserveCommittedEntry_whenTransactionRollsBack() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();

        cache.put("k1", "committed-value");

        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.clear();
            assertThat(cache.get("k1")).isNull();

            // Rollback does NOT invoke afterCommit, only afterCompletion(STATUS_ROLLED_BACK).
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(cache.get("k1")).isNotNull();
        assertThat(cache.get("k1").get()).isEqualTo("committed-value");
    }

    @Test
    @DisplayName("should isolate dirty cache state across REQUIRES_NEW suspend and resume")
    void shouldIsolateDirtyState_acrossSuspendedTransactions() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();
        cache.put("k1", "v1");

        // Outer tx marks cache dirty.
        TransactionSynchronizationManager.initSynchronization();
        cache.clear();
        assertThat(cache.get("k1")).isNull();

        // Simulate Spring AbstractPlatformTransactionManager.suspend() for REQUIRES_NEW.
        List<TransactionSynchronization> suspended = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();

        // Inner REQUIRES_NEW tx has not evicted anything, so it sees the committed snapshot.
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(cache.get("k1")).isNotNull();
            assertThat(cache.get("k1").get()).isEqualTo("v1");
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        // Simulate Spring resume() of outer tx.
        TransactionSynchronizationManager.initSynchronization();
        try {
            for (TransactionSynchronization sync : suspended) {
                TransactionSynchronizationManager.registerSynchronization(sync);
            }
            // Outer tx MUST still see its dirty marker!
            assertThat(cache.get("k1")).isNull();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should bypass valueLoader cache storage when dirty in active transaction")
    void shouldInvokeLoaderWithoutCaching_whenDirtyInActiveTransaction() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();
        cache.put("k1", "stale");

        AtomicInteger calls = new AtomicInteger();
        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.evict("k1");
            String loaded = cache.get("k1", () -> {
                calls.incrementAndGet();
                return "live-from-db";
            });
            assertThat(loaded).isEqualTo("live-from-db");
            assertThat(calls.get()).isEqualTo(1);
            assertThat(backing.getCache("properties").get("k1").get()).isEqualTo("stale");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should cache decorator wrapper instances per cache name")
    void shouldReuseDecoratorInstance_forSameCacheName() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);

        assertThat(manager.getCache("properties")).isSameAs(manager.getCache("properties"));
    }

    @Test
    @DisplayName("should handle null, NoOpCacheManager, missing cache, and authorization bypass in DaoCacheSupport")
    void shouldResolveAndBypassCaches_inDaoCacheSupport() {
        assertThat(DaoCacheSupport.resolveCache(null, CacheConfig.PROPERTIES)).isNull();
        assertThat(DaoCacheSupport.resolveCache(new NoOpCacheManager(), CacheConfig.PROPERTIES)).isNull();

        CacheManager incomplete = new ConcurrentMapCacheManager("other");
        assertThatThrownBy(() -> DaoCacheSupport.resolveCache(incomplete, CacheConfig.PROPERTIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(CacheConfig.PROPERTIES);

        CacheManager real = new ConcurrentMapCacheManager(CacheConfig.SEC_OBJ_PRIVILEGES);
        assertThat(DaoCacheSupport.resolveAuthorizationCache(real, CacheConfig.SEC_OBJ_PRIVILEGES)).isNotNull();
        assertThat(DaoCacheSupport.isAuthorizationCacheBypassed()).isFalse();

        try (DaoCacheSupport.BypassScope outer = DaoCacheSupport.bypassAuthorizationCaches()) {
            assertThat(DaoCacheSupport.isAuthorizationCacheBypassed()).isTrue();
            assertThat(DaoCacheSupport.resolveAuthorizationCache(real, CacheConfig.SEC_OBJ_PRIVILEGES)).isNull();
            try (DaoCacheSupport.BypassScope inner = DaoCacheSupport.bypassAuthorizationCaches()) {
                assertThat(DaoCacheSupport.isAuthorizationCacheBypassed()).isTrue();
            }
            assertThat(DaoCacheSupport.isAuthorizationCacheBypassed()).isTrue();
        }

        assertThat(DaoCacheSupport.isAuthorizationCacheBypassed()).isFalse();
        assertThat(DaoCacheSupport.resolveAuthorizationCache(real, CacheConfig.SEC_OBJ_PRIVILEGES)).isNotNull();
    }

    @Test
    @DisplayName("should round-trip null and non-null values through DaoCacheSupport sentinel helpers")
    void shouldRoundTripNullableValues_withNullSentinel() {
        ConcurrentMapCacheManager manager = new ConcurrentMapCacheManager("properties");
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();

        DaoCacheSupport.putNullable(cache, "missing", null);
        Cache.ValueWrapper missingWrapper = cache.get("missing");
        assertThat(missingWrapper).isNotNull();
        assertThat((Object) DaoCacheSupport.unwrapNullable(missingWrapper)).isNull();

        DaoCacheSupport.putNullable(cache, "present", "value");
        Cache.ValueWrapper presentWrapper = cache.get("present");
        assertThat(presentWrapper).isNotNull();
        assertThat((String) DaoCacheSupport.unwrapNullable(presentWrapper)).isEqualTo("value");
    }

    @Test
    @DisplayName("should drop stale non-transactional put when an invalidation commits between miss and put")
    void shouldDropStaleNonTxPut_whenInvalidationCommitsDuringRead() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("secUserRoles");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("secUserRoles");
        assertThat(cache).isNotNull();

        // Reader misses and captures pre-invalidation generation before DB query returns.
        long genBeforeDb = DaoCacheSupport.captureGeneration(cache);
        assertThat(cache.get("doc1")).isNull();

        // Concurrent writer revokes role and commits cache invalidation.
        cache.clear();

        // Reader finishes DB query with stale pre-revocation role and attempts to cache it.
        DaoCacheSupport.put(cache, "doc1", "revoked-admin", genBeforeDb);
        assertThat(backing.getCache("secUserRoles").get("doc1")).isNull();

        // Next read captures the fresh generation and caches normally.
        long freshGen = DaoCacheSupport.captureGeneration(cache);
        assertThat(cache.get("doc1")).isNull();
        DaoCacheSupport.put(cache, "doc1", "current-role", freshGen);
        assertThat(cache.get("doc1").get()).isEqualTo("current-role");
    }

    @Test
    @DisplayName("should drop outer deferred put when nested REQUIRES_NEW transaction commits an invalidation")
    void shouldDropOuterDeferredPut_whenNestedRequiresNewCommitsInvalidation() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();

        // Outer tx misses and queues deferred put(NULL_SENTINEL) for commit.
        TransactionSynchronizationManager.initSynchronization();
        assertThat(cache.get("queue:doc1")).isNull();
        DaoCacheSupport.putNullable(cache, "queue:doc1", null);

        // Suspend outer tx for nested REQUIRES_NEW writer that writes "7" and clears cache.
        List<TransactionSynchronization> suspended = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();

        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.clear();
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        // Resume outer tx and commit it: its stale deferred NULL_SENTINEL must be dropped!
        TransactionSynchronizationManager.initSynchronization();
        try {
            for (TransactionSynchronization sync : suspended) {
                TransactionSynchronizationManager.registerSynchronization(sync);
            }
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(backing.getCache("properties").get("queue:doc1")).isNull();
    }

    @Test
    @DisplayName("should pin transaction baseline generation so later stale-snapshot reads cannot poison cache")
    void shouldPinTransactionBaselineGeneration_whenNestedInvalidationOccursMidTransaction() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        TransactionAwareCacheService manager = new TransactionAwareCacheService(backing);
        Cache cache = manager.getCache("properties");
        assertThat(cache).isNotNull();

        // Outer tx reads key1, pinning its baseline generation to 0.
        TransactionSynchronizationManager.initSynchronization();
        assertThat(cache.get("k1")).isNull();

        // Suspend outer tx; nested REQUIRES_NEW clears cache (bumping generation to 1).
        List<TransactionSynchronization> suspended = TransactionSynchronizationManager.getSynchronizations();
        TransactionSynchronizationManager.clearSynchronization();

        cache.clear();

        // Resume outer tx: a later read of k2 still sees the outer REPEATABLE_READ snapshot and
        // inherits baseline generation 0, so its deferred put is dropped on commit.
        TransactionSynchronizationManager.initSynchronization();
        try {
            for (TransactionSynchronization sync : suspended) {
                TransactionSynchronizationManager.registerSynchronization(sync);
            }
            assertThat(cache.get("k2")).isNull();
            cache.put("k2", "stale-repeatable-read");
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        assertThat(backing.getCache("properties").get("k2")).isNull();
    }
}
