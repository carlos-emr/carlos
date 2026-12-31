/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.apache.logging.log4j.CloseableThreadContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.filter.ServerHttpObservationFilter;
import org.springframework.web.util.WebUtils;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class MobileProtocolUnitTest extends CarlosUnitTestBase {
    private final Properties properties = new Properties();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MobileGrantsService registration = mock(MobileGrantsService.class);

    private MockHttpServletResponse invoke(String path) throws Exception {
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath(path);
        request.setRequestURI(request.getContextPath() + path);
        var response = new MockHttpServletResponse();
        var settings = new MobileSettings(properties);
        settings.initialized();
        protocol(settings, registration).doFilter(request, response,
                (req, res) -> fail("protocol must not reach a website filter"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        return response;
    }

    @Test
    void shouldReportUnknownOAuthRoute_withoutStartingAuthorization() {
        var endpoint = new MobileOAuthEndpoint(registration, null);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/return", true);
        var error = assertThrows(MobileError.class, () ->
                endpoint.handle(request, new MockHttpServletResponse(), "/oauth2/unknown", config));
        assertThat(error.status).isEqualTo(404);
        assertThat(error.code).isEqualTo("not_found");
        Mockito.verifyNoInteractions(registration);
    }

    @Test
    void shouldRejectUnboundedFormsBeforeParsing_whenHttp2OmitsTheLength() throws Exception {
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setSecure(true);
        request.setMethod("POST");
        request.setProtocol("HTTP/2.0");
        request.setContentType("application/x-www-form-urlencoded");
        for (String path : List.of("/oauth2/token", "/mobile/v1/logout")) {
            request.setServletPath(path);
            request.setRequestURI(path);
            assertThat(request.getContentLengthLong()).isNegative();
            var response = new MockHttpServletResponse();
            protocol(settings, registration).doFilter(request, response, (req, res) -> fail());
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("invalid_request");
        }
        Mockito.verifyNoInteractions(registration);
    }

    @Test
    void shouldRecognizeOnlyFormMediaTypes_whenContentTypeHasParameters() {
        assertThat(MobileProtocol.formEncoded("application/x-www-form-urlencoded")).isTrue();
        assertThat(MobileProtocol.formEncoded("Application/X-Www-Form-Urlencoded; charset=UTF-8")).isTrue();
        assertThat(MobileProtocol.formEncoded(null)).isFalse();
        assertThat(MobileProtocol.formEncoded(";")).isFalse();
        assertThat(MobileProtocol.formEncoded("text/plain")).isFalse();
        assertThat(MobileProtocol.formEncoded("applıcation/x-www-form-urlencoded")).isFalse();
    }

    @Test
    void shouldReturnProfileAndAuditTheRead_whenTheGrantHoldsProfileScope() throws Exception {
        String issuer = "https://clinic.example";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        String token = MobileProof.random();
        var access = access(issuer, token, Set.of("profile.read"), "Synthetic Clinic");
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        var response = invokeProtected(settings, grants, issuer, "/mobile/v1/me", "GET", token);

        assertThat(response.getStatus()).isEqualTo(200);
        var body = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(body.path("displayName").asText()).contains("Example");
        assertThat(body.path("facility").asText()).isEqualTo("Synthetic Clinic");
        assertThat(body.path("expiresAt").asText()).isEqualTo(access.grant().expiresAt().toString());
        assertThat(body.path("features").toString()).isEqualTo("[\"profile.read\"]");
        assertThat(body.has("timeZone")).isFalse();
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(eq(access.actor()), eq("Mobile.profile"),
                eq("authorized"), eq(MobileProof.digest("g1:profile")), isNull(), eq("login=17 facility=5")));
        // The grant is checked again after the audit commits and before the profile is released.
        var order = Mockito.inOrder(grants, LogAction.class);
        order.verify(grants).authenticate(any(), eq(token), any(MobileProof.class), any(), eq(false));
        order.verify(logActionMock, () -> LogAction.addLogStrictInNewTransaction(eq(access.actor()),
                eq("Mobile.profile"), eq("authorized"), anyString(), isNull(), anyString()));
        order.verify(grants).confirmRead(access);
    }

    @Test
    void shouldAuditDenial_whenAValidGrantLacksProfileScope() throws Exception {
        String issuer = "https://clinic.example";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        String token = MobileProof.random();
        var access = access(issuer, token, Set.of(), "Synthetic Clinic");
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        var response = invokeProtected(settings, grants, issuer, "/mobile/v1/me", "GET", token);

        assertThat(response.getStatus()).isEqualTo(403);
        var error = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(error.path("error").asText()).isEqualTo("insufficient_scope");
        assertThat(error.path("correlationId").asText()).isEqualTo(response.getHeader("X-Correlation-ID"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(eq(access.actor()), eq("Mobile.profile"),
                eq("insufficient_scope"), anyString(), isNull(), anyString()));
        verify(grants, never()).confirmRead(any());
    }

    @Test
    void shouldRejectProfileRead_whenFacilityNameIsWhitespaceOnly() throws Exception {
        String issuer = "https://clinic.example";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        String token = MobileProof.random();
        var access = access(issuer, token, Set.of("profile.read"), MobileIdentity.facilityLabel("   "));
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        var response = invokeProtected(settings, grants, issuer, "/mobile/v1/me", "GET", token);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("facility_name_unavailable");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(eq(access.actor()), eq("Mobile.profile"),
                eq("facility_name_unavailable"), anyString(), isNull(), anyString()));
    }

    @Test
    void shouldWithholdProfile_whenTheReadAuditCannotBeWritten() throws Exception {
        String issuer = "https://clinic.example";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        String token = MobileProof.random();
        var access = access(issuer, token, Set.of("profile.read"), "Synthetic Clinic");
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(any(LoggedInInfo.class), anyString(), anyString(),
                anyString(), isNull(), anyString())).thenThrow(new IllegalStateException("synthetic audit failure"));

        var response = invokeProtected(settings, grants, issuer, "/mobile/v1/me", "GET", token);

        assertThat(response.getStatus()).isEqualTo(503);
        var error = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(error.path("error").asText()).isEqualTo("audit_unavailable");
        assertThat(error.has("displayName")).isFalse();
        verify(grants, never()).confirmRead(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/mobile/v1/schedule", "/mobile/v1/statuses", "/mobile/v1/patients/example/appointments"})
    void shouldAnswerNotFound_whenAnAuthenticatedCallNamesAnUnservedRoute(String path) throws Exception {
        String issuer = "https://clinic.example";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        String token = MobileProof.random();
        var access = access(issuer, token, Set.of("profile.read"), "Synthetic Clinic");
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        var response = invokeProtected(settings, grants, issuer, path, "GET", token);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("not_found");
        logActionMock.verifyNoInteractions();
        verify(grants, never()).confirmRead(any());
    }

    @Test
    void shouldRefuseBeforeAuthentication_whenAProtectedCallCarriesNoToken() throws Exception {
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath("/mobile/v1/me");
        request.setRequestURI("/mobile/v1/me");
        var response = new MockHttpServletResponse();

        protocol(settings, grants).doFilter(request, response,
                (req, res) -> fail("protected call must stay on the protocol endpoint"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getHeader("WWW-Authenticate")).isEqualTo("DPoP error=\"invalid_token\", algs=\"ES256\"");
        Mockito.verifyNoInteractions(grants);
    }

    @Test
    void shouldAdvertiseOnlyTheProfileScope_atCapabilities() throws Exception {
        configureClinic();
        var response = invoke("/mobile/v1/capabilities");

        assertThat(response.getStatus()).isEqualTo(200);
        var body = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(body.path("issuer").asText()).isEqualTo("https://clinic.example");
        assertThat(body.path("protocol").asText()).isEqualTo("OAuth 2.0");
        assertThat(body.path("features").toString()).isEqualTo("[\"profile.read\"]");
        assertThat(MobileProtocol.metadata(new MobileSettings(properties).configuration()).get("scopes_supported"))
                .isEqualTo(List.of("profile.read"));
    }

    private static MobileGrantsService.Access access(String issuer, String token, Set<String> scopes, String facility) {
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(17);
        actor.setLoggedInSecurity(login);
        var provider = new Provider();
        provider.setLastName("Example");
        actor.setLoggedInProvider(provider);
        var device = new MobileDao.Device("jkt", 17, "720001", 5, Instant.now().getEpochSecond() + 600, true);
        var grant = new MobileGrantsService.Grant("g1", token, issuer, issuer + "/mobile/v1", "jkt",
                scopes, Instant.now().plusSeconds(600), device);
        return new MobileGrantsService.Access(actor, grant, scopes, facility);
    }

    private MockHttpServletResponse invokeProtected(MobileSettings settings, MobileGrantsService grants,
                                                    String issuer, String path,
                                                    String method, String token) throws Exception {
        var key = new ECKeyGenerator(Curve.P_256).generate();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt"))
                .jwk(key.toPublicJWK()).build();
        var claims = new JWTClaimsSet.Builder().jwtID(MobileProof.random()).issueTime(new Date())
                .claim("htu", issuer + path).claim("htm", method).claim("ath", MobileProof.digest(token)).build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        request.setMethod(method);
        request.setSecure(true);
        request.setServletPath(path);
        request.setRequestURI(path);
        request.removeHeader("Authorization");
        request.removeHeader("DPoP");
        request.addHeader("Authorization", "DPoP " + token);
        request.addHeader("DPoP", jwt.serialize());
        var response = new MockHttpServletResponse();
        protocol(settings, grants).doFilter(request, response,
                (req, res) -> fail("protected call must stay on the protocol endpoint"));
        return response;
    }

    @Test
    void shouldStayUnavailable_whenNoMobileConfigurationExists() throws Exception {
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(404);
        properties.setProperty("mobile.enabled", "true");
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(503);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/carlos"})
    void shouldPublishResponseModesAndRefreshGrant_forConfiguredContext(String context) throws Exception {
        String issuer = "https://example.test" + context;
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", issuer);
        properties.setProperty("mobile.redirect", "https://app.example.test/callback");
        request.setContextPath(context);
        request.addHeader("X-Forwarded-Host", "untrusted.invalid");
        var response = invoke("/.well-known/oauth-authorization-server");
        assertThat(response.getStatus()).isEqualTo(200);
        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.path("issuer").asText()).isEqualTo(issuer);
        assertThat(json.path("authorization_endpoint").asText()).isEqualTo(issuer + "/oauth2/authorize");
        assertThat(json.path("token_endpoint").asText()).isEqualTo(issuer + "/oauth2/token");
        assertThat(json.path("authorization_response_iss_parameter_supported").asBoolean()).isTrue();
        assertThat(json.path("revocation_endpoint").isMissingNode()).isTrue();
        assertThat(json.path("response_modes_supported").toString()).isEqualTo("[\"query\"]");
        assertThat(json.path("grant_types_supported").toString()).isEqualTo("[\"authorization_code\",\"refresh_token\"]");
    }

    @Test
    void shouldAcceptExplicitQueryResponseModeAndRejectWrongHttpMethod_onOAuthEndpoints() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "true");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("response_mode", "query");
        request.setParameter("state", "example schedule");
        when(registration.startForBrowser(any(), any(), any()))
                .thenReturn(new MobileGrantsService.Started(MobileProof.random(), Instant.now().getEpochSecond() + 300, Set.of()));

        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath("/oauth2/authorize");
        var ok = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(request, ok, (a, b) -> fail());
        assertThat(ok.getStatus()).isEqualTo(303);
        assertThat(ok.getHeader("Location")).startsWith("/?mobileRequest=");
        assertThat(request.getSession(false)).isNotNull();

        var wrongMethod = new MockHttpServletRequest("POST", "/.well-known/oauth-authorization-server");
        wrongMethod.setSecure(true);
        wrongMethod.setServletPath("/.well-known/oauth-authorization-server");
        var methodRes = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(wrongMethod, methodRes, (a, b) -> fail());
        assertThat(methodRes.getStatus()).isEqualTo(405);
        assertThat(methodRes.getHeader("Allow")).isEqualTo("GET");
    }

    @ParameterizedTest
    @CsvSource({
            "client_id, other-client, invalid_request",
            "redirect_uri, https://app.example/other, invalid_request",
            "response_type, unsupported, unsupported_response_type",
            "response_mode, fragment, invalid_request",
            "code_challenge_method, plain, invalid_request",
            "code_challenge, short, invalid_request",
            "dpop_jkt, short, invalid_request",
            "scope, unknown, invalid_scope",
            "scope, profile.read profile.read, invalid_scope"
    })
    void shouldRejectInvalidAuthorizationParameters_beforeLockingADevice(String key, String value, String error) {
        var config = new MobileSettings.Config(MobileSettings.CLIENT, "https://clinic.example",
                "https://app.example/return", true);
        var dao = mock(MobileDao.class);
        when(dao.client(config.clientId())).thenReturn(new MobileDao.Client(config.clientId(), config.issuer(),
                config.redirect(), config.audience(), String.join(" ", MobileSettings.SCOPES),
                true, 1L, MobileDao.STATE_ACTIVE, config.configDigest()));
        var service = new MobileGrantsService(dao, mock(MobileIdentity.class), mock(MobileAdministrationService.class), null);
        var params = new java.util.HashMap<>(Map.of("client_id", config.clientId(), "redirect_uri", config.redirect(),
                "response_type", "code", "state", MobileProof.random(), "scope", "profile.read",
                "code_challenge_method", "S256", "code_challenge", MobileProof.random(), "dpop_jkt", MobileProof.random()));
        params.put(key, value);

        assertThat(assertThrows(MobileError.class, () -> service.start(config, params, "127.0.0.1")).code)
                .isEqualTo(error);
        verify(dao, never()).lockDevice(anyString(), anyString());
    }

    @Test
    void shouldSerializeGrantCreationWithStaging_whenTwoTabsShareTheLastSlot() {
        Object mutex = new Object();
        var session = new MockHttpSession();
        session.setAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE, mutex);
        long expiry = Instant.now().getEpochSecond() + 300;
        var existing = "BCDEFGH".chars().mapToObj(c ->
                new MobileBrowser.Attempt(String.valueOf((char) c).repeat(43), expiry)).toList();
        MobileBrowser.restore(session, existing);
        String eighth = "A".repeat(43);
        String ninth = "I".repeat(43);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/return", true);
        var endpoint = new MobileOAuthEndpoint(registration, null);
        endpoint.setMaintenance(mock(CdsImportMaintenanceFilter.class));
        when(registration.startForBrowser(any(), any(), any())).thenAnswer(call -> {
            // Verify the critical section directly, without relying on thread scheduling.
            assertThat(Thread.holdsLock(mutex)).isTrue();
            return new MobileGrantsService.Started(eighth, expiry, Set.of());
        }).thenAnswer(call -> {
            assertThat(Thread.holdsLock(mutex)).isTrue();
            assertThat(MobileBrowser.pending(session)).extracting(MobileBrowser.Attempt::id).contains(eighth);
            // The tie-breaker for eight starts in one second can evict the latest tab.
            return new MobileGrantsService.Started(ninth, expiry - 45, Set.of(eighth));
        });
        for (String id : List.of(eighth, ninth)) {
            var tab = new MockHttpServletRequest("GET", MobileOAuthEndpoint.AUTHORIZE_PATH);
            tab.setSession(session);
            tab.setParameter("client_id", config.clientId());
            tab.setParameter("redirect_uri", config.redirect());
            tab.setParameter("state", MobileProof.random());
            var response = new MockHttpServletResponse();
            endpoint.handle(tab, response, MobileOAuthEndpoint.AUTHORIZE_PATH, config);
            assertThat(response.getHeader("Location")).isEqualTo("/?mobileRequest=" + id);
        }
        assertThat(MobileBrowser.pending(session)).hasSize(8).containsAll(existing)
                .contains(new MobileBrowser.Attempt(ninth, expiry - 45))
                .extracting(MobileBrowser.Attempt::id).doesNotContain(eighth);
    }

    @Test
    void shouldRetryWithoutAttachingToTheReplacement_whenTheSessionExpiresDuringStart() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "true");
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath(MobileOAuthEndpoint.AUTHORIZE_PATH);
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", MobileProof.random());
        var original = request.getSession(true);
        var replacement = new MockHttpSession();
        when(registration.startForBrowser(any(), any(), any())).thenAnswer(call -> {
            original.invalidate();
            request.setSession(replacement);
            return new MobileGrantsService.Started(MobileProof.random(), Instant.now().getEpochSecond() + 300, Set.of());
        });
        var response = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(request, response, (a, b) -> fail());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("1");
        assertThat(response.getHeader("Location")).isNull();
        assertThat(MobileBrowser.pending(replacement)).isEmpty();
    }

    @Test
    void shouldIgnoreUnrecognizedAndEmptyParameters_whenAuthorizeStarts() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "true");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", "original state");
        // RFC 6749 section 3.1: a parameter the server does not recognize is ignored, however
        // often or at whatever length it is sent, and one sent without a value counts as omitted.
        request.setParameter("nonce", "added-by-a-library");
        request.setParameter("utm_source", "x".repeat(2000), "sent-twice");
        request.setParameter("response_mode", "");
        when(registration.startForBrowser(any(), any(), any()))
                .thenReturn(new MobileGrantsService.Started(MobileProof.random(), Instant.now().getEpochSecond() + 300, Set.of()));
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath("/oauth2/authorize");

        var response = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(request, response, (a, b) -> fail());

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).startsWith("/?mobileRequest=");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, String>> passed = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(registration).startForBrowser(any(), passed.capture(), any());
        assertThat(passed.getValue()).containsOnlyKeys("client_id", "redirect_uri", "state");
    }

    @Test
    void shouldReportRepeatedParameterToConfirmedCallbackOnly_whenAuthorizeStarts() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "true");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", "original state");
        request.setParameter("response_type", "code", "token");
        when(registration.callbackConfirmed(any())).thenReturn(true, false, true, true, true);

        // RFC 6749 section 4.1.2.1: the client is told, with its own state and the issuer.
        var reported = invoke("/oauth2/authorize");
        assertThat(reported.getStatus()).isEqualTo(303);
        assertThat(reported.getHeader("Location")).isEqualTo("https://app.example/return?error=invalid_request"
                + "&state=original%20state&iss=https%3A%2F%2Fclinic.example");

        // No live registration confirms the callback, so the error stays on this server.
        var unconfirmed = invoke("/oauth2/authorize");
        assertThat(unconfirmed.getStatus()).isEqualTo(400);
        assertThat(unconfirmed.getContentAsString()).contains("invalid_request");
        assertThat(unconfirmed.getHeader("Location")).isNull();

        // A repeated or foreign callback, client or state can never choose the redirect.
        request.setParameter("redirect_uri", "https://app.example/return", "https://other.example/return");
        assertThat(invoke("/oauth2/authorize").getHeader("Location")).isNull();
        request.setParameter("redirect_uri", "https://other.example/return");
        assertThat(invoke("/oauth2/authorize").getHeader("Location")).isNull();
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("client_id", MobileSettings.CLIENT, MobileSettings.CLIENT);
        assertThat(invoke("/oauth2/authorize").getHeader("Location")).isNull();
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("state", "one", "two");
        var ambiguous = invoke("/oauth2/authorize");
        assertThat(ambiguous.getStatus()).isEqualTo(400);
        assertThat(ambiguous.getHeader("Location")).isNull();
        verify(registration, never()).startForBrowser(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/.well-known/oauth-authorization-server", "/mobile/v1/capabilities"})
    void shouldReportRegistrationMismatchAndJpaOutage_atDiscovery(String path) throws Exception {
        configureClinic();
        Mockito.doThrow(new MobileError(503, "registration_mismatch"))
                .doThrow(new PersistenceException("db outage"))
                .when(registration).verifyRegistration(any());
        var response = invoke(path);
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("registration_mismatch").doesNotContain("features");
        assertThat(response.getHeader("Location")).isNull();

        var outage = invoke(path);
        assertThat(outage.getStatus()).isEqualTo(503);
        assertThat(outage.getContentAsString()).contains("temporarily_unavailable");
    }

    private void configureClinic() {
        properties.setProperty("mobile.enabled", "TRUE ");
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
    }

    @ParameterizedTest
    @ValueSource(strings = {"header", "query"})
    void shouldRefuseTokenRequestBeforeExchange_whenUnexpectedInputIsPresent(String input) throws Exception {
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setMethod("POST");
        request.setSecure(true);
        request.setServletPath("/oauth2/token");
        request.setContentType("application/x-www-form-urlencoded");
        request.setContent("grant_type=authorization_code".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if ("header".equals(input)) request.addHeader("Authorization", "unexpected");
        else request.setQueryString("unexpected=value");

        var response = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(request, response, (a, b) -> fail());
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("invalid_request");
        assertThat(response.getHeader("Location")).isNull();
        Mockito.verifyNoInteractions(registration);
    }

    /** A form POST to the token endpoint that declares its length and carries a fresh proof. */
    private static MockHttpServletRequest tokenRequest() throws Exception {
        var key = new ECKeyGenerator(Curve.P_256).generate();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt"))
                .jwk(key.toPublicJWK()).build();
        var claims = new JWTClaimsSet.Builder().jwtID(MobileProof.random()).issueTime(new Date())
                .claim("htu", "https://clinic.example/oauth2/token").claim("htm", "POST").build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        var post = new MockHttpServletRequest("POST", "/oauth2/token");
        post.setSecure(true);
        post.setServletPath("/oauth2/token");
        post.setContentType("application/x-www-form-urlencoded");
        post.setContent("synthetic-form".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        post.addHeader("DPoP", jwt.serialize());
        return post;
    }

    private MockHttpServletResponse postToken(MobileSettings settings, MockHttpServletRequest post) throws Exception {
        var response = new MockHttpServletResponse();
        protocol(settings, registration).doFilter(post, response, (a, b) -> fail());
        return response;
    }

    @Test
    void shouldAcceptOnlyDefinedParametersOnce_whenATokenIsRequested() throws Exception {
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        when(registration.exchange(any(), any(), any(), any())).thenReturn(Map.of("token_type", "DPoP"));
        when(registration.refresh(any(), any(), any(), any())).thenReturn(Map.of("token_type", "DPoP"));

        var exchange = tokenRequest();
        exchange.setParameter("grant_type", "authorization_code");
        exchange.setParameter("code", "synthetic-code");
        var exchanged = postToken(settings, exchange);
        assertThat(exchanged.getStatus()).isEqualTo(200);
        assertThat(exchanged.getContentAsString()).contains("DPoP");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<Map<String, String>> passed = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(registration).exchange(any(), passed.capture(), any(MobileProof.class), any());
        assertThat(passed.getValue()).containsOnlyKeys("grant_type", "code");

        var refresh = tokenRequest();
        refresh.setParameter("grant_type", "refresh_token");
        refresh.setParameter("refresh_token", "synthetic-refresh");
        assertThat(postToken(settings, refresh).getStatus()).isEqualTo(200);
        verify(registration).refresh(any(), any(), any(MobileProof.class), any());

        // The app composes this request itself, so unlike the browser-facing authorization
        // request it is held to its defined parameters: an extra, repeated or oversized one,
        // or a grant type the server does not offer, is refused before any grant is touched.
        var extra = tokenRequest();
        extra.setParameter("grant_type", "authorization_code");
        extra.setParameter("audience", "https://clinic.example");
        var repeated = tokenRequest();
        repeated.setParameter("grant_type", "authorization_code", "refresh_token");
        var oversized = tokenRequest();
        oversized.setParameter("grant_type", "authorization_code");
        oversized.setParameter("code", "c".repeat(1025));
        for (var refused : List.of(extra, repeated, oversized)) {
            var response = postToken(settings, refused);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("invalid_request");
        }
        var unsupported = tokenRequest();
        unsupported.setParameter("grant_type", "password");
        var other = postToken(settings, unsupported);
        assertThat(other.getStatus()).isEqualTo(400);
        assertThat(other.getContentAsString()).contains("unsupported_grant_type");

        // A request whose proof does not verify never reaches the parameters.
        var unproven = tokenRequest();
        unproven.removeHeader("DPoP");
        unproven.setParameter("grant_type", "authorization_code");
        var rejected = postToken(settings, unproven);
        assertThat(rejected.getStatus()).isEqualTo(400);
        assertThat(rejected.getContentAsString()).contains("invalid_dpop_proof");

        verify(registration, Mockito.times(1)).exchange(any(), any(), any(), any());
        verify(registration, Mockito.times(1)).refresh(any(), any(), any(), any());
    }

    @Test
    void shouldRedirectPausedIssuanceOnlyAfterConfirmingCallback_whenAuthorizeStarts() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "false");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", "original state");
        when(registration.startForBrowser(any(), any(), any()))
                .thenThrow(new MobileError(503, "temporarily_unavailable"))
                .thenThrow(new MobileError(503, "registration_mismatch"))
                .thenThrow(new MobileError(400, "invalid_client"));
        var response = invoke("/oauth2/authorize");
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("https://app.example/return?error=temporarily_unavailable"
                + "&state=original%20state&iss=https%3A%2F%2Fclinic.example");
        var mismatch = invoke("/oauth2/authorize");
        assertThat(mismatch.getStatus()).isEqualTo(503);
        assertThat(mismatch.getHeader("Location")).isNull();
        var disabled = invoke("/oauth2/authorize");
        assertThat(disabled.getStatus()).isEqualTo(400);
        assertThat(disabled.getHeader("Location")).isNull();
    }

    @Test
    void shouldExtractDatabaseErrorCode_throughTransactionAndStorageWrappers() {
        var cause = new SQLException("synthetic", "08004", 1040, new IllegalStateException());
        assertThat(MobileProtocol.databaseErrorCode(new CannotCreateTransactionException(
                "synthetic", new IllegalStateException(cause)))).isEqualTo(1040);
        assertThat(MobileProtocol.databaseErrorCode(new DataAccessResourceFailureException(
                "synthetic", cause))).isEqualTo(1040);
        assertThat(MobileProtocol.databaseErrorCode(new IllegalStateException())).isNull();
    }

    @Test
    void shouldReturn400InvalidRequest_whenContainerThrowsMalformedRequestParameters() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "true");
        var settings = new MobileSettings(properties);
        settings.initialized();
        MockHttpServletRequest badRequest = new MockHttpServletRequest("GET", "/oauth2/authorize") {
            @Override
            public Map<String, String[]> getParameterMap() {
                throw new org.apache.tomcat.util.http.InvalidParameterException("malformed");
            }
        };
        badRequest.setSecure(true);
        badRequest.setServletPath("/oauth2/authorize");
        var response = new MockHttpServletResponse();

        protocol(settings, registration).doFilter(badRequest, response, (a, b) -> fail());

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("invalid_request");
    }

    @Test
    void shouldRevokeFamilyOnRacedRefreshReplayAndIgnoreCrossKeyMatches_whenRefreshing() {
        var config = new MobileSettings.Config(MobileSettings.CLIENT, "https://clinic.example",
                "https://app.example/return", true);
        var dao = mock(MobileDao.class);
        var admin = mock(MobileAdministrationService.class);
        when(dao.client(config.clientId())).thenReturn(new MobileDao.Client(config.clientId(), config.issuer(),
                config.redirect(), config.audience(), String.join(" ", MobileSettings.SCOPES),
                true, 1L, MobileDao.STATE_ACTIVE, config.configDigest()));
        String ownerKey = MobileProof.random();
        String otherKey = MobileProof.random();
        long future = Instant.now().getEpochSecond() + 3600;
        var ownerDevice = new MobileDao.Device(ownerKey, 17, "720001", 3, future, false);
        var otherDevice = new MobileDao.Device(otherKey, 18, "720002", 3, future, false);
        String refreshToken = MobileProof.random();
        String refreshHash = MobileProof.digest(refreshToken);
        var racedFlow = new MobileDao.Flow("flow-raced", "fam-raced", ownerDevice, null, null,
                java.util.Set.of("profile.read"), future - 60, future, future, future,
                true, true, null, null, null, refreshHash);
        var wrongKeyFlow = new MobileDao.Flow("flow-other", "fam-other", otherDevice, null, null,
                java.util.Set.of("profile.read"), future - 60, future, future, future,
                true, true, null, null, null, refreshHash);

        // 1. peekReplayedRefresh returns a different key (defense-in-depth ignored), then raced findReplayedRefresh matches ownerKey
        when(dao.peekReplayedRefresh(config.clientId(), refreshHash, ownerKey)).thenReturn(wrongKeyFlow);
        when(dao.lockDevice(config.clientId(), ownerKey)).thenReturn(ownerDevice);
        when(dao.lockRefresh(config.clientId(), refreshHash, ownerKey)).thenReturn(null);
        when(dao.findReplayedRefresh(config.clientId(), refreshHash, ownerKey)).thenReturn(racedFlow);

        var service = new MobileGrantsService(dao, mock(MobileIdentity.class), admin, new MobileMetrics());
        var proof = new MobileProof(ownerKey, MobileProof.random());
        var params = Map.of("client_id", config.clientId(), "refresh_token", refreshToken);

        assertThat(assertThrows(MobileError.class, () -> service.refresh(config, params, proof, "127.0.0.1")).code)
                .isEqualTo("invalid_grant");
        verify(admin, never()).revokeRefreshFamily(eq("fam-other"), any(), any(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        verify(dao).revokeFamily("fam-raced");
        verify(admin).queue("720001", "refresh_replay", "flow-raced", 3, 17);
    }

    /** The filter as Spring builds it: no import of patients is running. */
    private static MobileProtocol protocol(MobileSettings settings, MobileGrantsService grants) {
        var protocol = new MobileProtocol(settings, grants);
        protocol.setMaintenance(mock(CdsImportMaintenanceFilter.class));
        return protocol;
    }

    @Test
    void shouldAnswerWithTheRequestNumber_asCorrelationId() throws Exception {
        try (var _ = CloseableThreadContext.put(RequestNumber.KEY, "FAKE-number")) {
            request.addHeader("X-Correlation-ID", "FAKE-sent");

            assertThat(invoke("/mobile/v1/me").getHeader("X-Correlation-ID")).isEqualTo("FAKE-number");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "/mobile/v1/me, /mobile/v1/*",
            "/mobile/v1/FAKE4711, /mobile/v1/*",
            "/.well-known/oauth-authorization-server, /.well-known/oauth-authorization-server",
            "/oauth2/authorize, /oauth2/authorize",
            "/oauth2/token, /oauth2/token"})
    void shouldNameAFixedAddress_forTheTimesOfTheRequests(String path, String address) throws Exception {
        var timed = new ServerRequestObservationContext(request, new MockHttpServletResponse());
        request.setAttribute(ServerHttpObservationFilter.CURRENT_OBSERVATION_CONTEXT_ATTRIBUTE, timed);

        invoke(path);

        assertThat(timed.getPathPattern()).isEqualTo(address);
    }
}
