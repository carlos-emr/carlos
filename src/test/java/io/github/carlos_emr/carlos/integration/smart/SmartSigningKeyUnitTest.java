/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.crypto.factories.DefaultJWSVerifierFactory;
import com.nimbusds.jose.jwk.AsymmetricJWK;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The key CARLOS signs SMART identity tokens with: which signature it makes and what applications are told
 * about it. Real keys and signatures; only the key table is replaced.
 *
 * @since 2026-12-24
 */
@DisplayName("SMART signing key")
@Tag("unit")
class SmartSigningKeyUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final String BASE = "https://emr.example.test/carlos/fhir/r4";

    private final SecretKey masterKey = new SecretKeySpec(new byte[32], "AES");
    private final SmartKeyEnvelopeService envelopes = new SmartKeyEnvelopeService(masterKey);
    private final SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private SmartAdminService admin;

    @BeforeEach
    void setUp() {
        admin = new SmartAdminService(
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao.class),
                mock(SmartClientDao.class), keys, envelopes, null, security, null, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @ParameterizedTest(name = "{0} key")
    @ValueSource(strings = {"RS256", "RS384", "ES384"})
    @DisplayName("should sign with the signature type of the key, so that the published key verifies it")
    void shouldSignIdToken_withSignatureTypeOfKey(String type) throws Exception {
        store(envelopes.generateSigningKey(type, "999998", NOW));

        SignedJWT idToken = SignedJWT.parse(new SmartIdTokenIssuer(keys, envelopes)
                .issueIdToken(BASE, "FAKE-client", "999998", true, null, NOW, NOW.plusSeconds(900)));

        assertThat(idToken.getHeader().getAlgorithm().getName()).isEqualTo(type);
        JWK published = JWKSet.parse(admin.exportPublicJwks()).getKeyByKeyId(idToken.getHeader().getKeyID());
        assertThat(published.getAlgorithm().getName()).isEqualTo(type);
        assertThat(published.isPrivate()).isFalse();
        assertThat(idToken.verify(new DefaultJWSVerifierFactory().createJWSVerifier(
                idToken.getHeader(), ((AsymmetricJWK) published).toPublicKey()))).isTrue();
    }

    @Test
    @DisplayName("should make an RS256 key when no signature type was chosen")
    void shouldMakeRs256Key_whenNoTypeIsChosen() {
        SmartSigningKey key = envelopes.generateSigningKey(null, "999998", NOW);

        assertThat(key.getAlgorithm()).isEqualTo("RS256");
        assertThat(key.getPublicJwkJson()).contains("\"RSA\"");
    }

    @ParameterizedTest(name = "key in use: {0}")
    @CsvSource({"RS256, RS256", "ES384, ES384", ", RS256"})
    @DisplayName("should tell applications which signature the identity token carries")
    void shouldPublishSignatureType_inDiscoveryDocument(String type, String published) throws Exception {
        if (type != null) {
            store(envelopes.generateSigningKey(type, "999998", NOW));
        }
        for (String name : List.of("smart-configuration", "openid-configuration")) {
            assertThat(json(get("GET", "/fhir/r4/.well-known/" + name)).get("id_token_signing_alg_values_supported"))
                    .as(name).isEqualTo(List.of(published));
        }
    }

    /** SMART App Launch 2.0, "Steps for using an ID token"; OpenID Connect Discovery 1.0, sections 3 and 4. */
    @Test
    @DisplayName("should tell an application at the issuer of an identity token how to check it")
    void shouldServeOpenIdConfiguration_atIssuerOfIdToken() throws Exception {
        store(envelopes.generateSigningKey("RS256", "999998", NOW));
        String issuer = SignedJWT.parse(new SmartIdTokenIssuer(keys, envelopes)
                        .issueIdToken(BASE + "/", "FAKE-client", "999998", true, null, NOW, NOW.plusSeconds(900)))
                .getJWTClaimsSet().getIssuer();
        String path = java.net.URI.create(issuer).getPath().substring("/carlos".length());

        MockHttpServletResponse response = get("GET", path + "/.well-known/openid-configuration");

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(json(response)).isEqualTo(Map.of(
                "issuer", issuer,
                "authorization_endpoint", BASE + "/smart/authorize",
                "token_endpoint", BASE + "/smart/token",
                "jwks_uri", BASE + "/smart/jwks",
                "response_types_supported", List.of("code"),
                "subject_types_supported", List.of("public"),
                "authorization_response_iss_parameter_supported", Boolean.TRUE,
                "token_endpoint_auth_methods_supported", List.of("private_key_jwt", "client_secret_basic"),
                "token_endpoint_auth_signing_alg_values_supported", List.of("RS384", "ES384"),
                "id_token_signing_alg_values_supported", List.of("RS256")));

        MockHttpServletResponse post = get("POST", "/fhir/r4/.well-known/openid-configuration");
        assertThat(post.getStatus()).isEqualTo(405);
        assertThat(json(post)).as("not a FHIR answer").containsKey("error").doesNotContainKey("resourceType");
    }

    @Test
    @DisplayName("should advertise every distinct signing algorithm across active and recently retired published keys")
    void shouldAdvertiseAllPublishedAlgorithms_duringCrossAlgorithmKeyRotation() throws Exception {
        SmartSigningKey retired = envelopes.generateSigningKey("RS256", "999998", NOW.minusSeconds(300));
        retired.setRetiredAt(NOW.minusSeconds(60));
        SmartSigningKey active = envelopes.generateSigningKey("ES384", "999998", NOW);
        when(keys.findPrimaryActiveKey()).thenReturn(Optional.of(active));
        when(keys.findActiveKeys()).thenReturn(List.of(active, retired));

        for (String name : List.of("smart-configuration", "openid-configuration")) {
            Map<String, Object> doc = json(get("GET", "/fhir/r4/.well-known/" + name));
            assertThat(doc.get("id_token_signing_alg_values_supported")).as(name)
                    .isEqualTo(List.of("ES384", "RS256"));
            assertThat(doc.get("authorization_response_iss_parameter_supported")).as(name)
                    .isEqualTo(Boolean.TRUE);
        }
    }

    private static Map<String, Object> json(MockHttpServletResponse response) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readValue(response.getContentAsString(),
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() { });
    }

    private MockHttpServletResponse get(String method, String path) throws Exception {
        SmartAuthorizationService authorization = mock(SmartAuthorizationService.class);
        when(authorization.loadEnabledSmartConfig()).thenReturn(Optional.of(new SmartPlatformConfig()));
        when(authorization.resolveFhirBaseUrl(ArgumentMatchers.any(), ArgumentMatchers.any())).thenReturn(BASE);
        when(authorization.authenticateBearerToken(ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenThrow(new SmartProtocolException(401, "invalid_token", "FAKE"));
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos" + path);
        request.setContextPath("/carlos");
        request.setServletPath(path);
        request.setSecure(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FhirSmartProtocolFilter filter =
                new FhirSmartProtocolFilter(authorization, admin, List.of(),
                        new io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy(new io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability(() -> "ON")),
                        Clock.fixed(NOW, ZoneOffset.UTC));
        filter.setMaintenanceFilter(mock(CdsImportMaintenanceFilter.class));
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private void store(SmartSigningKey key) {
        when(keys.findPrimaryActiveKey()).thenReturn(Optional.of(key));
        when(keys.findActiveKeys()).thenReturn(List.of(key));
    }
}
