/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import com.nimbusds.jose.jwk.ECKey;
import java.time.Instant;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionState;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionGuard;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Date;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("dao")
public class MobileMaintenanceIntegrationTest {
    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transactions {}

    /**
     * H2 implementation of the MariaDB admission gate's lock probe. H2 binds the alias by this
     * signature, so the lock name is accepted although every name reads as held here.
     */
    public static long held(String name) {
        return 42;
    }

    @Test
    void shouldPauseAuthorizationButCommitLogout_whenTheJdbcGateIsHeld() throws Exception {
        var raw = new DriverManagerDataSource("jdbc:h2:mem:" + MobileProof.random() + ";MODE=MariaDB;DB_CLOSE_DELAY=-1");
        var sql = new JdbcTemplate(raw);
        try {
            exercise(raw, sql);
        } finally {
            // DB_CLOSE_DELAY=-1 keeps the database for the life of the JVM unless it is shut down.
            sql.execute("SHUTDOWN");
        }
    }

    private void exercise(DriverManagerDataSource raw, JdbcTemplate sql) throws Exception {
        new ResourceDatabasePopulator(new FileSystemResource(
                "database/mysql/migration/common/V1.0.59.85__mobile_authorizations.sql")).execute(raw);
        sql.execute("CREATE ALIAS IS_USED_LOCK FOR '" + getClass().getName() + ".held'");
        sql.execute("CREATE TABLE appointment (appointment_no int)");
        var props = new Properties();
        props.setProperty("mobile.enabled", "true");
        props.setProperty("mobile.issuance", "true");
        props.setProperty("mobile.issuer", "https://clinic.example");
        props.setProperty("mobile.redirect", "https://app.example/return");
        var settings = new MobileSettings(props);
        settings.initialized();
        var key = new ECKeyGenerator(Curve.P_256).generate();
        String jkt = key.computeThumbprint().toString();
        String token = MobileProof.random();
        String flow = MobileProof.random();
        long now = Instant.now().getEpochSecond();
        var seed = new MobileDao(raw);
        long epoch = seed.register(settings.read(), String.join(" ", MobileSettings.SCOPES), "17");
        seed.enrol(new MobileDao.Device(jkt, 17, "720001", 3, now + 600, false, MobileSettings.DEFAULT_CLIENT, epoch), 17, now);
        seed.begin(flow, jkt, MobileProof.random(), MobileProof.random(), "profile.read", now);
        seed.approve(flow, "profile.read", MobileProof.random(), now, 17);
        seed.exchange(flow, MobileProof.random(), MobileProof.digest(token), MobileProof.digest(MobileProof.random()),
                now, now + 300, now + 7200, now + 43200, 17);

        var gate = new CdsJdbcAdmissionState("synthetic");
        var guarded = new DelegatingDataSource(raw) {
            @Override
            public java.sql.Connection getConnection() throws java.sql.SQLException {
                return CdsJdbcAdmissionGuard.wrap(super.getConnection(), gate);
            }
        };
        assertThatThrownBy(() -> new JdbcTemplate(guarded).queryForList("SELECT * FROM appointment"))
                .hasRootCauseMessage("CDS maintenance is entering or active; clinical work requires retry after reopening");
        var tx = new DataSourceTransactionManager(guarded);
        var dao = new MobileDao(guarded);
        var identity = mock(MobileIdentity.class);
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(17);
        actor.setLoggedInSecurity(login);
        var provider = new Provider();
        provider.setProviderNo("720001");
        actor.setLoggedInProvider(provider);
        when(identity.resolve(any(), any())).thenReturn(new MobileIdentity.Resolved(actor, "Clinic Three"));
        when(identity.allowed(any(), any())).thenReturn(Set.of("profile.read"));
        var metrics = new MobileMetrics();
        var target = new MobileGrantsService(dao, identity,
                new MobileAdministrationService(dao, identity, settings, tx, metrics), metrics);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Transactions.class);
            context.registerBean("transactionManager", DataSourceTransactionManager.class, () -> tx);
            context.registerBean(MobileGrantsService.class, () -> target);
            context.refresh();
            var grants = context.getBean(MobileGrantsService.class);
            assertThat(org.springframework.aop.support.AopUtils.isAopProxy(grants)).isTrue();
            var filter = new MobileProtocol(settings, grants);
            var hold = mock(CdsImportMaintenanceService.class);
            when(hold.isClinicalAccessBlocked()).thenReturn(true);
            try (var beans = mockStatic(SpringUtils.class)) {
                beans.when(() -> SpringUtils.getBean(CdsImportMaintenanceService.class)).thenReturn(hold);
                String authorize = "/oauth2/authorize";
                var request = new MockHttpServletRequest("GET", authorize);
                request.setSecure(true);
                request.setServletPath(authorize);
                request.setParameter("client_id", MobileSettings.CLIENT);
                request.setParameter("redirect_uri", "https://app.example/return");
                request.setParameter("state", "original-state");
                var response = new MockHttpServletResponse();
                filter.doFilter(request, response, (req, res) -> { throw new AssertionError(); });
                assertThat(response.getStatus()).isEqualTo(303);
                assertThat(response.getHeader("Location")).isEqualTo("https://app.example/return?error=temporarily_unavailable"
                        + "&state=original-state&iss=https%3A%2F%2Fclinic.example");
                assertThat(request.getSession(false)).isNull();
                assertThat(sql.queryForObject("select count(*) from mobile_authorization", Integer.class)).isOne();
                // A sign-in staged before the hold is ended through the same gate, so the consent
                // route can answer the app's callback: only mobile tables are read and written.
                String staged = MobileProof.random();
                seed.begin(staged, jkt, "staged-state", MobileProof.random(), "profile.read", now);
                assertThat(grants.abandon(staged, settings.read())).isEqualTo("staged-state");
                assertThat(grants.abandon(staged, settings.read())).isNull();
                assertThat(sql.queryForObject("select count(*) from mobile_authorization", Integer.class)).isOne();
                sql.execute("ALTER TABLE mobile_revocation ADD CONSTRAINT block_logout CHECK (operation <> 'logout')");
                var refused = invoke(filter, key, token, "POST", "/mobile/v1/logout");
                assertThat(refused.getStatus()).isEqualTo(503);
                assertThat(seed.token(MobileProof.digest(token))).isNotNull();
                assertThat(seed.deliveries()).isEmpty();
                sql.execute("ALTER TABLE mobile_revocation DROP CONSTRAINT block_logout");
                var logout = invoke(filter, key, token, "POST", "/mobile/v1/logout");
                assertThat(logout.getStatus()).isEqualTo(204);
                assertThat(seed.token(MobileProof.digest(token))).isNull();
                assertThat(seed.deliveries()).singleElement().extracting(MobileDao.Event::operation).isEqualTo("logout");
            }
        }
    }

    private static MockHttpServletResponse invoke(MobileProtocol filter, ECKey key, String token,
            String method, String path) throws Exception {
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt"))
                .jwk(key.toPublicJWK()).build();
        var claims = new JWTClaimsSet.Builder().jwtID(MobileProof.random()).issueTime(new Date())
                .claim("htu", "https://clinic.example" + path).claim("htm", method)
                .claim("ath", MobileProof.digest(token)).build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        var request = new MockHttpServletRequest(method, path);
        request.setSecure(true);
        request.setServletPath(path);
        request.addHeader("Authorization", "DPoP " + token);
        request.addHeader("DPoP", jwt.serialize());
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { throw new AssertionError(); });
        return response;
    }
}
