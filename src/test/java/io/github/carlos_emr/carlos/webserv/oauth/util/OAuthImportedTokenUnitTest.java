/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceOAuthNonceDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceOAuthNonce;
import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Fresh signed requests using persisted O19 grants, without another handshake. */
@Tag("unit")
@Tag("security")
@DisplayName("Imported O19 token signature continuity")
class OAuthImportedTokenUnitTest {
    private static final String PATH = "/oscar/ws/services/demographics/123";
    private ServiceAccessToken token;
    private ServiceAccessTokenDao tokens;
    private OscarOAuthDataProvider provider;
    private OAuth1SignatureVerifierImplementation verifier;

    @BeforeEach
    void setUp() {
        token = new ServiceAccessToken();
        token.setClientId(7);
        token.setTokenId("fixture-o19-token");
        token.setTokenSecret("fixture-o19-token-secret");
        token.setIssued(1550000000L);
        token.setLifetime(-1);
        token.setProviderNo("999998");
        token.setScopes("demographics.read");
        tokens = mock(ServiceAccessTokenDao.class);
        when(tokens.findByTokenId(token.getTokenId())).thenReturn(token);
        ServiceClient client = new ServiceClient();
        client.setKey("fixture-o19-consumer");
        client.setSecret("fixture-o19-consumer-secret");
        ServiceClientDao clients = mock(ServiceClientDao.class);
        when(clients.find(Integer.valueOf(7))).thenReturn(client);
        ServiceOAuthNonceDao nonces = mock(ServiceOAuthNonceDao.class);
        Set<String> consumed = new HashSet<>();
        doAnswer(call -> {
            ServiceOAuthNonce nonce = call.getArgument(0);
            if (!consumed.add(nonce.getNonceKeyHash())) {
                throw new DataIntegrityViolationException("duplicate fixture nonce");
            }
            return null;
        }).when(nonces).persist(any(ServiceOAuthNonce.class));
        provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", tokens);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clients);
        ReflectionTestUtils.setField(provider, "serviceOAuthNonceDao", nonces);
        verifier = new OAuth1SignatureVerifierImplementation(provider);
    }

    @Test
    void shouldAcceptOriginalCredentials_whenImportedTokenHasNoExpiry() throws Exception {
        MockHttpServletRequest request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret");
        assertThat(verifier.verifySignature(request, config("fixture-o19-consumer", "fixture-o19-consumer-secret"), OAuth1Leg.RESOURCE))
                .isEqualTo(token.getTokenId());
        assertThat(token.getIssued()).isEqualTo(1550000000L);
        assertThat(token.getLifetime()).isEqualTo(-1);
        verify(tokens, never()).remove(token);
    }

    @Test
    void shouldRejectDifferentConsumer_evenWithAValidHmacAndTheTokenSecret() throws Exception {
        MockHttpServletRequest request = signed("other-consumer", "other-secret");
        AppOAuth1Config config = config("other-consumer", "other-secret");
        assertThatThrownBy(() -> verifier.verifySignature(request, config, OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(tokens, never()).remove(token);
    }

    @Test
    void shouldRejectReplay_withoutRevokingTheOriginalGrant() throws Exception {
        MockHttpServletRequest request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret");
        AppOAuth1Config config = config("fixture-o19-consumer", "fixture-o19-consumer-secret");
        verifier.verifySignature(request, config, OAuth1Leg.RESOURCE);
        assertThatThrownBy(() -> verifier.verifySignature(request, config, OAuth1Leg.RESOURCE)).isInstanceOf(OAuth1Exception.class);
        verify(tokens, never()).remove(token);
    }

    @Test
    void shouldRejectExpiredImportedToken_withoutRenewingIt() throws Exception {
        token.setLifetime(3600);
        MockHttpServletRequest request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret");
        AppOAuth1Config config = config("fixture-o19-consumer", "fixture-o19-consumer-secret");
        assertThatThrownBy(() -> verifier.verifySignature(request, config, OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(tokens).remove(token);
        assertThat(token.getIssued()).isEqualTo(1550000000L);
    }

    @Test
    void shouldRejectRevokedToken_withoutCreatingAnotherGrant() throws Exception {
        when(tokens.findByTokenId(token.getTokenId())).thenReturn(null);
        MockHttpServletRequest request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret");
        AppOAuth1Config config = config("fixture-o19-consumer", "fixture-o19-consumer-secret");
        assertThatThrownBy(() -> verifier.verifySignature(request, config, OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(tokens, never()).persist(any(ServiceAccessToken.class));
    }

    @Test
    void shouldRejectForgery_withoutDeletingTheImportedGrant() throws Exception {
        MockHttpServletRequest request = signed("fixture-o19-consumer", "wrong-consumer-secret");
        AppOAuth1Config config = config("fixture-o19-consumer", "fixture-o19-consumer-secret");
        assertThatThrownBy(() -> verifier.verifySignature(request, config, OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(tokens, never()).remove(token);
    }

    @Test
    void shouldVerifyIndependentClientSignatures_withUtf8QueryValues() throws Exception {
        for (String value : new String[]{"ASCII", "José", "患者🩺"}) {
            var request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret", value);
            assertThat(verifier.verifySignature(request,
                    config("fixture-o19-consumer", "fixture-o19-consumer-secret"), OAuth1Leg.RESOURCE))
                    .isEqualTo(token.getTokenId());
            assertThatThrownBy(() -> verifier.verifySignature(request,
                    config("fixture-o19-consumer", "fixture-o19-consumer-secret"), OAuth1Leg.RESOURCE))
                    .isInstanceOf(OAuth1Exception.class);
        }
    }

    @Test
    void shouldRejectMalformedUtf8_withoutReplacingSignatureInput() throws Exception {
        var request = signed("fixture-o19-consumer", "fixture-o19-consumer-secret");
        request.setQueryString("name=%C3");
        assertThatThrownBy(() -> verifier.verifySignature(request,
                config("fixture-o19-consumer", "fixture-o19-consumer-secret"), OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid percent-encoded UTF-8");
    }

    @Test
    void shouldRejectInitiateAndTokenPathConfusionAndDotSegments_onResourceRequests() throws Exception {
        // The interceptor always verifies resource calls on the RESOURCE leg, so a path that looks like a
        // handshake endpoint must not let an empty token secret or a foreign consumer through.
        // 1) Resource path containing "/initiate" signed with empty tokenSecret + foreign consumer MUST fail.
        AppOAuth1Config foreignCfg = config("other-consumer", "other-secret");
        for (String confusedPath : new String[]{
                "/carlos/ws/services/schedule/initiate/day/today",
                "/carlos/ws/oauth/initiate/../services/demographics/123",
                "/carlos/ws/oauth/initiate/%2e%2e/services/demographics/123",
                "/carlos/ws/services/custom/token"}) {
            MockHttpServletRequest attack = signedAtPath(confusedPath, "other-consumer", "other-secret", "", Map.of("oauth_verifier", "smuggled"));
            attack.setContextPath("/carlos");
            assertThatThrownBy(() -> verifier.verifySignature(attack, foreignCfg, OAuth1Leg.RESOURCE))
                    .as("path=%s", confusedPath)
                    .isInstanceOf(IllegalArgumentException.class);
        }

        // 2) Legitimate resource path containing "/initiate" or "/token" still succeeds when signed with the real accessTokenSecret.
        for (String legitimatePath : new String[]{
                "/carlos/ws/services/schedule/initiate/day/today",
                "/carlos/ws/services/custom/token"}) {
            MockHttpServletRequest valid = signedAtPath(
                    legitimatePath,
                    "fixture-o19-consumer",
                    "fixture-o19-consumer-secret",
                    token.getTokenSecret(),
                    Map.of("oauth_verifier", "ignored-on-resource"));
            valid.setContextPath("/carlos");
            assertThat(verifier.verifySignature(valid, config("fixture-o19-consumer", "fixture-o19-consumer-secret"),
                    OAuth1Leg.RESOURCE))
                    .isEqualTo(token.getTokenId());
        }
    }

    @Test
    void shouldRejectSignature_whenTimestampSignatureMethodOrVersionInvalid() throws Exception {
        AppOAuth1Config cfg = config("fixture-o19-consumer", "fixture-o19-consumer-secret");
        long now = System.currentTimeMillis() / 1000L;
        for (String badTs : new String[]{
                Long.toString(now + Long.MIN_VALUE),
                "0",
                "-1",
                Long.toString(Long.MAX_VALUE)}) {
            MockHttpServletRequest req = signedCustom(Map.of("oauth_timestamp", badTs), false);
            assertThatThrownBy(() -> verifier.verifySignature(req, cfg, OAuth1Leg.RESOURCE))
                    .as("ts=%s", badTs)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        MockHttpServletRequest missingMethod = signedCustom(Map.of(), true);
        assertThatThrownBy(() -> verifier.verifySignature(missingMethod, cfg, OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported oauth_signature_method");
        for (String badMethod : new String[]{"PLAINTEXT", "NONE", "RSA-SHA1"}) {
            MockHttpServletRequest req = signedCustom(Map.of("oauth_signature_method", badMethod), false);
            assertThatThrownBy(() -> verifier.verifySignature(req, cfg, OAuth1Leg.RESOURCE))
                    .as("method=%s", badMethod)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Unsupported oauth_signature_method");
        }
        for (String badVersion : new String[]{"", "2.0"}) {
            MockHttpServletRequest req = signedCustom(Map.of("oauth_version", badVersion), false);
            assertThatThrownBy(() -> verifier.verifySignature(req, cfg, OAuth1Leg.RESOURCE))
                    .as("version=%s", badVersion)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Unsupported oauth_version");
        }
        MockHttpServletRequest v10 = signedCustom(Map.of("oauth_version", "1.0"), false);
        assertThat(verifier.verifySignature(v10, cfg, OAuth1Leg.RESOURCE)).isEqualTo(token.getTokenId());
    }

    @Test
    void shouldOmitConsumerKeyFromLogsAndFailClosed_whenRequestTokenClientDeletedOrMismatched() {
        try (io.github.carlos_emr.carlos.test.logging.LogCapture capture =
                io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(OscarOAuthDataProvider.class)) {
            String untrustedKey = "bad-secret-key\r\nFORGED_LOG_ENTRY";
            assertThat(provider.getClient(untrustedKey)).isNull();
            assertThat(capture.messages())
                    .isNotEmpty()
                    .noneMatch(msg -> msg.contains("bad-secret-key") || msg.contains("FORGED_LOG_ENTRY"));
        }

        io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao requestTokenDao =
                mock(io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        OscarOAuthDataProvider localProvider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(localProvider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(localProvider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(localProvider, "serviceAccessTokenDao", mock(ServiceAccessTokenDao.class));

        io.github.carlos_emr.carlos.commn.model.ServiceRequestToken orphaned =
                new io.github.carlos_emr.carlos.commn.model.ServiceRequestToken();
        orphaned.setTokenId("orphaned-rt");
        orphaned.setTokenSecret("rt-secret");
        orphaned.setClientId(999);
        orphaned.setDateCreated(new java.util.Date());
        orphaned.setScopes("measurement.read");
        when(requestTokenDao.findByTokenId("orphaned-rt")).thenReturn(orphaned);
        when(clientDao.find(Integer.valueOf(999))).thenReturn(null);

        assertThat(localProvider.getRequestToken("orphaned-rt")).isNull();
        verify(requestTokenDao).remove(orphaned);

        ServiceClient liveClient = new ServiceClient();
        liveClient.setId(42);
        liveClient.setKey("fixture-o19-consumer");
        liveClient.setSecret("fixture-o19-consumer-secret");
        liveClient.setUri("https://clinic.example/cb");
        liveClient.setLifetime(3600);
        io.github.carlos_emr.carlos.commn.model.ServiceRequestToken validSrt =
                new io.github.carlos_emr.carlos.commn.model.ServiceRequestToken();
        validSrt.setTokenId("live-rt");
        validSrt.setTokenSecret("live-rt-secret");
        validSrt.setClientId(42);
        validSrt.setDateCreated(new java.util.Date());
        validSrt.setScopes("");
        validSrt.setProviderNo("999998");
        when(requestTokenDao.findByTokenId("live-rt")).thenReturn(validSrt);
        when(requestTokenDao.findByTokenIdForUpdate("live-rt")).thenReturn(validSrt);
        when(requestTokenDao.deleteByTokenId("live-rt")).thenReturn(1);
        when(clientDao.find(Integer.valueOf(42))).thenReturn(liveClient);

        io.github.carlos_emr.carlos.webserv.oauth.RequestToken loadedRt = localProvider.getRequestToken("live-rt");
        assertThat(loadedRt).isNotNull();
        assertThat(loadedRt.getClient().getId()).isEqualTo(42);
        assertThat(loadedRt.getScopes()).isEmpty();

        io.github.carlos_emr.carlos.webserv.oauth.Client mismatchedIdClient =
                new io.github.carlos_emr.carlos.webserv.oauth.Client(
                        "fixture-o19-consumer", "fixture-o19-consumer-secret", "Dup", "https://clinic.example/cb");
        mismatchedIdClient.setId(777);
        io.github.carlos_emr.carlos.webserv.oauth.RequestToken mismatchedRt =
                new io.github.carlos_emr.carlos.webserv.oauth.RequestToken(mismatchedIdClient, "live-rt", "live-rt-secret");
        assertThatThrownBy(() -> localProvider.createAccessToken(mismatchedRt))
                .isInstanceOf(OAuth1Exception.class);
    }

    @Test
    void shouldDecodePercentEncodedCredentialsAndRefuseUniformly_whenExchangingAccessToken() {
        OscarOAuthDataProvider mockProvider = mock(OscarOAuthDataProvider.class);
        io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier mockVerifier =
                mock(io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier.class);
        io.github.carlos_emr.carlos.webserv.oauth.AccessTokenResource resource =
                new io.github.carlos_emr.carlos.webserv.oauth.AccessTokenResource(
                        mockProvider, new OAuth1ParamParser(), mockVerifier);

        io.github.carlos_emr.carlos.webserv.oauth.Client client =
                new io.github.carlos_emr.carlos.webserv.oauth.Client(
                        "clinic:portal", "secret", "Clinic Portal", "https://clinic.example");
        client.setId(11);
        io.github.carlos_emr.carlos.webserv.oauth.RequestToken rt =
                new io.github.carlos_emr.carlos.webserv.oauth.RequestToken(client, "req-token", "req-secret");
        rt.setVerifier("ver:code");
        when(mockProvider.getClient("clinic:portal")).thenReturn(client);
        when(mockProvider.getRequestToken("req-token")).thenReturn(rt);
        when(mockProvider.createAccessToken(rt)).thenReturn(
                new io.github.carlos_emr.carlos.webserv.oauth.AccessToken(client, "issued-at", "issued-sec", 3600L, 1000L));

        MockHttpServletRequest encodedReq = new MockHttpServletRequest("POST", "/carlos/ws/oauth/token");
        encodedReq.setScheme("https");
        encodedReq.setServerName("clinic.example");
        encodedReq.setServerPort(443);
        encodedReq.addHeader("Authorization", "OAuth "
                + "oauth_consumer_key=\"clinic%3Aportal\", "
                + "oauth_token=\"req%2Dtoken\", "
                + "oauth_verifier=\"ver%3Acode\", "
                + "oauth_signature_method=\"HMAC-SHA1\", "
                + "oauth_timestamp=\"1770000000\", "
                + "oauth_nonce=\"n1\", "
                + "oauth_signature=\"sig\"");
        ReflectionTestUtils.setField(resource, "req", encodedReq);

        when(mockVerifier.verifySignature(any(), any(), any())).thenReturn("req-token");
        org.springframework.http.ResponseEntity<String> ok = resource.exchange();
        assertThat(ok.getStatusCode().value()).isEqualTo(200);

        // A request token loaded for another registration of the same consumer key is refused.
        io.github.carlos_emr.carlos.webserv.oauth.Client otherRegistration =
                new io.github.carlos_emr.carlos.webserv.oauth.Client(
                        "clinic:portal", "secret", "Clinic Portal", "https://clinic.example");
        otherRegistration.setId(12);
        io.github.carlos_emr.carlos.webserv.oauth.RequestToken foreignRt =
                new io.github.carlos_emr.carlos.webserv.oauth.RequestToken(otherRegistration, "req-token", "req-secret");
        foreignRt.setVerifier("ver:code");
        when(mockProvider.getRequestToken("req-token")).thenReturn(foreignRt);
        org.springframework.http.ResponseEntity<String> mismatched = resource.exchange();
        assertThat(mismatched.getStatusCode().value()).isEqualTo(401);
        assertThat(mismatched.getBody()).isEqualTo("token_request_rejected");
        when(mockProvider.getRequestToken("req-token")).thenReturn(rt);

        // Every verifier failure gets the same 401 body, whatever the cause.
        for (RuntimeException failure : java.util.List.of(
                new OAuth1Exception(400, "oauth_parameter_too_long"),
                new IllegalArgumentException("Invalid OAuth1 signature"),
                new IllegalStateException("database offline"))) {
            org.mockito.Mockito.doThrow(failure).when(mockVerifier).verifySignature(any(), any(), any());
            org.springframework.http.ResponseEntity<String> refused = resource.exchange();
            assertThat(refused.getStatusCode().value()).as("failure=%s", failure).isEqualTo(401);
            assertThat(refused.getBody()).as("failure=%s", failure).isEqualTo("token_request_rejected");
        }

        assertThatThrownBy(() -> provider.createRequestToken(null))
                .isInstanceOfSatisfying(OAuth1Exception.class, e -> assertThat(e.getHttpCode()).isEqualTo(401));
        var nullClientReg = new io.github.carlos_emr.carlos.webserv.oauth.RequestTokenRegistration(null);
        assertThatThrownBy(() -> provider.createRequestToken(nullClientReg))
                .isInstanceOfSatisfying(OAuth1Exception.class, e -> assertThat(e.getHttpCode()).isEqualTo(401));
    }

    private MockHttpServletRequest signedCustom(Map<String, String> overrides, boolean omitSignatureMethod) throws Exception {
        ServiceClient registeredClient = provider != null
                ? ((ServiceClientDao) ReflectionTestUtils.getField(provider, "serviceClientDao")).find(Integer.valueOf(7))
                : null;
        String resolvedSecret = registeredClient != null ? registeredClient.getSecret() : UUID.randomUUID().toString();
        Map<String, String> params = new TreeMap<>();
        params.put("oauth_consumer_key", "fixture-o19-consumer");
        params.put("oauth_token", token.getTokenId());
        if (!omitSignatureMethod) {
            params.put("oauth_signature_method", "HMAC-SHA1");
        }
        params.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000));
        params.put("oauth_nonce", UUID.randomUUID().toString());
        params.putAll(overrides);
        String normalized = params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String base = "GET&" + enc("https://clinic.example" + PATH) + "&" + enc(normalized);
        params.put("oauth_signature", signHmacSha1(base, resolvedSecret, token.getTokenSecret()));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        params.forEach(request::addParameter);
        return request;
    }

    private MockHttpServletRequest signedAtPath(
            String uriPath, String consumer, String consumerSecret, String tokenSecret, Map<String, String> extraOAuth) throws Exception {
        Map<String, String> params = new TreeMap<>(extraOAuth);
        params.put("oauth_consumer_key", consumer);
        params.put("oauth_token", token.getTokenId());
        params.put("oauth_signature_method", "HMAC-SHA1");
        params.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000));
        params.put("oauth_nonce", UUID.randomUUID().toString());
        String normalized = params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String base = "GET&" + enc("https://clinic.example" + uriPath) + "&" + enc(normalized);
        params.put("oauth_signature", signHmacSha1(base, consumerSecret, tokenSecret));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uriPath);
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        params.forEach(request::addParameter);
        return request;
    }

    private static AppOAuth1Config config(String key, String secret) {
        AppOAuth1Config config = new AppOAuth1Config();
        config.setConsumerKey(key);
        config.setConsumerSecret(secret);
        return config;
    }

    private MockHttpServletRequest signed(String consumer, String secret) throws Exception {
        return signed(consumer, secret, null);
    }

    private MockHttpServletRequest signed(String consumer, String secret, String queryValue) throws Exception {
        Map<String, String> params = new TreeMap<>();
        params.put("oauth_consumer_key", consumer);
        params.put("oauth_token", token.getTokenId());
        params.put("oauth_signature_method", "HMAC-SHA1");
        params.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000));
        params.put("oauth_nonce", UUID.randomUUID().toString());
        if (queryValue != null) params.put("name", queryValue);
        String normalized = params.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String base = "GET&" + enc("https://clinic.example" + PATH) + "&" + enc(normalized);
        params.put("oauth_signature", signHmacSha1(base, secret, token.getTokenSecret()));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", PATH);
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        if (queryValue != null) {
            request.setQueryString("name=" + enc(queryValue));
            params.remove("name");
        }
        params.forEach(request::addParameter);
        return request;
    }

    private static String signHmacSha1(String base, String consumerSecret, String tokenSecret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        String signingKey = enc(consumerSecret) + '&' + enc(tokenSecret);
        mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(mac.doFinal(base.getBytes(StandardCharsets.UTF_8)));
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A");
    }
}
