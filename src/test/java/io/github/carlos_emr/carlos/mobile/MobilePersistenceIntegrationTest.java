/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("integration")
class MobilePersistenceIntegrationTest {
    @Test
    void shouldCommitLogoutExactlyOnceAndRejectReplays_whenAuditIsTemporarilyUnavailable() throws Exception {
        var source = new DriverManagerDataSource("jdbc:h2:mem:" + MobileProof.random() + ";MODE=MariaDB;DB_CLOSE_DELAY=-1");
        String url = System.getProperty("mobile.test.url");
        if (url != null) {
            if (!url.matches("jdbc:mariadb://127[.]0[.]0[.]1:[0-9]+/mobile_test_[0-9]+")) {
                throw new IllegalArgumentException("Requires an empty disposable mobile_test database");
            }
            source = new DriverManagerDataSource(url, System.getenv("MOBILE_TEST_USER"), System.getenv("MOBILE_TEST_PASSWORD"));
        }
        var sql = new JdbcTemplate(source);
        var migration = new ResourceDatabasePopulator(new FileSystemResource(
                "database/mysql/migration/common/V1.0.59.74__mobile_authorizations.sql"));
        migration.execute(source);
        migration.execute(source);
        assertThat(sql.queryForObject("select count(*) from mobile_client", Integer.class)).isZero();
        var transactions = new DataSourceTransactionManager(source);
        var tx = new TransactionTemplate(transactions);
        var props = new Properties();
        props.setProperty("mobile.enabled", "true");
        props.setProperty("mobile.issuance", "true");
        props.setProperty("mobile.issuer", "https://clinic.example/carlos");
        props.setProperty("mobile.redirect", "https://app.example/callback");
        props.setProperty("mobile.zone", "America/Toronto");
        var settings = new MobileSettings(props);
        settings.initialized();
        var config = settings.read();
        var dao = new MobileDao(source);
        var clients = new MobileClients(dao, settings);
        var authorization = new MobileAuthorizations(dao, clients, settings);
        var identity = mock(MobileIdentity.class);
        var admin = new MobileAdministration(dao, clients, identity, settings, transactions);
        var service = new MobileGrants(dao, clients, new MobileConsents(dao), authorization, identity, admin);
        var staff = new LoggedInInfo();
        var login = new Security();
        login.setId(17);
        var provider = new Provider();
        provider.setProviderNo("720001");
        var facility = new Facility();
        facility.setId(3);
        staff.setLoggedInSecurity(login);
        staff.setLoggedInProvider(provider);
        staff.setCurrentFacility(facility);
        staff.setIp("127.0.0.1");
        when(identity.resolve(any(), anyString())).thenReturn(staff);
        when(identity.allowed(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));
        String key = MobileProof.random();
        String second = MobileProof.random();
        String verifier = MobileProof.random();
        var request = Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                "state", MobileProof.random(), "scope", "profile.read", "response_type", "code",
                "dpop_jkt", key, "code_challenge", MobileProof.digest(verifier), "code_challenge_method", "S256");

        try (var log = mockStatic(LogAction.class)) {
            tx.executeWithoutResult(s -> {
                admin.enrol(staff, key, 17, "720001", 3);
                admin.enrol(staff, second, 18, "720001", 3);
            });
            String id = tx.execute(s -> service.start(config, request, staff.getIp()));
            var decision = tx.execute(s -> service.decide(id, config, staff, true));
            assertThat(decision.state()).isEqualTo(request.get("state"));
            var exchange = Map.of("client_id", MobileSettings.CLIENT, "redirect_uri", config.redirect(),
                    "code", decision.code().getTokenValue(), "code_verifier", verifier, "grant_type", "authorization_code");
            assertThrows(MobileError.class, () -> tx.execute(s -> service.exchange(config, exchange,
                    new MobileProof(second, MobileProof.random()), staff.getIp())));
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
            assertThat(dao.token(token)).isNull();
            assertThat(dao.token(MobileProof.digest(token)).device().active()).isTrue();
            for (String table : java.util.List.of("mobile_client", "mobile_authorization", "mobile_proof")) {
                assertThat(sql.queryForObject("SELECT lastUpdateUser FROM " + table, String.class)).isEqualTo("17");
            }
            var restarted = new MobileAuthorizations(new MobileDao(source), clients, settings);
            assertThat(restarted.findByToken(token, OAuth2TokenType.ACCESS_TOKEN).getId()).isEqualTo(id);
            var proof = new MobileProof(key, MobileProof.random());
            tx.execute(s -> service.authenticate(config, token, proof, staff.getIp(), false));
            assertThrows(MobileError.class, () -> tx.executeWithoutResult(s ->
                    new MobileDao(sql.getDataSource()).reserve(proof, Instant.now().getEpochSecond(), 401, 17)));
            tx.executeWithoutResult(s -> {
                admin.withdrawLogin(17);
                s.setRollbackOnly();
            });
            assertThat(dao.token(MobileProof.digest(token))).isNotNull();
            tx.executeWithoutResult(s -> service.authenticate(config, token,
                    new MobileProof(key, MobileProof.random()), staff.getIp(), true));
            assertThat(dao.token(MobileProof.digest(token))).isNull();
            var event = dao.deliveries().getFirst();
            var attempts = new AtomicInteger();
            log.when(() -> LogAction.addLogStrict(event.actor(), "Mobile.revoke", event.operation(), event.id(), null, null,
                    "revoked=" + event.subject() + " facility=" + event.facility() + " at=" + event.time())).thenAnswer(call -> {
                        if (attempts.incrementAndGet() == 1) throw new IllegalStateException("synthetic failure");
                        return null;
                    });
            admin.maintain();
            assertThat(dao.deliveries()).containsExactly(event);
            assertThat(assertThrows(MobileError.class, () -> tx.execute(s -> service.authenticate(config,
                    token, new MobileProof(key, MobileProof.random()), staff.getIp(), true))).status).isEqualTo(401);
            props.setProperty("mobile.enabled", "false");
            admin.maintain();
            admin.maintain();
            props.setProperty("mobile.enabled", "true");
            assertThat(attempts.get()).isEqualTo(2);
            assertThat(dao.deliveries()).isEmpty();
            tx.executeWithoutResult(s -> admin.withdrawLogin(17));
            assertThat(dao.lockDevice(key)).isNull();
            assertThat(dao.lockDevice(second)).isNotNull();
            tx.executeWithoutResult(s -> admin.withdrawProvider("720001"));
            assertThat(dao.lockDevice(second)).isNull();
            tx.executeWithoutResult(s -> admin.enrol(staff, key, 17, "720001", 3));
            String first = admin.list(staff).getFirst().assignment();
            tx.executeWithoutResult(s -> admin.revoke(staff, "device", first));
            tx.executeWithoutResult(s -> admin.enrol(staff, key, 17, "720001", 3));
            assertThat(assertThrows(MobileError.class, () ->
                    tx.executeWithoutResult(s -> admin.revoke(staff, "device", first))).status).isEqualTo(404);
            assertThat(dao.lockDevice(key)).isNotNull();
            tx.executeWithoutResult(s -> admin.revoke(staff, "client", MobileSettings.CLIENT));
            assertThat(dao.lockDevice(key)).isNull();
            assertThat(clients.findById(MobileSettings.CLIENT)).isNull();
        }
    }
}
