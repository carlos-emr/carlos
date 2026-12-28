/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartJtiReplay;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated H2/Hibernate JPA persistence integration tests verifying SMART-on-FHIR security
 * remediation DAO invariants (H-5 locking CAS revocation check against stale Hibernate L1 cache,
 * M-1 signing-key retirement/deactivation/tie-breaking, M-2 client revocation, M-9 bounded batch
 * purge queries, L-1 logout non-offline revocation, and L-6 JTI replay vs non-constraint DB error
 * discrimination). Uses synthetic {@code FAKE-*} fixtures exclusively.
 *
 * @since 2026-12-26
 */
@Tag("integration")
@Tag("dao")
@DisplayName("SMART Security Persistence Invariants (Isolated H2/Hibernate)")
class SmartSecurityPersistenceIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-26T12:00:00Z");

    private Connection keeper;
    private SessionFactory sessionFactory;
    private EntityManager em1;
    private EntityManager em2;
    private SmartAuthorizationDao authDao1;
    private SmartAuthorizationDao authDao2;
    private SmartPlatformConfigDao configDao;
    private SmartSigningKeyDao signingKeyDao;
    private SmartJtiReplayDao jtiReplayDao;
    private SmartLaunchContextDao launchContextDao;

    @BeforeEach
    void setUpDatabase() throws SQLException {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:smart_sec_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                "sa", "");
        keeper = ds.getConnection();

        Configuration cfg = new Configuration()
                .addAnnotatedClass(SmartAuditLog.class)
                .addAnnotatedClass(SmartAuthorization.class)
                .addAnnotatedClass(SmartPlatformConfig.class)
                .addAnnotatedClass(SmartSigningKey.class)
                .addAnnotatedClass(SmartJtiReplay.class)
                .addAnnotatedClass(SmartLaunchContext.class)
                .addAnnotatedClass(SmartClient.class)
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .setProperty("hibernate.show_sql", "false");
        cfg.getProperties().put("hibernate.connection.datasource", ds);
        sessionFactory = cfg.buildSessionFactory();

        em1 = sessionFactory.createEntityManager();
        em2 = sessionFactory.createEntityManager();

        authDao1 = wireDao(new SmartAuthorizationDao(), em1);
        authDao2 = wireDao(new SmartAuthorizationDao(), em2);
        configDao = wireDao(new SmartPlatformConfigDao(), em1);
        signingKeyDao = wireDao(new SmartSigningKeyDao(), em1);
        jtiReplayDao = wireDao(new SmartJtiReplayDao(), em1);
        launchContextDao = wireDao(new SmartLaunchContextDao(), em1);
    }

    @AfterEach
    void tearDownDatabase() throws SQLException {
        try {
            if (em1 != null && em1.isOpen()) {
                em1.close();
            }
            if (em2 != null && em2.isOpen()) {
                em2.close();
            }
            if (sessionFactory != null && !sessionFactory.isClosed()) {
                sessionFactory.close();
            }
        } finally {
            if (keeper != null && !keeper.isClosed()) {
                keeper.close();
            }
        }
    }

    @Test
    void shouldFailClosedOnConfirmRotatedNotRevokedAtomically_whenConcurrentTxRevokesGrantDespiteStaleL1Cache() {
        SmartAuthorization grant = buildAuth(
                "FAKE-grant-h5", "FAKE-client-1", 42, "999998", SmartAuthorization.STATUS_ACTIVE,
                "FAKE-refresh-hash-1", "FAKE-family-1", T0.plusSeconds(3600));
        inTx(em1, () -> {
            authDao1.persist(grant);
            return null;
        });

        // Mirror production Propagation.REQUIRES_NEW: consumeRefreshAtomically commits ACTIVE -> ROTATED first.
        inTx(em1, () -> {
            assertThat(authDao1.consumeRefreshAtomically(grant.getId(), T0.plusSeconds(10))).isEqualTo(1);
            return null;
        });
        em1.clear();

        // Outer rotation transaction loads the ROTATED row into em1's Hibernate L1 cache.
        em1.getTransaction().begin();
        try {
            SmartAuthorization loadedInEm1 = authDao1.findByGrantId("FAKE-grant-h5").orElseThrow();
            assertThat(loadedInEm1.getStatus()).isEqualTo(SmartAuthorization.STATUS_ROTATED);

            // Simulate concurrent revocation committing on another connection (e.g. password reset / logout / admin).
            inTx(em2, () -> authDao2.revokeBySecurityNo(42, "ADMIN_REVOKE", T0.plusSeconds(11)));

            // Stale L1 cache in em1 STILL returns ROTATED if findByGrantId were trusted!
            assertThat(authDao1.findByGrantId("FAKE-grant-h5").orElseThrow().getStatus())
                    .isEqualTo(SmartAuthorization.STATUS_ROTATED);

            // H-5: locking CAS UPDATE reads committed row status (REVOKED) and returns 0!
            int confirmed = authDao1.confirmRotatedNotRevokedAtomically(loadedInEm1.getId(), T0.plusSeconds(12));
            assertThat(confirmed).isZero();
            em1.getTransaction().rollback();
        } finally {
            if (em1.getTransaction().isActive()) {
                em1.getTransaction().rollback();
            }
        }

        // Control case: even with the EXACT same timestamp (useAffectedRows=true edge case),
        // confirmRotatedNotRevokedAtomically uses scalar SELECT ... FOR UPDATE and returns 1.
        SmartAuthorization unrevoked = buildAuth(
                "FAKE-grant-h5-ok", "FAKE-client-1", 43, "999997", SmartAuthorization.STATUS_ACTIVE,
                "FAKE-refresh-hash-2", "FAKE-family-2", T0.plusSeconds(3600));
        inTx(em1, () -> {
            authDao1.persist(unrevoked);
            return null;
        });
        int confirmedOk = inTx(em1, () -> {
            assertThat(authDao1.consumeRefreshAtomically(unrevoked.getId(), T0.plusSeconds(20))).isEqualTo(1);
            return authDao1.confirmRotatedNotRevokedAtomically(unrevoked.getId(), T0.plusSeconds(20));
        });
        assertThat(confirmedOk).isEqualTo(1);
    }

    @Test
    void shouldInvalidateInFlightLaunch_whenAdminDisablesSmart() throws Exception {
        var settings = wireDao(new SmartPlatformConfigDao(), em1);
        var adminSettings = wireDao(new SmartPlatformConfigDao(), em2);
        var adminLaunches = wireDao(new SmartLaunchContextDao(), em2);
        var config = new SmartPlatformConfig();
        config.setSmartEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/fhir/r4");
        config.setLastUpdateUser("999998");
        config.setLastUpdateDate(T0);
        inTx(em1, () -> settings.saveOrUpdate(config));
        em1.clear();

        assertLaunchInvalidated(buildLaunch("FAKE-overlap", null), () -> {
            var current = settings.findSingletonForReadLock().orElseThrow();
            assertThat(current.isSmartEnabled()).isTrue();
            assertThat(em1.getLockMode(current)).isEqualTo(LockModeType.PESSIMISTIC_READ);
        }, () -> {
            adminSettings.findSingletonForUpdate().orElseThrow().setSmartEnabled(false);
            return adminLaunches.invalidateAll(T0.plusSeconds(1));
        });
    }

    @Test
    void shouldInvalidateInFlightLaunch_whenAdminDisablesBoundClient() throws Exception {
        var clients = wireDao(new SmartClientDao(), em1);
        var adminClients = wireDao(new SmartClientDao(), em2);
        var adminLaunches = wireDao(new SmartLaunchContextDao(), em2);
        String clientId = "FAKE-client";
        var client = new SmartClient();
        client.setClientId(clientId);
        client.setDisplayName("FAKE Client");
        client.setRedirectUrisJson("[]");
        client.setAllowedScopes("launch");
        client.setCreatedAt(T0);
        client.setLastUpdateDate(T0);
        client.setLastUpdateUser("999998");
        inTx(em1, () -> {
            clients.persist(client);
            return null;
        });
        em1.clear();

        assertLaunchInvalidated(buildLaunch("FAKE-bound", clientId), () -> {
            var current = clients.findByClientIdWithLock(clientId, LockModeType.PESSIMISTIC_READ).orElseThrow();
            assertThat(current.isEnabled()).isTrue();
            assertThat(em1.getLockMode(current)).isEqualTo(LockModeType.PESSIMISTIC_READ);
        }, () -> {
            adminClients.findByClientIdWithLock(clientId, LockModeType.PESSIMISTIC_WRITE)
                    .orElseThrow().setEnabled(false);
            return adminLaunches.invalidateByClientId(clientId, T0.plusSeconds(1));
        });
    }

    private void assertLaunchInvalidated(SmartLaunchContext launch, Runnable lockForLaunch, Supplier<Integer> disable)
            throws Exception {
        CountDownLatch disabling = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            em1.getTransaction().begin();
            try {
                lockForLaunch.run();
                var invalidated = executor.submit(() -> inTx(em2, () -> {
                    disabling.countDown();
                    return disable.get();
                }));
                assertThat(disabling.await(10, TimeUnit.SECONDS)).isTrue();
                launchContextDao.persist(launch);
                em1.getTransaction().commit();
                assertThat(invalidated.get(10, TimeUnit.SECONDS)).isOne();
            } finally {
                if (em1.getTransaction().isActive()) {
                    em1.getTransaction().rollback();
                }
            }
        }
        assertThat(inTx(em1, () -> launchContextDao.consumeAtomically(launch.getId(), T0.plusSeconds(2)))).isZero();
    }

    @Test
    void shouldRevokeNewGrant_whenConsentAlreadyConsumedItsLaunch() throws Exception {
        SmartLaunchContext launch = buildLaunch("FAKE-in-flight", "FAKE-client");
        inTx(em1, () -> {
            launchContextDao.persist(launch);
            return null;
        });
        CountDownLatch invalidating = new CountDownLatch(1);
        SmartLaunchContextDao otherLaunches = wireDao(new SmartLaunchContextDao() {
            @Override
            public int invalidateAll(Instant now) {
                invalidating.countDown();
                return super.invalidateAll(now);
            }
        }, em2);
        var revoker = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), authDao2, otherLaunches, Clock.fixed(T0, ZoneOffset.UTC));

        // Pause consent between its launch update and grant insert, holding the launch row lock.
        try (var executor = Executors.newSingleThreadExecutor()) {
            em1.getTransaction().begin();
            try {
                assertThat(launchContextDao.consumeAtomically(launch.getId(), T0)).isOne();
                var revoked = executor.submit(() -> inTx(em2, () -> revoker.revokeAll("ADMIN_SMART_REVOKE_ALL")));
                assertThat(invalidating.await(10, TimeUnit.SECONDS)).isTrue();
                authDao1.persist(buildAuth("FAKE-overlap", "FAKE-client", 42, "999998",
                        SmartAuthorization.STATUS_CODE_ISSUED, null, null, T0.plusSeconds(60)));
                em1.getTransaction().commit();
                assertThat(revoked.get(10, TimeUnit.SECONDS)).isOne();
            } finally {
                if (em1.getTransaction().isActive()) {
                    em1.getTransaction().rollback();
                }
            }
        }
        em1.clear();
        SmartAuthorization grant = authDao1.findByGrantId("FAKE-overlap").orElseThrow();
        assertThat(grant.getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThat(grant.getRevocationReason()).isEqualTo("ADMIN_SMART_REVOKE_ALL");
        assertThat(grant.getRevokedAt()).isEqualTo(T0);
    }

    @Test
    void shouldCommitOrRollBackAllProviderBatchesWithThePrivilegeTransaction() {
        var manager = new JpaTransactionManager(sessionFactory);
        manager.setJpaDialect(new org.springframework.orm.jpa.vendor.HibernateJpaDialect());
        var tx = new TransactionTemplate(manager);
        var em = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
        var revoker = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), wireDao(new SmartAuthorizationDao(), em),
                wireDao(new SmartLaunchContextDao(), em), Clock.fixed(T0.plusSeconds(5), ZoneOffset.UTC));
        revoker.setTransactionManager(manager);
        List<String> members = IntStream.range(100000, 100501).mapToObj(Integer::toString).toList();
        List<String> targets = List.of(members.getFirst(), members.getLast());
        String reason = "PROVIDER_OR_ROLE_CHANGED";
        tx.executeWithoutResult(status -> {
            for (String provider : List.of(members.getFirst(), members.getLast(), "999998")) {
                var launch = buildLaunch("FAKE-launch-" + provider, "FAKE-client");
                launch.setProviderNo(provider);
                em.persist(launch);
                em.persist(buildAuth("FAKE-grant-" + provider, "FAKE-client", 42, provider,
                        SmartAuthorization.STATUS_ACTIVE, null, null, T0.plusSeconds(3600)));
            }
        });

        tx.executeWithoutResult(status -> {
            assertThat(revoker.revokeByProviderNos(members, reason)).isEqualTo(2);
            status.setRollbackOnly();
        });
        for (String provider : targets) {
            assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-" + provider).orElseThrow().getConsumedAt())
                    .isNull();
            assertThat(authDao1.findByGrantId("FAKE-grant-" + provider).orElseThrow().getStatus())
                    .isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        }

        tx.executeWithoutResult(status -> assertThat(revoker.revokeByProviderNos(members, reason)).isEqualTo(2));
        assertThat(revoker.revokeByProviderNos(members, "LATER_CHANGE")).isZero();
        em1.clear();
        for (String provider : targets) {
            assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-" + provider).orElseThrow().getConsumedAt())
                    .isEqualTo(T0.plusSeconds(5));
            var grant = authDao1.findByGrantId("FAKE-grant-" + provider).orElseThrow();
            assertThat(grant.getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
            assertThat(grant.getRevocationReason()).isEqualTo(reason);
        }
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-999998").orElseThrow().getConsumedAt()).isNull();
        assertThat(authDao1.findByGrantId("FAKE-grant-999998").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_ACTIVE);
    }

    @Test
    void shouldInvalidateOnlyBoundLaunches_whenRevokingOneClient() {
        SmartLaunchContext target = buildLaunch("FAKE-target", "FAKE-client-A");
        SmartLaunchContext other = buildLaunch("FAKE-other", "FAKE-client-B");
        SmartLaunchContext unbound = buildLaunch("FAKE-unbound", null);
        var revoker = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), authDao1, launchContextDao, Clock.fixed(T0, ZoneOffset.UTC));
        inTx(em1, () -> {
            launchContextDao.persist(target);
            launchContextDao.persist(other);
            launchContextDao.persist(unbound);
            assertThat(revoker.revokeByClientId(null, "CLIENT_DISABLED")).isZero();
            assertThat(revoker.revokeByClientId(" ", "CLIENT_DISABLED")).isZero();
            return revoker.revokeByClientId(" FAKE-client-A ", "CLIENT_DISABLED");
        });
        inTx(em1, () -> {
            assertThat(launchContextDao.consumeAtomically(target.getId(), T0)).isZero();
            assertThat(launchContextDao.consumeAtomically(other.getId(), T0)).isOne();
            assertThat(launchContextDao.consumeAtomically(unbound.getId(), T0)).isOne();
            return null;
        });
    }

    private static SmartLaunchContext buildLaunch(String hash, String clientId) {
        SmartLaunchContext launch = new SmartLaunchContext();
        launch.setLaunchTokenHash(hash);
        launch.setClientId(clientId);
        launch.setProviderNo("999998");
        launch.setSecurityNo(42);
        launch.setDemographicNo(1001);
        launch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        launch.setExpiresAt(T0.plusSeconds(120));
        launch.setCreatedAt(T0);
        launch.setLastUpdateUser("999998");
        launch.setLastUpdateDate(T0);
        return launch;
    }

    @Test
    void shouldRevokeSelectively_forClientIdDemographicAndNonOfflineLogout() {
        SmartAuthorization clientASession = buildAuth(
                "FAKE-grant-a-sess", "FAKE-client-A", 50, "999998", SmartAuthorization.STATUS_ACTIVE,
                null, null, T0.plusSeconds(3600));
        SmartAuthorization clientAOffline = buildAuth(
                "FAKE-grant-a-off", "FAKE-client-A", 50, "999998", SmartAuthorization.STATUS_ACTIVE,
                "FAKE-ref-a-off", "FAKE-fam-a-off", T0.plusSeconds(3600));
        SmartAuthorization clientBSession = buildAuth(
                "FAKE-grant-b-sess", "FAKE-client-B", 50, "999998", SmartAuthorization.STATUS_ACTIVE,
                null, null, T0.plusSeconds(3600));
        inTx(em1, () -> {
            authDao1.persist(clientASession);
            authDao1.persist(clientAOffline);
            authDao1.persist(clientBSession);
            return null;
        });

        // Same security account on two nodes. Only one browser is signing out.
        SmartLaunchContext departing = buildLaunch("FAKE-departing", "FAKE-client-B");
        SmartLaunchContext staying = buildLaunch("FAKE-staying", "FAKE-client-B");
        departing.setSecurityNo(50);
        staying.setSecurityNo(50);
        inTx(em1, () -> {
            launchContextDao.persist(departing);
            launchContextDao.persist(staying);
            return null;
        });
        var revoker = new SmartGrantRevocationCollaborator(new SmartFeatureAvailability(() -> "BC"),
                authDao1, launchContextDao, Clock.fixed(T0.plusSeconds(5), ZoneOffset.UTC));
        assertThat(revoker.revokeSessionOnLogout(List.of(), List.of())).isZero();
        int logoutRevoked = inTx(em1, () -> revoker.revokeSessionOnLogout(
                List.of(clientASession.getGrantId(), clientAOffline.getGrantId()), List.of("FAKE-departing")));
        assertThat(logoutRevoked).isEqualTo(1);
        em1.clear();
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-departing").orElseThrow().getConsumedAt())
                .isEqualTo(T0.plusSeconds(5));
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-staying").orElseThrow().getConsumedAt()).isNull();
        SmartAuthorization loggedOut = authDao1.findByGrantId("FAKE-grant-a-sess").orElseThrow();
        assertThat(loggedOut.getStatus()).isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThat(loggedOut.getRevocationReason()).isEqualTo("CLINICIAN_LOGOUT");
        assertThat(loggedOut.getLastUpdateDate()).isEqualTo(T0.plusSeconds(5));
        assertThat(authDao1.findByGrantId("FAKE-grant-b-sess").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_ACTIVE);
        assertThat(authDao1.findByGrantId("FAKE-grant-a-off").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_ACTIVE);

        // M-2 + MED-1: client revocation revokes remaining active grants AND unconsumed launches for FAKE-client-A.
        SmartAuthorization clientBActive = buildAuth(
                "FAKE-grant-b-keep", "FAKE-client-B", 51, "999997", SmartAuthorization.STATUS_ACTIVE,
                "FAKE-ref-b-keep", "FAKE-fam-b-keep", T0.plusSeconds(3600));
        clientBActive.setDemographicNo(2002);
        SmartLaunchContext clientALaunch = new SmartLaunchContext();
        clientALaunch.setLaunchTokenHash("FAKE-launch-client-A");
        clientALaunch.setClientId("FAKE-client-A");
        clientALaunch.setProviderNo("999998");
        clientALaunch.setSecurityNo(50);
        clientALaunch.setDemographicNo(1001);
        clientALaunch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        clientALaunch.setExpiresAt(T0.plusSeconds(300));
        clientALaunch.setCreatedAt(T0);
        clientALaunch.setLastUpdateUser("999998");
        clientALaunch.setLastUpdateDate(T0);
        SmartLaunchContext demo2002Launch = new SmartLaunchContext();
        demo2002Launch.setLaunchTokenHash("FAKE-launch-demo-2002");
        demo2002Launch.setClientId("FAKE-client-B");
        demo2002Launch.setProviderNo("999997");
        demo2002Launch.setSecurityNo(51);
        demo2002Launch.setDemographicNo(2002);
        demo2002Launch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        demo2002Launch.setExpiresAt(T0.plusSeconds(300));
        demo2002Launch.setCreatedAt(T0);
        demo2002Launch.setLastUpdateUser("999997");
        demo2002Launch.setLastUpdateDate(T0);
        inTx(em1, () -> {
            authDao1.persist(clientBActive);
            launchContextDao.persist(clientALaunch);
            launchContextDao.persist(demo2002Launch);
            return null;
        });
        int clientARevoked = inTx(em1, () -> authDao1.revokeByClientId("FAKE-client-A", "CLIENT_DISABLED", T0.plusSeconds(10)));
        int clientALaunchesRevoked = inTx(em1, () -> launchContextDao.invalidateByClientId("FAKE-client-A", T0.plusSeconds(10)));
        assertThat(clientARevoked).isEqualTo(1);
        assertThat(clientALaunchesRevoked).isEqualTo(1);
        em1.clear();
        assertThat(authDao1.findByGrantId("FAKE-grant-a-off").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-client-A").orElseThrow().getConsumedAt())
                .isEqualTo(T0.plusSeconds(10));
        assertThat(authDao1.findByGrantId("FAKE-grant-b-keep").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_ACTIVE);

        // MED-3: patient-scoped lockout revokes grants & unconsumed launches bound to demographic 2002.
        assertThat(inTx(em1, () -> authDao1.revokeByDemographicNo(2002, "PATIENT_LOCKOUT_CHANGED", T0.plusSeconds(15))))
                .isEqualTo(1);
        assertThat(inTx(em1, () -> launchContextDao.invalidateByDemographicNo(2002, T0.plusSeconds(15))))
                .isEqualTo(1);
        em1.clear();
        assertThat(authDao1.findByGrantId("FAKE-grant-b-keep").orElseThrow().getStatus())
                .isEqualTo(SmartAuthorization.STATUS_REVOKED);
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-demo-2002").orElseThrow().getConsumedAt())
                .isEqualTo(T0.plusSeconds(15));
    }

    @Test
    void shouldManageSigningKeyLifecycle_withoutResurrectingRetiredKeysOnPrimaryDeactivation() {
        SmartSigningKey k1 = buildSigningKey("FAKE-kid-1", T0);
        SmartSigningKey k2 = buildSigningKey("FAKE-kid-2", T0); // exact same timestamp -> higher id wins
        inTx(em1, () -> {
            signingKeyDao.persist(k1);
            signingKeyDao.persist(k2);
            return null;
        });

        // M-1: deterministic id DESC tie-break picks k2 over k1 when createdAt is equal.
        assertThat(signingKeyDao.findPrimaryActiveKey()).isPresent()
                .get().extracting(SmartSigningKey::getKid).isEqualTo("FAKE-kid-2");

        // M-1: markRetiredExcept stamps retiredAt on older keys while keeping activeKid unretired.
        int retired = inTx(em1, () -> signingKeyDao.markRetiredExcept("FAKE-kid-2", T0.plusSeconds(60)));
        assertThat(retired).isEqualTo(1);
        em1.clear();
        assertThat(signingKeyDao.findByKid("FAKE-kid-1").orElseThrow().getRetiredAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(signingKeyDao.findByKid("FAKE-kid-2").orElseThrow().getRetiredAt()).isNull();

        // HIGH-9: Emergency deactivation of primary k2 while retired k1 is STILL active in its grace window
        // MUST NOT resurrect retired k1 as the primary signing key, while k1 remains in findActiveKeys() for JWKS!
        assertThat(inTx(em1, () -> signingKeyDao.deactivateByKid("FAKE-kid-2", "999998", T0.plusSeconds(90))))
                .isEqualTo(1);
        em1.clear();
        assertThat(signingKeyDao.findPrimaryActiveKey()).isEmpty();
        assertThat(signingKeyDao.findActiveKeys()).extracting(SmartSigningKey::getKid).containsExactly("FAKE-kid-1");

        // Still active inside grace window; deactivated once cutoff passes retiredAt.
        assertThat(inTx(em1, () -> signingKeyDao.deactivateRetiredBefore(T0.plusSeconds(30), T0.plusSeconds(95))))
                .isZero();
        assertThat(inTx(em1, () -> signingKeyDao.deactivateRetiredBefore(T0.plusSeconds(7260), T0.plusSeconds(7300))))
                .isEqualTo(1);
        em1.clear();
        assertThat(signingKeyDao.findActiveKeys()).isEmpty();
    }

    @Test
    void shouldEnforceBoundedBatchDeletion_acrossSmartOperationalTables() {
        inTx(em1, () -> {
            for (int i = 0; i < 5; i++) {
                SmartJtiReplay jti = new SmartJtiReplay();
                jti.setClientId("FAKE-client");
                jti.setJtiHash("FAKE-jti-expired-" + i);
                jti.setExpiresAt(T0.minusSeconds(10));
                jti.setCreatedAt(T0.minusSeconds(100));
                jtiReplayDao.persist(jti);

                SmartLaunchContext launch = new SmartLaunchContext();
                launch.setLaunchTokenHash("FAKE-launch-expired-" + i);
                launch.setProviderNo("999998");
                launch.setSecurityNo(42);
                launch.setDemographicNo(1001);
                launch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
                launch.setExpiresAt(T0.minusSeconds(10));
                launch.setCreatedAt(T0.minusSeconds(100));
                launch.setLastUpdateUser("999998");
                launch.setLastUpdateDate(T0.minusSeconds(100));
                launchContextDao.persist(launch);

                authDao1.persist(buildAuth(
                        "FAKE-grant-exp-" + i, "FAKE-client", 42, "999998", SmartAuthorization.STATUS_REVOKED,
                        null, null, T0.minusSeconds(10)));
            }
            // Keep one unexpired row in each table to prove cutoff selectivity.
            SmartJtiReplay liveJti = new SmartJtiReplay();
            liveJti.setClientId("FAKE-client");
            liveJti.setJtiHash("FAKE-jti-live");
            liveJti.setExpiresAt(T0.plusSeconds(600));
            liveJti.setCreatedAt(T0);
            jtiReplayDao.persist(liveJti);

            SmartLaunchContext liveLaunch = new SmartLaunchContext();
            liveLaunch.setLaunchTokenHash("FAKE-launch-live");
            liveLaunch.setProviderNo("999998");
            liveLaunch.setSecurityNo(42);
            liveLaunch.setDemographicNo(1001);
            liveLaunch.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
            liveLaunch.setExpiresAt(T0.plusSeconds(600));
            liveLaunch.setCreatedAt(T0);
            liveLaunch.setLastUpdateUser("999998");
            liveLaunch.setLastUpdateDate(T0);
            launchContextDao.persist(liveLaunch);

            authDao1.persist(buildAuth(
                    "FAKE-grant-live", "FAKE-client", 42, "999998", SmartAuthorization.STATUS_ACTIVE,
                    null, null, T0.plusSeconds(600)));
            return null;
        });

        // M-9: batch size of 2 deletes at most 2 rows per call across all 3 DAOs.
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(T0, 2))).isEqualTo(2);
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(T0, 2))).isEqualTo(2);
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(T0, 2))).isEqualTo(1);
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(T0, 2))).isZero();

        assertThat(inTx(em1, () -> launchContextDao.deleteExpiredBeforeBatch(T0, 2))).isEqualTo(2);
        assertThat(inTx(em1, () -> launchContextDao.deleteExpiredBeforeBatch(T0, 10))).isEqualTo(3);

        assertThat(inTx(em1, () -> authDao1.deleteExpiredBeforeBatch(T0, 2))).isEqualTo(2);
        assertThat(inTx(em1, () -> authDao1.deleteExpiredBeforeBatch(T0, 10))).isEqualTo(3);

        em1.clear();
        assertThat(authDao1.findByGrantId("FAKE-grant-live")).isPresent();
        assertThat(launchContextDao.findByLaunchTokenHash("FAKE-launch-live")).isPresent();
    }

    @Test
    void shouldRollBackSuccessAuditWithCaller_andKeepDistinctActorAndTarget() {
        var manager = new JpaTransactionManager(sessionFactory);
        manager.setJpaDialect(new org.springframework.orm.jpa.vendor.HibernateJpaDialect());
        var tx = new TransactionTemplate(manager);
        var em = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
        var target = new SmartAuditService(wireDao(new SmartAuditLogDao(), em), Clock.fixed(T0, ZoneOffset.UTC));
        var proxy = new ProxyFactory(target);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        SmartAuditService audit = (SmartAuditService) proxy.getProxy();

        assertThatThrownBy(() ->
                audit.recordSuccess("999998", null, "ADMIN_SMART_REVOKE", "ADMIN", null, null, "999990"))
                .isInstanceOf(IllegalTransactionStateException.class);

        tx.executeWithoutResult(status -> {
            audit.recordSuccess("999998", null, "ADMIN_SMART_REVOKE", "ADMIN", null, null, "999991");
            em.flush();
            status.setRollbackOnly();
        });
        assertThat(em2.createQuery("FROM SmartAuditLog", SmartAuditLog.class).getResultList()).isEmpty();
        tx.executeWithoutResult(status ->
                audit.recordSuccess("999998", null, "ADMIN_SMART_REVOKE", "ADMIN", null, null, "999992"));
        SmartAuditLog event = em2.createQuery("FROM SmartAuditLog", SmartAuditLog.class).getSingleResult();
        assertThat(event.getProviderNo()).isEqualTo("999998");
        assertThat(event.getTargetProviderNo()).isEqualTo("999992");
    }

    @Test
    void shouldDistinguishJtiReplayWithoutRollbackOnly_fromNonConstraintDatabaseErrors() {
        // MED-6: native INSERT IGNORE inserts fresh JTI and returns false on duplicate WITHOUT
        // triggering a ConstraintViolationException or marking the transaction rollbackOnly!
        Boolean[] results = inTx(em1, () -> {
            boolean first = jtiReplayDao.recordIfFresh("FAKE-client", "FAKE-jti-hash-1", T0.plusSeconds(300), T0);
            boolean replay = jtiReplayDao.recordIfFresh("FAKE-client", "FAKE-jti-hash-1", T0.plusSeconds(300), T0);
            assertThat(em1.getTransaction().getRollbackOnly()).isFalse();
            return new Boolean[]{first, replay};
        });
        assertThat(results[0]).isTrue();
        assertThat(results[1]).isFalse();

        assertThat(em1.createNativeQuery("SELECT lastUpdateUser FROM fhir_smart_jti_replay").getSingleResult())
                .isEqualTo("SYSTEM");

        Instant expiry = T0.plusSeconds(300);
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(expiry.minusMillis(1), 10))).isZero();
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(expiry, 10))).isZero();
        assertThat(inTx(em1, () -> jtiReplayDao.deleteExpiredBeforeBatch(expiry.plusMillis(1), 10))).isOne();

        // L-6: non-constraint DB error (e.g. missing table / broken schema, SQLState 42S02) MUST propagate!
        inTx(em1, () -> em1.createNativeQuery("DROP TABLE fhir_smart_jti_replay").executeUpdate());
        assertThatThrownBy(() -> inTx(em1, () ->
                jtiReplayDao.recordIfFresh("FAKE-client", "FAKE-jti-hash-2", T0.plusSeconds(300), T0)))
                .isInstanceOf(PersistenceException.class);
    }

    @Test
    void shouldLockConfigSingletonForReadAndRejectBlankSigningKeyIds_onSmartDaos() {
        assertThat(inTx(em1, () -> configDao.findSingletonForReadLock())).isEmpty();
        assertThat(inTx(em1, () -> configDao.findSingletonForUpdate())).isEmpty();

        SmartPlatformConfig initial = new SmartPlatformConfig();
        initial.setSmartEnabled(true);
        initial.setFhirBaseUrl("https://clinic.example.test/carlos/fhir/r4");
        initial.setAccessTokenTtlSeconds(900);
        initial.setRefreshTokenTtlSeconds(3600);
        initial.setLastUpdateUser("999998");
        initial.setLastUpdateDate(T0);

        SmartPlatformConfig inserted = inTx(em1, () -> configDao.saveOrUpdate(initial));
        assertThat(inserted.getId()).isEqualTo(SmartPlatformConfig.SINGLETON_ID);

        Optional<SmartPlatformConfig> readLocked = inTx(em1, () -> configDao.findSingletonForReadLock());
        assertThat(readLocked).isPresent();
        assertThat(readLocked.get().getFhirBaseUrl()).isEqualTo("https://clinic.example.test/carlos/fhir/r4");

        SmartPlatformConfig updated = new SmartPlatformConfig();
        updated.setSmartEnabled(false);
        updated.setFhirBaseUrl("https://clinic.example.test/carlos/fhir/r4");
        updated.setAccessTokenTtlSeconds(600);
        updated.setRefreshTokenTtlSeconds(1800);
        updated.setLastUpdateUser("999998");
        updated.setLastUpdateDate(T0.plusSeconds(10));
        SmartPlatformConfig merged = inTx(em1, () -> configDao.saveOrUpdate(updated));
        assertThat(merged.isSmartEnabled()).isFalse();
        assertThat(inTx(em1, () -> configDao.findSingletonForUpdate())).isPresent();

        // Blank/null signing key IDs fail closed without mutating rows.
        assertThat(signingKeyDao.findByKid(null)).isEmpty();
        assertThat(signingKeyDao.findByKid("   ")).isEmpty();
        assertThat(inTx(em1, () -> signingKeyDao.markRetiredExcept(null, "999998", T0))).isZero();
        assertThat(inTx(em1, () -> signingKeyDao.markRetiredExcept("   ", "999998", T0))).isZero();
    }

    @Test
    @DisplayName("should enforce exact-case client_id matching, case-insensitive lookup, and enabled redirect URI projection in SmartClientDao")
    void shouldEnforceExactCaseAndProjectEnabledRedirectUris_inSmartClientDao() {
        SmartClientDao clientDao = wireDao(new SmartClientDao(), em1);
        // Mirror the case-insensitive unique client_id index from the MariaDB migration.
        inTx(em1, () -> em1.createNativeQuery(
                "ALTER TABLE fhir_smart_client ALTER COLUMN client_id VARCHAR_IGNORECASE(128) NOT NULL").executeUpdate());

        SmartClient enabled = new SmartClient();
        enabled.setClientId("FAKE-MixedCase-Client");
        enabled.setDisplayName("FAKE Mixed Case App");
        enabled.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        enabled.setClientSecretHash("FAKE-secret-hash");
        enabled.setRedirectUrisJson("[\"https://enabled.example.test/cb\"]");
        enabled.setAllowedScopes("launch patient/Patient.rs");
        enabled.setEnabled(true);
        enabled.setCreatedAt(T0);
        enabled.setLastUpdateUser("999998");
        enabled.setLastUpdateDate(T0);

        SmartClient disabled = new SmartClient();
        disabled.setClientId("FAKE-Disabled-Client");
        disabled.setDisplayName("FAKE Disabled App");
        disabled.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        disabled.setClientSecretHash("FAKE-secret-hash-2");
        disabled.setRedirectUrisJson("[\"https://disabled.example.test/cb\"]");
        disabled.setAllowedScopes("launch patient/Patient.rs");
        disabled.setEnabled(false);
        disabled.setCreatedAt(T0);
        disabled.setLastUpdateUser("999998");
        disabled.setLastUpdateDate(T0);

        inTx(em1, () -> {
            clientDao.persist(enabled);
            clientDao.persist(disabled);
            return null;
        });

        assertThat(clientDao.findByClientId(null)).isEmpty();
        assertThat(clientDao.findByClientId("   ")).isEmpty();
        assertThat(clientDao.findByClientIdCaseInsensitive(null, null)).isEmpty();
        assertThat(clientDao.findByClientIdCaseInsensitive("   ", null)).isEmpty();

        assertThat(clientDao.findByClientId("FAKE-MixedCase-Client")).isPresent();
        assertThat(clientDao.findByClientId("fake-mixedcase-client")).isEmpty();
        assertThat(inTx(em1, () -> clientDao.findByClientIdWithLock("FAKE-MixedCase-Client", LockModeType.PESSIMISTIC_WRITE)))
                .isPresent();
        assertThat(inTx(em1, () -> clientDao.findByClientIdWithLock("fake-mixedcase-client", LockModeType.PESSIMISTIC_READ)))
                .isEmpty();
        assertThat(inTx(em1, () -> clientDao.findByClientIdCaseInsensitive("fake-mixedcase-client", LockModeType.PESSIMISTIC_WRITE)))
                .isPresent()
                .get()
                .extracting(SmartClient::getClientId)
                .isEqualTo("FAKE-MixedCase-Client");
        assertThat(clientDao.findByClientIdCaseInsensitive("FAKE-unknown-client", null)).isEmpty();

        assertThat(clientDao.findEnabledRedirectUrisJson())
                .containsExactly("[\"https://enabled.example.test/cb\"]");
        assertThat(clientDao.findAllOrdered())
                .extracting(SmartClient::getClientId)
                .containsExactly("FAKE-Disabled-Client", "FAKE-MixedCase-Client");
    }

    @Test
    void shouldReportNoUpdate_whenTheRegistrationDisappearsAfterLookup() {
        SmartClient removed = new SmartClient();
        removed.setId(101L);
        removed.setClientId("FAKE-removed");
        SmartClientDao clients = wireDao(new SmartClientDao() {
            @Override
            public Optional<SmartClient> findByClientId(String clientId) {
                // Model another transaction deleting the row between this read and the bulk update.
                return Optional.of(removed);
            }
        }, em1);
        assertThat(inTx(em1, () -> clients.setEnabled(removed.getClientId(), false, "999998", T0))).isFalse();
    }

    private static <T> T wireDao(T dao, EntityManager em) {
        ReflectionTestUtils.setField(dao, "entityManager", em);
        return dao;
    }

    private static <T> T inTx(EntityManager em, Supplier<T> work) {
        em.getTransaction().begin();
        try {
            T result = work.get();
            em.getTransaction().commit();
            return result;
        } catch (RuntimeException ex) {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            throw ex;
        }
    }

    private static SmartAuthorization buildAuth(
            String grantId, String clientId, int securityNo, String providerNo,
            String status, String refreshHash, String familyId, Instant expiresAt) {
        SmartAuthorization auth = new SmartAuthorization();
        auth.setGrantId(grantId);
        auth.setClientId(clientId);
        auth.setProviderNo(providerNo);
        auth.setSecurityNo(securityNo);
        auth.setDemographicNo(1001);
        auth.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        auth.setRedirectUri("https://partner.example.test/smart/callback");
        auth.setGrantedScopes(refreshHash != null ? "launch offline_access patient/Patient.rs" : "launch patient/Patient.rs");
        auth.setCodeChallenge("FAKE-challenge-01234567890123456789012345678901234");
        auth.setRefreshTokenHash(refreshHash);
        auth.setRefreshFamilyId(familyId);
        auth.setStatus(status);
        auth.setExpiresAt(expiresAt);
        auth.setCreatedAt(T0);
        auth.setLastUpdateUser(providerNo);
        auth.setLastUpdateDate(T0);
        return auth;
    }

    private static SmartSigningKey buildSigningKey(String kid, Instant createdAt) {
        SmartSigningKey key = new SmartSigningKey();
        key.setKid(kid);
        key.setAlgorithm("ES384");
        key.setPublicJwkJson("{\"kty\":\"EC\",\"crv\":\"P-384\",\"kid\":\"" + kid + "\"}");
        key.setEncryptedPrivateJwk("FAKE-encrypted-envelope");
        key.setActive(true);
        key.setCreatedAt(createdAt);
        key.setLastUpdateUser("999998");
        key.setLastUpdateDate(createdAt);
        return key;
    }
}
