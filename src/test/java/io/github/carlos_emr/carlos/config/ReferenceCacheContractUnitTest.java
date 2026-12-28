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

import java.lang.reflect.Method;
import java.util.AbstractList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDaoImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAOImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramTeamDAOImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SiteDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.daos.security.SecProviderDaoImpl;
import io.github.carlos_emr.carlos.daos.security.SecroleDaoImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.annotation.Caching;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TransactionAwareCacheService}, {@link DaoCacheSupport}, and
 * cross-DAO {@code @CacheEvict} wiring contracts.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("cache")
@Tag("fast")
@DisplayName("TransactionAwareCacheService and cross-DAO eviction contracts")
class ReferenceCacheContractUnitTest {

    @AfterEach
    void clearTransactionSynchronizationState() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDistinguishMissingSiteFromLookupFailure_withAndWithoutCaching(boolean cached) {
        var dao = new SiteDaoImpl();
        if (cached) {
            dao.setCacheManager(new ConcurrentMapCacheManager(CacheConfig.SITES));
        }
        var failure = new PersistenceException("Site lookup unavailable");
        when(siteQuery(dao).getSingleResultOrNull()).thenReturn(null).thenThrow(failure);

        assertThat(dao.findByName("FAKE North")).isNull();
        assertThatThrownBy(() -> dao.findByName("FAKE North")).isSameAs(failure);
    }

    @Test
    void shouldShareSiteSnapshotsAndRefreshCompleteResults_whenOneSiteExpires() {
        var dao = new SiteDaoImpl();
        var manager = new ConcurrentMapCacheManager(CacheConfig.SITES);
        dao.setCacheManager(manager);
        var cache = manager.getCache(CacheConfig.SITES);
        var north = new Site();
        north.setSiteId(1);
        north.setName("FAKE North");
        var south = new Site();
        south.setSiteId(2);
        south.setName("FAKE South");
        var query = siteQuery(dao);
        when(query.getResultList()).thenReturn(List.of(south, north));

        dao.getActiveSitesByProviderNo("FAKE1").getFirst().setName("Changed by caller");
        var snapshot = cache.get("byId:1", Site.class);
        assertThat(snapshot.getName()).isEqualTo("FAKE North");
        dao.getActiveSitesByProviderNo("FAKE2");
        assertThat(cache.get("activeByProvider:FAKE1").get()).isEqualTo(List.of(1, 2));
        assertThat(cache.get("activeByProvider:FAKE2").get()).isEqualTo(List.of(1, 2));
        assertThat(cache.get("byId:1", Site.class)).isSameAs(snapshot);
        assertThat(dao.getActiveSitesByProviderNo("FAKE1")).extracting(Site::getName)
                .containsExactly("FAKE North", "FAKE South");
        verify(query, times(2)).getResultList();

        cache.evict("byId:2");
        assertThat(dao.getActiveSitesByProviderNo("FAKE2")).extracting(Site::getSiteId)
                .containsExactly(1, 2);
        verify(query, times(3)).getResultList();
    }

    @Test
    void shouldReloadMembership_whenSiteIsRepopulatedBetweenCacheReads() {
        var dao = new SiteDaoImpl();
        var manager = new TransactionAwareCacheService(new ConcurrentMapCacheManager(CacheConfig.SITES));
        dao.setCacheManager(manager);
        var cache = manager.getCache(CacheConfig.SITES);
        var query = siteQuery(dao);
        when(query.getResultList()).thenReturn(List.of());

        // Start at the current global sequence so both transaction baseline reads are identical.
        cache.clear();
        cache.put("activeByProvider:FAKE1", new AbstractList<Integer>() {
            @Override
            public int size() {
                return 1;
            }

            @Override
            public Integer get(int index) {
                // The caller already holds the old IDs. Another thread commits a transfer
                // and a lookup for a different provider refills the shared site snapshot.
                CompletableFuture.runAsync(() -> {
                    cache.clear();
                    var changedSite = new Site();
                    changedSite.setSiteId(1);
                    cache.put("byId:1", changedSite);
                }).join();
                return 1;
            }
        });
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        manager.afterBegin(new SimpleTransactionStatus(), null);

        assertThat(dao.getActiveSitesByProviderNo("FAKE1")).isEmpty();
        verify(query).getResultList();
    }

    @Test
    void shouldPropagateCacheWriteFailure_whenSiteExists() {
        var dao = new SiteDaoImpl();
        var manager = mock(CacheManager.class);
        var cache = mock(Cache.class);
        when(manager.getCache(CacheConfig.SITES)).thenReturn(cache);
        dao.setCacheManager(manager);
        when(siteQuery(dao).getSingleResultOrNull()).thenReturn(new Site());
        var failure = new IllegalStateException("Site cache unavailable");
        doThrow(failure).when(cache).put(any(), any());

        assertThatThrownBy(() -> dao.findByName("FAKE North")).isSameAs(failure);
    }

    @SuppressWarnings("unchecked")
    private static TypedQuery<Site> siteQuery(SiteDaoImpl dao) {
        var entityManager = mock(EntityManager.class);
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        TypedQuery<Site> query = mock(TypedQuery.class, RETURNS_SELF);
        when(entityManager.createQuery(anyString(), eq(Site.class))).thenReturn(query);
        return query;
    }

    @Test
    @DisplayName("should drop stale put when cache was cleared after generation capture")
    void shouldDropStalePut_whenClearedBetweenMissAndWriteBack() {
        var cache = new TransactionAwareCacheService(new ConcurrentMapCacheManager("test")).getCache("test");

        long capturedGen = DaoCacheSupport.captureGeneration(cache);
        cache.clear();

        DaoCacheSupport.put(cache, "k1", "staleValue", capturedGen);

        assertThat(cache.get("k1")).isNull();
    }

    @Test
    @DisplayName("should store value when generation is unchanged")
    void shouldStoreValue_whenGenerationUnchanged() {
        var cache = new TransactionAwareCacheService(new ConcurrentMapCacheManager("test")).getCache("test");

        long capturedGen = DaoCacheSupport.captureGeneration(cache);
        DaoCacheSupport.put(cache, "k1", "freshValue", capturedGen);

        assertThat(cache.get("k1")).isNotNull();
        assertThat(cache.get("k1").get()).isEqualTo("freshValue");
    }

    @Test
    @DisplayName("should bypass cache inside active read-write transaction and allow read-only or no transaction")
    void shouldBypassCache_onlyInsideActiveReadWriteTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        assertThat(DaoCacheSupport.isCacheableReadContext()).isTrue();

        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        assertThat(DaoCacheSupport.isCacheableReadContext()).isTrue();

        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        assertThat(DaoCacheSupport.isCacheableReadContext()).isFalse();
    }

    @Test
    @DisplayName("should declare cross-cache evictions on all participating writer DAOs")
    void shouldDeclareCrossCacheEvictions_onAllWriterDaos() {
        assertEvicts(SiteDaoImpl.class, "save", CacheConfig.SITES, CacheConfig.PROVIDER_SITES);
        assertEvicts(ProviderSiteDaoImpl.class, "persist", CacheConfig.PROVIDER_SITES, CacheConfig.SITES);
        assertEvicts(MyGroupDaoImpl.class, "deleteGroupMember", CacheConfig.SITES);
        assertEvicts(MyGroupDaoImpl.class, "persist", CacheConfig.SITES);
        assertEvicts(ProviderDaoImpl.class, "updateProvider",
                CacheConfig.PROVIDER_NAMES, CacheConfig.ACTIVE_PROVIDERS, CacheConfig.ACTIVE_PROVIDER_SUMMARIES,
                CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProviderDataDaoImpl.class, "persist",
                CacheConfig.PROVIDER_NAMES, CacheConfig.ACTIVE_PROVIDERS, CacheConfig.ACTIVE_PROVIDER_SUMMARIES,
                CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(SecProviderDaoImpl.class, "saveOrUpdate",
                CacheConfig.PROVIDER_NAMES, CacheConfig.ACTIVE_PROVIDERS, CacheConfig.ACTIVE_PROVIDER_SUMMARIES,
                CacheConfig.SITES, CacheConfig.PROVIDER_SITES, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramDaoImpl.class, "saveProgram", CacheConfig.PROGRAMS, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramDaoImpl.class, "removeProgram", CacheConfig.PROGRAMS, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramDaoImpl.class, "resetHoldingTank", CacheConfig.PROGRAMS, CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramProviderDAOImpl.class, "saveProgramProvider", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramProviderDAOImpl.class, "deleteProgramProvider", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramProviderDAOImpl.class, "deleteProgramProviderByProgramId", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramProviderDAOImpl.class, "updateProviderRole", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramTeamDAOImpl.class, "saveProgramTeam", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(ProgramTeamDAOImpl.class, "deleteProgramTeam", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(SecroleDaoImpl.class, "save", CacheConfig.PROGRAM_PROVIDERS);
        assertEvicts(SecRoleDaoImpl.class, "persist", CacheConfig.PROGRAM_PROVIDERS);
    }

    private static void assertEvicts(Class<?> daoClass, String methodName, String... expectedCaches) {
        Method target = null;
        for (Method m : daoClass.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && !m.isBridge()) {
                target = m;
                break;
            }
        }
        assertThat(target)
                .as("%s.%s must exist", daoClass.getSimpleName(), methodName)
                .isNotNull();

        Set<String> evicted = new HashSet<>();
        CacheEvict single = AnnotatedElementUtils.findMergedAnnotation(target, CacheEvict.class);
        if (single != null) {
            for (String name : single.cacheNames()) {
                evicted.add(name);
            }
        }
        Caching caching = AnnotatedElementUtils.findMergedAnnotation(target, Caching.class);
        if (caching != null) {
            for (CacheEvict evict : caching.evict()) {
                for (String name : evict.value()) {
                    evicted.add(name);
                }
                for (String name : evict.cacheNames()) {
                    evicted.add(name);
                }
            }
        }
        assertThat(evicted)
                .as("%s.%s evicted caches", daoClass.getSimpleName(), methodName)
                .contains(expectedCaches);
    }
}
