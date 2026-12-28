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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.LockModeType;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Unit tests for SMART-on-FHIR pre-release unauthenticated security hardening (F-12, F-13,
 * F-20, F-21, F-22, F-26, F-29). Uses synthetic {@code FAKE-*} fixtures exclusively.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@DisplayName("SMART-on-FHIR pre-release security hardening")
class SmartSecurityHardeningUnitTest {

    private static final Instant T0 = Instant.parse("2026-12-27T12:00:00Z");
    private static final String BASE_FHIR_URL = "https://clinic.example.test/carlos/fhir/r4";
    private static final String TOKEN_URL = BASE_FHIR_URL + "/smart/token";
    private static final String CLIENT_ID = "FAKE-Smart-Client";

    private static SmartPlatformConfig enabledConfig() {
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setId(1);
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        cfg.setAccessTokenTtlSeconds(300);
        cfg.setRefreshTokenTtlSeconds(3600);
        return cfg;
    }

    private static SmartClient basicClient(String clientId, String secret) {
        SmartClient c = new SmartClient();
        c.setId(10L);
        c.setClientId(clientId);
        c.setDisplayName("FAKE Basic Client");
        c.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        c.setClientSecretHash(SmartSecretHasher.hashClientSecret(secret));
        c.setRedirectUrisJson("[\"https://app.example.test/cb\"]");
        c.setAllowedScopes("launch patient/Patient.rs");
        c.setEnabled(true);
        return c;
    }

    private static String basicHeader(String clientId, String secret) {
        return "Basic " + Base64.getEncoder().encodeToString((clientId + ":" + secret).getBytes(StandardCharsets.UTF_8));
    }

    private static SmartAuthorizationService authorizationService(
            SmartPlatformConfigDao configDao, SmartClientDao clientDao, Clock clock) {
        return new SmartAuthorizationService(
                configDao, clientDao, mock(SmartLaunchContextDao.class), mock(SmartAuthorizationDao.class),
                mock(SmartReplayProtectionService.class), mock(SmartJwtAssertionVerifier.class),
                mock(SmartIdTokenIssuer.class), mock(SmartDirectOneIdVerifier.class),
                new SmartOriginValidator(), mock(SecurityInfoManager.class), mock(SmartAuditService.class), clock);
    }

    @Test
    @DisplayName("should validate token request syntax before client lookup and unify SMART client-auth failure messages")
    void shouldValidateSyntaxBeforeLookupAndUnifyClientAuthMessages_whenExchangingToken() {
        SmartPlatformConfigDao configDao = mock(SmartPlatformConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(enabledConfig()));
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartClient basic = basicClient(CLIENT_ID, "FAKE-secret-01234567890123456789012345");
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(basic));
        when(clientDao.findByClientId("FAKE-missing")).thenReturn(Optional.empty());

        SmartAuthorizationService svc = authorizationService(configDao, clientDao, Clock.fixed(T0, ZoneOffset.UTC));

        // 1. Unsupported grant_type rejected BEFORE client lookup (400 unsupported_grant_type)
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "client_credentials", null, null, null, null, null, null, null,
                basicHeader("FAKE-missing", "wrong"), BASE_FHIR_URL), "corr-1"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> {
                    SmartProtocolException spe = (SmartProtocolException) ex;
                    assertThat(spe.getHttpStatus()).isEqualTo(400);
                    assertThat(spe.getErrorCode()).isEqualTo("unsupported_grant_type");
                });

        // 2. Oversized Basic Authorization header (> 512 bytes) rejected BEFORE client lookup (401 uniform)
        String oversizedBasic = "Basic " + "A".repeat(520);
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "authorization_code", "FAKE-code", null, null, null, null, null, null,
                oversizedBasic, BASE_FHIR_URL), "corr-4"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> {
                    SmartProtocolException spe = (SmartProtocolException) ex;
                    assertThat(spe.getHttpStatus()).isEqualTo(401);
                    assertThat(spe.getErrorCode()).isEqualTo("invalid_client");
                    assertThat(spe.getMessage()).isEqualTo("Client authentication failed");
                });

        verify(clientDao, never()).findByClientId(anyString());

        // 3. Blank code/refresh_token with invalid Basic credentials fail client auth first (RFC 6749 §5.2 401 invalid_client)
        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "authorization_code", "  ", null, null, null, null, null, null,
                basicHeader("FAKE-missing", "wrong"), BASE_FHIR_URL), "corr-2"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> {
                    SmartProtocolException spe = (SmartProtocolException) ex;
                    assertThat(spe.getHttpStatus()).isEqualTo(401);
                    assertThat(spe.getErrorCode()).isEqualTo("invalid_client");
                    assertThat(spe.getMessage()).isEqualTo("Client authentication failed");
                });

        assertThatThrownBy(() -> svc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "refresh_token", null, null, null, " ", null, null, null,
                basicHeader("FAKE-missing", "wrong"), BASE_FHIR_URL), "corr-3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> {
                    SmartProtocolException spe = (SmartProtocolException) ex;
                    assertThat(spe.getHttpStatus()).isEqualTo(401);
                    assertThat(spe.getErrorCode()).isEqualTo("invalid_client");
                    assertThat(spe.getMessage()).isEqualTo("Client authentication failed");
                });

        // 4. Uniform "Client authentication failed" message across unknown client, wrong secret,
        //    wrong auth method, mismatched client_id, malformed Basic, malformed JWT, and missing auth
        List<SmartAuthorizationService.TokenRequest> authFailures = List.of(
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, null, null, basicHeader("FAKE-missing", "wrong"), BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, null, null, basicHeader(CLIENT_ID, "wrong-secret"), BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        "FAKE-other", null, null, basicHeader(CLIENT_ID, "wrong"), BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, null, null, "Basic !!!not-base64!!!", BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, null, null, "Basic " + Base64.getEncoder().encodeToString("nocolon".getBytes(StandardCharsets.UTF_8)), BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, "not-a-jwt", null, BASE_FHIR_URL),
                new SmartAuthorizationService.TokenRequest("authorization_code", "FAKE-code", null, null, null,
                        null, null, null, null, BASE_FHIR_URL));

        for (SmartAuthorizationService.TokenRequest req : authFailures) {
            assertThatThrownBy(() -> svc.exchangeToken(req, "corr-uniform"))
                    .isInstanceOf(SmartProtocolException.class)
                    .satisfies(ex -> {
                        SmartProtocolException spe = (SmartProtocolException) ex;
                        assertThat(spe.getHttpStatus()).isEqualTo(401);
                        assertThat(spe.getErrorCode()).isEqualTo("invalid_client");
                        assertThat(spe.getMessage()).isEqualTo("Client authentication failed");
                    });
        }
    }

    @Test
    @DisplayName("should cache CORS origins for 30s and invalidate on SmartAdminService config and client updates")
    void shouldCacheCorsOriginsAndInvalidate_whenAdminUpdatesConfigOrClient() {
        AtomicReference<Instant> nowRef = new AtomicReference<>(T0);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return nowRef.get();
            }
        };

        SmartPlatformConfigDao configDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = enabledConfig();
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));

        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findEnabledRedirectUrisJson())
                .thenReturn(List.of("[\"https://app1.example.test/cb\"]"))
                .thenReturn(List.of("[\"https://app2.example.test/cb\"]"))
                .thenReturn(List.of("[\"https://app3.example.test/cb\"]"));

        SmartAuthorizationService authSvc = authorizationService(configDao, clientDao, mutableClock);

        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app1.example.test");
        // Within 30s TTL: cache hit, no extra DB query.
        nowRef.set(T0.plusSeconds(15));
        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app1.example.test");
        verify(clientDao, times(1)).findEnabledRedirectUrisJson();

        // After 30s TTL: cache expires and reloads.
        nowRef.set(T0.plusSeconds(31));
        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app2.example.test");
        verify(clientDao, times(2)).findEnabledRedirectUrisJson();

        // SmartAdminService post-commit invalidation clears cache immediately.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), eq(null))).thenReturn(true);
        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");

        SmartSigningKeyDao signingKeyDao = mock(SmartSigningKeyDao.class);
        when(signingKeyDao.findPrimaryActiveKey()).thenReturn(Optional.of(new SmartSigningKey()));

        SmartAdminService adminSvc = new SmartAdminService(
                configDao, clientDao, signingKeyDao, mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), mutableClock);
        adminSvc.setAuthorizationService(authSvc);

        assertThatThrownBy(() -> adminSvc.savePlatformConfig(admin, true, "  "))
                .isInstanceOf(SmartProtocolException.class).hasMessage("FHIR base URL required");
        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app2.example.test");

        // Inside active transaction synchronization: fires on afterCommit().
        TransactionSynchronizationManager.initSynchronization();
        try {
            adminSvc.savePlatformConfig(admin, true, "https://clinic2.example.test/carlos/fhir/r4");
            // Still cached prior to commit
            assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app2.example.test");
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app3.example.test");
        verify(clientDao, times(3)).findEnabledRedirectUrisJson();
    }

    @Test
    void shouldKeepCodesAndStateOutOfLogs_whenReportingConsentOutcomes() {
        var approved = new SmartAuthorizationService.ConsentOutcome(
                "https://app.example.test/return", "FAKE-state", "FAKE-code", null);
        var refused = new SmartAuthorizationService.ConsentOutcome(
                "https://app.example.test/return", "FAKE-state", null, "access_denied");
        assertThat(approved.toString()).isEqualTo("ConsentOutcome[approved=true, errorCode=null]");
        assertThat(refused.toString()).isEqualTo("ConsentOutcome[approved=false, errorCode=access_denied]");
    }

    @Test
    void shouldDiscardOldCorsSnapshot_whenAdminCommitsDuringLookup() throws Exception {
        SmartPlatformConfigDao configDao = mock(SmartPlatformConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(enabledConfig()));
        SmartClientDao clientDao = mock(SmartClientDao.class);
        var reading = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(clientDao.findEnabledRedirectUrisJson()).thenAnswer(ignored -> {
            reading.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return List.of("[\"https://old.example.test/cb\"]");
        }).thenReturn(List.of("[\"https://new.example.test/cb\"]"));
        var service = authorizationService(configDao, clientDao, Clock.fixed(T0, ZoneOffset.UTC));

        try (var pool = Executors.newFixedThreadPool(2)) {
            var oldLookup = pool.submit(service::resolveRegisteredCorsOrigins);
            try {
                assertThat(reading.await(5, TimeUnit.SECONDS)).isTrue();
                // The commit callback must finish even while the old database read is paused.
                pool.submit(service::invalidateCorsOriginCache).get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            assertThat(oldLookup.get(5, TimeUnit.SECONDS)).containsExactly("https://old.example.test");
        }

        assertThat(service.resolveRegisteredCorsOrigins()).containsExactly("https://new.example.test");
        verify(clientDao, times(2)).findEnabledRedirectUrisJson();
    }

    @Test
    @DisplayName("should reject bare /fhir/r4 before CORS and map MalformedRequestParameters to HTTP 400")
    void shouldRejectBareFhirR4AndMapMalformedParameters_inFhirSmartProtocolFilter() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(enabledConfig()));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn(BASE_FHIR_URL);
        CdsImportMaintenanceFilter maint = mock(CdsImportMaintenanceFilter.class);
        when(maint.blocksClinicalAccess(any())).thenReturn(false);

        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                authSvc, mock(SmartAdminService.class), List.of(), mock(FhirR4ResourcePolicy.class),
                Clock.fixed(T0, ZoneOffset.UTC));
        filter.setMaintenanceFilter(maint);

        // Bare /fhir/r4 OPTIONS must return 404 without calling resolveRegisteredCorsOrigins
        MockHttpServletRequest bareReq = new MockHttpServletRequest("OPTIONS", "/carlos/fhir/r4");
        bareReq.setSecure(true);
        bareReq.setContextPath("/carlos");
        bareReq.setServletPath("/fhir/r4");
        bareReq.addHeader("Origin", "https://app.example.test");
        MockHttpServletResponse bareRes = new MockHttpServletResponse();
        filter.doFilter(bareReq, bareRes, (r, s) -> { });

        assertThat(bareRes.getStatus()).isEqualTo(404);
        verify(authSvc, never()).resolveRegisteredCorsOrigins();

        // MalformedRequestParameters (Tomcat InvalidParameterException) on /fhir/r4/smart/token -> HTTP 400 invalid_request JSON
        MockHttpServletRequest badTokenReq = new MockHttpServletRequest("POST", "/carlos/fhir/r4/smart/token") {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new InvalidParameterException("malformed");
            }
        };
        badTokenReq.setSecure(true);
        badTokenReq.setContextPath("/carlos");
        badTokenReq.setServletPath("/fhir/r4/smart/token");
        badTokenReq.setContentType("application/x-www-form-urlencoded");
        badTokenReq.setContent("grant_type=authorization_code".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse badTokenRes = new MockHttpServletResponse();
        filter.doFilter(badTokenReq, badTokenRes, (r, s) -> { });

        assertThat(badTokenRes.getStatus()).isEqualTo(400);
        assertThat(badTokenRes.getContentType()).startsWith("application/json");
        assertThat(badTokenRes.getContentAsString()).contains("invalid_request");

        // MalformedRequestParameters on FHIR resource path -> HTTP 400 OperationOutcome
        when(authSvc.authenticateBearerToken(anyString(), anyString()))
                .thenThrow(new InvalidParameterException("malformed"));
        MockHttpServletRequest badFhirReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/1");
        badFhirReq.setSecure(true);
        badFhirReq.setContextPath("/carlos");
        badFhirReq.setServletPath("/fhir/r4/Patient/1");
        badFhirReq.addHeader("Authorization", "Bearer FAKE-token");
        MockHttpServletResponse badFhirRes = new MockHttpServletResponse();
        filter.doFilter(badFhirReq, badFhirRes, (r, s) -> { });

        assertThat(badFhirRes.getStatus()).isEqualTo(400);
        assertThat(badFhirRes.getContentType()).startsWith("application/fhir+json");
        assertThat(badFhirRes.getContentAsString()).contains("OperationOutcome");
    }

    @Test
    @DisplayName("should fail fast on contended JWKS refresh and reject RSA keys larger than 8192 bits")
    void shouldFailFastOnContendedJwksRefreshAndCapRsaKeySize_inSmartJwtAssertionVerifier() throws Exception {
        // 1. Oversized RSA key (> 8192 bits) must be rejected by supportsClientAssertion
        BigInteger hugeModulus = BigInteger.ONE.shiftLeft(8193).add(BigInteger.ONE);
        RSAKey hugeRsa = new RSAKey.Builder(
                com.nimbusds.jose.util.Base64URL.encode(hugeModulus),
                com.nimbusds.jose.util.Base64URL.encode(BigInteger.valueOf(65537)))
                .keyID("fake-huge-rsa")
                .build();
        assertThat(SmartJwtAssertionVerifier.supportsClientAssertion(hugeRsa)).isFalse();

        // 2. Contended tryLock(): while thread 1 holds refresh lock, thread 2 fails fast (cold/unknown kid)
        //    or uses unexpired cached JWKSet if matching kid is already cached.
        ECKey key1 = new ECKeyGenerator(Curve.P_384).keyID("kid-1").generate();
        ECKey key2 = new ECKeyGenerator(Curve.P_384).keyID("kid-2").generate();
        String jwks1 = new JWKSet(key1.toPublicJWK()).toString();
        String jwks2 = new JWKSet(List.of(key1.toPublicJWK(), key2.toPublicJWK())).toString();

        CountDownLatch inFetch = new CountDownLatch(1);
        CountDownLatch releaseFetch = new CountDownLatch(1);
        AtomicReference<Integer> fetchCount = new AtomicReference<>(0);

        AtomicReference<Instant> nowRef = new AtomicReference<>(T0);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return nowRef.get();
            }
        };

        SmartJtiReplayDao replayDao = mock(SmartJtiReplayDao.class);
        when(replayDao.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);

        SmartJwtAssertionVerifier verifier = new SmartJwtAssertionVerifier(
                new SmartReplayProtectionService(mock(SmartAuthorizationDao.class), replayDao),
                uri -> {
                    int call = fetchCount.updateAndGet(v -> v + 1);
                    if (call == 1) {
                        return jwks1;
                    }
                    inFetch.countDown();
                    try {
                        releaseFetch.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return jwks2;
                },
                mutableClock);

        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksUri("https://keys.example.test/.well-known/jwks.json");

        // Warm cache with kid-1
        verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key1, "jti-warm", T0), TOKEN_URL);

        // Advance past min refresh interval (60s) so unknown kid triggers refresh
        Instant t1 = T0.plusSeconds(65);
        nowRef.set(t1);

        try (var pool = Executors.newSingleThreadExecutor()) {
            Future<?> refreshing = pool.submit(() -> verifier.verify(
                    client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                    signAssertion(key2, "jti-t1", t1), TOKEN_URL));
            assertThat(inFetch.await(5, TimeUnit.SECONDS)).isTrue();

            // Contended thread with unknown kid-2 fails fast without waiting for releaseFetch
            assertThatThrownBy(() -> verifier.verify(
                    client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                    signAssertion(key2, "jti-contended-unknown", t1), TOKEN_URL))
                    .isInstanceOf(SmartProtocolException.class)
                    .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(401));

            // Contended thread with already-cached kid-1 still succeeds without blocking
            verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                    signAssertion(key1, "jti-contended-cached", t1), TOKEN_URL);

            releaseFetch.countDown();
            refreshing.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void shouldCheckEncodedBasicHeaderSize_whenRegisteringOrChangingClientSecret() {
        SmartClientDao clients = mock(SmartClientDao.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), eq(null))).thenReturn(true);
        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");
        SmartAdminService service = new SmartAdminService(
                mock(SmartPlatformConfigDao.class), clients, mock(SmartSigningKeyDao.class),
                mock(SmartKeyEnvelopeService.class), new SmartOriginValidator(), security,
                mock(SmartAuditService.class), Clock.fixed(T0, ZoneOffset.UTC));
        String id = "a".repeat(128);
        List<String> redirects = List.of("https://app.example.test/cb");
        String scopes = "launch patient/Patient.rs";
        // 378 bytes including ':' fit in 510 header bytes. One more requires 514.
        String fits = "b".repeat(249);
        SmartClient client = service.registerClient(admin, id, "FAKE", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                fits, null, null, redirects, scopes);
        verify(clients).findByClientIdCaseInsensitive(id, LockModeType.PESSIMISTIC_WRITE);
        verify(clients).persist(client);
        verifyNoMoreInteractions(clients);
        client.setId(1L);
        when(clients.findByClientIdCaseInsensitive(id, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(client));
        for (String oversized : List.of(fits + "b", "b".repeat(256), "b".repeat(247) + "+")) {
            assertThatThrownBy(() -> service.registerClient(admin, id, "FAKE", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                    oversized, null, null, redirects, scopes))
                    .isInstanceOfSatisfying(SmartClientEntryException.class, failure -> {
                        assertThat(failure.getField()).isEqualTo("clientSecret");
                        assertThat(failure.getMessageKey()).isEqualTo("smart.admin.error.clientSecretTooLong");
                    });
        }
        verify(clients, never()).merge(any());
    }

    @Test
    @DisplayName("should reject case-colliding client registration with 400 and resolve canonical client_id on disable/revoke")
    void shouldHandleCaseCollidingClientIdsCanonically_inAdminAndRevocation() {
        SmartPlatformConfigDao configDao = mock(SmartPlatformConfigDao.class);
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.SMART_ADMIN), eq("w"), eq(null))).thenReturn(true);
        LoggedInInfo admin = mock(LoggedInInfo.class);
        when(admin.getLoggedInProviderNo()).thenReturn("999998");

        SmartClient canonical = basicClient("FAKE-MixedCase", "FAKE-secret-01234567890123456789012345");
        when(clientDao.findByClientIdCaseInsensitive("fake-mixedcase", LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(canonical));

        SmartGrantRevocationCollaborator revoker = mock(SmartGrantRevocationCollaborator.class);
        SmartJwtAssertionVerifier jwksVerifier = mock(SmartJwtAssertionVerifier.class);
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);

        SmartAdminService adminSvc = new SmartAdminService(
                configDao, clientDao, mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), Clock.fixed(T0, ZoneOffset.UTC));
        adminSvc.setRevocationCollaborator(revoker);
        adminSvc.setJwtAssertionVerifier(jwksVerifier);
        adminSvc.setAuthorizationService(authSvc);

        // Registering a case-colliding new client_id must return 400 cleanly instead of DB 500
        assertThatThrownBy(() -> adminSvc.registerClient(
                admin, "fake-mixedcase", "FAKE Colliding", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                "FAKE-secret-01234567890123456789012345", null, null,
                List.of("https://app.example.test/cb"), "launch patient/Patient.rs"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // Disabling via different casing resolves canonical client_id for revocation and cache eviction
        TransactionSynchronizationManager.initSynchronization();
        try {
            adminSvc.setClientEnabled(admin, "fake-mixedcase", false);
            verify(jwksVerifier, never()).invalidateClientJwks(anyString());
            verify(authSvc, never()).invalidateCorsOriginCache();
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verify(revoker).revokeByClientId("FAKE-MixedCase", "CLIENT_DISABLED");
        verify(clientDao, times(2)).findByClientIdCaseInsensitive("fake-mixedcase", LockModeType.PESSIMISTIC_WRITE);
        verify(clientDao).merge(canonical);
        verifyNoMoreInteractions(clientDao);
        verify(jwksVerifier).invalidateClientJwks("FAKE-MixedCase");
        verify(authSvc).invalidateCorsOriginCache();

        // Direct SmartGrantRevocationCollaborator.revokeByClientId also resolves canonical casing
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        when(authDao.revokeByClientId("FAKE-MixedCase", "ADMIN_REVOKE", T0)).thenReturn(2);
        SmartGrantRevocationCollaborator realRevoker = new SmartGrantRevocationCollaborator(
                mock(SmartFeatureAvailability.class), authDao, launchDao, Clock.fixed(T0, ZoneOffset.UTC));
        realRevoker.setClientDao(clientDao);
        realRevoker.setAuthorizationService(authSvc);
        realRevoker.setJwtAssertionVerifier(jwksVerifier);

        assertThat(realRevoker.revokeByClientId("fake-mixedcase", "ADMIN_REVOKE")).isEqualTo(2);
        verify(launchDao).invalidateByClientId("FAKE-MixedCase", T0);
        verify(authSvc, times(2)).invalidatePendingConsentsByClientId("FAKE-MixedCase");
        verify(jwksVerifier, times(2)).invalidateClientJwks("FAKE-MixedCase");

        // Cover launch-only session logout and >64-char reason truncation
        assertThat(realRevoker.revokeSessionOnLogout(List.of(), List.of("FAKE-launch-hash"))).isZero();
        verify(launchDao).invalidateByTokenHashes(List.of("FAKE-launch-hash"), T0);
        realRevoker.revokeByClientId("FAKE-MixedCase", "  ");
        verify(authDao).revokeByClientId("FAKE-MixedCase", "LIFECYCLE_REVOKED", T0);
        String longReason = "R".repeat(70);
        realRevoker.revokeByClientId("FAKE-MixedCase", longReason);
        verify(authDao).revokeByClientId("FAKE-MixedCase", "R".repeat(64), T0);
    }

    @Test
    @DisplayName("should enforce Mobile OAuth2 ModSecurity audit redaction, JavaMelody exclusions, and nginx discovery block")
    void shouldEnforceMobileOAuth2EdgeRedactionAndDiscoveryBlock_inDeploymentConfigs() throws Exception {
        String modsec = Files.readString(
                Path.of("debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"),
                StandardCharsets.UTF_8);
        assertThat(modsec)
                .contains("id:1340,phase:1,pass,nolog,t:none,\\")
                .contains("id:1341,phase:1,pass,nolog,t:none,chain")
                .contains("id:1342,phase:1,pass,nolog,t:none,chain")
                .contains("oauth2/(?:authorize|token|consent)|mobile/v1");

        String nginx = Files.readString(
                Path.of("debian/assets/nginx/carlos-emr.conf"),
                StandardCharsets.UTF_8);
        assertThat(nginx)
                .contains("location ~* \"^/carlos(;[^/]*)?/\\.well-known(;[^/]*)?/oauth-authorization-server\\b\"");

        String props = Files.readString(
                Path.of("src/main/resources/carlos.properties"),
                StandardCharsets.UTF_8);
        assertThat(props)
                .contains("/fhir/r4/smart=60/60,/fhir/r4=600/60");
    }

    private static String signAssertion(ECKey key, String jti, Instant now) {
        try {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(CLIENT_ID)
                    .subject(CLIENT_ID)
                    .audience(TOKEN_URL)
                    .jwtID(jti)
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(120)))
                    .build();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(key.getKeyID()).build(),
                    claims);
            jwt.sign(new ECDSASigner(key));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
