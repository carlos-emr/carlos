/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import io.github.carlos_emr.carlos.webserv.oauth.RequestTokenRegistration;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1ParamParser;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1SignatureVerifierImplementation;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Independent signatures exercise decoded OAuth parameters and persisted callback URI bytes.
 * @since 2026-11-09
 */
@Tag("unit")
@Tag("security")
class OAuthEncodedCallbackUnitTest {
    private final String consumerSecret = java.util.UUID.randomUUID().toString();
    private static final String CALLBACK = "https://app.example/callback?fixture=owned&context=owned%20callback%20%26%20value&literal=%2520&plus=%2B";

    @ParameterizedTest
    @ValueSource(strings = {"header", "form", "query"})
    void shouldVerifyOnceAndPreserveCallbackEscapes_forEachParameterTransport(String transport) throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var client = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        client.setCallbackUri("https://app.example/callback?fixture=owned");
        when(provider.getClient("consumer")).thenReturn(client);
        when(provider.createRequestToken(any())).thenReturn(new RequestToken(client, "token", "token-secret"));
        var service = new OscarRequestTokenService(provider, new OAuth1ParamParser());
        ReflectionTestUtils.setField(service, "verifier", new OAuth1SignatureVerifierImplementation(provider));
        var request = signedRequest(transport, false, consumerSecret);

        assertThat(service.initiatePost(request).getStatus()).isEqualTo(200);
        var registration = ArgumentCaptor.forClass(RequestTokenRegistration.class);
        verify(provider).createRequestToken(registration.capture());
        assertThat(registration.getValue().getCallback()).isEqualTo(CALLBACK);
        verify(provider).consumeNonce(eq("consumer"), isNull(), eq("nonce%20literal+é"), anyLong(), eq(600L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"header", "form", "query"})
    void shouldRefuseAnInvalidSignature_withoutMintingCredentialsOrConsumingNonce(String transport) throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var client = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        when(provider.getClient("consumer")).thenReturn(client);
        var service = new OscarRequestTokenService(provider, new OAuth1ParamParser());
        ReflectionTestUtils.setField(service, "verifier", new OAuth1SignatureVerifierImplementation(provider));

        assertThatThrownBy(() -> service.initiatePost(signedRequest(transport, true, consumerSecret)))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(401);
                    assertThat(error).hasMessage("invalid_signature");
                });
        verify(provider, never()).createRequestToken(any());
        verify(provider, never()).consumeNonce(any(), any(), any(), anyLong(), anyLong());
    }

    private static MockHttpServletRequest signedRequest(String transport, boolean tamper, String consumerSecret) throws Exception {
        return signedRequest(transport, tamper, consumerSecret, null, null);
    }

    @ParameterizedTest
    @CsvSource(value = {"%|%", "%A|%A", "%G0|%G0", "%0G|%0G", "%41%G0|A%G0", "%41%0G|A%0G",
            "%C3%A9|é", "%C3%A9%20test|é test"}, delimiter = '|')
    void shouldNormalizeRawQueryEscapes_beforeVerifyingIndependentSignatures(String raw, String decoded) throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var client = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        client.setCallbackUri("https://app.example/callback?fixture=owned");
        when(provider.getClient("consumer")).thenReturn(client);
        when(provider.createRequestToken(any())).thenReturn(new RequestToken(client, "token", "token-secret"));
        var service = new OscarRequestTokenService(provider, new OAuth1ParamParser());
        ReflectionTestUtils.setField(service, "verifier", new OAuth1SignatureVerifierImplementation(provider));
        assertThat(service.initiatePost(signedRequest("header", false, consumerSecret, raw, decoded)).getStatus())
                .isEqualTo(200);
        assertThatThrownBy(() -> service.initiatePost(signedRequest("header", true, consumerSecret, raw, decoded)))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> assertThat(error.getHttpCode()).isEqualTo(401));
        verify(provider, times(1)).createRequestToken(any());
        verify(provider, times(1)).consumeNonce(eq("consumer"), isNull(), eq("nonce%20literal+é"), anyLong(), eq(600L));
    }

    private static MockHttpServletRequest signedRequest(String transport, boolean tamper, String consumerSecret,
            String rawProbe, String decodedProbe) throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/oauth/initiate");
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        var parameters = new TreeMap<String, String>(Map.of(
                "oauth_consumer_key", "consumer", "oauth_callback", CALLBACK,
                "oauth_signature_method", "HMAC-SHA1", "oauth_nonce", "nonce%20literal+é",
                "oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000)));
        parameters.put("scope", "demographic.read");
        if (rawProbe != null) parameters.put("probe", decodedProbe);
        String normalized = parameters.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String base = "POST&" + encode("https://clinic.example/ws/oauth/initiate") + "&" + encode(normalized);
        parameters.put("oauth_signature", tamper ? "invalid" : signHmacSha1(base, consumerSecret));
        if ("header".equals(transport)) {
            request.setQueryString("scope=demographic.read" + (rawProbe == null ? "" : "&probe=" + rawProbe));
            request.addHeader("Authorization", "OAuth " + parameters.entrySet().stream()
                    .filter(e -> e.getKey().startsWith("oauth_"))
                    .map(e -> e.getKey() + "=\"" + encode(e.getValue()) + "\"")
                    .collect(java.util.stream.Collectors.joining(", ")));
        } else {
            if ("form".equals(transport)) request.setContentType("application/x-www-form-urlencoded");
            else request.setQueryString(parameters.entrySet().stream()
                    .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                    .collect(java.util.stream.Collectors.joining("&")));
            parameters.forEach(request::addParameter);
        }
        return request;
    }

    private static String signHmacSha1(String base, String secret) throws Exception {
        var mac = Mac.getInstance("HmacSHA1");
        String signingKey = encode(secret) + '&';
        mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder().encodeToString(mac.doFinal(base.getBytes(StandardCharsets.UTF_8)));
    }

    @org.junit.jupiter.api.Test
    void shouldVerifyFormBodyAndQueryParametersOnce_whenBothArePresentOnSameRequest() throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var client = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        client.setCallbackUri("https://app.example/callback?fixture=owned");
        when(provider.getClient("consumer")).thenReturn(client);
        when(provider.createRequestToken(any())).thenReturn(new RequestToken(client, "token", "token-secret"));
        var service = new OscarRequestTokenService(provider, new OAuth1ParamParser());
        ReflectionTestUtils.setField(service, "verifier", new OAuth1SignatureVerifierImplementation(provider));

        var request = new MockHttpServletRequest("POST", "/ws/oauth/initiate");
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        request.setContentType("application/x-www-form-urlencoded; charset=UTF-8");
        request.setQueryString("scope=demographic.read&a+b=1&a%2Bb=a+b%2Bc");
        // Servlet getParameterMap() merges query parameters first (decoding '+' as space) followed by form body parameters.
        request.addParameter("scope", "demographic.read");
        request.addParameter("a b", "1");
        request.addParameter("a+b", "a b+c");
        request.addParameter("body_only", "val");

        var signedParams = new TreeMap<String, String>(Map.of(
                "oauth_consumer_key", "consumer",
                "oauth_callback", CALLBACK,
                "oauth_signature_method", "HMAC-SHA1",
                "oauth_nonce", "nonce-combined-qf",
                "oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000),
                "scope", "demographic.read",
                "a b", "1",
                "a+b", "a b+c",
                "body_only", "val"));
        String normalized = signedParams.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String base = "POST&" + encode("https://clinic.example/ws/oauth/initiate") + "&" + encode(normalized);
        String sig = signHmacSha1(base, consumerSecret);
        request.addHeader("Authorization", "OAuth "
                + "oauth_consumer_key=\"consumer\", "
                + "oauth_callback=\"" + encode(CALLBACK) + "\", "
                + "oauth_signature_method=\"HMAC-SHA1\", "
                + "oauth_nonce=\"nonce-combined-qf\", "
                + "oauth_timestamp=\"" + signedParams.get("oauth_timestamp") + "\", "
                + "oauth_signature=\"" + encode(sig) + "\"");

        assertThat(service.initiatePost(request).getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://app.example/client-a/callback/%2e%2e/%2e%2e/client-b/steal",
            "https://app.example/client-a/callback/../../client-b/steal",
            "https://app.example/client-a/callback/%2E",
            "https://app.example/client-a/callback/.",
            "https://app.example/client-a/callback%2F..%2Fclient-b",
            "https://app.example/client-a/callback%2fevil",
            "https://app.example/client-a/callback%5Cevil",
            "https://app.example/client-a/callback%00evil"
    })
    void shouldRejectEncodedDotSegmentsAndSlashesInCallback_whenValidatingOrNormalizing(String hostileCallback) {
        var realProvider = new OscarOAuthDataProvider();
        var client = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        client.setCallbackUri("https://app.example/client-a/callback");
        var registration = new RequestTokenRegistration(client);
        registration.setCallback(hostileCallback);

        assertThatThrownBy(() -> realProvider.createRequestToken(registration))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(400);
                    assertThat(error).hasMessage("invalid_callback");
                });
    }

    @org.junit.jupiter.api.Test
    void shouldPreserveEscapedQueryDelimitersAndDecodeUnreservedOctets_whenValidatingCallbacks() {
        var realProvider = new OscarOAuthDataProvider();
        var clientDao = mock(io.github.carlos_emr.carlos.commn.dao.ServiceClientDao.class);
        var requestTokenDao = mock(io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao.class);
        var storedClient = new io.github.carlos_emr.carlos.commn.model.ServiceClient();
        storedClient.setId(11);
        storedClient.setKey("consumer");
        storedClient.setSecret(consumerSecret);
        when(clientDao.findByKey("consumer")).thenReturn(storedClient);
        ReflectionTestUtils.setField(realProvider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(realProvider, "serviceRequestTokenDao", requestTokenDao);

        // Escaped %26, %2520, and %2B in CALLBACK must remain escaped and match registered query prefix.
        var allowedClient = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        allowedClient.setCallbackUri("https://app.example/callback?fixture=owned");
        var allowedReg = new RequestTokenRegistration(allowedClient);
        allowedReg.setCallback(CALLBACK);
        assertThat(realProvider.createRequestToken(allowedReg).getCallback()).isEqualTo(CALLBACK);

        // Unreserved A-Z, a-z, 0-9, '-', '.', '_', '~' canonicalize; http:80 and empty path canonicalize to '/'.
        assertThat(OscarOAuthDataProvider.normalizeCallbackUri(
                "HTTPS://user%3apass@APP.EXAMPLE:443/%41%63%30%2d%2efile%5f1%7e2?x=%26%2A#f%7e1"))
                .isEqualTo("https://user%3Apass@app.example/Ac0-.file_1~2?x=%26%2A#f~1");
        assertThat(OscarOAuthDataProvider.normalizeCallbackUri("http://APP.EXAMPLE:80"))
                .isEqualTo("http://app.example/");
        assertThat(OscarOAuthDataProvider.normalizeCallbackUri("https://app.example:8443/cb"))
                .isEqualTo("https://app.example:8443/cb");
        assertThatThrownBy(() -> OscarOAuthDataProvider.canonicalizeRfc3986PercentEncoding("%2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OscarOAuthDataProvider.canonicalizeRfc3986PercentEncoding("%GG"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OscarOAuthDataProvider.canonicalizeRfc3986PercentEncoding("%0G"))
                .isInstanceOf(IllegalArgumentException.class);

        // Registered %26 inside a query value must not match an unescaped '&' parameter injection.
        var encodedQueryClient = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
        encodedQueryClient.setCallbackUri("https://app.example/callback?returnTo=%2Fhome%3Fa%3D1%26b%3D2");
        var injectedReg = new RequestTokenRegistration(encodedQueryClient);
        injectedReg.setCallback("https://app.example/callback?returnTo=/home?a=1&b=2&evil=3");
        assertThatThrownBy(() -> realProvider.createRequestToken(injectedReg))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(400);
                    assertThat(error).hasMessage("callback_uri not allowed");
                });

        // Registered callback containing a fragment (even when '?' also appears) cannot be extended.
        for (String fragmentRegistered : java.util.List.of(
                "https://app.example/callback?fixture=owned#done",
                "https://app.example/#/oauth/callback?client=owned")) {
            var fragClient = new Client("consumer", consumerSecret, "Fixture", "https://app.example");
            fragClient.setCallbackUri(fragmentRegistered);
            var fragReg = new RequestTokenRegistration(fragClient);
            fragReg.setCallback(fragmentRegistered + "&injected=1");
            assertThatThrownBy(() -> realProvider.createRequestToken(fragReg))
                    .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                        assertThat(error.getHttpCode()).isEqualTo(400);
                        assertThat(error).hasMessage("callback_uri not allowed");
                    });
        }

        // Direct createRequestToken calls normalize blank -> null, OOB -> oob, and unreserved escapes.
        var blankReg = new RequestTokenRegistration(allowedClient);
        blankReg.setCallback("   ");
        assertThat(realProvider.createRequestToken(blankReg).getCallback()).isNull();

        var canonicalReg = new RequestTokenRegistration(allowedClient);
        canonicalReg.setCallback("HTTPS://APP.EXAMPLE:443/%63allback?fixture=owned");
        assertThat(realProvider.createRequestToken(canonicalReg).getCallback())
                .isEqualTo("https://app.example/callback?fixture=owned");
    }

    @org.junit.jupiter.api.Test
    void shouldResolveEncodedConsumerKeyAndRejectCrossConsumerNoncePoisoning_onInitiateEndpoint() throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var colonClient = new Client("clinic:portal", consumerSecret, "Portal", "https://app.example");
        colonClient.setCallbackUri("oob");
        when(provider.getClient("clinic:portal")).thenReturn(colonClient);
        when(provider.createRequestToken(any())).thenReturn(new RequestToken(colonClient, "token", "token-secret"));
        var service = new OscarRequestTokenService(provider, new OAuth1ParamParser());
        ReflectionTestUtils.setField(service, "verifier", new OAuth1SignatureVerifierImplementation(provider));

        String ts = Long.toString(System.currentTimeMillis() / 1000);
        var encodedConsumerReq = new MockHttpServletRequest("POST", "/ws/oauth/initiate");
        encodedConsumerReq.setScheme("https");
        encodedConsumerReq.setServerName("clinic.example");
        encodedConsumerReq.setServerPort(443);
        encodedConsumerReq.setQueryString("scope=demographic.read");
        encodedConsumerReq.addParameter("scope", "demographic.read");
        var validParams = new TreeMap<String, String>(Map.of(
                "oauth_consumer_key", "clinic:portal",
                "oauth_callback", "oob",
                "oauth_signature_method", "HMAC-SHA1",
                "oauth_nonce", "nonce-colon",
                "oauth_timestamp", ts,
                "scope", "demographic.read"));
        String validNorm = validParams.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String validSig = signHmacSha1(
                "POST&" + encode("https://clinic.example/ws/oauth/initiate") + "&" + encode(validNorm),
                consumerSecret);
        encodedConsumerReq.addHeader("Authorization", "OAuth "
                + "oauth_consumer_key=\"clinic%3Aportal\", "
                + "oauth_callback=\"oob\", "
                + "oauth_signature_method=\"HMAC-SHA1\", "
                + "oauth_nonce=\"nonce-colon\", "
                + "oauth_timestamp=\"" + ts + "\", "
                + "oauth_signature=\"" + encode(validSig) + "\"");

        assertThat(service.initiatePost(encodedConsumerReq).getStatus()).isEqualTo(200);
        verify(provider).consumeNonce(eq("clinic:portal"), isNull(), eq("nonce-colon"), anyLong(), eq(600L));

        String secondSecret = java.util.UUID.randomUUID().toString();
        var secondClient = new Client("victim", secondSecret, "Second fixture", "https://app.example");
        secondClient.setCallbackUri("oob");
        when(provider.getClient("victim")).thenReturn(secondClient);
        when(provider.createRequestToken(any())).thenReturn(new RequestToken(secondClient, "second", "fixture"));
        var poisonParams = new TreeMap<String, String>(Map.of(
                "oauth_consumer_key", "victim",
                "oauth_callback", "oob",
                "oauth_signature_method", "HMAC-SHA1",
                "oauth_nonce", "nonce-poison",
                "oauth_timestamp", ts,
                "scope", "demographic.read"));
        String poisonNorm = poisonParams.entrySet().stream()
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(java.util.stream.Collectors.joining("&"));
        String poisonSig = signHmacSha1(
                "POST&" + encode("https://clinic.example/ws/oauth/initiate") + "&" + encode(poisonNorm),
                secondSecret);
        String secondHeader = "oauth_consumer_key=\"victim\", "
                + "oauth_callback=\"oob\", "
                + "oauth_signature_method=\"HMAC-SHA1\", "
                + "oauth_nonce=\"nonce-poison\", "
                + "oauth_timestamp=\"" + ts + "\", "
                + "oauth_signature=\"" + encode(poisonSig) + "\"";
        assertThat(service.initiatePost(fixtureRequest(secondHeader)).getStatus()).isEqualTo(200);
        verify(provider).consumeNonce(eq("victim"), isNull(), eq("nonce-poison"), anyLong(), eq(600L));
        org.mockito.Mockito.clearInvocations(provider);
        var duplicate = fixtureRequest("oauth_consumer_key=\"clinic%3Aportal\", " + secondHeader);
        assertThatThrownBy(() -> service.initiatePost(duplicate))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> assertThat(error.getHttpCode()).isEqualTo(401));
        verify(provider, never()).consumeNonce(any(), any(), any(), anyLong(), anyLong());
    }

    private static MockHttpServletRequest fixtureRequest(String header) {
        var request = new MockHttpServletRequest("POST", "/ws/oauth/initiate");
        request.setScheme("https");
        request.setServerName("clinic.example");
        request.setServerPort(443);
        request.setQueryString("scope=demographic.read");
        request.addParameter("scope", "demographic.read");
        request.addHeader("Authorization", "OAuth " + header);
        return request;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }
}
