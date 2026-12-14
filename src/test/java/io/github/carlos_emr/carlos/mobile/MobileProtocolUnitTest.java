/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
        new MobileProtocol(settings, registration, null).doFilter(request, response,
                (req, res) -> fail("protocol must not reach a website filter"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        return response;
    }

    @ParameterizedTest
    @ValueSource(strings = {"/mobile/v1/schedule", "/mobile/v1/patients/example/appointments"})
    void shouldWriteExplicitNullCursorOnlyForPageMetadata_whenResultsAreExhausted(String path) throws Exception {
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setSecure(true);
        request.setMethod("GET");
        request.setServletPath(path);
        request.setRequestURI(path);
        var endpoint = mock(MobileClinicalEndpoint.class);
        when(endpoint.handles(path)).thenReturn(true);
        String start = "2026-08-03T09:30:00-04:00";
        var item = path.endsWith("schedule")
                ? new MobileClinicalService.Scheduled("visit", start, 15, "arrived", null)
                : new MobileClinicalService.History(start, "arrived");
        when(endpoint.handle(any(), any(), eq(path), any())).thenReturn(new MobileClinicalService.Page<>(List.of(item), null));
        var response = new MockHttpServletResponse();
        new MobileProtocol(settings, mock(MobileOAuthEndpoint.class), endpoint)
                .doFilter(request, response, (req, res) -> fail());
        assertThat(response.getStatus()).isEqualTo(200);
        var body = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(body.path("nextCursor").isNull()).isTrue();
        assertThat(body.path("items").get(0).has("patientLabel")).isFalse();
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
            new MobileProtocol(settings, registration, null).doFilter(request, response, (req, res) -> fail());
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
    void shouldAuditDenial_whenAValidGrantLacksProfileScope() throws Exception {
        String issuer = "https://clinic.example";
        String path = "/mobile/v1/me";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        var clinical = mock(MobileClinicalService.class);
        var access = new MobileGrantsService.Access(new LoggedInInfo(), null, Set.of("schedule.read"), null);
        String token = MobileProof.random();
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);
        var response = invokeProtected(settings, grants, clinical, issuer, path, "GET", token);

        assertThat(response.getStatus()).isEqualTo(403);
        var error = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(error.path("error").asText()).isEqualTo("insufficient_scope");
        assertThat(error.path("correlationId").asText()).isEqualTo(response.getHeader("X-Correlation-ID"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        verify(clinical).audit(access, "profile", null, "insufficient_scope");
    }

    @Test
    void shouldRejectProfileRead_whenFacilityNameIsWhitespaceOnly() throws Exception {
        String issuer = "https://clinic.example";
        String path = "/mobile/v1/me";
        configureClinic();
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        var clinical = mock(MobileClinicalService.class);
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setLastName("Example");
        actor.setLoggedInProvider(provider);
        String token = MobileProof.random();
        var grant = new MobileGrantsService.Grant("g1", token, issuer, issuer + "/mobile/v1", "jkt",
                Set.of("profile.read"), Instant.now().plusSeconds(600), null);
        var access = new MobileGrantsService.Access(actor, grant, Set.of("profile.read"),
                MobileIdentity.facilityLabel("   "));
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);

        var response = invokeProtected(settings, grants, clinical, issuer, path, "GET", token);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("facility_name_unavailable");
        verify(clinical).audit(access, "profile", null, "facility_name_unavailable");
    }

    private MockHttpServletResponse invokeProtected(MobileSettings settings, MobileGrantsService grants,
                                                    MobileClinicalService clinical, String issuer, String path,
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
        new MobileProtocol(settings, grants, clinical).doFilter(request, response,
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
        properties.setProperty("mobile.zone", "America/Toronto");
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
        when(registration.start(any(), any(), any())).thenReturn(MobileProof.random());

        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath("/oauth2/authorize");
        var ok = new MockHttpServletResponse();
        new MobileProtocol(settings, registration, null).doFilter(request, ok, (a, b) -> fail());
        assertThat(ok.getStatus()).isEqualTo(303);
        assertThat(ok.getHeader("Location")).startsWith("/?mobileRequest=");
        assertThat(request.getSession(false)).isNotNull();

        var wrongMethod = new MockHttpServletRequest("POST", "/.well-known/oauth-authorization-server");
        wrongMethod.setSecure(true);
        wrongMethod.setServletPath("/.well-known/oauth-authorization-server");
        var methodRes = new MockHttpServletResponse();
        new MobileProtocol(settings, registration, null).doFilter(wrongMethod, methodRes, (a, b) -> fail());
        assertThat(methodRes.getStatus()).isEqualTo(405);
        assertThat(methodRes.getHeader("Allow")).isEqualTo("GET");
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
        properties.setProperty("mobile.zone", "America/Toronto");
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
        new MobileProtocol(settings, registration, null).doFilter(request, response, (a, b) -> fail());
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("invalid_request");
        assertThat(response.getHeader("Location")).isNull();
        Mockito.verifyNoInteractions(registration);
    }

    @Test
    void shouldRedirectPausedIssuanceOnlyAfterConfirmingCallback_whenAuthorizeStarts() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "false");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", "original state");
        when(registration.start(any(), any(), any()))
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
}
