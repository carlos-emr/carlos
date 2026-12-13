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
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Date;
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

    @Test
    void shouldRejectUnboundedFormsBeforeParsing_whenHttp2OmitsTheLength() throws Exception {
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        var settings = new MobileSettings(properties);
        settings.initialized();
        request.setSecure(true);
        request.setMethod("POST");
        request.setProtocol("HTTP/2.0");
        request.setContentType("application/x-www-form-urlencoded");
        for (String path : java.util.List.of("/oauth2/token", "/mobile/v1/logout")) {
            request.setServletPath(path);
            request.setRequestURI(path);
            assertThat(request.getContentLengthLong()).isNegative();
            var response = new MockHttpServletResponse();
            new MobileProtocol(settings, registration, null).doFilter(request, response, (req, res) -> fail());
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("invalid_request");
        }
        org.mockito.Mockito.verifyNoInteractions(registration);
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
        properties.setProperty("mobile.enabled", "true");
        properties.setProperty("mobile.issuer", issuer);
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
        var settings = new MobileSettings(properties);
        settings.initialized();
        var grants = mock(MobileGrantsService.class);
        var clinical = mock(MobileClinicalService.class);
        var access = new MobileGrantsService.Access(new LoggedInInfo(), null, Set.of("schedule.read"));
        String token = MobileProof.random();
        when(grants.authenticate(eq(settings.read()), eq(token), any(MobileProof.class), eq(request.getRemoteAddr()), eq(false)))
                .thenReturn(access);
        var key = new ECKeyGenerator(Curve.P_256).generate();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt"))
                .jwk(key.toPublicJWK()).build();
        var claims = new JWTClaimsSet.Builder().jwtID("profile-test").issueTime(new Date())
                .claim("htu", issuer + path).claim("htm", "GET").claim("ath", MobileProof.digest(token)).build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        request.setMethod("GET");
        request.setSecure(true);
        request.setServletPath(path);
        request.setRequestURI(path);
        request.addHeader("Authorization", "DPoP " + token);
        request.addHeader("DPoP", jwt.serialize());
        var response = new MockHttpServletResponse();
        new MobileProtocol(settings, grants, clinical).doFilter(request, response,
                (req, res) -> fail("denied profile must stay on the protocol endpoint"));

        assertThat(response.getStatus()).isEqualTo(403);
        var error = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(error.path("error").asText()).isEqualTo("insufficient_scope");
        assertThat(error.path("correlationId").asText()).isEqualTo(response.getHeader("X-Correlation-ID"));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getSession(false)).isNull();
        verify(clinical).audit(access, "profile", null, "insufficient_scope");
    }

    @Test
    void shouldStayUnavailable_whenNoMobileConfigurationExists() throws Exception {
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(404);
        properties.setProperty("mobile.enabled", "true");
        assertThat(invoke("/mobile/v1/capabilities").getStatus()).isEqualTo(503);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/carlos"})
    void shouldPublishOnlyImplementedMetadata_forConfiguredContext(String context) throws Exception {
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
        assertThat(json.path("grant_types_supported").toString()).isEqualTo("[\"authorization_code\"]");
    }
    @ParameterizedTest
    @ValueSource(strings = {"/.well-known/oauth-authorization-server", "/mobile/v1/capabilities"})
    void registrationChangesAreVisibleAtDiscovery(String path) throws Exception {
        configureClinic();
        org.mockito.Mockito.doThrow(new MobileError(503, "registration_mismatch")).when(registration).verifyRegistration();
        var response = invoke(path);
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("registration_mismatch").doesNotContain("features");
        assertThat(response.getHeader("Location")).isNull();
    }

    private void configureClinic() {
        properties.setProperty("mobile.enabled", "TRUE ");
        properties.setProperty("mobile.issuer", "https://clinic.example");
        properties.setProperty("mobile.redirect", "https://app.example/return");
        properties.setProperty("mobile.zone", "America/Toronto");
    }

    @Test
    void pausedIssuanceRedirectsOnlyAfterConfirmingTheRegisteredCallback() throws Exception {
        configureClinic();
        properties.setProperty("mobile.issuance", "false");
        request.setParameter("client_id", MobileSettings.CLIENT);
        request.setParameter("redirect_uri", "https://app.example/return");
        request.setParameter("state", "original-state");
        when(registration.start(any(), any(), any()))
                .thenThrow(new MobileError(503, "temporarily_unavailable"))
                .thenThrow(new MobileError(503, "registration_mismatch"))
                .thenThrow(new MobileError(400, "invalid_client"));
        var response = invoke("/oauth2/authorize");
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("https://app.example/return?error=temporarily_unavailable"
                + "&state=original-state&iss=https%3A%2F%2Fclinic.example");
        var mismatch = invoke("/oauth2/authorize");
        assertThat(mismatch.getStatus()).isEqualTo(503);
        assertThat(mismatch.getHeader("Location")).isNull();
        var disabled = invoke("/oauth2/authorize");
        assertThat(disabled.getStatus()).isEqualTo(400);
        assertThat(disabled.getHeader("Location")).isNull();
    }

    @Test
    void extractsOnlyTheDatabaseCodeThroughTransactionAndStorageWrappers() {
        var cause = new java.sql.SQLException("synthetic", "08004", 1040, new IllegalStateException());
        assertThat(MobileProtocol.databaseErrorCode(new org.springframework.transaction.CannotCreateTransactionException(
                "synthetic", new IllegalStateException(cause)))).isEqualTo(1040);
        assertThat(MobileProtocol.databaseErrorCode(new org.springframework.dao.DataAccessResourceFailureException(
                "synthetic", cause))).isEqualTo(1040);
        assertThat(MobileProtocol.databaseErrorCode(new IllegalStateException())).isNull();
    }

}
