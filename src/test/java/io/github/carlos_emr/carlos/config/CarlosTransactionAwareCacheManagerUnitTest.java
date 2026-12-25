/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link CarlosTransactionAwareCacheManager} and {@link DaoCacheSupport}.
 *
 * @since 2026-12-24
 */
@DisplayName("CarlosTransactionAwareCacheManager and DaoCacheSupport")
@Tag("unit")
@Tag("fast")
@Tag("cache")
class CarlosTransactionAwareCacheManagerUnitTest {

    @AfterEach
    void cleanUpTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should bypass shared cache inside active transaction after evict or clear")
    void shouldBypassSharedCache_whenClearedInActiveTransaction() {
        ConcurrentMapCacheManager backing = new ConcurrentMapCacheManager("properties");
        CarlosTransactionAwareCacheManager manager = new CarlosTransactionAwareCacheManager(backing);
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
        CarlosTransactionAwareCacheManager manager = new CarlosTransactionAwareCacheManager(backing);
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
        CarlosTransactionAwareCacheManager manager = new CarlosTransactionAwareCacheManager(backing);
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
        CarlosTransactionAwareCacheManager manager = new CarlosTransactionAwareCacheManager(backing);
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
        CarlosTransactionAwareCacheManager manager = new CarlosTransactionAwareCacheManager(backing);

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
}
