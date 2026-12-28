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
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.config.CacheConfig;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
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
import static org.junit.jupiter.api.Assertions.assertAll;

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
    @Autowired private ProviderSiteDao providerSiteDao;
    @Autowired private AdmissionDao admissionDao;
    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;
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
    private final List<String> providerNos = new ArrayList<>();
    private final List<Integer> programIds = new ArrayList<>();
    private final List<Long> admissionIds = new ArrayList<>();
    private final List<Integer> demographicIds = new ArrayList<>();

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
            for (String providerNo : providerNos) {
                entityManager.remove(entityManager.getReference(Provider.class, providerNo));
            }
            for (Long id : admissionIds) {
                admissionDao.remove(id);
            }
            for (Integer id : demographicIds) {
                entityManager.remove(entityManager.getReference(Demographic.class, id));
            }
            for (Integer id : programIds) {
                programDao.removeProgram(id);
            }
        });
        clearAllTrackedCaches();
    }

    @Test
    void shouldDeleteUnrelatedProxiesWithoutLoadingThem_whenReferenceCachingIsEnabled() {
        writeTx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            var measurement = new Measurement();
            measurement.setType("BP");
            measurement.setDemographicId(1);
            measurement.setProviderNo("999998");
            measurement.setDateObserved(new java.util.Date());
            entityManager.persist(measurement);
            entityManager.flush();
            entityManager.clear();

            var proxy = entityManager.getReference(Measurement.class, measurement.getId());
            assertThat(org.hibernate.Hibernate.isInitialized(proxy)).isFalse();
            entityManager.remove(proxy);
            entityManager.flush();
            assertThat(org.hibernate.Hibernate.isInitialized(proxy)).isFalse();
            assertThat(entityManager.find(Measurement.class, measurement.getId())).isNull();
        });
    }

    @Test
    void shouldEvictOnlyOnCommittedRemoval_whenDeletingAReferenceByProxy() {
        Integer id = writeTx.execute(status -> {
            var payment = new BillingPaymentType();
            payment.setPaymentType("FAKE_W4B_REMOVE");
            entityManager.persist(payment);
            paymentTypeIds.add(payment.getId());
            return payment.getId();
        });
        assertThat(billingPaymentTypeDao.findIdByName("FAKE_W4B_REMOVE")).isEqualTo(id);
        writeTx.executeWithoutResult(status -> {
            entityManager.remove(entityManager.getReference(BillingPaymentType.class, id));
            entityManager.flush();
            status.setRollbackOnly();
        });
        assertThat(cacheSize(CacheConfig.BILLING_PAYMENT_TYPES)).isPositive();
        writeTx.executeWithoutResult(status ->
                entityManager.remove(entityManager.getReference(BillingPaymentType.class, id)));
        paymentTypeIds.remove(id);
        assertThat(billingPaymentTypeDao.findIdByName("FAKE_W4B_REMOVE")).isNull();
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
    void shouldRefreshReferenceData_whenLegacySqlUpdatesRowsBetweenRequests() {
        var location = new ClinicLocation();
        location.setClinicNo(1);
        location.setClinicLocationNo("W4B3");
        location.setClinicLocationName("FAKE Old Clinic");
        var payment = new BillingPaymentType();
        payment.setPaymentType("FAKE_W4B_OLD");
        var service = new ConsultationServices("FAKE Old Service");
        service.setActive(ConsultationServiceDao.ACTIVE);
        writeTx.executeWithoutResult(status -> {
            entityManager.persist(location);
            entityManager.persist(payment);
            entityManager.persist(service);
        });
        clinicLocationIds.add(location.getId());
        paymentTypeIds.add(payment.getId());
        consultServiceIds.add(service.getId());

        try (var _ = DaoCacheSupport.openRequestScope()) {
            assertThat(clinicLocationDao.searchVisitLocation("W4B3")).isEqualTo("FAKE Old Clinic");
            assertThat(billingPaymentTypeDao.findIdByName("FAKE_W4B_OLD")).isEqualTo(payment.getId());
            assertThat(activeServiceNames()).contains("FAKE Old Service");
        }

        writeTx.executeWithoutResult(status -> {
            entityManager.createNativeQuery("update clinic_location set clinic_location_name='FAKE New Clinic' where id=?1")
                    .setParameter(1, location.getId()).executeUpdate();
            entityManager.createNativeQuery("update billing_payment_type set payment_type='FAKE_W4B_NEW' where id=?1")
                    .setParameter(1, payment.getId()).executeUpdate();
            entityManager.createNativeQuery("update consultationServices set serviceDesc='FAKE New Service' where serviceId=?1")
                    .setParameter(1, service.getId()).executeUpdate();
        });

        try (var _ = DaoCacheSupport.openRequestScope()) {
            assertAll(
                    () -> assertThat(clinicLocationDao.searchVisitLocation("W4B3")).isEqualTo("FAKE New Clinic"),
                    () -> assertThat(billingPaymentTypeDao.findIdByName("FAKE_W4B_OLD")).isNull(),
                    () -> assertThat(activeServiceNames()).contains("FAKE New Service").doesNotContain("FAKE Old Service"));
        }
    }

    private List<String> activeServiceNames() {
        List<?> rows = consultationServiceDao.findActiveNames();
        return rows.stream().map(row -> (String) ((Object[]) row)[1]).toList();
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
        first.clear();

        List<ClinicLocation> second = clinicLocationDao.findByClinicNo(1);
        assertThat(second)
                .filteredOn(l -> "W4B1".equals(l.getClinicLocationNo()))
                .extracting(ClinicLocation::getClinicLocationName)
                .containsExactly("FAKE Clinic W4B");
        second.clear();
        clinicLocationDao.findAll().clear();
        assertThat(clinicLocationDao.findAll()).extracting(ClinicLocation::getClinicLocationNo).contains("W4B1");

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
        billingPaymentTypeDao.findAll().clear();
        List<BillingPaymentType> payments = billingPaymentTypeDao.findAll();
        assertThat(payments).extracting(BillingPaymentType::getId).contains(ptId);
        payments.clear();
        assertThat(billingPaymentTypeDao.findAll()).extracting(BillingPaymentType::getId).contains(ptId);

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
        assertThat(siteDao.findByName("FAKE missing site")).isNull();
        siteDao.findByName(created.getName()).setShortName("CHANGED");
        assertThat(siteDao.findByName(created.getName()).getShortName()).isEqualTo("FSW");

        // Write evicts SITES cache.
        writeTx.executeWithoutResult(status -> {
            Site managed = siteDao.find(created.getSiteId());
            managed.setShortName("FSW2");
            siteDao.merge(managed);
        });
        assertThat(cacheSize(CacheConfig.SITES)).isZero();
        assertThat(siteDao.getById(created.getSiteId()).getShortName()).isEqualTo("FSW2");
        assertThat(siteDao.findByName(created.getName()).getShortName()).isEqualTo("FSW2");
    }

    @Test
    void shouldRefreshBothMembershipLookups_whenOnlyTheManagedProviderCollectionChanges() {
        Integer siteId = writeTx.execute(status -> {
            Site site = new Site("FAKE Membership", "MEM", "#ffffff", (byte) 1);
            siteDao.persist(site);
            Provider provider = new Provider();
            provider.setProviderNo("W7541");
            provider.setLastName("Synthetic");
            provider.setFirstName("Provider");
            provider.setProviderType("doctor");
            provider.setSex("M");
            provider.setSpecialty("");
            provider.setLastUpdateUser("999998");
            provider.setLastUpdateDate(new java.util.Date());
            entityManager.persist(provider);
            site.setProviders(new java.util.HashSet<>(java.util.Set.of(provider)));
            return site.getSiteId();
        });
        providerNos.add("W7541");
        siteIds.add(siteId);
        assertThat(siteDao.getActiveSitesByProviderNo("W7541")).extracting(Site::getSiteId).containsExactly(siteId);
        assertThat(providerSiteDao.findByProviderNo("W7541")).hasSize(1);

        writeTx.executeWithoutResult(status -> {
            siteDao.find(siteId).getProviders().clear();
            status.setRollbackOnly();
        });
        assertThat(siteDao.getActiveSitesByProviderNo("W7541")).hasSize(1);
        writeTx.executeWithoutResult(status -> siteDao.find(siteId).getProviders().clear());
        assertThat(writeTx.execute(status -> siteDao.find(siteId).getProviders().size()).intValue()).isZero();
        assertThat(siteDao.getActiveSitesByProviderNo("W7541")).isEmpty();
        assertThat(providerSiteDao.findByProviderNo("W7541")).isEmpty();
    }

    @Test
    void shouldRefreshProgramForRoleAssignment_whenRenamedOutsideHibernateBetweenRequests() {
        String name = "FAKE W4B Role Assignment";
        Integer id = writeTx.execute(status -> {
            Program program = new Program();
            program.setName(name);
            program.setType(Program.SERVICE_TYPE);
            program.setProgramStatus(Program.PROGRAM_STATUS_ACTIVE);
            programDao.saveProgram(program);
            programIds.add(program.getId());
            return program.getId();
        });
        try (var _ = DaoCacheSupport.openRequestScope()) {
            assertThat(programDao.getProgramByName(name).getId()).isEqualTo(id);
            assertThat(programDao.getProgramName(id)).isEqualTo(name);
        }
        writeTx.executeWithoutResult(status -> entityManager
                .createNativeQuery("update program set name=?1 where id=?2")
                .setParameter(1, name + " New").setParameter(2, id).executeUpdate());
        try (var _ = DaoCacheSupport.openRequestScope()) {
            assertThat(programDao.getProgramByName(name)).isNull();
            assertThat(programDao.getProgramName(id)).isEqualTo(name + " New");
        }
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
    @SuppressWarnings("deprecation")
    void shouldRefreshProgramCapacity_whenAdmissionsChangeAcrossTransactions() {
        Integer programId = writeTx.execute(status -> {
            Program program = new Program();
            program.setName("FAKE Capacity W4B");
            program.setType(Program.SERVICE_TYPE);
            program.setProgramStatus(Program.PROGRAM_STATUS_ACTIVE);
            program.setMaxAllowed(1);
            programDao.saveProgram(program);
            programIds.add(program.getId());
            return program.getId();
        });
        assertThat(programDao.getProgram(programId).isFull()).isFalse();
        assertThat(cacheSize(CacheConfig.PROGRAMS)).isPositive();
        programProviderDAO.isThisProgramInProgramDomain("999998", programId);
        assertThat(cacheSize(CacheConfig.PROGRAM_PROVIDERS)).isPositive();

        Long admissionId = writeTx.execute(status -> {
            Demographic patient = new Demographic();
            patient.setFirstName("FAKE");
            patient.setLastName("Capacity");
            patient.setPrefName("");
            patient.setSex("F");
            entityManager.persist(patient);
            demographicIds.add(patient.getDemographicNo());
            Admission admission = new Admission();
            admission.setProgramId(programId);
            admission.setClientId(patient.getDemographicNo());
            admission.setProviderNo("999998");
            admission.setAdmissionDate(new java.util.Date());
            admission.setAdmissionStatus(Admission.STATUS_CURRENT);
            admissionDao.saveAdmission(admission);
            admissionIds.add(admission.getId());
            return admission.getId();
        });
        assertThat(programDao.getProgram(programId).isFull()).isTrue();
        assertThat(cacheSize(CacheConfig.PROGRAM_PROVIDERS)).isZero();

        writeTx.executeWithoutResult(status -> {
            admissionDao.find(admissionId).setAdmissionStatus(Admission.STATUS_DISCHARGED);
            status.setRollbackOnly();
        });
        assertThat(cacheSize(CacheConfig.PROGRAMS)).isPositive();
        assertThat(programDao.getProgram(programId).isFull()).isTrue();

        writeTx.executeWithoutResult(status ->
                admissionDao.find(admissionId).setAdmissionStatus(Admission.STATUS_DISCHARGED));
        assertThat(programDao.getProgram(programId).getNumOfMembers()).isZero();
        writeTx.executeWithoutResult(status ->
                admissionDao.find(admissionId).setAdmissionStatus(Admission.STATUS_CURRENT));
        assertThat(programDao.getProgram(programId).isFull()).isTrue();
        writeTx.executeWithoutResult(status -> admissionDao.remove(admissionId));
        admissionIds.clear();
        assertThat(programDao.getProgram(programId).isFull()).isFalse();

        // Legacy batchPersist commits on a separate EntityManager. Rolling back
        // the enclosing transaction must not discard this cache invalidation.
        Admission independent = new Admission();
        independent.setProgramId(programId);
        independent.setClientId(demographicIds.getFirst());
        independent.setProviderNo("999998");
        independent.setAdmissionDate(new java.util.Date());
        independent.setAdmissionStatus(Admission.STATUS_CURRENT);
        writeTx.executeWithoutResult(status -> {
            admissionDao.batchPersist(List.of(independent), 1);
            admissionIds.add(independent.getId());
            status.setRollbackOnly();
        });
        assertThat(programDao.getProgram(programId).isFull()).isTrue();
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
                assertThat(clinicLocationDao.findByClinicNo(1)).extracting(ClinicLocation::getId)
                        .contains(location.getId());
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
