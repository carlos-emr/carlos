/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.config;

import com.github.benmanes.caffeine.cache.Cache;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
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

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests verifying copy-on-read isolation, read-your-own-writes inside transactions,
 * cross-DAO shared-table eviction, and CDS authorization cache bypass across the single-node
 * Caffeine caches configured in {@link CacheConfig}.
 *
 * @since 2026-12-24
 */
@DisplayName("Single-node DAO Caffeine caching integration")
@Tag("integration")
@Tag("dao")
@Tag("cache")
@TestPropertySource(properties = "carlos.cache.singleNodeAuthorization=true")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SingleNodeDaoCacheIntegrationTest extends CarlosTestBase {

    @Autowired
    private SecObjPrivilegeDao secObjPrivilegeDao;

    @Autowired
    private UserPropertyDAO userPropertyDao;

    @Autowired
    private PropertyDao propertyDao;

    @Autowired
    private ProviderPreferenceDao providerPreferenceDao;

    @Autowired
    private SystemPreferencesDao systemPreferencesDao;

    @Autowired
    private BillingServiceDao billingServiceDao;

    @Autowired
    private CtlBillingServiceDao ctlBillingServiceDao;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        clearRelevantCaches();
    }

    @AfterEach
    void tearDown() {
        clearRelevantCaches();
    }

    @Test
    @DisplayName("should keep role and object boundaries even when inputs contain a separator")
    void shouldDistinguishPrivilegeLookups_whenComponentsContainSeparators() {
        tx.executeWithoutResult(s -> secObjPrivilegeDao.findByRoleUserGroupAndObjectName("one", "two\0three"));
        tx.executeWithoutResult(s -> secObjPrivilegeDao.findByRoleUserGroupAndObjectName("one\0two", "three"));
        assertThat(cacheSize(CacheConfig.SEC_OBJ_PRIVILEGES)).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject late cache fills when an unrelated query established the outer snapshot")
    void shouldRejectLateCacheFills_whenFirstLookupFollowsNestedInvalidation() {
        var privileges = cacheManager.getCache(CacheConfig.SEC_OBJ_PRIVILEGES);
        var properties = cacheManager.getCache(CacheConfig.PROPERTIES);
        tx.executeWithoutResult(outer -> {
            entityManager.createQuery("select count(p) from Property p").getSingleResult();
            tx.executeWithoutResult(inner -> privileges.clear());

            // Reproduce the value an old MariaDB snapshot could return, even on H2
            // where the second query would otherwise see the committed change.
            assertThat(privileges.get("object")).isNull();
            privileges.put("object", "revoked");
            DaoCacheSupport.putNullable(privileges, "missing", null, DaoCacheSupport.captureGeneration(privileges));
            properties.put("unrelated", "valid");
        });

        assertThat(privileges.get("object")).isNull();
        assertThat(privileges.get("missing")).isNull();
        assertThat(properties.get("unrelated", String.class)).isEqualTo("valid");
        tx.executeWithoutResult(fresh -> privileges.put("object", "current"));
        assertThat(privileges.get("object", String.class)).isEqualTo("current");
    }

    @Test
    @DisplayName("should retain unrelated cached properties after a locking read without a write")
    void shouldKeepPropertyCache_whenLockingReadDoesNotWrite() {
        var properties = cacheManager.getCache(CacheConfig.PROPERTIES);
        properties.put("unrelated", "cached");
        tx.executeWithoutResult(s -> propertyDao.findByNameForUpdate("cache_lock_only"));
        assertThat(properties.get("unrelated", String.class)).isEqualTo("cached");
    }

    @Test
    @DisplayName("should observe external SQL changes on the next request even after a negative lookup")
    void shouldReadExternalChanges_whenStartingAnotherRequest() {
        String name = "external_" + System.nanoTime();
        String provider = "999109";
        try {
            try (var _ = DaoCacheSupport.openRequestScope()) {
                UserProperty missing = tx.execute(s -> userPropertyDao.getProp(provider, name));
                assertThat(missing).isNull();
                tx.executeWithoutResult(s -> entityManager.createNativeQuery(
                                "insert into property (provider_no, name, value) values (?1, ?2, ?3)")
                        .setParameter(1, provider).setParameter(2, name).setParameter(3, "external").executeUpdate());
                // The negative lookup is still reused inside this request.
                UserProperty cached = tx.execute(s -> userPropertyDao.getProp(provider, name));
                assertThat(cached).isNull();
            }
            try (var _ = DaoCacheSupport.openRequestScope()) {
                UserProperty fresh = tx.execute(s -> userPropertyDao.getProp(provider, name));
                assertThat(fresh.getValue()).isEqualTo("external");
                tx.executeWithoutResult(s -> userPropertyDao.saveProp(provider, name, "changed"));
                UserProperty updated = tx.execute(s -> userPropertyDao.getProp(provider, name));
                assertThat(updated.getValue()).isEqualTo("changed");
            }
        } finally {
            tx.executeWithoutResult(s -> propertyDao.removeByName(name));
        }
    }

    @Test
    @DisplayName("should isolate returned copies and evict across UserPropertyDAO and PropertyDao on shared property table")
    void shouldEvictSharedPropertiesCache_acrossUserPropertyAndPropertyDaos() {
        String propName = "cache_int_shared_" + System.nanoTime();
        String providerNo = "999101";

        // Negative lookup should populate cache and return null.
        UserProperty missing = tx.execute(s -> userPropertyDao.getProp(providerNo, propName));
        assertThat(missing).isNull();
        assertThat(cacheSize(CacheConfig.PROPERTIES)).isPositive();

        try {
            // A PropertyDao write evicts the unified cache read by UserPropertyDAO.
            tx.executeWithoutResult(s -> {
                Property p = new Property();
                p.setName(propName);
                p.setProviderNo(providerNo);
                p.setValue("initial");
                propertyDao.persist(p);
            });
            assertThat(cacheSize(CacheConfig.PROPERTIES)).isZero();

            UserProperty firstRead = tx.execute(s -> userPropertyDao.getProp(providerNo, propName));
            assertThat(firstRead).isNotNull();
            assertThat(firstRead.getValue()).isEqualTo("initial");

            // Mutating caller copy must not corrupt cached snapshot.
            firstRead.setValue("mutated-by-caller");
            UserProperty secondRead = tx.execute(s -> userPropertyDao.getProp(providerNo, propName));
            assertThat(secondRead).isNotNull();
            assertThat(secondRead.getValue()).isEqualTo("initial");
            assertThat(secondRead).isNotSameAs(firstRead);

            // Intra-transaction read-your-own-writes: write via UserPropertyDAO, read back BEFORE commit.
            String intraTxValue = tx.execute(s -> {
                userPropertyDao.saveProp(providerNo, propName, "updated-in-tx");
                UserProperty afterWrite = userPropertyDao.getProp(providerNo, propName);
                return afterWrite == null ? null : afterWrite.getValue();
            });
            assertThat(intraTxValue).isEqualTo("updated-in-tx");
            assertThat(cacheSize(CacheConfig.PROPERTIES)).isZero();

            // Fresh read after commit sees the new value.
            List<Property> props = tx.execute(s -> propertyDao.findByNameAndProvider(propName, providerNo));
            assertThat(props).hasSize(1);
            assertThat(props.get(0).getValue()).isEqualTo("updated-in-tx");
        } finally {
            tx.executeWithoutResult(s -> propertyDao.removeByName(propName));
        }
    }

    @Test
    @DisplayName("should cache RBAC privileges, skip patient directive noise, and respect CDS authorization bypass")
    void shouldCacheAndBypassRbacPrivileges_forSecObjPrivilegeDao() {
        String role = "cacheRole" + (System.nanoTime() % 100000);
        String obj = "_cacheTestObj";

        tx.executeWithoutResult(s -> {
            SecObjPrivilege priv = new SecObjPrivilege();
            priv.setId(new SecObjPrivilegePrimaryKey(role, obj));
            priv.setPrivilege("r");
            priv.setPriority(0);
            priv.setProviderNo("999998");
            secObjPrivilegeDao.persist(priv);
        });

        try {
            // Patient-specific directive lookup should bypass DB and avoid polluting cache with per-patient keys.
            List<SecObjPrivilege> directiveResult = tx.execute(s ->
                    secObjPrivilegeDao.findByObjectNames(List.of("_demographic$123456")));
            assertThat(directiveResult).isEmpty();
            assertThat(cacheSize(CacheConfig.SEC_OBJ_PRIVILEGES)).isEqualTo(1);

            List<SecObjPrivilege> cachedRead = tx.execute(s ->
                    secObjPrivilegeDao.findByRoleUserGroupAndObjectName(role, obj));
            assertThat(cachedRead).hasSize(1);
            assertThat(cachedRead.get(0).getPrivilege()).isEqualTo("r");
            long sizeAfterRead = cacheSize(CacheConfig.SEC_OBJ_PRIVILEGES);
            assertThat(sizeAfterRead).isGreaterThanOrEqualTo(2);

            // Inside CDS authorization bypass scope, reads must not populate or consult the cache.
            clearCache(CacheConfig.SEC_OBJ_PRIVILEGES);
            List<SecObjPrivilege> bypassedRead = tx.execute(s -> {
                try (DaoCacheSupport.BypassScope ignored = DaoCacheSupport.bypassAuthorizationCaches()) {
                    return secObjPrivilegeDao.findByRoleUserGroupAndObjectName(role, obj);
                }
            });
            assertThat(bypassedRead).hasSize(1);
            assertThat(cacheSize(CacheConfig.SEC_OBJ_PRIVILEGES)).isZero();
        } finally {
            tx.executeWithoutResult(s -> {
                SecObjPrivilege existing = secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(role, obj));
                if (existing != null) {
                    secObjPrivilegeDao.remove(existing);
                }
            });
        }
    }

    private enum TestSystemPref {
        CACHE_INTEGRATION_TEST_KEY
    }

    @Test
    @DisplayName("should cache ProviderPreference and SystemPreferences and evict after commit")
    void shouldCacheAndEvictPreferences_afterCommit() {
        String providerNo = "99812";

        Integer preferenceId = null;
        try {
            // One commit owns both fixtures. A failed second insert rolls back the first.
            preferenceId = tx.execute(s -> {
                ProviderPreference pref = new ProviderPreference();
                pref.setProviderNo(providerNo);
                pref.setStartHour(8);
                pref.setEndHour(17);
                pref.setEveryMin(15);
                providerPreferenceDao.persist(pref);
                SystemPreferences sp = new SystemPreferences(TestSystemPref.CACHE_INTEGRATION_TEST_KEY.name(), "true");
                systemPreferencesDao.persist(sp);
                return sp.getId();
            });

            ProviderPreference p1 = tx.execute(s -> providerPreferenceDao.find(providerNo));
            assertThat(p1).isNotNull();
            assertThat(cacheSize(CacheConfig.PROVIDER_PREFERENCES)).isPositive();
            p1.setStartHour(99);
            ProviderPreference p2 = tx.execute(s -> providerPreferenceDao.find(providerNo));
            assertThat(p2.getStartHour()).isEqualTo(8);

            Boolean initialMatch = tx.execute(s ->
                    systemPreferencesDao.isPreferenceValueEquals(TestSystemPref.CACHE_INTEGRATION_TEST_KEY, "true"));
            assertThat(initialMatch).isTrue();
            assertThat(cacheSize(CacheConfig.SYSTEM_PREFERENCES)).isPositive();

            tx.executeWithoutResult(s ->
                    systemPreferencesDao.upsertPreference(TestSystemPref.CACHE_INTEGRATION_TEST_KEY, "false"));
            assertThat(cacheSize(CacheConfig.SYSTEM_PREFERENCES)).isZero();
            Boolean updatedMatch = tx.execute(s ->
                    systemPreferencesDao.isPreferenceValueEquals(TestSystemPref.CACHE_INTEGRATION_TEST_KEY, "false"));
            assertThat(updatedMatch).isTrue();
        } finally {
            if (preferenceId != null) {
                Integer insertedId = preferenceId;
                tx.executeWithoutResult(s -> {
                    providerPreferenceDao.remove(providerNo);
                    systemPreferencesDao.remove(insertedId);
                });
            }
        }
    }

    @Test
    @DisplayName("should cache BillingService lookups and evict both billing caches on write")
    void shouldCacheBillingServicesAndEvictBothCaches_onWrite() {
        String code = "C" + (System.nanoTime() % 10000);
        Date today = new Date();

        Integer id = tx.execute(s -> {
            BillingService bs = new BillingService();
            bs.setServiceCode(code);
            bs.setDescription("Cache test code");
            bs.setValue("50.00");
            bs.setRegion("ON");
            bs.setBillingserviceDate(today);
            bs.setTerminationDate(new Date(today.getTime() + 86_400_000L));
            bs.setGstFlag(false);
            bs.setSliFlag(false);
            billingServiceDao.persist(bs);
            return bs.getId();
        });

        try {
            BillingService fee1 = tx.execute(s -> billingServiceDao.findLatestFee(code, "ON", today));
            assertThat(fee1).isNotNull();
            assertThat(fee1.getValue()).isEqualTo("50.00");
            assertThat(cacheSize(CacheConfig.BILLING_SERVICES)).isPositive();

            // Seed CTL_BILLING_CONFIG too and verify a BillingService write evicts both.
            tx.executeWithoutResult(s -> ctlBillingServiceDao.findAll());
            assertThat(cacheSize(CacheConfig.CTL_BILLING_CONFIG)).isPositive();

            tx.executeWithoutResult(outer -> {
                // Establish the outer snapshot before the first billing lookup. MariaDB
                // can return the old fee here even though the inner writer has committed.
                entityManager.createQuery("select count(p) from Property p").getSingleResult();
                tx.executeWithoutResult(inner -> billingServiceDao.editBillingCode("75.00", id));
                assertThat(billingServiceDao.findLatestFee(code, "ON", today)).isNotNull();
            });
            assertThat(cacheSize(CacheConfig.BILLING_SERVICES)).isZero();
            assertThat(cacheSize(CacheConfig.CTL_BILLING_CONFIG)).isZero();

            BillingService fee2 = tx.execute(s -> billingServiceDao.findLatestFee(code, "ON", today));
            assertThat(fee2).isNotNull();
            assertThat(fee2.getValue()).isEqualTo("75.00");
        } finally {
            tx.executeWithoutResult(s -> {
                BillingService existing = billingServiceDao.find(id);
                if (existing != null) {
                    billingServiceDao.remove(existing);
                }
            });
        }
    }

    @Test
    @DisplayName("should avoid duplicate rows or cache poisoning when querying mixed-case object names")
    void shouldAvoidDuplicateOrPoisonedEntries_whenQueryingMixedCaseObjectNames() {
        String role = "mixedRole" + (System.nanoTime() % 100000);
        String obj = "_mixedCaseObj";

        tx.executeWithoutResult(s -> {
            SecObjPrivilege priv = new SecObjPrivilege();
            priv.setId(new SecObjPrivilegePrimaryKey(role, obj));
            priv.setPrivilege("r");
            priv.setPriority(0);
            priv.setProviderNo("999998");
            secObjPrivilegeDao.persist(priv);
        });

        try {
            List<SecObjPrivilege> mixed = tx.execute(s ->
                    secObjPrivilegeDao.findByObjectNames(List.of(obj, obj.toUpperCase(java.util.Locale.ROOT))));
            assertThat(mixed).hasSize(1);
            assertThat(mixed.get(0).getId().getRoleUserGroup()).isEqualTo(role);

            List<SecObjPrivilege> exactFollowUp = tx.execute(s ->
                    secObjPrivilegeDao.findByObjectNames(List.of(obj)));
            assertThat(exactFollowUp).hasSize(1);
            assertThat(exactFollowUp.get(0).getPrivilege()).isEqualTo("r");
        } finally {
            tx.executeWithoutResult(s -> {
                SecObjPrivilege existing = secObjPrivilegeDao.find(new SecObjPrivilegePrimaryKey(role, obj));
                if (existing != null) {
                    secObjPrivilegeDao.remove(existing);
                }
            });
        }
    }

    @Test
    @DisplayName("should preserve JPA dirty-checking on ProviderDao.getProvider while caching ProviderSummaryDTO")
    void shouldKeepProviderManagedForDirtyChecking_whileCachingProviderSummary() {
        io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao providerDao =
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        String providerNo = "9" + String.format("%05d", Math.abs(System.nanoTime() % 100000));

        tx.executeWithoutResult(s -> {
            io.github.carlos_emr.carlos.commn.model.Provider p = new io.github.carlos_emr.carlos.commn.model.Provider();
            p.setProviderNo(providerNo);
            p.setFirstName("FAKEInitial");
            p.setLastName("FAKEProvider");
            p.setSpecialty("");
            p.setTeam("TeamA");
            p.setSex("M");
            p.setProviderType("doctor");
            p.setStatus("1");
            providerDao.saveProvider(p);
        });

        try {
            // Warm summary cache and verify defensive copy isolation.
            var summary1 = tx.execute(s -> providerDao.getProviderSummary(providerNo));
            assertThat(summary1).isNotNull();
            assertThat(summary1.getFirstName()).isEqualTo("FAKEInitial");
            assertThat(cacheSize(CacheConfig.PROVIDERS)).isPositive();

            // CDS authorization bypass must not consult or populate PROVIDERS cache.
            clearCache(CacheConfig.PROVIDERS);
            var bypassed = tx.execute(s -> {
                try (var _ = DaoCacheSupport.bypassAuthorizationCaches()) {
                    return providerDao.getProviderSummary(providerNo);
                }
            });
            assertThat(bypassed).isNotNull();
            assertThat(cacheSize(CacheConfig.PROVIDERS)).isZero();

            // getProvider() must return a JPA-managed entity so dirty-checking persists changes on flush.
            tx.executeWithoutResult(s -> {
                io.github.carlos_emr.carlos.commn.model.Provider managed = providerDao.getProvider(providerNo);
                assertThat(managed).isNotNull();
                managed.setTeam("TeamB");
            });

            io.github.carlos_emr.carlos.commn.model.Provider reloaded = tx.execute(s -> providerDao.getProvider(providerNo));
            assertThat(reloaded).isNotNull();
            assertThat(reloaded.getTeam()).isEqualTo("TeamB");
        } finally {
            tx.executeWithoutResult(s -> {
                io.github.carlos_emr.carlos.commn.model.Provider existing = providerDao.getProvider(providerNo);
                if (existing != null) {
                    entityManager.remove(existing);
                }
            });
            clearCache(CacheConfig.PROVIDERS);
        }
    }

    private void clearRelevantCaches() {
        clearCache(CacheConfig.SEC_OBJ_PRIVILEGES);
        clearCache(CacheConfig.SEC_USER_ROLES);
        clearCache(CacheConfig.SEC_ROLES);
        clearCache(CacheConfig.PROPERTIES);
        clearCache(CacheConfig.PROVIDERS);
        clearCache(CacheConfig.PROVIDER_PREFERENCES);
        clearCache(CacheConfig.SYSTEM_PREFERENCES);
        clearCache(CacheConfig.BILLING_SERVICES);
        clearCache(CacheConfig.CTL_BILLING_CONFIG);
    }

    private void clearCache(String name) {
        org.springframework.cache.Cache cache = cacheManager.getCache(name);
        if (cache != null) {
            cache.clear();
        }
    }

    private long cacheSize(String name) {
        org.springframework.cache.Cache springCache = cacheManager.getCache(name);
        assertThat(springCache).isNotNull();
        Cache<?, ?> nativeCache = (Cache<?, ?>) springCache.getNativeCache();
        nativeCache.cleanUp();
        return nativeCache.estimatedSize();
    }
}
