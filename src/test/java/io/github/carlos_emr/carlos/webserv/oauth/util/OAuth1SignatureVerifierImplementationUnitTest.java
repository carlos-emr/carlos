/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Signature-base and signature-method rules of {@link OAuth1SignatureVerifierImplementation}, signed by an
 * RFC 5849 signer written independently of the verifier.
 */
@DisplayName("OAuth 1.0a signature verifier")
@Tag("unit")
@Tag("security")
class OAuth1SignatureVerifierImplementationUnitTest {

    private static final String CONSUMER = "fixture-consumer";
    private static final String CONSUMER_SECRET = "fixture-consumer-secret";
    private static final String ACCESS_TOKEN = "fixture-access-token";
    private static final String ACCESS_SECRET = "fixture-access-secret";
    private static final String RESOURCE_URI = "/carlos/ws/services/demographics";

    private OscarOAuthDataProvider dataProvider;
    private OAuth1SignatureVerifierImplementation verifier;

    /** One name/value pair; a parameter may repeat. */
    private record Param(String name, String value) {
    }

    @BeforeEach
    void setUp() {
        dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getAccessTokenSecret(ACCESS_TOKEN, CONSUMER)).thenReturn(ACCESS_SECRET);
        verifier = new OAuth1SignatureVerifierImplementation(dataProvider);
    }

    @Test
    @DisplayName("should count each query parameter once on a form-encoded POST")
    void shouldVerifyFormPost_withQueryParametersCountedOnce() {
        List<Param> query = List.of(new Param("page", "2"), new Param("same", "from-query"));
        List<Param> body = List.of(new Param("note", "a b+c"), new Param("same", "from-body"));
        MockHttpServletRequest request = signedPost("HMAC-SHA1", "HmacSHA1", query, body, body);

        assertThat(verifySigned(request)).isEqualTo(ACCESS_TOKEN);
    }

    @Test
    @DisplayName("should still cover form body parameters with the signature")
    void shouldRefuseFormPost_whenBodyParameterDiffersFromSignedValue() {
        List<Param> query = List.of(new Param("page", "2"));
        List<Param> signedBody = List.of(new Param("note", "signed"));
        List<Param> sentBody = List.of(new Param("note", "tampered"));
        MockHttpServletRequest request = signedPost("HMAC-SHA1", "HmacSHA1", query, signedBody, sentBody);

        assertThatThrownBy(() -> verifySigned(request)).isInstanceOf(IllegalArgumentException.class);
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @ParameterizedTest(name = "declared ''{0}''")
    @ValueSource(strings = {"PLAINTEXT", "RSA-SHA1", "hmac-sha1", "HMAC-SHA512", ""})
    @DisplayName("should refuse a request that declares a signature method other than HMAC-SHA1 or HMAC-SHA256")
    void shouldRefuseSignature_whenSignatureMethodIsUnsupported(String declared) {
        // Signed with a real HMAC-SHA1 over a base string that names the declared method, so only the
        // method check can refuse it.
        MockHttpServletRequest request = signedPost(declared, "HmacSHA1", List.of(), List.of(), List.of());

        assertThatThrownBy(() -> verifySigned(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported oauth_signature_method");
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should refuse a request that names no signature method")
    void shouldRefuseSignature_whenSignatureMethodIsMissing() {
        MockHttpServletRequest request = signedPost(null, "HmacSHA1", List.of(), List.of(), List.of());

        assertThatThrownBy(() -> verifySigned(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported oauth_signature_method");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"HMAC-SHA1", "HMAC-SHA256"})
    @DisplayName("should verify both supported HMAC signature methods")
    void shouldVerifySignature_forSupportedHmacMethod(String method) {
        String algorithm = "HMAC-SHA1".equals(method) ? "HmacSHA1" : "HmacSHA256";
        MockHttpServletRequest request = signedPost(method, algorithm, List.of(), List.of(), List.of());

        assertThat(verifySigned(request)).isEqualTo(ACCESS_TOKEN);
    }

    @Test
    @DisplayName("should refuse an HMAC-SHA1 signature presented as HMAC-SHA256")
    void shouldRefuseSignature_whenAlgorithmDoesNotMatchDeclaredMethod() {
        MockHttpServletRequest request = signedPost("HMAC-SHA256", "HmacSHA1", List.of(), List.of(), List.of());

        assertThatThrownBy(() -> verifySigned(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid OAuth1 signature");
    }

    @Test
    @DisplayName("should count a query parameter the container cannot decode only in the query")
    void shouldVerifyFormPost_whenQueryNameIsNotDecodable() {
        List<Param> query = List.of(new Param("bad%zz", "1"));
        List<Param> body = List.of(new Param("note", "kept"));
        MockHttpServletRequest request = signedPost("HMAC-SHA1", "HmacSHA1", query, body, body);
        // A container drops a parameter it cannot decode, so only the raw query string carries it. The
        // empty leading segment is skipped as the container skips it.
        request.removeParameter("bad%zz");
        request.setQueryString("&bad%zz=1");

        assertThat(verifySigned(request)).isEqualTo(ACCESS_TOKEN);
    }

    @Test
    @DisplayName("should refuse a resource call under an /initiate path that omits the access token secret")
    void shouldRefuseResourceCall_whenPathContainsInitiateAndTokenSecretIsOmitted() {
        // The old verifier saw "/initiate" in the URI, signed with no token secret and skipped the
        // check that the access token belongs to the signing consumer.
        MockHttpServletRequest request = signed("GET", "/carlos/ws/services/providerService/provider/initiate",
                ACCESS_TOKEN, "");

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid OAuth1 signature");
        verify(dataProvider).getAccessTokenSecret(ACCESS_TOKEN, CONSUMER);
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should refuse a resource call with an access token issued to another consumer")
    void shouldRefuseResourceCall_whenAccessTokenIsNotTheConsumers() {
        // The data provider resolves no secret for a token the signing consumer does not own.
        MockHttpServletRequest request = signed("GET", RESOURCE_URI, "other-consumers-token", "other-secret");

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), OAuth1Leg.RESOURCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown or expired token");
        verify(dataProvider).getAccessTokenSecret("other-consumers-token", CONSUMER);
    }

    @Test
    @DisplayName("should verify an initiate request with the consumer secret alone and ignore any token")
    void shouldVerifyInitiate_withConsumerSecretAlone() {
        MockHttpServletRequest request = signed("POST", "/carlos/ws/oauth/initiate", "ignored-token", "");

        assertThat(verifier.verifySignature(request, config(), OAuth1Leg.INITIATE)).isNull();
        verify(dataProvider, never()).getAccessTokenSecret(anyString(), anyString());
        verify(dataProvider, never()).getRequestTokenSecret(anyString(), anyString());
        verify(dataProvider).consumeNonce(org.mockito.ArgumentMatchers.eq(CONSUMER),
                org.mockito.ArgumentMatchers.isNull(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should refuse an initiate request signed with a token secret")
    void shouldRefuseInitiate_whenSignedWithTokenSecret() {
        MockHttpServletRequest request = signed("POST", "/carlos/ws/oauth/initiate", ACCESS_TOKEN, ACCESS_SECRET);

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), OAuth1Leg.INITIATE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid OAuth1 signature");
    }

    @Test
    @DisplayName("should verify a token exchange with the secret of a request token issued to the consumer")
    void shouldVerifyTokenExchange_withConsumersRequestTokenSecret() {
        when(dataProvider.getRequestTokenSecret("fixture-request-token", CONSUMER)).thenReturn("fixture-request-secret");
        MockHttpServletRequest request = signed("POST", "/carlos/ws/oauth/token", "fixture-request-token",
                "fixture-request-secret");

        assertThat(verifier.verifySignature(request, config(), OAuth1Leg.ACCESS_TOKEN))
                .isEqualTo("fixture-request-token");
        verify(dataProvider, never()).getAccessTokenSecret(anyString(), anyString());
    }

    @Test
    @DisplayName("should refuse a token exchange whose request token is unknown or another consumer's")
    void shouldRefuseTokenExchange_whenRequestTokenIsNotTheConsumers() {
        MockHttpServletRequest request = signed("POST", "/carlos/ws/oauth/token", "other-request-token",
                "other-request-secret");

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), OAuth1Leg.ACCESS_TOKEN))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown or expired token");
        verify(dataProvider).getRequestTokenSecret("other-request-token", CONSUMER);
    }

    @ParameterizedTest(name = "{0} with token ''{1}''")
    @CsvSource(value = {"ACCESS_TOKEN, NULL", "ACCESS_TOKEN, ''", "RESOURCE, NULL", "RESOURCE, ''"},
            nullValues = "NULL")
    @DisplayName("should refuse a token exchange or resource call that carries no token")
    void shouldRefuseSignature_whenLegNeedsTokenAndNoneIsSent(OAuth1Leg leg, String token) {
        MockHttpServletRequest request = signed("POST", RESOURCE_URI, token, "");

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), leg))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Missing oauth_token");
    }

    @Test
    @DisplayName("should require the caller to name the leg")
    void shouldRefuseVerification_withoutLeg() {
        MockHttpServletRequest request = signed("GET", RESOURCE_URI, ACCESS_TOKEN, ACCESS_SECRET);

        assertThatThrownBy(() -> verifier.verifySignature(request, config(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest(name = "{0} seconds from now")
    @CsvSource({"-301", "360", "-86400", "86400"})
    @DisplayName("should refuse a correctly signed request whose timestamp is outside the five-minute window")
    void shouldRefuseSignature_whenTimestampOutsideWindow(long offsetSeconds) {
        long ts = System.currentTimeMillis() / 1000 + offsetSeconds;
        MockHttpServletRequest request = signedAt("GET", RESOURCE_URI, ACCESS_TOKEN, ACCESS_SECRET, ts, CONSUMER);

        assertThatThrownBy(() -> verifySigned(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Stale oauth_timestamp");
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @ParameterizedTest(name = "{0} seconds from now")
    @CsvSource({"-240", "240"})
    @DisplayName("should accept a correctly signed request whose timestamp is inside the five-minute window")
    void shouldVerifySignature_whenTimestampInsideWindow(long offsetSeconds) {
        long ts = System.currentTimeMillis() / 1000 + offsetSeconds;
        MockHttpServletRequest request = signedAt("GET", RESOURCE_URI, ACCESS_TOKEN, ACCESS_SECRET, ts, CONSUMER);

        assertThat(verifySigned(request)).isEqualTo(ACCESS_TOKEN);
    }

    @Test
    @DisplayName("should refuse a request whose oauth_consumer_key is not the consumer whose secret verified it")
    void shouldRefuseSignature_whenConsumerKeyDiffersFromConfiguredConsumer() {
        MockHttpServletRequest request = signedAt("GET", RESOURCE_URI, ACCESS_TOKEN, ACCESS_SECRET,
                System.currentTimeMillis() / 1000, "fixture-other-consumer");

        assertThatThrownBy(() -> verifySigned(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Mismatched oauth_consumer_key");
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should record the nonce under the request's consumer key when the configuration names none")
    void shouldConsumeNonceUnderRequestConsumer_whenConfigHasNoConsumerKey() {
        AppOAuth1Config unnamed = new AppOAuth1Config();
        unnamed.setConsumerSecret(CONSUMER_SECRET);
        when(dataProvider.getAccessTokenSecret(ACCESS_TOKEN, null)).thenReturn(ACCESS_SECRET);
        MockHttpServletRequest request = signed("GET", RESOURCE_URI, ACCESS_TOKEN, ACCESS_SECRET);

        assertThat(verifier.verifySignature(request, unnamed, OAuth1Leg.RESOURCE)).isEqualTo(ACCESS_TOKEN);
        verify(dataProvider).consumeNonce(org.mockito.ArgumentMatchers.eq(CONSUMER),
                org.mockito.ArgumentMatchers.eq(ACCESS_TOKEN), anyString(), anyLong(), anyLong());
    }

    private String verifySigned(MockHttpServletRequest request) {
        return verifier.verifySignature(request, config(), OAuth1Leg.RESOURCE);
    }

    private static AppOAuth1Config config() {
        AppOAuth1Config config = new AppOAuth1Config();
        config.setConsumerKey(CONSUMER);
        config.setConsumerSecret(CONSUMER_SECRET);
        return config;
    }

    /** A request without query or body, HMAC-SHA1 signed with the consumer secret and {@code tokenSecret}. */
    private static MockHttpServletRequest signed(String method, String uri, String token, String tokenSecret) {
        return signedAt(method, uri, token, tokenSecret, System.currentTimeMillis() / 1000, CONSUMER);
    }

    /** As {@link #signed}, with an explicit {@code oauth_timestamp} and {@code oauth_consumer_key}. */
    private static MockHttpServletRequest signedAt(String method, String uri, String token, String tokenSecret,
                                                   long timestamp, String consumerKey) {
        List<Param> oauth = new ArrayList<>(List.of(
                new Param("oauth_consumer_key", consumerKey),
                new Param("oauth_signature_method", "HMAC-SHA1"),
                new Param("oauth_timestamp", Long.toString(timestamp)),
                new Param("oauth_nonce", UUID.randomUUID().toString()),
                new Param("oauth_version", "1.0")));
        if (token != null) {
            oauth.add(new Param("oauth_token", token));
        }
        String normalized = oauth.stream()
                .map(p -> new Param(enc(p.name()), enc(p.value())))
                .sorted(Comparator.comparing(Param::name).thenComparing(Param::value))
                .map(p -> p.name() + "=" + p.value())
                .collect(Collectors.joining("&"));
        String base = method + "&" + enc("http://localhost" + uri) + "&" + enc(normalized);
        oauth.add(new Param("oauth_signature", mac("HmacSHA1", enc(CONSUMER_SECRET) + "&" + enc(tokenSecret), base)));
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.addHeader("Authorization", "OAuth " + oauth.stream()
                .map(p -> p.name() + "=\"" + enc(p.value()) + "\"")
                .collect(Collectors.joining(", ")));
        return request;
    }

    /**
     * A resource POST signed over the OAuth parameters, the query and {@code signedBody}; the servlet request
     * then carries {@code sentBody}. Like a servlet container, the parameter map lists query values before
     * body values.
     */
    private static MockHttpServletRequest signedPost(String declaredMethod, String macAlgorithm, List<Param> query,
                                                     List<Param> signedBody, List<Param> sentBody) {
        List<Param> oauth = new ArrayList<>(List.of(
                new Param("oauth_consumer_key", CONSUMER),
                new Param("oauth_token", ACCESS_TOKEN),
                new Param("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000)),
                new Param("oauth_nonce", UUID.randomUUID().toString()),
                new Param("oauth_version", "1.0")));
        if (declaredMethod != null) {
            oauth.add(new Param("oauth_signature_method", declaredMethod));
        }
        List<Param> signed = new ArrayList<>(oauth);
        signed.addAll(query);
        signed.addAll(signedBody);
        String normalized = signed.stream()
                .map(p -> new Param(enc(p.name()), enc(p.value())))
                .sorted(Comparator.comparing(Param::name).thenComparing(Param::value))
                .map(p -> p.name() + "=" + p.value())
                .collect(Collectors.joining("&"));
        String base = "POST&" + enc("http://localhost" + RESOURCE_URI) + "&" + enc(normalized);
        String signature = mac(macAlgorithm, enc(CONSUMER_SECRET) + "&" + enc(ACCESS_SECRET), base);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", RESOURCE_URI);
        request.setContentType("application/x-www-form-urlencoded");
        request.setQueryString(query.stream().map(p -> enc(p.name()) + "=" + enc(p.value()))
                .collect(Collectors.joining("&")));
        query.forEach(p -> request.addParameter(p.name(), p.value()));
        sentBody.forEach(p -> request.addParameter(p.name(), p.value()));
        oauth.add(new Param("oauth_signature", signature));
        request.addHeader("Authorization", "OAuth " + oauth.stream()
                .map(p -> p.name() + "=\"" + enc(p.value()) + "\"")
                .collect(Collectors.joining(", ")));
        return request;
    }

    private static String mac(String algorithm, String key, String base) {
        try {
            Mac mac = Mac.getInstance(algorithm);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), algorithm));
            return Base64.getEncoder().encodeToString(mac.doFinal(base.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A")
                .replace("%7E", "~");
    }
}
