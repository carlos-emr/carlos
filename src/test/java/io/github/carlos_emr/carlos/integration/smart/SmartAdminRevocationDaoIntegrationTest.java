/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/** Call the proxied service outside a test transaction, as the administration page does. */
@SpringJUnitConfig(SmartAdminRevocationDaoIntegrationTest.Config.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
class SmartAdminRevocationDaoIntegrationTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC);
    private static final String PROVIDER = "999998";
    private static final String LAUNCH = "f".repeat(64);

    @Autowired private SmartAdminService service;
    @Autowired private SmartAuthorizationDao grants;
    @Autowired private SmartLaunchContextDao launches;
    @Autowired private AuditWrites audits;
    @Autowired private PlatformTransactionManager transactions;

    private final LoggedInInfo administrator = new LoggedInInfo();

    @BeforeEach
    void seedCommittedRows() {
        administrator.setLoggedInProvider(new Provider(PROVIDER));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            grant("FAKE-OneID", SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT);
            grant("FAKE-local", SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

            SmartLaunchContext launch = new SmartLaunchContext();
            launch.setLaunchTokenHash(LAUNCH);
            launch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT);
            launch.setProviderNo(PROVIDER);
            launch.setSecurityNo(101);
            launch.setDemographicNo(1001);
            launch.setCreatedAt(CLOCK.instant().minusSeconds(10));
            launch.setExpiresAt(CLOCK.instant().plusSeconds(60));
            launch.setLastUpdateUser(PROVIDER);
            launch.setLastUpdateDate(launch.getCreatedAt());
            launches.persist(launch);
        });
    }

    private void grant(String id, String method) {
        SmartAuthorization grant = new SmartAuthorization();
        grant.setGrantId(id);
        grant.setClientId("FAKE-application");
        grant.setProviderNo(PROVIDER);
        grant.setSecurityNo(101);
        grant.setDemographicNo(1001);
        grant.setAuthMethod(method);
        grant.setRedirectUri("https://example.test/FAKE");
        grant.setGrantedScopes("launch");
        grant.setCodeChallenge("FAKE-unused");
        grant.setStatus(SmartAuthorization.STATUS_ACTIVE);
        grant.setCreatedAt(CLOCK.instant().minusSeconds(10));
        grant.setExpiresAt(CLOCK.instant().plusSeconds(60));
        grant.setLastUpdateUser(PROVIDER);
        grant.setLastUpdateDate(grant.getCreatedAt());
        grants.persist(grant);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCommitOneRevocationAndOneAudit_evenAfterATransientConflict(boolean retry) {
        if (retry) {
            audits.failNextInsert(new CannotAcquireLockException("FAKE write conflict"));
        }

        assertThat(service.revokeOneIdGrants(administrator)).isOne();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            SmartAuthorization grant = grants.findByGrantId("FAKE-OneID").orElseThrow();
            assertThat(grant.getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
            assertThat(grant.getRevokedAt()).isEqualTo(CLOCK.instant());
            assertThat(grants.findByGrantId("FAKE-local").orElseThrow().getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
            assertThat(launches.findByLaunchTokenHash(LAUNCH).orElseThrow().getConsumedAt()).isEqualTo(CLOCK.instant());
            assertThat(audits.findNewestFirst(null, null, 2)).singleElement().satisfies(event -> {
                assertThat(event.getOperation()).isEqualTo("SMART_ONEID_GRANTS_REVOKED");
                assertThat(event.getOutcome()).isEqualTo("SUCCESS");
                assertThat(event.getProviderNo()).isEqualTo(PROVIDER);
            });
        });
    }

    @Test
    void shouldRollBackTheGrantAndLaunch_whenAuditCannotBeCommitted() {
        var failure = new IllegalStateException("FAKE audit write failed");
        audits.failNextInsert(failure);

        Throwable thrown = catchThrowable(() -> service.revokeOneIdGrants(administrator));

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            SmartAuthorization grant = grants.findByGrantId("FAKE-OneID").orElseThrow();
            assertThat(grant.getStatus()).isEqualTo(SmartAuthorization.STATUS_ACTIVE);
            assertThat(grant.getRevokedAt()).isNull();
            assertThat(launches.findByLaunchTokenHash(LAUNCH).orElseThrow().getConsumedAt()).isNull();
            assertThat(audits.findNewestFirst(null, null, 2)).isEmpty();
        });
        assertThat(thrown).isSameAs(failure);
    }

    /** Fail after the real insert so a partial commit on either side is observable. */
    public static class AuditWrites extends SmartAuditLogDao {
        private RuntimeException nextFailure;

        public void failNextInsert(RuntimeException failure) {
            nextFailure = failure;
        }

        @Override
        public void persist(AbstractModel<?> event) {
            super.persist(event);
            if (nextFailure != null) {
                RuntimeException failure = nextFailure;
                nextFailure = null;
                throw failure;
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    @Import({SmartAuthorizationDao.class, SmartLaunchContextDao.class, AuditWrites.class})
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("smart_admin_revoke");
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(database.dataSource());
            factory.setManagedTypes(PersistenceManagedTypes.of(SmartAuthorization.class.getName(),
                    SmartLaunchContext.class.getName(), SmartAuditLog.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean SmartGrantRevocationCollaborator revocations(SmartAuthorizationDao grants, SmartLaunchContextDao launches) {
            return new SmartGrantRevocationCollaborator(new SmartFeatureAvailability(() -> "ON"), grants, launches, CLOCK);
        }

        @Bean SmartAuditService auditService(SmartAuditLogDao audits) {
            return new SmartAuditService(audits, CLOCK);
        }

        @Bean SmartAdminService adminService(SmartAuditService audit) {
            SecurityInfoManager rights = mock(SecurityInfoManager.class);
            when(rights.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), isNull())).thenReturn(true);
            return new SmartAdminService(new SmartPlatformConfigDao(), new SmartClientDao(), new SmartSigningKeyDao(),
                    mock(SmartKeyEnvelopeService.class), null, rights, audit, CLOCK);
        }
    }
}
