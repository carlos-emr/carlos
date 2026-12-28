/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
class MobilePersistenceIntegrationTest {
    /** One exercise against its own empty database. */
    @FunctionalInterface
    private interface Exercise {
        void run(DriverManagerDataSource source, boolean mariaDb) throws Exception;
    }

    @Test
    void shouldCommitLogoutExactlyOnceAndRejectReplays_whenAuditIsTemporarilyUnavailable() throws Exception {
        onDisposableDatabase(MobilePersistenceIntegrationTest::exercisePersistence);
    }

    /**
     * Runs an exercise on a database no other test shares: a new MariaDB database in the release
     * lanes, an in-memory H2 database otherwise. Either is removed again when the exercise ends.
     */
    private static void onDisposableDatabase(Exercise exercise) throws Exception {
        if (System.getProperty("carlos.test.schema.expected") != null
                || "true".equals(System.getenv("CARLOS_TEST_MARIADB_DAO"))) {
            // The release lane must fail if the disposable server was not provisioned.
            var server = MariaDbTestUrl.toNativeUrl(MariaDbTestUrl.requireServerUrl(System.getenv("CARLOS_TEST_MARIADB_URL")));
            var user = System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root");
            var password = System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", "");
            var catalog = new JdbcTemplate(new DriverManagerDataSource(server, user, password));
            String name = "mobile_test_" + java.util.UUID.randomUUID().toString().replace("-", "");
            catalog.execute("CREATE DATABASE " + name);
            try {
                exercise.run(new DriverManagerDataSource(server + name, user, password), true);
            } finally {
                catalog.execute("DROP DATABASE " + name);
            }
            return;
        }
        String url = System.getProperty("mobile.test.url");
        if (url != null) {
            if (!url.matches("jdbc:mariadb://127[.]0[.]0[.]1:[0-9]+/mobile_test_[0-9]+")) {
                throw new IllegalArgumentException("Requires an empty disposable mobile_test database");
            }
            var named = new DriverManagerDataSource(url, System.getenv("MOBILE_TEST_USER"),
                    System.getenv("MOBILE_TEST_PASSWORD"));
            try {
                exercise.run(named, true);
            } finally {
                // Every exercise expects the named database empty, children before parents.
                var cleanup = new JdbcTemplate(named);
                for (String table : java.util.List.of("mobile_authorization", "mobile_proof", "mobile_revocation",
                        "mobile_device", "mobile_client", "provider_facility", "Facility", "security", "provider")) {
                    cleanup.execute("DROP TABLE IF EXISTS " + table);
                }
            }
            return;
        }
        // The race exercises hold a row lock on purpose; H2 gives up on a held lock after one second.
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + MobileProof.random()
                + ";MODE=MariaDB;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=20000");
        try {
            exercise.run(source, false);
        } finally {
            // DB_CLOSE_DELAY=-1 keeps the database for the whole JVM unless it is shut down.
            new JdbcTemplate(source).execute("SHUTDOWN");
        }
    }

    /** Creates the mobile tables and the two account tables an enrolment and a withdrawal lock. */
    private static JdbcTemplate migrate(DriverManagerDataSource source, boolean mariaDb) throws Exception {
        try (var connection = source.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo(mariaDb ? "MariaDB" : "H2");
        }
        var sql = new JdbcTemplate(source);
        var migration = new ResourceDatabasePopulator(new FileSystemResource(
                "database/mysql/migration/common/V1.0.59.85__mobile_authorizations.sql"));
        migration.execute(source);
        migration.execute(source);
        // Only the key columns matter here: the rows are locked, never read for their content.
        sql.execute("CREATE TABLE security (security_no INT PRIMARY KEY)" + (mariaDb ? " ENGINE=InnoDB" : ""));
        sql.execute("CREATE TABLE provider (provider_no VARCHAR(6) PRIMARY KEY)" + (mariaDb ? " ENGINE=InnoDB" : ""));
        sql.update("INSERT INTO security VALUES (17), (18)");
        sql.update("INSERT INTO provider VALUES ('720001'), ('720002')");
        return sql;
    }

    private static void exercisePersistence(DriverManagerDataSource source, boolean mariaDb) throws Exception {
        var sql = migrate(source, mariaDb);
        if (mariaDb) {
            assertThat(sql.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
                      AND table_name IN ('mobile_client','mobile_device','mobile_authorization','mobile_proof','mobile_revocation')
                      AND engine='InnoDB'
                    """, Integer.class)).isEqualTo(5);
        }
        assertThat(sql.queryForObject("select count(*) from mobile_client", Integer.class)).isZero();
        var transactions = new DataSourceTransactionManager(source);
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        var props = new Properties();
        props.setProperty("mobile.enabled", "true");
        props.setProperty("mobile.issuance", "true");
        props.setProperty("mobile.issuer", "https://clinic.example/carlos");
        props.setProperty("mobile.redirect", "https://app.example/callback");
        var settings = new MobileSettings(props);
        settings.initialized();
        var config = settings.read();
        var dao = new MobileDao(source);
        // The release login flow has no facility picker. Only the assigned, enabled clinic qualifies.
        sql.execute("CREATE TABLE Facility (id INT PRIMARY KEY, name VARCHAR(80), disabled INT NOT NULL)");
        sql.execute("CREATE TABLE provider_facility (provider_no VARCHAR(20), facility_id INT)");
        sql.update("INSERT INTO Facility VALUES (3, ' Clinic Three ', 0), (4, 'Clinic Four', 0)");
        sql.update("INSERT INTO provider_facility VALUES ('720001', 3), ('720002', 4)");
        assertThat(dao.assignedFacility("720001", 3)).isEqualTo("Clinic Three");
        assertThat(dao.assignedFacility("720001", 0)).isNull();
        assertThat(dao.assignedFacility("720001", 4)).isNull();
        sql.update("INSERT INTO provider_facility VALUES ('720001', 4)");
        assertThat(dao.assignedFacility("720001", 3)).isEqualTo("Clinic Three");
        sql.update("UPDATE Facility SET disabled=1 WHERE id=3");
        assertThat(dao.assignedFacility("720001", 3)).isNull();
        assertThat(dao.assignedFacility("720001", 4)).isEqualTo("Clinic Four");
        sql.update("UPDATE Facility SET disabled=0 WHERE id=3");
        var identity = mock(MobileIdentity.class);
        var metrics = new MobileMetrics();
        var admin = new MobileAdministrationService(dao, identity, settings, transactions, metrics);
        var service = new MobileGrantsService(dao, identity, admin, metrics);
        var staff = new LoggedInInfo();
        var login = new Security();
        login.setId(17);
        var provider = new Provider();
        provider.setProviderNo("720001");
        provider.setLastName("Example");
        staff.setLoggedInSecurity(login);
        staff.setLoggedInProvider(provider);
        staff.setSession(new org.springframework.mock.web.MockHttpSession());
        MobileBrowser.recordMfa(staff.getSession(), staff.getLoggedInSecurity().getId());
        staff.setIp("127.0.0.1");
        when(identity.resolve(any(), anyString())).thenReturn(new MobileIdentity.Resolved(staff, "Clinic Three"));
        when(identity.allowed(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));
        when(identity.canAdminWrite(any())).thenReturn(true);
        String key = MobileProof.random();
        String second = MobileProof.random();
        String verifier = MobileProof.random();
        var request = Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                "state", MobileProof.random(), "scope", "profile.read", "response_type", "code",
                "dpop_jkt", key, "code_challenge", MobileProof.digest(verifier), "code_challenge_method", "S256");

        var empty = admin.dashboard(staff, "/carlos");
        assertThat(empty.registration()).isEqualTo(MobileAdministrationService.Registration.Unregistered);
        assertThat(empty.enrolmentAllowed()).isTrue();
        assertThat(empty.rows()).isEmpty();
        assertThat(admin.dashboard(staff, "/other").enrolmentAllowed()).isFalse();
        props.setProperty("mobile.issuance", "false");
        assertThat(admin.dashboard(staff, "/carlos").enrolmentAllowed()).isFalse();
        props.setProperty("mobile.issuance", "true");
        try (var log = mockStatic(LogAction.class)) {
            tx.executeWithoutResult(s -> {
                admin.enrol(staff, key, 17, "720001", 3);
                admin.enrol(staff, second, 18, "720001", 3);
            });
            assertThat(dao.deliveries()).isEmpty();
            // Per-device locking: locking one clinician's device must not block another clinician's device.
            tx.executeWithoutResult(locked -> {
                assertThat(dao.lockDevice(key)).isNotNull();
                var other = new TransactionTemplate(java.util.Objects.requireNonNull(tx.getTransactionManager()));
                other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                other.setTimeout(5);
                MobileDao.Device concurrentDevice = other.execute(concurrent -> dao.lockDevice(second));
                assertThat(concurrentDevice).isNotNull();
            });
            var pending = dao.list(0).stream().filter(d -> d.key().equals(key)).findFirst().orElseThrow();
            assertThat(pending.status()).isEqualTo("Pending");
            log.verify(() -> LogAction.addLogStrict(staff, "Mobile.enrol", "device",
                    MobileProof.digest(pending.assignment()), null, "approved login=17 facility=3"));
            service.verifyRegistration(config);
            assertThat(admin.dashboard(staff, "/carlos").registration()).isEqualTo(MobileAdministrationService.Registration.Registered);
            props.setProperty("mobile.redirect", "https://app.example/changed");
            assertThat(assertThrows(MobileError.class, () -> service.verifyRegistration(settings.read())).code)
                    .isEqualTo("registration_mismatch");
            var mismatch = admin.dashboard(staff, "/carlos");
            assertThat(mismatch.registration()).isEqualTo(MobileAdministrationService.Registration.Mismatch);
            assertThat(mismatch.enrolmentAllowed()).isFalse();
            assertThat(mismatch.rows()).hasSize(2);
            props.setProperty("mobile.redirect", config.redirect());
            String withoutMfa = tx.execute(s -> service.start(config, request, staff.getIp()));
            staff.setSession(new org.springframework.mock.web.MockHttpSession());
            assertThat(tx.execute(s -> service.decide(withoutMfa, config, staff, true)).code()).isNull();
            assertThat(dao.flow(withoutMfa)).isNull();
            MobileBrowser.recordMfa(staff.getSession(), login.getId());

            exerciseMidConsentEligibilityLoss(tx, service, dao, config, identity, staff, request, log);

            String id = tx.execute(s -> service.start(config, request, staff.getIp()));
            exerciseExpiryDuringConsent(tx, sql, dao, key, id, mariaDb);
            exerciseBusyExpiry(tx, sql, dao, key, mariaDb);
            exerciseCascadeBudget(tx, sql, dao);
            exerciseRenewalDuringCleanup(tx, sql, dao, key);
            var decision = tx.execute(s -> service.decide(id, config, staff, true));
            assertThat(decision.state()).isEqualTo(request.get("state"));
            var exchange = Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                    "code", decision.code(), "code_verifier", verifier, "grant_type", "authorization_code");
            assertThrows(MobileError.class, () -> tx.execute(s -> service.exchange(config, exchange,
                    new MobileProof(second, MobileProof.random()), staff.getIp())));
            // Force device expiry during identity validation, then roll back so the same
            // approval can exercise normal concurrent exchange.
            var expires = new java.util.concurrent.atomic.AtomicBoolean(true);
            long past = Instant.now().getEpochSecond() - 1;
            var delayed = org.mockito.Mockito.spy(dao);
            org.mockito.Mockito.doAnswer(call -> {
                MobileDao.Flow loaded = (MobileDao.Flow) call.callRealMethod();
                if (loaded == null || !expires.getAndSet(false)) return loaded;
                var device = loaded.device();
                var stale = new MobileDao.Device(device.key(), device.login(), device.provider(), device.facility(),
                        past, device.activated(), device.clientId(), device.clientEpoch());
                return new MobileDao.Flow(loaded.id(), loaded.familyId(), stale, loaded.state(), loaded.challenge(),
                        loaded.scopes(), loaded.issued(), loaded.expiry(), loaded.refreshExpiry(), loaded.sessionExpiry(),
                        loaded.approved(), loaded.active(), loaded.codeHash(), loaded.tokenHash(),
                        loaded.refreshHash(), loaded.priorRefreshHash());
            }).when(delayed).flow(MobileSettings.CLIENT, id);
            var delayedService = new MobileGrantsService(delayed, identity, admin, metrics);
            var timedOut = assertThrows(MobileError.class, () -> tx.execute(s -> delayedService.exchange(config, exchange,
                    new MobileProof(key, MobileProof.random()), staff.getIp())));
            assertThat(timedOut.status).isEqualTo(400);
            assertThat(timedOut.code).isEqualTo("invalid_grant");
            org.mockito.Mockito.verify(delayed, org.mockito.Mockito.never()).reserve(any(),
                    org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
            var barrier = new CyclicBarrier(2);
            java.util.concurrent.Callable<Map<String, Object>> attempt = () -> {
                try (var threadLog = mockStatic(LogAction.class)) {
                    barrier.await(20, TimeUnit.SECONDS);
                    return tx.execute(s -> service.exchange(config, exchange,
                            new MobileProof(key, MobileProof.random()), staff.getIp()));
                } catch (MobileError rejected) {
                    assertThat(rejected.status).isEqualTo(400);
                    assertThat(rejected.code).isEqualTo("invalid_grant");
                    return Map.of();
                }
            };
            Map<String, Object> issued;
            try (var pool = Executors.newFixedThreadPool(2)) {
                var firstAttempt = pool.submit(attempt);
                var secondAttempt = pool.submit(attempt);
                var a = firstAttempt.get(40, TimeUnit.SECONDS);
                var b = secondAttempt.get(40, TimeUnit.SECONDS);
                assertThat(a.isEmpty()).isNotEqualTo(b.isEmpty());
                issued = a.isEmpty() ? b : a;
            }
            assertThrows(MobileError.class, () -> tx.execute(s -> service.exchange(config, exchange,
                    new MobileProof(key, MobileProof.random()), staff.getIp())));
            String token = (String) issued.get("access_token");
            assertThat(issued.get("refresh_token")).isInstanceOf(String.class);
            assertThat(issued.get("expires_in")).isEqualTo(MobileGrantsService.ACCESS_TTL_SECONDS);
            assertThat(dao.token(token)).isNull();
            var persisted = dao.token(MobileProof.digest(token));
            assertThat(persisted.device().activated()).isTrue();
            var listing = admin.dashboard(staff, "/carlos").rows().stream().filter(d -> id.equals(d.grant())).findFirst().orElseThrow();
            assertThat(listing.status()).isEqualTo("Active");
            assertThat(listing.issued()).isEqualTo(persisted.issued());
            assertThat(listing.scopes()).isEqualTo("profile.read");
            assertThat(dao.list(Long.MAX_VALUE)).hasSize(2).allSatisfy(d -> {
                assertThat(d.status()).isEqualTo("Expired");
                assertThat(d.grant()).isNull();
                assertThat(d.assignment()).isNotBlank();
            });
            for (String table : java.util.List.of("mobile_client", "mobile_authorization", "mobile_proof")) {
                assertThat(sql.queryForObject("SELECT lastUpdateUser FROM " + table, String.class)).isEqualTo("17");
            }
            assertThat(new MobileDao(source).token(MobileProof.digest(token)).id()).isEqualTo(id);
            var proof = new MobileProof(key, MobileProof.random());
            tx.execute(s -> service.authenticate(config, token, proof, staff.getIp(), false));
            assertThrows(MobileError.class, () -> tx.executeWithoutResult(s ->
                    new MobileDao(sql.getDataSource()).reserve(proof, Instant.now().getEpochSecond(), 401, 17)));
            tx.executeWithoutResult(s -> {
                admin.withdrawLogin(17);
                s.setRollbackOnly();
            });
            assertThat(dao.token(MobileProof.digest(token))).isNotNull();
            // Both logout requests validate before either deletes the grant. Only the
            // transaction that removed it can report success and publish an audit event.
            var loggingOut = org.mockito.Mockito.spy(dao);
            var readyToDelete = new CyclicBarrier(2);
            org.mockito.Mockito.doAnswer(call -> {
                readyToDelete.await(20, TimeUnit.SECONDS);
                return call.callRealMethod();
            }).when(loggingOut).remove(id);
            var logoutService = new MobileGrantsService(loggingOut, identity, admin, metrics);
            java.util.concurrent.Callable<Integer> logout = () -> {
                try {
                    tx.executeWithoutResult(s -> logoutService.authenticate(config, token,
                            new MobileProof(key, MobileProof.random()), staff.getIp(), true));
                    return 204;
                } catch (MobileError rejected) {
                    assertThat(rejected.code).isEqualTo("invalid_token");
                    return rejected.status;
                }
            };
            try (var pool = Executors.newFixedThreadPool(2)) {
                var first = pool.submit(logout);
                var secondLogout = pool.submit(logout);
                assertThat(java.util.List.of(first.get(40, TimeUnit.SECONDS), secondLogout.get(40, TimeUnit.SECONDS)))
                        .containsExactlyInAnyOrder(204, 401);
            }
            assertThat(dao.deliveries()).singleElement().extracting(MobileDao.Event::operation).isEqualTo("logout");
            assertThat(dao.token(MobileProof.digest(token))).isNull();
            var event = dao.deliveries().getFirst();
            assertThat(event.login()).isEqualTo(17);
            assertThat(MobileDao.Event.initiatingLogin("77")).isNull();
            var attempts = new AtomicInteger();
            log.when(() -> LogAction.addLogStrict(event.actor(), "Mobile.revoke", event.operation(), event.id(), null, null,
                    "revoked=" + event.subject() + " facility=" + event.facility() + " at=" + event.time(),
                    Instant.ofEpochSecond(event.time()), 17)).thenAnswer(call -> {
                        if (attempts.incrementAndGet() == 1) throw new IllegalStateException("synthetic failure");
                        return null;
                    });
            admin.maintain();
            assertThat(dao.deliveries()).singleElement().extracting(MobileDao.Event::id).isEqualTo(event.id());
            assertThat(assertThrows(MobileError.class, () -> tx.execute(s -> service.authenticate(config,
                    token, new MobileProof(key, MobileProof.random()), staff.getIp(), true))).status).isEqualTo(401);
            props.setProperty("mobile.enabled", "false");
            admin.maintain();
            admin.maintain();
            props.setProperty("mobile.enabled", "true");
            assertThat(attempts.get()).isEqualTo(2);
            assertThat(dao.deliveries()).isEmpty();

            exerciseRefreshRotationAndReplay(tx, sql, service, dao, config, staff, key, metrics);
            exerciseOutboxQuarantine(tx, dao, admin, metrics, log);
            exerciseOutboxRecovery(tx, dao, admin, log);

            exerciseWithdrawalRace(tx, service, dao, config, admin, identity, staff, key, second);
            tx.executeWithoutResult(s -> admin.enrol(staff, key, 17, "720001", 3));
            String first = admin.dashboard(staff, "/carlos").rows().getFirst().assignment();
            tx.executeWithoutResult(s -> admin.revoke(staff, "device", first));
            tx.executeWithoutResult(s -> admin.enrol(staff, key, 17, "720001", 3));
            assertThat(assertThrows(MobileError.class, () ->
                    tx.executeWithoutResult(s -> admin.revoke(staff, "device", first))).status).isEqualTo(404);
            assertThat(dao.lockDevice(key)).isNotNull();
            exerciseClientAndDeviceWithdrawal(tx, service, config, staff, key, admin, request, dao, sql);
            assertThat(dao.lockDevice(key)).isNull();
            assertThat(dao.client(MobileSettings.CLIENT).active()).isFalse();
            var before = dao.deliveries();
            assertThat(before).anyMatch(e -> e.operation().equals("client") && Integer.valueOf(17).equals(e.login()))
                    .anyMatch(e -> e.operation().equals("login") && e.login() == null
                            && Provider.SYSTEM_PROVIDER_NO.equals(e.actor()));
            tx.executeWithoutResult(s -> admin.revoke(staff, "client", MobileSettings.CLIENT));
            assertThat(dao.deliveries()).isEqualTo(before);
            var disabled = admin.dashboard(staff, "/carlos");
            assertThat(disabled.registration()).isEqualTo(MobileAdministrationService.Registration.Disabled);
            assertThat(disabled.enrolmentAllowed()).isTrue();
            assertThat(disabled.rows()).isEmpty();
            long disabledEpoch = dao.client(MobileSettings.CLIENT).epoch();
            dao.enrol(new MobileDao.Device(key, 17, "720001", 3, Instant.now().getEpochSecond() + 60, false,
                    MobileSettings.CLIENT, disabledEpoch), 17, Instant.now().getEpochSecond());
            tx.executeWithoutResult(s -> admin.revoke(staff, "client", MobileSettings.CLIENT));
            assertThat(dao.list(0)).hasSize(1);
            assertThat(tx.execute(s -> dao.invalidateRegistration()).intValue()).isOne();
            assertThat(dao.list(0)).isEmpty();
            exerciseReplacementDuringCleanup(tx, sql, config, dao, key);
            exerciseDisabledCleanup(sql, props, config, dao, admin);
        }
    }

    private static void exerciseReplacementDuringCleanup(TransactionTemplate tx, JdbcTemplate sql,
                                                         MobileSettings.Config config, MobileDao dao, String key) {
        long now = Instant.now().getEpochSecond();
        var previous = dao.enrol(new MobileDao.Device(key, 17, "720001", 3, now + 600, false,
                config.clientId(), dao.client().epoch()), 17, now);
        var observing = new MobileDao(sql.getDataSource());
        var reader = org.mockito.Mockito.spy(sql);
        org.springframework.test.util.ReflectionTestUtils.setField(observing, "db", reader);
        var replacement = new java.util.concurrent.atomic.AtomicReference<String>();
        var other = new TransactionTemplate(java.util.Objects.requireNonNull(tx.getTransactionManager()));
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        org.mockito.Mockito.doAnswer(call -> {
            Object candidates = call.callRealMethod();
            assertThat(candidates).isEqualTo(java.util.List.of(previous));
            other.executeWithoutResult(status -> {
                assertThat(dao.withdraw(previous)).isTrue();
                long epoch = dao.register(config, String.join(" ", MobileSettings.SCOPES), "17");
                replacement.set(dao.enrol(new MobileDao.Device(key, 17, "720001", 3, now + 600, false,
                        config.clientId(), epoch), 17, now));
            });
            return candidates;
        }).when(reader).queryForList(org.mockito.ArgumentMatchers.startsWith("SELECT d.assignment_id"),
                org.mockito.ArgumentMatchers.eq(String.class), org.mockito.ArgumentMatchers.eq(config.clientId()));
        tx.executeWithoutResult(status -> observing.clean(config.clientId(), now));
        assertThat(replacement.get()).isNotNull().isNotEqualTo(previous);
        assertThat(dao.withdraw(replacement.get())).isTrue();
    }

    private static void exerciseDisabledCleanup(JdbcTemplate sql, Properties props, MobileSettings.Config config,
                                                MobileDao dao, MobileAdministrationService admin) {
        long epoch = dao.register(config, String.join(" ", MobileSettings.SCOPES), "17");
        sql.batchUpdate("""
                INSERT INTO mobile_device (jkt, assignment_id, client_id, client_epoch, security_no,
                    provider_no, facility_id, approved_by, approved_at, expires_at, lastUpdateUser)
                VALUES (?, ?, ?, ?, 17, '720001', 3, 17, 1, 2, '17')
                """, java.util.stream.IntStream.range(0, 5001).boxed().toList(), 250, (statement, index) -> {
            statement.setString(1, MobileProof.digest("test-key-" + index));
            statement.setString(2, MobileProof.digest("test-assignment-" + index));
            statement.setString(3, config.clientId());
            statement.setLong(4, epoch);
        });
        props.setProperty("mobile.enabled", "false");
        admin.reconcile();
        assertThat(dao.client().lifecycleState()).isEqualTo(MobileDao.STATE_INVALIDATING);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM mobile_device", Integer.class)).isOne();
        admin.maintain();
        admin.maintain();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM mobile_device", Integer.class)).isZero();
        assertThat(dao.client().lifecycleState()).isEqualTo(MobileDao.STATE_DISABLED);
        assertThat(dao.client().epoch()).isEqualTo(epoch + 1);
    }

    private static void exerciseOutboxRecovery(TransactionTemplate tx, MobileDao dao,
                                               MobileAdministrationService admin,
                                               org.mockito.MockedStatic<LogAction> log) {
        long now = Instant.now().getEpochSecond();
        long quarantined = dao.quarantinedRevocationCount();
        var attempts = new AtomicInteger();
        tx.executeWithoutResult(status -> {
            for (int index = 0; index < MobileDao.DELIVERY_BATCH_SIZE; index++) {
                String id = MobileProof.digest("outage-" + index);
                dao.enqueue(new MobileDao.Event("a" + id.substring(1), "system", "logout", id, 3, now, 17));
                log.when(() -> LogAction.addLogStrict("system", "Mobile.revoke", "logout",
                        "a" + id.substring(1), null, null, "revoked=" + id + " facility=3 at=" + now,
                        Instant.ofEpochSecond(now), 17)).thenAnswer(call -> {
                            if (attempts.incrementAndGet() <= MobileDao.DELIVERY_BATCH_SIZE) {
                                throw new IllegalStateException("synthetic transient outage");
                            }
                            return null;
                        });
            }
            // The next page shares the timestamp. Its healthy event must still be delivered.
            dao.enqueue(new MobileDao.Event("z".repeat(43), "system", "logout", "healthy", 3, now, 17));
        });
        admin.maintain();
        assertThat(attempts.get()).isEqualTo(MobileDao.DELIVERY_BATCH_SIZE);
        assertThat(dao.pendingRevocationCount()).isEqualTo(MobileDao.DELIVERY_BATCH_SIZE);
        assertThat(dao.deliveries()).allMatch(event -> event.attempts() == 1);
        admin.maintain();
        assertThat(attempts.get()).isEqualTo(2 * MobileDao.DELIVERY_BATCH_SIZE);
        assertThat(dao.pendingRevocationCount()).isZero();
        assertThat(dao.quarantinedRevocationCount()).isEqualTo(quarantined);
    }

    /** Losing clinician eligibility mid-consent removes the flow, audits rights_changed, and returns state denial. */
    private static void exerciseMidConsentEligibilityLoss(TransactionTemplate tx, MobileGrantsService service,
                                                          MobileDao dao, MobileSettings.Config config,
                                                          MobileIdentity identity, LoggedInInfo staff,
                                                          Map<String, String> request,
                                                          org.mockito.MockedStatic<LogAction> log) {
        String flowId = tx.execute(s -> service.start(config, request, staff.getIp()));
        when(identity.resolve(any(), anyString())).thenThrow(new MobileError(401, "invalid_token"));
        try {
            var denied = tx.execute(s -> service.decide(flowId, config, staff, true));
            assertThat(denied.code()).isNull();
            assertThat(denied.state()).isEqualTo(request.get("state"));
            assertThat(dao.flow(flowId)).isNull();
            String expectedDigest = MobileProof.digest(flowId);
            log.verify(() -> LogAction.addLogStrict(staff, "Mobile.rights_changed", "authorization",
                    expectedDigest, null, "login=17 facility=3"));
        } finally {
            org.mockito.Mockito.doReturn(new MobileIdentity.Resolved(staff, "Clinic Three")).when(identity).resolve(any(), anyString());
        }
    }

    /** Exercises DPoP-bound rotating refresh tokens, replay family revocation, and idle/shift ceiling enforcement. */
    private static void exerciseRefreshRotationAndReplay(TransactionTemplate tx, JdbcTemplate sql,
                                                         MobileGrantsService service, MobileDao dao,
                                                         MobileSettings.Config config, LoggedInInfo staff,
                                                         String key, MobileMetrics metrics) {
        var fixture = new GrantFixture(tx, service, config, staff, key);
        var exchangeParams = fixture.approve();
        var issued1 = tx.execute(s -> service.exchange(config, exchangeParams,
                new MobileProof(key, MobileProof.random()), staff.getIp()));
        String token1 = (String) issued1.get("access_token");
        String refresh1 = (String) issued1.get("refresh_token");
        assertThat(refresh1).isNotBlank();

        // Make the original exchange observably earlier without sleeping for a clock tick.
        var grant = dao.token(MobileProof.digest(token1));
        long exchanged = grant.issued() - 600;
        sql.update("UPDATE mobile_authorization SET issued_at=? WHERE flow_id=?", exchanged, grant.id());
        assertThat(dao.list(0)).filteredOn(row -> grant.id().equals(row.grant()))
                .singleElement().extracting(MobileDao.Listing::issued).isEqualTo(exchanged);
        // Rotate refresh token once
        var issued2 = tx.execute(s -> service.refresh(config, Map.of(
                "grant_type", "refresh_token", "client_id", MobileSettings.CLIENT, "refresh_token", refresh1),
                new MobileProof(key, MobileProof.random()), staff.getIp()));
        String token2 = (String) issued2.get("access_token");
        String refresh2 = (String) issued2.get("refresh_token");
        assertThat(token2).isNotEqualTo(token1);
        assertThat(refresh2).isNotEqualTo(refresh1);
        assertThat(dao.list(0)).filteredOn(row -> grant.id().equals(row.grant()))
                .singleElement().extracting(MobileDao.Listing::issued).isEqualTo(exchanged);
        fixture.refused(token1);
        assertThat(fixture.access(token2).actor().getLoggedInSecurity().getId()).isEqualTo(17);

        // Another enrolled device that presents this token is refused and changes nothing: only the
        // key a grant is bound to may rotate it or end it. The refusal is caught inside the
        // transaction so the transaction commits, as @Transactional(noRollbackFor) makes it do.
        String otherKey = MobileProof.random();
        long enrolledAt = Instant.now().getEpochSecond();
        String otherAssignment = dao.enrol(new MobileDao.Device(otherKey, 18, "720001", 3, enrolledAt + 600, false,
                config.clientId(), dao.client().epoch()), 17, enrolledAt);
        MobileError foreign = tx.execute(s -> {
            try {
                service.refresh(config, Map.of("grant_type", "refresh_token",
                        "client_id", MobileSettings.CLIENT, "refresh_token", refresh2),
                        new MobileProof(otherKey, MobileProof.random()), staff.getIp());
                return null;
            } catch (MobileError expected) {
                return expected;
            }
        });
        assertThat(foreign).isNotNull();
        assertThat(foreign.status).isEqualTo(400);
        assertThat(foreign.code).isEqualTo("invalid_grant");
        assertThat(dao.withdraw(otherAssignment)).isTrue();
        assertThat(fixture.access(token2).actor().getLoggedInSecurity().getId()).isEqualTo(17);
        assertThat(dao.lockRefresh(MobileSettings.CLIENT, MobileProof.digest(refresh2), key)).isNotNull();
        assertThat(dao.lockRefresh(MobileSettings.CLIENT, MobileProof.digest(refresh2), otherKey)).isNull();

        // Replaying refresh1 must revoke the entire family (token2 & refresh2 invalidated) and queue refresh_replay
        long replaysBefore = metrics.snapshot().refreshReplays();
        var replay = assertThrows(MobileError.class, () -> tx.execute(s -> service.refresh(config, Map.of(
                "grant_type", "refresh_token", "client_id", MobileSettings.CLIENT, "refresh_token", refresh1),
                new MobileProof(key, MobileProof.random()), staff.getIp())));
        assertThat(replay.status).isEqualTo(400);
        assertThat(replay.code).isEqualTo("invalid_grant");
        assertThat(metrics.snapshot().refreshReplays()).isEqualTo(replaysBefore + 1);
        fixture.refused(token2);
        assertThat(assertThrows(MobileError.class, () -> tx.execute(s -> service.refresh(config, Map.of(
                "grant_type", "refresh_token", "client_id", MobileSettings.CLIENT, "refresh_token", refresh2),
                new MobileProof(key, MobileProof.random()), staff.getIp()))).code).isEqualTo("invalid_grant");
        assertThat(dao.deliveries()).anyMatch(e -> "refresh_replay".equals(e.operation()));
        sql.update("DELETE FROM mobile_revocation WHERE operation='refresh_replay'");

        // Verify shift ceiling enforcement (mirrors @Transactional(noRollbackFor = MobileError.class))
        var issued3 = tx.execute(s -> service.exchange(config, fixture.approve(),
                new MobileProof(key, MobileProof.random()), staff.getIp()));
        String refresh3 = (String) issued3.get("refresh_token");
        long expired = Instant.now().getEpochSecond() - 1;
        sql.update("UPDATE mobile_authorization SET session_expires_at=? WHERE refresh_token_hash=?",
                expired, MobileProof.digest(refresh3));
        MobileError ceilingError = tx.execute(s -> {
            try {
                service.refresh(config, Map.of("grant_type", "refresh_token",
                        "client_id", MobileSettings.CLIENT, "refresh_token", refresh3),
                        new MobileProof(key, MobileProof.random()), staff.getIp());
                return null;
            } catch (MobileError expected) {
                return expected;
            }
        });
        assertThat(ceilingError).isNotNull();
        assertThat(ceilingError.code).isEqualTo("invalid_grant");
        assertThat(dao.lockRefresh(MobileSettings.CLIENT, MobileProof.digest(refresh3), key)).isNull();
    }

    /** A poison event must not block healthy events and is quarantined after MAX_DELIVERY_ATTEMPTS failures. */
    private static void exerciseOutboxQuarantine(TransactionTemplate tx, MobileDao dao,
                                                 MobileAdministrationService admin, MobileMetrics metrics,
                                                 org.mockito.MockedStatic<LogAction> log) {
        long now = Instant.now().getEpochSecond();
        String poisonId = MobileProof.random();
        String healthyId = MobileProof.random();
        var poison = new MobileDao.Event(poisonId, Provider.SYSTEM_PROVIDER_NO, "logout",
                MobileProof.digest("poison"), 3, now - 10, 17);
        var healthy = new MobileDao.Event(healthyId, Provider.SYSTEM_PROVIDER_NO, "logout",
                MobileProof.digest("healthy"), 3, now - 5, 17);
        tx.executeWithoutResult(s -> {
            dao.enqueue(poison);
            dao.enqueue(healthy);
        });
        var poisonCalls = new AtomicInteger();
        log.when(() -> LogAction.addLogStrict(poison.actor(), "Mobile.revoke", "logout", poisonId, null, null,
                "revoked=" + poison.subject() + " facility=3 at=" + poison.time(),
                Instant.ofEpochSecond(poison.time()), 17)).thenAnswer(call -> {
                    poisonCalls.incrementAndGet();
                    throw new IllegalStateException("poison audit failure");
                });
        admin.maintain();
        // Healthy event drained immediately despite poison event ahead of it
        assertThat(dao.deliveries()).singleElement().extracting(MobileDao.Event::id).isEqualTo(poisonId);
        for (int i = 1; i < MobileAdministrationService.MAX_DELIVERY_ATTEMPTS; i++) {
            admin.maintain();
        }
        assertThat(poisonCalls.get()).isEqualTo(MobileAdministrationService.MAX_DELIVERY_ATTEMPTS);
        assertThat(dao.deliveries()).isEmpty();
        assertThat(dao.quarantinedRevocationCount()).isGreaterThanOrEqualTo(1L);
        assertThat(metrics.snapshot().revocationQuarantined()).isGreaterThanOrEqualTo(1L);
        // Subsequent maintenance cycles do not re-attempt quarantined rows
        admin.maintain();
        assertThat(poisonCalls.get()).isEqualTo(MobileAdministrationService.MAX_DELIVERY_ATTEMPTS);
    }

    /** Cleanup on a second connection must not take a range lock on the next, live grant. */
    private static void exerciseExpiryDuringConsent(TransactionTemplate tx, JdbcTemplate sql, MobileDao dao,
                                                    String key, String activeId, boolean mariaDb) {
        long now = Instant.now().getEpochSecond();
        String expiredId = MobileProof.random();
        String expiredKey = MobileProof.random();
        dao.enrol(new MobileDao.Device(expiredKey, 17, "720001", 3, now, false), 17, now - 600);
        dao.begin(expiredId, key, MobileProof.random(), MobileProof.random(), "profile.read", now - 300);
        dao.reserve(new MobileProof(key, MobileProof.random()), now - 90, 401, 17);
        var liveProof = new MobileProof(key, MobileProof.random());
        dao.reserve(liveProof, now, 401, 17);
        var other = new TransactionTemplate(java.util.Objects.requireNonNull(tx.getTransactionManager()));
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.executeWithoutResult(outer -> {
            assertThat(dao.flow(activeId)).isNotNull();
            other.executeWithoutResult(inner -> {
                if (mariaDb) sql.execute("SET SESSION innodb_lock_wait_timeout=2");
                // Client withdrawal must be able to take its first lock while consent holds a device.
                assertThat(sql.queryForObject("SELECT client_id FROM mobile_client WHERE client_id=? FOR UPDATE",
                        String.class, MobileSettings.DEFAULT_CLIENT)).isEqualTo(MobileSettings.DEFAULT_CLIENT);
                dao.clean(now);
            });
        });
        // With per-device locking (no global mobile_client lock), concurrent cleanup sweeps
        // expired rows immediately without blocking on or disturbing the active flow or live proof.
        assertThat(dao.flow(activeId)).isNotNull();
        assertThat(dao.flow(expiredId)).isNull();
        assertThat(dao.lockDevice(expiredKey)).isNull();
        assertThat(sql.queryForObject("SELECT proof_hash FROM mobile_proof", String.class)).isEqualTo(liveProof.replayKey());
        dao.clean(now + 90);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM mobile_proof", Integer.class)).isZero();
    }

    /** Use distinct logins and active grants so a provider-wide delete cannot pass the login test. */
    private static void exerciseWithdrawalRace(TransactionTemplate tx, MobileGrantsService service, MobileDao dao,
                                               MobileSettings.Config config, MobileAdministrationService admin,
                                               MobileIdentity identity, LoggedInInfo staff, String key, String second)
            throws Exception {
        var sibling = new LoggedInInfo();
        var otherLogin = new Security();
        otherLogin.setId(18);
        sibling.setLoggedInSecurity(otherLogin);
        sibling.setLoggedInProvider(staff.getLoggedInProvider());
        sibling.setSession(new org.springframework.mock.web.MockHttpSession());
        MobileBrowser.recordMfa(sibling.getSession(), sibling.getLoggedInSecurity().getId());
        sibling.setIp(staff.getIp());
        when(identity.resolve(any(), anyString())).thenAnswer(invocation ->
                new MobileIdentity.Resolved(invocation.getArgument(0, MobileDao.Device.class).login() == 18
                        ? sibling : staff, "Clinic Three"));

        var primary = new GrantFixture(tx, service, config, staff, key);
        var other = new GrantFixture(tx, service, config, sibling, second);
        String first = primary.issue(primary.approve());
        String retained = other.issue(other.approve());
        var pending = primary.approve();
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var exchange = pool.submit(() -> {
                try (var threadLog = mockStatic(LogAction.class)) {
                    start.await(20, TimeUnit.SECONDS);
                    return primary.issue(pending);
                } catch (MobileError refused) {
                    assertThat(refused.status).isEqualTo(400);
                    assertThat(refused.code).isEqualTo("invalid_grant");
                    return null;
                }
            });
            var withdrawal = pool.submit(() -> {
                start.await(20, TimeUnit.SECONDS);
                tx.executeWithoutResult(status -> admin.withdrawLogin(17));
                return true;
            });
            assertThat(withdrawal.get(40, TimeUnit.SECONDS)).isTrue();
            String raced = exchange.get(40, TimeUnit.SECONDS);
            if (raced != null) primary.refused(raced);
        }
        primary.refused(first);
        assertThat(dao.lockDevice(key)).isNull();
        assertThat(other.access(retained).actor().getLoggedInSecurity().getId()).isEqualTo(18);

        tx.executeWithoutResult(status -> admin.enrol(staff, key, 17, "720001", 3));
        assertThat(assertThrows(MobileError.class, () -> primary.issue(pending)).code).isEqualTo("invalid_grant");
        String replacement = primary.issue(primary.approve());
        tx.executeWithoutResult(status -> admin.withdrawProvider("720001"));
        primary.refused(replacement);
        other.refused(retained);
        assertThat(dao.lockDevice(key)).isNull();
        assertThat(dao.lockDevice(second)).isNull();
    }

    /** Keep the grant valid while changing each source of eligibility after authentication. */
    private static void exerciseProfileEligibility(TransactionTemplate tx, MobileDao dao, JdbcTemplate sql,
                                                   MobileGrantsService.Access reading) {
        var logins = mock(SecurityDao.class);
        var providers = mock(ProviderDao.class);
        var identity = new MobileIdentity(logins, providers, dao, mock(SecurityInfoManager.class),
                mock(UserAdminTargetValidator.class));
        var grants = new MobileGrantsService(dao, identity, mock(MobileAdministrationService.class), null);
        var login = new Security();
        login.setId(17);
        login.setProviderNo("720001");
        login.setForcePasswordReset(false);
        login.setUsingMfa(true);
        login.setMfaSecret("synthetic");
        var provider = new Provider();
        provider.setProviderNo("720001");
        provider.setStatus("1");
        when(logins.find(17)).thenReturn(login);
        when(providers.getProvider("720001")).thenReturn(provider);
        try (var mfa = mockStatic(MfaManager.class)) {
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Runnable confirm = () -> tx.executeWithoutResult(status -> grants.confirmRead(reading));
            confirm.run();
            when(logins.find(17)).thenReturn(null);
            assertThat(assertThrows(MobileError.class, confirm::run).status).isEqualTo(401);
            when(logins.find(17)).thenReturn(login);
            login.setUsingMfa(false);
            assertThat(assertThrows(MobileError.class, confirm::run).status).isEqualTo(401);
            login.setUsingMfa(true);
            provider.setStatus("0");
            assertThat(assertThrows(MobileError.class, confirm::run).status).isEqualTo(401);
            provider.setStatus("1");
            sql.update("DELETE FROM provider_facility WHERE provider_no = '720001' AND facility_id = 3");
            assertThat(assertThrows(MobileError.class, confirm::run).status).isEqualTo(401);
            sql.update("INSERT INTO provider_facility VALUES ('720001', 3)");
            confirm.run();
        }
    }

    private static void exerciseClientAndDeviceWithdrawal(TransactionTemplate tx, MobileGrantsService service,
            MobileSettings.Config config, LoggedInInfo staff, String key, MobileAdministrationService admin,
            Map<String, String> request, MobileDao dao, JdbcTemplate sql) throws Exception {
        var fixture = new GrantFixture(tx, service, config, staff, key);
        String attempt = tx.execute(status -> service.start(config, request, staff.getIp()));
        var reading = fixture.access(fixture.issue(fixture.approve()));
        exerciseProfileEligibility(tx, dao, sql, reading);
        String assignment = admin.dashboard(staff, "/carlos").rows().getFirst().assignment();
        raceWithdrawal(tx, admin, staff, "device", assignment, () -> {
            tx.execute(status -> service.decide(attempt, config, staff, true));
            return null;
        }, "invalid_request");
        assertThat(dao.flow(attempt)).isNull();
        assertThat(assertThrows(MobileError.class, () ->
                tx.executeWithoutResult(status -> service.confirmRead(reading))).status).isEqualTo(401);
        assertThat(dao.lockDevice(key)).isNull();
        tx.executeWithoutResult(status -> admin.enrol(staff, key, 17, "720001", 3));
        var exchange = fixture.approve();
        String raced = raceWithdrawal(tx, admin, staff, "client", MobileSettings.CLIENT,
                () -> fixture.issue(exchange), "invalid_grant");
        if (raced != null) fixture.refused(raced);
    }

    private static String raceWithdrawal(TransactionTemplate tx, MobileAdministrationService admin, LoggedInInfo staff,
            String kind, String ref, java.util.concurrent.Callable<String> operation, String expected) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var issuance = pool.submit(() -> {
                try (var threadLog = mockStatic(LogAction.class)) {
                    start.await(20, TimeUnit.SECONDS);
                    return operation.call();
                } catch (MobileError refused) {
                    assertThat(refused.status).isEqualTo(400);
                    assertThat(refused.code).isEqualTo(expected);
                    return null;
                }
            });
            var revoke = pool.submit(() -> {
                start.await(20, TimeUnit.SECONDS);
                tx.executeWithoutResult(status -> admin.revoke(staff, kind, ref));
                return true;
            });
            assertThat(revoke.get(40, TimeUnit.SECONDS)).isTrue();
            return issuance.get(40, TimeUnit.SECONDS);
        }
    }

    /** Hold a renewal over cleanup's expiry scan. A rollback must not leave the unrelated proof. */
    private static void exerciseRenewalDuringCleanup(TransactionTemplate tx, JdbcTemplate sql, MobileDao dao,
            String key) throws Exception {
        long now = Instant.now().getEpochSecond();
        String flow = MobileProof.random();
        dao.begin(flow, key, MobileProof.random(), MobileProof.random(), "profile.read", now - 301);
        dao.reserve(new MobileProof(key, MobileProof.random()), now - 100, 401, 17);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var begun = new java.util.concurrent.CountDownLatch(1);
            var commit = new java.util.concurrent.CountDownLatch(1);
            var approval = pool.submit(() -> tx.execute(status -> {
                dao.approve(flow, "profile.read", MobileProof.random(), now - 5, 17);
                begun.countDown();
                try {
                    assertThat(commit.await(20, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
                return true;
            }));
            assertThat(begun.await(20, TimeUnit.SECONDS)).isTrue();
            // Intercept the real candidate SELECT after it has returned the old committed version.
            var observing = new MobileDao(sql.getDataSource());
            var reader = org.mockito.Mockito.spy(sql);
            org.springframework.test.util.ReflectionTestUtils.setField(observing, "db", reader);
            org.mockito.Mockito.doAnswer(call -> {
                assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
                        .getCurrentTransactionIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
                Object candidates = call.callRealMethod();
                assertThat(candidates).isEqualTo(java.util.List.of(flow));
                commit.countDown();
                assertThat(approval.get(20, TimeUnit.SECONDS)).isTrue();
                return candidates;
            // The staged request has no refresh deadline, so the sweep's second select finds it.
            }).when(reader).queryForList(org.mockito.ArgumentMatchers.contains("refresh_expires_at IS NULL AND expires_at <= ?"),
                    org.mockito.ArgumentMatchers.eq(String.class), org.mockito.ArgumentMatchers.anyLong());
            try {
                var enabled = mock(MobileSettings.class);
                when(enabled.enabled()).thenReturn(true);
                when(enabled.clientId()).thenReturn(MobileSettings.DEFAULT_CLIENT);
                new MobileAdministrationService(observing, null, enabled,
                        java.util.Objects.requireNonNull(tx.getTransactionManager()), new MobileMetrics()).maintain();
                assertThat(commit.getCount()).isZero();
            } finally {
                commit.countDown();
            }
        }
        assertThat(dao.flow(flow).expiry()).isGreaterThan(now);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM mobile_proof", Integer.class)).isZero();
        assertThat(dao.remove(flow)).isTrue();
    }

    private record GrantFixture(TransactionTemplate tx, MobileGrantsService service, MobileSettings.Config config,
                                LoggedInInfo actor, String key) {
        Map<String, String> approve() {
            String verifier = MobileProof.random();
            var request = Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                    "scope", "profile.read", "state", MobileProof.random(), "response_type", "code",
                    "dpop_jkt", key, "code_challenge", MobileProof.digest(verifier), "code_challenge_method", "S256");
            String flow = tx.execute(status -> service.start(config, request, actor.getIp()));
            var decision = tx.execute(status -> service.decide(flow, config, actor, true));
            return Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                    "code", decision.code(), "code_verifier", verifier, "grant_type", "authorization_code");
        }

        String issue(Map<String, String> exchange) {
            var issued = tx.execute(status -> service.exchange(config, exchange,
                    new MobileProof(key, MobileProof.random()), actor.getIp()));
            return (String) issued.get("access_token");
        }

        MobileGrantsService.Access access(String token) {
            return tx.execute(status -> service.authenticate(config, token,
                    new MobileProof(key, MobileProof.random()), actor.getIp(), false));
        }

        void refused(String token) {
            assertThat(assertThrows(MobileError.class, () -> access(token)).status).isEqualTo(401);
        }
    }

    /** A locked expired request must not prevent another request or empty assignment from expiring. */
    private static void exerciseBusyExpiry(TransactionTemplate tx, JdbcTemplate sql, MobileDao dao, String key,
                                           boolean mariaDb) {
        long now = Instant.now().getEpochSecond();
        String busy = MobileProof.random();
        String free = MobileProof.random();
        String expiredKey = MobileProof.random();
        for (String flow : java.util.List.of(busy, free)) {
            dao.begin(flow, key, MobileProof.random(), MobileProof.random(), "profile.read", now - 400);
        }
        dao.enrol(new MobileDao.Device(expiredKey, 17, "720001", 3, now, false), 17, now - 600);
        var sweep = new TransactionTemplate(java.util.Objects.requireNonNull(tx.getTransactionManager()));
        sweep.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        sweep.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.executeWithoutResult(lock -> {
            sql.queryForObject("SELECT flow_id FROM mobile_authorization WHERE flow_id=? FOR UPDATE", String.class, busy);
            sweep.executeWithoutResult(batch -> {
                if (mariaDb) sql.execute("SET SESSION innodb_lock_wait_timeout=1");
                dao.clean(now);
            });
        });
        assertThat(dao.flow(busy)).isNotNull();
        assertThat(dao.flow(free)).isNull();
        assertThat(dao.lockDevice(expiredKey)).isNull();
        tx.executeWithoutResult(batch -> dao.clean(now));
        assertThat(dao.flow(busy)).isNull();
    }

    private static void exerciseCascadeBudget(TransactionTemplate tx, JdbcTemplate sql, MobileDao dao) {
        long now = Instant.now().getEpochSecond();
        String key = MobileProof.random();
        dao.enrol(new MobileDao.Device(key, 17, "720001", 3, now, false), 17, now - 600);
        sql.batchUpdate("""
                INSERT INTO mobile_authorization (flow_id,jkt,state_value,challenge,scopes,issued_at,expires_at,lastUpdateUser)
                VALUES (?,?,?,?,'profile.read',?,?,'synthetic')
                """, java.util.stream.IntStream.range(0, 5001).boxed().toList(), 250, (statement, index) -> {
            statement.setString(1, MobileProof.random());
            statement.setString(2, key);
            statement.setString(3, MobileProof.random());
            statement.setString(4, MobileProof.random());
            statement.setLong(5, now - 600);
            statement.setLong(6, now - 300);
        });
        tx.executeWithoutResult(status -> dao.clean(now));
        assertThat(sql.queryForObject("select count(*) from mobile_authorization where jkt=?", Integer.class, key)).isOne();
        assertThat(dao.lockDevice(key)).isNotNull();
        tx.executeWithoutResult(status -> dao.clean(now));
        assertThat(dao.lockDevice(key)).isNull();
    }

    @Test
    void shouldAnswerTheCallbackOnlyForTheLiveRegistration_whenAnAttemptCannotContinue() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            var grants = new MobileGrantsService(bench.dao(), bench.identity(), bench.admin(), new MobileMetrics());
            var config = bench.config();
            // Nothing is registered yet: no callback is confirmed and no attempt can be named.
            assertThat(grants.callbackConfirmed(config)).isFalse();
            String unregistered = bench.tx().execute(status -> grants.abandon(MobileProof.random(), config));
            assertThat(unregistered).isNull();

            bench.activate();
            String key = MobileProof.random();
            bench.enrol(key, 17);
            assertThat(grants.callbackConfirmed(config)).isTrue();
            long now = Instant.now().getEpochSecond();
            String open = MobileProof.random();
            String approved = MobileProof.random();
            String expired = MobileProof.random();
            bench.dao().begin(open, key, "open-state", MobileProof.random(), "profile.read", now);
            bench.dao().begin(approved, key, "approved-state", MobileProof.random(), "profile.read", now);
            bench.dao().approve(approved, "profile.read", MobileProof.random(), now, 17);
            bench.dao().begin(expired, key, "expired-state", MobileProof.random(), "profile.read", now - 301);

            // Only an attempt that is still waiting for a decision is ended and answered.
            String ended = bench.tx().execute(status -> grants.abandon(open, config));
            String decided = bench.tx().execute(status -> grants.abandon(approved, config));
            String lapsed = bench.tx().execute(status -> grants.abandon(expired, config));
            String unknown = bench.tx().execute(status -> grants.abandon(MobileProof.random(), config));
            assertThat(ended).isEqualTo("open-state");
            assertThat(decided).isNull();
            assertThat(lapsed).isNull();
            assertThat(unknown).isNull();
            assertThat(bench.sql().queryForList("SELECT flow_id FROM mobile_authorization", String.class))
                    .containsExactlyInAnyOrder(approved, expired);

            // A configuration that no longer matches the stored registration confirms nothing,
            // and neither does a registration that has been withdrawn.
            var moved = new Properties();
            moved.setProperty("mobile.enabled", "true");
            moved.setProperty("mobile.issuance", "true");
            moved.setProperty("mobile.issuer", "https://clinic.example/carlos");
            moved.setProperty("mobile.redirect", "https://elsewhere.example/callback");
            var other = new MobileSettings(moved);
            other.initialized();
            assertThat(grants.callbackConfirmed(other.read())).isFalse();
            bench.tx().executeWithoutResult(status -> bench.dao().disable(config.clientId(), "17"));
            assertThat(grants.callbackConfirmed(config)).isFalse();
        });
    }

    @Test
    void shouldSweepEachRowByItsOwnDeadline_whenCleanupRuns() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            bench.activate();
            String key = MobileProof.random();
            bench.enrol(key, 17);
            long now = Instant.now().getEpochSecond();
            // flow -> {expires_at, refresh_expires_at}: a grant lives until its refresh deadline,
            // whatever its access token's expiry; a row without one lives until expires_at.
            var rows = new java.util.LinkedHashMap<String, Long[]>();
            rows.put("idle-grant", new Long[] {now - 60, now + 600});
            rows.put("lapsed-grant", new Long[] {now + 600, now - 1});
            rows.put("due-grant", new Long[] {now - 60, now});
            rows.put("open-request", new Long[] {now + 60, null});
            rows.put("stale-request", new Long[] {now - 1, null});
            var ids = new java.util.LinkedHashMap<String, String>();
            rows.forEach((name, deadlines) -> {
                String id = MobileProof.random();
                ids.put(name, id);
                bench.sql().update("""
                        INSERT INTO mobile_authorization
                            (flow_id, jkt, state_value, challenge, scopes, issued_at, expires_at, refresh_expires_at, lastUpdateUser)
                        VALUES (?, ?, ?, ?, 'profile.read', ?, ?, ?, 'synthetic')
                        """, id, key, MobileProof.random(), MobileProof.random(), now - 900, deadlines[0], deadlines[1]);
            });

            bench.tx().executeWithoutResult(status -> bench.dao().clean(now));

            assertThat(bench.sql().queryForList("SELECT flow_id FROM mobile_authorization", String.class))
                    .containsExactlyInAnyOrder(ids.get("idle-grant"), ids.get("open-request"));
        });
    }

    @Test
    void shouldStartTheNextGeneration_whenActivationRacesADisable() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            long first = bench.activate();
            var disabled = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var disable = pool.submit(() -> bench.tx().execute(status -> {
                    int changed = bench.dao().disable(bench.config().clientId(), "17");
                    disabled.countDown();
                    await(release);
                    return changed;
                }));
                await(disabled);
                // The disable has retired the generation but not committed. An activation that
                // wrote back the generation it could read now would revive that generation.
                var activation = pool.submit(bench::activate);
                assertThrows(TimeoutException.class, () -> activation.get(500, TimeUnit.MILLISECONDS));
                release.countDown();
                assertThat(disable.get(20, TimeUnit.SECONDS)).isOne();
                assertThat(activation.get(20, TimeUnit.SECONDS)).isEqualTo(first + 2);
            }
            var client = bench.dao().client();
            assertThat(client.active()).isTrue();
            assertThat(client.epoch()).isEqualTo(first + 2);
        });
    }

    @Test
    void shouldJoinTheLiveGeneration_whenEnrolmentRacesADisable() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            String retired = MobileProof.random();
            String raced = MobileProof.random();
            bench.enrol(retired, 17);
            var disabled = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var disable = pool.submit(() -> bench.tx().execute(status -> {
                    int changed = bench.dao().disable(bench.config().clientId(), "17");
                    disabled.countDown();
                    await(release);
                    return changed;
                }));
                await(disabled);
                var enrolment = pool.submit(() -> {
                    bench.enrol(raced, 18);
                    return true;
                });
                // The enrolment waits for the disable instead of joining the generation it retires.
                assertThrows(TimeoutException.class, () -> enrolment.get(500, TimeUnit.MILLISECONDS));
                release.countDown();
                assertThat(disable.get(20, TimeUnit.SECONDS)).isEqualTo(2);
                assertThat(enrolment.get(20, TimeUnit.SECONDS)).isTrue();
            }
            var client = bench.dao().client();
            assertThat(client.active()).isTrue();
            assertThat(bench.sql().queryForObject("SELECT client_epoch FROM mobile_device WHERE jkt=?", Long.class, raced))
                    .isEqualTo(client.epoch());
            MobileDao.Device live = bench.tx().execute(status -> bench.dao().lockDevice(raced));
            MobileDao.Device stale = bench.tx().execute(status -> bench.dao().lockDevice(retired));
            assertThat(live).isNotNull();
            assertThat(stale).isNull();
            assertThat(bench.sql().queryForObject("SELECT COUNT(*) FROM mobile_device", Integer.class)).isOne();
        });
    }

    @Test
    void shouldRefuseEnrolment_whenAnAccountWithdrawalCommitsFirst() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            bench.activate();
            String key = MobileProof.random();
            var accountLive = new AtomicBoolean(true);
            when(bench.identity().resolve(any(), anyString())).thenAnswer(call -> {
                if (!accountLive.get()) throw new MobileError(401, "invalid_token");
                return new MobileIdentity.Resolved(bench.staff(), "Clinic Three");
            });
            var withdrawn = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var withdrawal = pool.submit(() -> bench.tx().execute(status -> {
                    bench.admin().withdrawLogin(17);
                    withdrawn.countDown();
                    await(release);
                    // The account change this withdrawal belongs to becomes visible with its commit.
                    accountLive.set(false);
                    return true;
                }));
                await(withdrawn);
                var enrolment = pool.submit(() -> {
                    try {
                        bench.enrol(key, 17);
                        return "enrolled";
                    } catch (MobileError refused) {
                        return refused.code;
                    }
                });
                // Checking the account now would pass, and the insert would land after the delete.
                assertThrows(TimeoutException.class, () -> enrolment.get(500, TimeUnit.MILLISECONDS));
                release.countDown();
                assertThat(withdrawal.get(20, TimeUnit.SECONDS)).isTrue();
                assertThat(enrolment.get(20, TimeUnit.SECONDS)).isEqualTo("invalid_assignment");
            }
            assertThat(bench.sql().queryForObject("SELECT COUNT(*) FROM mobile_device", Integer.class)).isZero();
        });
    }

    @Test
    void shouldRemoveTheNewAssignment_whenAnAccountWithdrawalWaitsForEnrolment() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            bench.activate();
            for (String kind : java.util.List.of("login", "provider")) {
                String key = MobileProof.random();
                var resolving = new CountDownLatch(1);
                var release = new CountDownLatch(1);
                when(bench.identity().resolve(any(), anyString())).thenAnswer(call -> {
                    resolving.countDown();
                    await(release);
                    return new MobileIdentity.Resolved(bench.staff(), "Clinic Three");
                });
                try (var pool = Executors.newFixedThreadPool(2)) {
                    var enrolment = pool.submit(() -> {
                        bench.enrol(key, 17);
                        return true;
                    });
                    await(resolving);
                    var withdrawal = pool.submit(() -> bench.tx().execute(status -> {
                        if ("login".equals(kind)) {
                            bench.admin().withdrawLogin(17);
                        } else {
                            bench.admin().withdrawProvider("720001");
                        }
                        return true;
                    }));
                    // Deleting now would find nothing, and the enrolment would outlive the withdrawal.
                    assertThrows(TimeoutException.class, () -> withdrawal.get(500, TimeUnit.MILLISECONDS));
                    release.countDown();
                    assertThat(enrolment.get(20, TimeUnit.SECONDS)).isTrue();
                    assertThat(withdrawal.get(20, TimeUnit.SECONDS)).isTrue();
                }
                assertThat(bench.sql().queryForObject("SELECT COUNT(*) FROM mobile_device", Integer.class)).isZero();
                assertThat(bench.dao().deliveries()).anyMatch(event -> kind.equals(event.operation()));
            }
        });
    }

    @Test
    void shouldDropTheSameAttemptInTheBrowser_whenDeviceStartsShareATimestamp() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            bench.activate();
            String key = MobileProof.random();
            String otherKey = MobileProof.random();
            bench.enrol(key, 17);
            bench.enrol(otherKey, 17);
            when(bench.identity().allowed(any(), any())).thenAnswer(call -> call.getArgument(1));
            var grants = new MobileGrantsService(bench.dao(), bench.identity(), bench.admin(), new MobileMetrics());
            var browser = new MockHttpServletRequest();
            long now = Instant.now().getEpochSecond();

            // First tab belongs to another device. H is open on the same device in a different browser.
            String other = "Z".repeat(43);
            bench.dao().begin(other, otherKey, MobileProof.random(), MobileProof.random(), "profile.read", now - 20);
            MobileBrowser.stage(browser, () -> new MobileGrantsService.Started(other, now - 20 + 300, Set.of()));
            for (char letter = 'H'; letter >= 'A'; letter--) {
                String id = String.valueOf(letter).repeat(43);
                bench.dao().begin(id, key, MobileProof.random(), MobileProof.random(), "profile.read", now - 10);
                if (letter != 'H') {
                    MobileBrowser.stage(browser, () -> new MobileGrantsService.Started(id, now - 10 + 300, Set.of()));
                }
            }

            var params = Map.of("client_id", bench.config().clientId(), "redirect_uri", bench.config().redirect(),
                    "state", MobileProof.random(), "scope", "profile.read", "response_type", "code",
                    "dpop_jkt", key, "code_challenge", MobileProof.random(), "code_challenge_method", "S256");
            var started = bench.tx().execute(status -> grants.startForBrowser(bench.config(), params, bench.staff().getIp()));
            assertThat(started.evictedIds()).containsExactly("A".repeat(43));
            assertThat(started.toString()).isEqualTo("Started[protected]");
            MobileBrowser.stage(browser, () -> started);

            var remaining = MobileBrowser.pending(browser.getSession(false));
            assertThat(remaining).extracting(MobileBrowser.Attempt::id).hasSize(8)
                    .contains(other, started.id()).doesNotContain("A".repeat(43), "H".repeat(43));
            bench.tx().executeWithoutResult(status -> {
                assertThat(bench.dao().flow("A".repeat(43))).isNull();
                assertThat(bench.dao().flow("H".repeat(43))).isNotNull();
                for (var attempt : remaining) {
                    assertThat(grants.pending(attempt.id(), bench.config())).isNotNull();
                    assertThat(attempt.expiresAt()).isEqualTo(bench.dao().flow(attempt.id()).expiry());
                }
            });
        });
    }

    @Test
    void shouldTrimPendingAttemptsAndScopeCodeAndReplayByDeviceKey_whenAuthorizeAndTokenRun() throws Exception {
        onDisposableDatabase((source, mariaDb) -> {
            var bench = Bench.on(source, mariaDb);
            bench.activate();
            String ownerKey = MobileProof.random();
            String otherKey = MobileProof.random();
            bench.enrol(ownerKey, 17);
            bench.enrol(otherKey, 17);

            long now = Instant.now().getEpochSecond();
            String expiredId = MobileProof.random();
            bench.tx().executeWithoutResult(status -> {
                bench.dao().begin(expiredId, ownerKey, MobileProof.random(), MobileProof.random(), "profile.read", now - 400);
                for (int i = 0; i < 9; i++) {
                    bench.dao().begin(MobileProof.random(), ownerKey, MobileProof.random(),
                            MobileProof.random(), "profile.read", now - 10 + i);
                }
                bench.dao().trimPending(ownerKey, now, 8);
                bench.dao().begin(MobileProof.random(), ownerKey, MobileProof.random(),
                        MobileProof.random(), "profile.read", now + 1);
            });
            assertThat(bench.sql().queryForObject(
                    "SELECT COUNT(*) FROM mobile_authorization WHERE jkt=?", Integer.class, ownerKey))
                    .isEqualTo(8);
            assertThat(bench.tx().<MobileDao.Flow>execute(status -> bench.dao().flow(expiredId))).isNull();

            // Code and rotated-refresh replay lookups must be scoped strictly by device jkt.
            String flowId = MobileProof.random();
            String codeHash = MobileProof.digest(MobileProof.random());
            String priorRefreshHash = MobileProof.digest(MobileProof.random());
            String liveRefreshHash = MobileProof.digest(MobileProof.random());
            bench.tx().executeWithoutResult(status -> {
                bench.dao().begin(flowId, ownerKey, MobileProof.random(), MobileProof.random(), "profile.read", now);
                bench.dao().approve(flowId, "profile.read", codeHash, now, 17);
            });

            assertThat(bench.tx().<MobileDao.Flow>execute(status -> bench.dao().code(MobileSettings.CLIENT, codeHash, otherKey))).isNull();
            assertThat(bench.tx().<MobileDao.Flow>execute(status -> bench.dao().code(MobileSettings.CLIENT, codeHash, ownerKey))).isNotNull();

            bench.tx().executeWithoutResult(status -> {
                bench.dao().exchange(flowId, MobileProof.random(), MobileProof.digest(MobileProof.random()),
                        priorRefreshHash, now, now + 300, now + 3600, now + 7200, 17);
                bench.dao().rotateRefresh(flowId, "profile.read", MobileProof.digest(MobileProof.random()),
                        liveRefreshHash, priorRefreshHash, now + 1, now + 301, now + 3601, 17);
            });

            assertThat(bench.tx().<MobileDao.Flow>execute(status ->
                    bench.dao().peekReplayedRefresh(MobileSettings.CLIENT, priorRefreshHash, otherKey))).isNull();
            assertThat(bench.tx().<MobileDao.Flow>execute(status ->
                    bench.dao().peekReplayedRefresh(MobileSettings.CLIENT, priorRefreshHash, ownerKey))).isNotNull();
            assertThat(bench.tx().<MobileDao.Flow>execute(status ->
                    bench.dao().findReplayedRefresh(MobileSettings.CLIENT, priorRefreshHash, otherKey))).isNull();
            assertThat(bench.tx().<MobileDao.Flow>execute(status ->
                    bench.dao().findReplayedRefresh(MobileSettings.CLIENT, priorRefreshHash, ownerKey))).isNotNull();
        });
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("The other transaction never arrived");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    /** The mobile services over one empty database, with an administrator who may enrol. */
    private record Bench(JdbcTemplate sql, TransactionTemplate tx, MobileSettings.Config config, MobileDao dao,
                         MobileIdentity identity, MobileAdministrationService admin, LoggedInInfo staff) {
        static Bench on(DriverManagerDataSource source, boolean mariaDb) throws Exception {
            var sql = migrate(source, mariaDb);
            var transactions = new DataSourceTransactionManager(source);
            var tx = new TransactionTemplate(transactions);
            tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            var props = new Properties();
            props.setProperty("mobile.enabled", "true");
            props.setProperty("mobile.issuance", "true");
            props.setProperty("mobile.issuer", "https://clinic.example/carlos");
            props.setProperty("mobile.redirect", "https://app.example/callback");
            var settings = new MobileSettings(props);
            settings.initialized();
            var dao = new MobileDao(source);
            var identity = mock(MobileIdentity.class);
            var admin = new MobileAdministrationService(dao, identity, settings, transactions, new MobileMetrics());
            var staff = new LoggedInInfo();
            var login = new Security();
            login.setId(17);
            var provider = new Provider();
            provider.setProviderNo("720001");
            provider.setLastName("Example");
            staff.setLoggedInSecurity(login);
            staff.setLoggedInProvider(provider);
            staff.setIp("127.0.0.1");
            when(identity.resolve(any(), anyString())).thenReturn(new MobileIdentity.Resolved(staff, "Clinic Three"));
            return new Bench(sql, tx, settings.read(), dao, identity, admin, staff);
        }

        /** Registers or reactivates the client in its own transaction and returns its generation. */
        long activate() {
            return tx.execute(status -> dao.register(config, String.join(" ", MobileSettings.SCOPES), "17"));
        }

        /** Enrols a key for provider 720001 in its own transaction; static mocks are per thread. */
        void enrol(String key, int login) {
            try (var audit = mockStatic(LogAction.class)) {
                tx.executeWithoutResult(status -> admin.enrol(staff, key, login, "720001", 3));
            }
        }
    }
}
