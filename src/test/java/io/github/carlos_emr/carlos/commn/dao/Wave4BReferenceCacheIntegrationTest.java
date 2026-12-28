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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;

import com.github.benmanes.caffeine.cache.Cache;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests covering Track 4B SQL sargability and guarded Caffeine reference caches
 * (detached copy isolation, read-write transaction bypass, and write/cross-DAO eviction).
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("cache")
@DisplayName("Wave 4B reference-data caches and SQL sargability")
@TestPropertySource(properties = "carlos.cache.singleNodeAuthorization=true")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class Wave4BReferenceCacheIntegrationTest extends CarlosTestBase {

    @Autowired private BillingServiceDao billingServiceDao;
    @Autowired private ClinicLocationDao clinicLocationDao;
    @Autowired private BillingPaymentTypeDao billingPaymentTypeDao;
    @Autowired private ConsultationServiceDao consultationServiceDao;
    @Autowired private SiteDao siteDao;
    @Autowired private ProgramDao programDao;
    @Autowired private ProgramProviderDAO programProviderDAO;
    @Autowired private CacheManager cacheManager;
    @Autowired private PlatformTransactionManager transactionManager;

    private TransactionTemplate writeTx;
    private TransactionTemplate readOnlyTx;

    private final List<Integer> clinicLocationIds = new ArrayList<>();
    private final List<Integer> paymentTypeIds = new ArrayList<>();
    private final List<Integer> consultServiceIds = new ArrayList<>();
    private final List<Integer> billingServiceIds = new ArrayList<>();
    private final List<Integer> siteIds = new ArrayList<>();
    private final List<Integer> programIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        writeTx = new TransactionTemplate(transactionManager);
        writeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        readOnlyTx = new TransactionTemplate(transactionManager);
        readOnlyTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        readOnlyTx.setReadOnly(true);

        clearAllTrackedCaches();
    }

    @AfterEach
    void tearDown() {
        clearAllTrackedCaches();
        writeTx.executeWithoutResult(status -> {
            for (Integer id : clinicLocationIds) {
                clinicLocationDao.remove(id);
            }
            for (Integer id : paymentTypeIds) {
                billingPaymentTypeDao.remove(id);
            }
            for (Integer id : consultServiceIds) {
                consultationServiceDao.remove(id);
            }
            for (Integer id : billingServiceIds) {
                billingServiceDao.remove(id);
            }
            for (Integer id : siteIds) {
                siteDao.remove(id);
            }
            for (Integer id : programIds) {
                programDao.removeProgram(id);
            }
        });
        clearAllTrackedCaches();
    }

    @Test
    @DisplayName("should match only underscore-prefixed private billing codes using sargable escaped LIKE")
    void shouldMatchOnlyUnderscorePrefixedCodes_whenQueryingPrivateBillingCodes() {
        writeTx.executeWithoutResult(status -> {
            BillingService priv = new BillingService();
            priv.setServiceCode("_PRIV99");
            priv.setDescription("Synthetic Private");
            priv.setRegion("ON");
            billingServiceDao.persist(priv);
            billingServiceIds.add(priv.getId());

            BillingService regular = new BillingService();
            regular.setServiceCode("A9999");
            regular.setDescription("Synthetic Regular");
            regular.setRegion("ON");
            billingServiceDao.persist(regular);
            billingServiceIds.add(regular.getId());
        });

        List<io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode> results =
                readOnlyTx.execute(status -> billingServiceDao.finAllPrivateCodes());

        assertThat(results)
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.PrivateBillingCode::serviceCode)
                .contains("_PRIV99")
                .doesNotContain("A9999");
    }

    @Test
    @DisplayName("should cache ClinicLocation reads with detached copies and evict on removeByClinicLocationNo")
    void shouldCacheAndEvictClinicLocations_preservingDetachedCopyIsolation() {
        writeTx.executeWithoutResult(status -> {
            ClinicLocation loc = new ClinicLocation();
            loc.setClinicNo(1);
            loc.setClinicLocationNo("W4B1");
            loc.setClinicLocationName("FAKE Clinic W4B");
            clinicLocationDao.persist(loc);
            clinicLocationIds.add(loc.getId());
        });

        List<ClinicLocation> first = clinicLocationDao.findByClinicNo(1);
        assertThat(cacheSize(CacheConfig.CLINIC_LOCATIONS)).isPositive();
        first.stream().filter(l -> "W4B1".equals(l.getClinicLocationNo()))
                .forEach(l -> l.setClinicLocationName("MUTATED_BY_CALLER"));

        List<ClinicLocation> second = clinicLocationDao.findByClinicNo(1);
        assertThat(second)
                .filteredOn(l -> "W4B1".equals(l.getClinicLocationNo()))
                .extracting(ClinicLocation::getClinicLocationName)
                .containsExactly("FAKE Clinic W4B");

        writeTx.executeWithoutResult(status -> clinicLocationDao.removeByClinicLocationNo("W4B1"));
        clinicLocationIds.clear();

        assertThat(cacheSize(CacheConfig.CLINIC_LOCATIONS)).isZero();
        assertThat(clinicLocationDao.searchVisitLocation("W4B1")).isNull();
    }

    @Test
    @DisplayName("should isolate ConsultationServiceDao.findActiveNames Object[] arrays from caller mutation")
    void shouldIsolateObjectArrays_fromFindActiveNamesCacheHits() {
        writeTx.executeWithoutResult(status -> {
            ConsultationServices svc = new ConsultationServices();
            svc.setServiceDesc("FAKE Cardiology W4B");
            svc.setActive("1");
            consultationServiceDao.persist(svc);
            consultServiceIds.add(svc.getServiceId());
        });

        @SuppressWarnings({"unchecked", "rawtypes"})
        List<Object[]> first = (List) consultationServiceDao.findActiveNames();
        assertThat(cacheSize(CacheConfig.CONSULTATION_SERVICE_NAMES)).isEqualTo(1);
        for (Object[] row : first) {
            if ("FAKE Cardiology W4B".equals(row[1])) {
                row[1] = "POISONED_DESC";
            }
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        List<Object[]> second = (List) consultationServiceDao.findActiveNames();
        assertThat(second)
                .extracting(r -> r[1])
                .contains("FAKE Cardiology W4B")
                .doesNotContain("POISONED_DESC");
    }

    @Test
    @DisplayName("should bypass cache inside active read-write transactions so JPA dirty checking still works")
    void shouldBypassCacheInReadWriteTransaction_preservingJpaDirtyChecking() {
        Integer ptId = writeTx.execute(status -> {
            BillingPaymentType pt = new BillingPaymentType();
            pt.setPaymentType("FAKE_W4B_PAY");
            billingPaymentTypeDao.persist(pt);
            paymentTypeIds.add(pt.getId());
            return pt.getId();
        });

        // Warm cache in read-only path.
        BillingPaymentType cached = billingPaymentTypeDao.getPaymentTypeByName("FAKE_W4B_PAY");
        assertThat(cached).isNotNull();
        assertThat(cacheSize(CacheConfig.BILLING_PAYMENT_TYPES)).isPositive();

        // Inside a read-write transaction, getPaymentTypeByName must return a managed entity so dirty-checking persists!
        writeTx.executeWithoutResult(status -> {
            BillingPaymentType managed = billingPaymentTypeDao.getPaymentTypeByName("FAKE_W4B_PAY");
            assertThat(managed).isNotNull();
            assertThat(managed.getId()).isEqualTo(ptId);
            managed.setPaymentType("FAKE_W4B_PAY_RENAMED");
        });

        // A managed update has no DAO write annotation to clear the old name.
        assertThat(billingPaymentTypeDao.getPaymentTypeByName("FAKE_W4B_PAY")).isNull();
        assertThat(billingPaymentTypeDao.findIdByName("FAKE_W4B_PAY_RENAMED")).isEqualTo(ptId);
    }

    @Test
    @DisplayName("should cache Site with detached HashSet providers and evict on save")
    void shouldCacheSiteWithDetachedProviders_andEvictOnSave() {
        Site created = writeTx.execute(status -> {
            Site s = new Site("FAKE Site W4B", "FSW", "#ffffff", (byte) 1);
            siteDao.persist(s);
            siteIds.add(s.getSiteId());
            return s;
        });

        Site cached = siteDao.getById(created.getSiteId());
        assertThat(cached).isNotNull();
        assertThat(cacheSize(CacheConfig.SITES)).isPositive();
        if (cached.getProviders() != null) {
            assertThat(cached.getProviders().getClass().getName()).doesNotContain("hibernate");
        }

        // Write evicts SITES cache.
        writeTx.executeWithoutResult(status -> {
            Site managed = siteDao.find(created.getSiteId());
            managed.setShortName("FSW2");
            siteDao.merge(managed);
        });
        assertThat(cacheSize(CacheConfig.SITES)).isZero();
        assertThat(siteDao.getById(created.getSiteId()).getShortName()).isEqualTo("FSW2");
    }

    @Test
    @DisplayName("should cache Program reads programmatically and cross-evict PROGRAMS and PROGRAM_PROVIDERS on saveProgram")
    void shouldCacheProgramsAndCrossEvictProgramProviders_onSaveProgram() {
        Integer progId = writeTx.execute(status -> {
            Program p = new Program();
            p.setName("FAKE Program W4B");
            p.setType(Program.SERVICE_TYPE);
            p.setProgramStatus(Program.PROGRAM_STATUS_ACTIVE);
            programDao.saveProgram(p);
            programIds.add(p.getId());
            return p.getId();
        });

        // Self-invoking read method getProgramName -> getProgram must hit/populate PROGRAMS cache.
        assertThat(programDao.getProgramName(progId)).isEqualTo("FAKE Program W4B");
        assertThat(cacheSize(CacheConfig.PROGRAMS)).isPositive();

        // Warm PROGRAM_PROVIDERS cache with a domain membership check.
        assertThat(programProviderDAO.isThisProgramInProgramDomain("999998", progId)).isFalse();
        assertThat(cacheSize(CacheConfig.PROGRAM_PROVIDERS)).isPositive();

        // Saving a program must evict BOTH PROGRAMS and PROGRAM_PROVIDERS.
        writeTx.executeWithoutResult(status -> {
            Program p = programDao.getProgram(progId);
            p.setName("FAKE Program W4B Updated");
            programDao.saveProgram(p);
        });

        assertThat(cacheSize(CacheConfig.PROGRAMS)).isZero();
        assertThat(cacheSize(CacheConfig.PROGRAM_PROVIDERS)).isZero();
        assertThat(programDao.getProgramName(progId)).isEqualTo("FAKE Program W4B Updated");
    }

    @Test
    @DisplayName("should reject an old managed site after a nested writer invalidates the cache")
    void shouldDiscardStaleSite_whenWriterCommitsBetweenTwoReads() {
        Integer id = writeTx.execute(status -> {
            Site site = new Site("FAKE Site Snapshot", "OLD", "#ffffff", (byte) 1);
            siteDao.persist(site);
            siteIds.add(site.getSiteId());
            return site.getSiteId();
        });

        readOnlyTx.executeWithoutResult(outer -> {
            assertThat(siteDao.getAllSites()).extracting(Site::getSiteId).contains(id);
            writeTx.executeWithoutResult(inner -> {
                Site site = siteDao.find(id);
                site.setShortName("NEW");
                siteDao.merge(site);
            });
            // find() reuses the older managed entity despite the cache miss.
            assertThat(siteDao.getById(id).getShortName()).isEqualTo("OLD");
        });

        assertThat(cacheSize(CacheConfig.SITES)).isZero();
        assertThat(siteDao.getById(id).getShortName()).isEqualTo("NEW");
    }

    @Test
    @DisplayName("should discard a concurrent cache fill even when only the first batch commits")
    void shouldEvictClinicLocations_whenSecondIndependentBatchFails() {
        ClinicLocation location = new ClinicLocation();
        location.setClinicNo(1);
        location.setClinicLocationNo("W4B2");
        location.setClinicLocationName("FAKE Independent Batch");
        List<ClinicLocation> rows = new AbstractList<>() {
            @Override
            public ClinicLocation get(int index) {
                if (index == 0) {
                    // Simulate a reader between the initial eviction and the first independent commit.
                    readOnlyTx.executeWithoutResult(reader -> clinicLocationDao.findByClinicNo(1));
                    assertThat(cacheSize(CacheConfig.CLINIC_LOCATIONS)).isPositive();
                    return location;
                }
                throw new IllegalStateException("Second batch unavailable");
            }

            @Override
            public int size() {
                return 2;
            }
        };

        assertThatThrownBy(() -> clinicLocationDao.batchPersistWithIndependentCommits(rows, 1))
                .hasStackTraceContaining("Second batch unavailable");
        assertThat(location.getId()).isNotNull();
        clinicLocationIds.add(location.getId());
        assertThat(cacheSize(CacheConfig.CLINIC_LOCATIONS)).isZero();
        assertThat(clinicLocationDao.findByClinicNo(1)).extracting(ClinicLocation::getId)
                .contains(location.getId());
    }

    @Test
    @DisplayName("should keep site and group names distinct when either contains a colon")
    void shouldUseDistinctSiteCountKeys_whenTheSeparatorAppearsInAName() {
        siteDao.site_searchmygroupcount("A:B", "C");
        siteDao.site_searchmygroupcount("A", "B:C");
        assertThat(cacheSize(CacheConfig.SITES)).isEqualTo(2);
    }

    private long cacheSize(String cacheName) {
        org.springframework.cache.Cache springCache = cacheManager.getCache(cacheName);
        assertThat(springCache).isNotNull();
        @SuppressWarnings("unchecked")
        Cache<Object, Object> nativeCache = (Cache<Object, Object>) springCache.getNativeCache();
        nativeCache.cleanUp();
        return nativeCache.estimatedSize();
    }

    private void clearAllTrackedCaches() {
        for (String name : List.of(
                CacheConfig.CLINIC_LOCATIONS,
                CacheConfig.BILLING_PAYMENT_TYPES,
                CacheConfig.CONSULTATION_SERVICE_NAMES,
                CacheConfig.SITES,
                CacheConfig.PROVIDER_SITES,
                CacheConfig.PROGRAMS,
                CacheConfig.PROGRAM_PROVIDERS)) {
            org.springframework.cache.Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}
