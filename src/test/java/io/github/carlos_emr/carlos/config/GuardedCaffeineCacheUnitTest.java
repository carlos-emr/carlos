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
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDaoImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAOImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramTeamDAOImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SiteDaoImpl;
import io.github.carlos_emr.carlos.daos.security.SecProviderDaoImpl;
import io.github.carlos_emr.carlos.daos.security.SecroleDaoImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link GuardedCaffeineCache}, {@link ReferenceDataCacheSupport}, and
 * cross-DAO {@code @CacheEvict} wiring contracts.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("cache")
@Tag("fast")
@DisplayName("GuardedCaffeineCache and cross-DAO eviction contracts")
class GuardedCaffeineCacheUnitTest {

    @AfterEach
    void clearTransactionSynchronizationState() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    @Test
    @DisplayName("should drop stale put when cache was cleared after generation capture")
    void shouldDropStalePut_whenClearedBetweenMissAndWriteBack() {
        GuardedCaffeineCache cache = new GuardedCaffeineCache("test",
                Caffeine.newBuilder().maximumSize(10).expireAfterWrite(Duration.ofMinutes(5)).build());

        long capturedGen = cache.currentGeneration();
        cache.clear();

        boolean stored = cache.putIfGenerationMatches("k1", "staleValue", capturedGen);

        assertThat(stored).isFalse();
        assertThat(cache.get("k1")).isNull();
    }

    @Test
    @DisplayName("should store value when generation is unchanged")
    void shouldStoreValue_whenGenerationUnchanged() {
        GuardedCaffeineCache cache = new GuardedCaffeineCache("test",
                Caffeine.newBuilder().maximumSize(10).expireAfterWrite(Duration.ofMinutes(5)).build());

        long capturedGen = cache.currentGeneration();
        boolean stored = cache.putIfGenerationMatches("k1", "freshValue", capturedGen);

        assertThat(stored).isTrue();
        assertThat(cache.get("k1")).isNotNull();
        assertThat(cache.get("k1").get()).isEqualTo("freshValue");
    }

    @Test
    @DisplayName("should bypass cache inside active read-write transaction and allow read-only or no transaction")
    void shouldBypassCache_onlyInsideActiveReadWriteTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        assertThat(ReferenceDataCacheSupport.isCacheableReadContext()).isTrue();

        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(true);
        assertThat(ReferenceDataCacheSupport.isCacheableReadContext()).isTrue();

        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
        assertThat(ReferenceDataCacheSupport.isCacheableReadContext()).isFalse();
    }

    @Test
    @DisplayName("should declare cross-cache evictions on all participating writer DAOs")
    void shouldDeclareCrossCacheEvictions_onAllWriterDaos() throws Exception {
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
