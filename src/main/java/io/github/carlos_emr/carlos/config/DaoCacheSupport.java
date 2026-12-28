/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Shared helpers for copy-on-read DAO caching backed by {@link CacheConfig}.
 *
 * <p>Handles four cross-cutting concerns consistently across cached DAOs:</p>
 * <ul>
 *   <li>Graceful bypass when {@code cacheManager} is {@code null} (direct unit-test
 *       instantiation) or a {@link NoOpCacheManager} (offline CDS CLI Spring contexts), while
 *       still failing fast with {@link IllegalStateException} when an active {@link CacheManager}
 *       is missing an expected cache name.</li>
 *   <li>Thread-local authorization-cache bypass for {@code CdsFreshAuthorizationReadAspect}, so
 *       CDS import/export authorization checks always read live database rows.</li>
 *   <li>Negative-lookup (null-result) sentinel encoding so absent keys hit memory instead of
 *       repeatedly querying MariaDB.</li>
 *   <li>Defensive copying of mutable JDK temporal types ({@link Date}, {@link Calendar}).</li>
 * </ul>
 *
 * @since 2026-12-24
 */
public final class DaoCacheSupport {

    /** Sentinel value stored in caches to distinguish a cached {@code null} result from a miss. */
    public static final Object NULL_SENTINEL = new Object();

    private static final ThreadLocal<Integer> AUTHORIZATION_BYPASS_DEPTH = ThreadLocal.withInitial(() -> 0);

    // Admin tools, imports and legacy SQL writers can change these tables without
    // passing through the Spring proxies. Reuse lookups only within one HTTP request.
    private static final Set<String> REQUEST_CACHES = Set.of(
            CacheConfig.PROPERTIES, CacheConfig.PROVIDER_PREFERENCES, CacheConfig.SYSTEM_PREFERENCES,
            CacheConfig.ENCOUNTER_FORMS, CacheConfig.SEC_USER_ROLES, CacheConfig.SEC_OBJ_PRIVILEGES,
            CacheConfig.SEC_ROLES, CacheConfig.PROVIDERS, CacheConfig.MY_GROUPS,
            CacheConfig.CLINIC_LOCATIONS, CacheConfig.BILLING_PAYMENT_TYPES, CacheConfig.CONSULTATION_SERVICE_NAMES,
            CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAMS, CacheConfig.PROGRAM_PROVIDERS);
    private static final ThreadLocal<Map<Cache, RequestStore>> REQUEST_STORES = new ThreadLocal<>();

    private record RequestStore(long generation, Cache cache) {
    }

    /** Isolates mutable lookups for the lifetime of the enclosing servlet request. */
    public static BypassScope openRequestScope() {
        Map<Cache, RequestStore> previous = REQUEST_STORES.get();
        REQUEST_STORES.set(new HashMap<>());
        return () -> {
            if (previous == null) {
                REQUEST_STORES.remove();
            } else {
                REQUEST_STORES.set(previous);
            }
        };
    }

    /** Whether mutable lookup keys will be discarded at the end of this request. */
    public static boolean isRequestScopeActive() {
        return REQUEST_STORES.get() != null;
    }

    static Cache lookupStore(Cache target, long generation) {
        Map<Cache, RequestStore> stores = REQUEST_STORES.get();
        if (stores == null || !REQUEST_CACHES.contains(target.getName())) {
            return target;
        }
        RequestStore store = stores.get(target);
        // A concurrent or REQUIRES_NEW writer invalidates live requests as well.
        if (store == null || store.generation() != generation) {
            store = new RequestStore(generation, new ConcurrentMapCache(target.getName()));
            stores.put(target, store);
        }
        return store.cache();
    }

    /** Writable transactions need managed entities and must see their own edits. */
    public static boolean isCacheableReadContext() {
        return !TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly();
    }

    /** Defer normal invalidations until commit. Independent transactions use evictAll instead. */
    public static void clearCaches(CacheManager manager, String... names) {
        for (String name : names) {
            Cache cache = resolveCache(manager, name);
            if (cache != null) {
                cache.clear();
            }
        }
    }

    private DaoCacheSupport() {
    }

    /**
     * AutoCloseable scope handle that does not throw checked exceptions.
     */
    @FunctionalInterface
    public interface BypassScope extends AutoCloseable {
        @Override
        void close();
    }

    /**
     * Enters a thread-local scope in which authorization caches ({@code secObjPrivileges},
     * {@code secUserRoles}, {@code secRoles}) are bypassed so reads query the database directly.
     * Supports re-entrant nesting.
     *
     * @return BypassScope handle that restores the previous bypass depth on {@link BypassScope#close()}
     */
    public static BypassScope bypassAuthorizationCaches() {
        int previous = AUTHORIZATION_BYPASS_DEPTH.get();
        AUTHORIZATION_BYPASS_DEPTH.set(previous + 1);
        return () -> {
            int current = AUTHORIZATION_BYPASS_DEPTH.get();
            if (current <= 1) {
                AUTHORIZATION_BYPASS_DEPTH.remove();
            } else {
                AUTHORIZATION_BYPASS_DEPTH.set(current - 1);
            }
        };
    }

    /**
     * Returns whether authorization caches are currently bypassed on this thread.
     *
     * @return boolean {@code true} when inside a {@link #bypassAuthorizationCaches()} scope
     */
    public static boolean isAuthorizationCacheBypassed() {
        Integer depth = AUTHORIZATION_BYPASS_DEPTH.get();
        return depth != null && depth > 0;
    }

    /**
     * Resolves the named {@link Cache}, returning {@code null} when caching is inactive
     * ({@code cacheManager == null} or {@link NoOpCacheManager}).
     *
     * @param cacheManager CacheManager the injected cache manager, may be {@code null}
     * @param cacheName    String the configured cache name constant from {@link CacheConfig}
     * @return Cache the resolved cache, or {@code null} when caching is disabled in this context
     * @throws IllegalStateException if an active {@link CacheManager} does not define {@code cacheName}
     */
    public static Cache resolveCache(CacheManager cacheManager, String cacheName) {
        if (cacheManager == null || cacheManager instanceof NoOpCacheManager) {
            return null;
        }
        Cache cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            throw new IllegalStateException("Cache not configured: " + cacheName);
        }
        return cache;
    }

    /**
     * Resolves an authorization {@link Cache}, returning {@code null} when caching is inactive or
     * when {@link #isAuthorizationCacheBypassed()} is {@code true}.
     *
     * @param cacheManager CacheManager the injected cache manager, may be {@code null}
     * @param cacheName    String the configured cache name constant from {@link CacheConfig}
     * @return Cache the resolved cache, or {@code null} when disabled or bypassed
     * @throws IllegalStateException if an active {@link CacheManager} does not define {@code cacheName}
     */
    public static Cache resolveAuthorizationCache(CacheManager cacheManager, String cacheName) {
        if (isAuthorizationCacheBypassed()) {
            return null;
        }
        return resolveCache(cacheManager, cacheName);
    }

    /**
     * Builds an immutable key for an IN query. Ordering and repeated names do not
     * affect the result. A null element leaves the query to the database uncached.
     *
     * @param scope the lookup type and any additional predicates, such as provider
     * @param names requested names or codes
     * @return the compound key, or null for an empty or ambiguous input
     */
    public static SimpleKey sortedNamesKey(Object scope, Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return null;
        }
        TreeSet<String> sorted = new TreeSet<>();
        for (String name : names) {
            if (name == null) {
                return null;
            }
            sorted.add(name);
        }
        return new SimpleKey(scope, List.copyOf(sorted));
    }

    /**
     * Captures the cache's current invalidation generation (or the current transaction's baseline
     * generation) before executing a database query so a subsequent {@link #put(Cache, Object, Object, long)}
     * or {@link #putNullable(Cache, Object, Object, long)} discards stale results if an invalidation
     * commits in the interim.
     *
     * @param cache Cache the target cache, may be {@code null}
     * @return long the captured invalidation generation, or {@code 0L} for non-generation-tracked caches
     */
    public static long captureGeneration(Cache cache) {
        if (cache instanceof TransactionAwareCacheService.ReadYourWritesTransactionAwareCache txCache) {
            return txCache.captureGeneration();
        }
        return 0L;
    }

    /**
     * Samples the live store before or after assembling a result from several keys.
     * Keep using {@link #captureGeneration(Cache)} for database fills, whose validity
     * depends on when the transaction began.
     */
    public static long snapshotGeneration(Cache cache) {
        return cache instanceof TransactionAwareCacheService.ReadYourWritesTransactionAwareCache txCache
                ? txCache.snapshotGeneration() : 0L;
    }

    /**
     * Stores a non-null value in the cache only if no invalidation has committed since
     * {@code expectedGeneration} was captured via {@link #captureGeneration(Cache)}.
     *
     * @param cache              Cache the target cache, may be {@code null}
     * @param key                Object the cache key
     * @param value              Object the value to store
     * @param expectedGeneration long generation captured before the database read
     */
    public static void put(Cache cache, Object key, Object value, long expectedGeneration) {
        if (cache == null) {
            return;
        }
        if (cache instanceof TransactionAwareCacheService.ReadYourWritesTransactionAwareCache txCache) {
            txCache.putWithGeneration(key, value, expectedGeneration);
        } else {
            cache.put(key, value);
        }
    }

    /**
     * Stores a possibly-{@code null} value in the cache using {@link #NULL_SENTINEL} so missing
     * entries are cached as negative hits.
     *
     * @param cache Cache the target cache, may be {@code null}
     * @param key   Object the cache key
     * @param value Object the value to store, or {@code null}
     */
    public static void putNullable(Cache cache, Object key, Object value) {
        if (cache == null) {
            return;
        }
        cache.put(key, value == null ? NULL_SENTINEL : value);
    }

    /**
     * Stores a possibly-{@code null} value in the cache using {@link #NULL_SENTINEL} only if no
     * invalidation has committed since {@code expectedGeneration} was captured.
     *
     * @param cache              Cache the target cache, may be {@code null}
     * @param key                Object the cache key
     * @param value              Object the value to store, or {@code null}
     * @param expectedGeneration long generation captured before the database read
     */
    public static void putNullable(Cache cache, Object key, Object value, long expectedGeneration) {
        put(cache, key, value == null ? NULL_SENTINEL : value, expectedGeneration);
    }

    /**
     * Extracts a cached value from a {@link Cache.ValueWrapper}, translating
     * {@link #NULL_SENTINEL} back to {@code null}.
     *
     * @param wrapper Cache.ValueWrapper non-null wrapper returned by {@link Cache#get(Object)}
     * @param <T>     expected value type
     * @return T the unwrapped value, or {@code null} if {@link #NULL_SENTINEL} was cached
     */
    @SuppressWarnings("unchecked")
    public static <T> T unwrapNullable(Cache.ValueWrapper wrapper) {
        Object value = wrapper.get();
        return value == NULL_SENTINEL ? null : (T) value;
    }

    /**
     * Immediately invalidates independently committed batch and JDBC writes, including
     * successful chunks preceding a failure or a surrounding rollback. Safe no-op when
     * {@code cacheManager} is {@code null} or {@link NoOpCacheManager}.
     *
     * @param cacheManager CacheManager the cache manager, may be {@code null}
     * @param cacheNames   String... cache names to clear
     */
    public static void evictAll(CacheManager cacheManager, String... cacheNames) {
        if (cacheManager == null || cacheManager instanceof NoOpCacheManager || cacheNames == null) {
            return;
        }
        for (String cacheName : cacheNames) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.invalidate();
            }
        }
    }

    /**
     * Evicts all entries from each named cache using the Spring context's {@link CacheManager}
     * when available (for non-Spring JDBC writers such as {@code PhoneReviewDao} or startup hooks).
     * Never throws if Spring has not been initialized.
     *
     * @param cacheNames String... cache names to clear
     */
    public static void evictAllFromSpringContext(String... cacheNames) {
        if (cacheNames == null || cacheNames.length == 0 || SpringUtils.getBeanFactory() == null) {
            return;
        }
        try {
            CacheManager manager = SpringUtils.getBean(CacheManager.class);
            evictAll(manager, cacheNames);
        } catch (NoSuchBeanDefinitionException ignored) {
            // Standalone / CLI / unit-test contexts without a CacheManager bean need no eviction.
        }
    }

    /**
     * Returns a defensive copy of a mutable {@link Date}, or {@code null}.
     *
     * @param source Date the date to copy, may be {@code null}
     * @return Date a fresh {@link Date} with the same epoch millis, or {@code null}
     */
    public static Date copyDate(Date source) {
        return source == null ? null : new Date(source.getTime());
    }

    /**
     * Returns a defensive copy of a mutable {@link Calendar}, or {@code null}.
     *
     * @param source Calendar the calendar to copy, may be {@code null}
     * @return Calendar a cloned {@link Calendar}, or {@code null}
     */
    public static Calendar copyCalendar(Calendar source) {
        return source == null ? null : (Calendar) source.clone();
    }
}
