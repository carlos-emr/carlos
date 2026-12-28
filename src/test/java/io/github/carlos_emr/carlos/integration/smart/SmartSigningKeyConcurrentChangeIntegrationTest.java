/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService.PublishedKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two administrators, or one with a double click, change the signing keys at the same moment. Runs on H2
 * by default and on physical MariaDB when {@code CARLOS_TEST_MARIADB_DAO=true}.
 *
 * @since 2026-12-24
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = SmartSigningKeyConcurrentChangeIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@DisplayName("SMART signing keys changed at the same moment")
class SmartSigningKeyConcurrentChangeIntegrationTest {

    @Autowired private SmartAdminService service;
    @Autowired private SmartSigningKeyDao keys;
    @Autowired private SmartKeyEnvelopeService envelopes;
    @Autowired private PlatformTransactionManager transactions;

    @BeforeEach
    void seedConfiguration(@Autowired SmartPlatformConfigDao configs) {
        // Match the common migration in the generated test schema.
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            if (configs.findSingleton().isEmpty()) {
                SmartPlatformConfig config = new SmartPlatformConfig();
                config.setLastUpdateUser("SYSTEM");
                config.setLastUpdateDate(Instant.now());
                configs.saveOrUpdate(config);
            }
        });
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("should create only one initial key when two administrators enable SMART at once")
    void shouldCreateOneSigningKey_whenTwoRequestsEnableSmart(
            @Autowired SecurityInfoManager security, @Autowired SmartClientDao clients) throws Exception {
        LoggedInInfo administrator = new LoggedInInfo();
        administrator.setLoggedInProvider(new Provider("999998"));
        assertThat(service.hasSigningKey()).isFalse();

        // Generate the real RSA fixture before either transaction holds the config row.
        // Under load key generation alone can exceed H2's five-second lock timeout.
        SmartSigningKey initial = envelopes.generateSigningKey(
                SmartKeyEnvelopeService.DEFAULT_SIGNING_ALGORITHM, "999998", Instant.now());
        doReturn(initial).when(envelopes).generateSigningKey(isNull(), eq("999998"), any(Instant.class));

        CyclicBarrier permissionsRead = new CyclicBarrier(2);
        doAnswer(invocation -> {
            clients.findByClientId("permission-read");
            permissionsRead.await(20, TimeUnit.SECONDS);
            return true;
        }).when(security).hasPrivilege(same(administrator), eq(SmartPrivileges.SMART_ADMIN), eq("w"), isNull());

        Callable<Void> enable = () -> {
            service.savePlatformConfig(administrator, true, "https://clinic.example.test/carlos/fhir/r4");
            return null;
        };
        try (ExecutorService requests = Executors.newFixedThreadPool(2)) {
            for (Future<Void> change : requests.invokeAll(List.of(enable, enable))) {
                change.get();
            }
        }
        assertThat(service.platformConfig(administrator).isSmartEnabled()).isTrue();
        verify(envelopes).generateSigningKey(isNull(), eq("999998"), any(Instant.class));
        assertThat(service.listActiveSigningKeys(administrator)).extracting(SmartSigningKey::getKid)
                .containsExactly(initial.getKid());
    }

    @RepeatedTest(20)
    @DisplayName("should finish every change and leave exactly one key in use")
    void shouldLeaveOneKeyInUse_whenKeysChangeAtTheSameTime() throws Exception {
        LoggedInInfo administrator = new LoggedInInfo();
        administrator.setLoggedInProvider(new Provider("999998"));
        String leaked = service.rotateSigningKey(administrator, "ES384").getKid();
        String longReplaced = storeOldKey(90);
        storeOldKey(60);
        CyclicBarrier start = new CyclicBarrier(4);
        Callable<Void> withdraw = () -> {
            start.await();
            service.withdrawSigningKey(administrator, leaked);
            return null;
        };
        Callable<Void> rotate = () -> {
            start.await();
            service.rotateSigningKey(administrator, "ES384");
            return null;
        };

        try (ExecutorService requests = Executors.newFixedThreadPool(4)) {
            List<Future<Void>> changes = requests.invokeAll(List.of(withdraw, withdraw, rotate, rotate));
            assertThat(changes).hasSize(4).allSatisfy(change -> assertThat(change).succeedsWithin(Duration.ZERO));
        }

        List<PublishedKey> published = service.listSigningKeys(administrator);
        assertThat(published).filteredOn(key -> key.until() == null).hasSize(1);
        assertThat(published).extracting(key -> key.key().getKid()).doesNotContain(leaked, longReplaced);
    }

    /** A key made before CARLOS noted when a key is replaced. */
    private String storeOldKey(int ageInDays) {
        SmartSigningKey key = envelopes.generateSigningKey("ES384", "999997",
                Clock.systemUTC().instant().minus(Duration.ofDays(ageInDays)));
        new TransactionTemplate(transactions).executeWithoutResult(status -> keys.persist(key));
        return key.getKid();
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("smart_keys");
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(database.dataSource());
            factory.setManagedTypes(PersistenceManagedTypes.of(
                    SmartSigningKey.class.getName(), SmartClient.class.getName(), SmartPlatformConfig.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean SmartSigningKeyDao signingKeyDao() {
            return new SmartSigningKeyDao();
        }

        @Bean SmartPlatformConfigDao configDao() {
            return new SmartPlatformConfigDao();
        }

        @Bean SmartClientDao clientDao() {
            return new SmartClientDao();
        }

        @Bean SmartKeyEnvelopeService envelopes() {
            return spy(new SmartKeyEnvelopeService(new SecretKeySpec(new byte[32], "AES")));
        }

        @Bean SecurityInfoManager security(SmartClientDao clientDao) {
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), any(), isNull())).thenAnswer(invocation -> {
                // Model the ordinary database read on a permission cache miss before the key lock.
                clientDao.findByClientId("permission-read");
                return true;
            });
            return security;
        }

        @Bean SmartAdminService adminService(
                SmartPlatformConfigDao configDao, SmartClientDao clientDao, SecurityInfoManager security,
                SmartSigningKeyDao signingKeyDao, SmartKeyEnvelopeService envelopes) {
            return new SmartAdminService(
                    configDao, clientDao, signingKeyDao, envelopes, null, security, null, Clock.systemUTC());
        }
    }
}
