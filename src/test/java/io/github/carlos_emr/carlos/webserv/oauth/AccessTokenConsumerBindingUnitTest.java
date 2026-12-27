/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.login.AppOAuth1Config;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1ParamParser;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Order and uniformity of the {@code /ws/oauth/token} exchange: the signature is verified before the
 * request token or its verifier is looked at, and every refusal answers the same 401 body while the
 * specific reason goes only to the server log.
 */
@Tag("unit")
@Tag("security")
@DisplayName("OAuth access token exchange")
class AccessTokenConsumerBindingUnitTest {

    private static final String CONSUMER = "fixture-consumer";
    private static final String REQUEST_TOKEN = "fixture-request-token";
    private static final String VERIFIER = "fixture-verifier";

    private OscarOAuthDataProvider provider;
    private OAuth1ParamParser parser;
    private OAuth1SignatureVerifier verifier;
    private OAuth1Request oauth;
    private AccessTokenResource endpoint;
    private Client client;

    @BeforeEach
    void setUp() {
        provider = mock(OscarOAuthDataProvider.class);
        parser = mock(OAuth1ParamParser.class);
        verifier = mock(OAuth1SignatureVerifier.class);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/oauth/token");
        oauth = new OAuth1Request();
        oauth.consumerKey = CONSUMER;
        oauth.token = REQUEST_TOKEN;
        oauth.verifier = VERIFIER;
        when(parser.parseFromRequest(request)).thenReturn(oauth);
        client = new Client(CONSUMER, "fixture-consumer-secret", "Fixture", "");
        when(provider.getClient(CONSUMER)).thenReturn(client);
        endpoint = new AccessTokenResource(provider, parser, verifier);
        ReflectionTestUtils.setField(endpoint, "req", request);
    }

    @Test
    @DisplayName("should issue an access token when signature, request token and verifier all match")
    void shouldIssueAccessToken_whenSignatureTokenAndVerifierMatch() {
        signatureVerifies();
        RequestToken rt = requestToken(client, VERIFIER);
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(rt);
        when(provider.createAccessToken(rt)).thenReturn(new AccessToken(client, "issued token", "issued&secret", 3600, 0));

        ResponseEntity<String> response = endpoint.exchange();
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isEqualTo("oauth_token=issued+token&oauth_token_secret=issued%26secret");
        ArgumentCaptor<AppOAuth1Config> config = ArgumentCaptor.forClass(AppOAuth1Config.class);
        verify(verifier).verifySignature(any(), config.capture(), eq(OAuth1Leg.ACCESS_TOKEN));
        assertThat(config.getValue().getConsumerKey()).isEqualTo(CONSUMER);
        assertThat(config.getValue().getConsumerSecret()).isEqualTo("fixture-consumer-secret");
    }

    @Test
    @DisplayName("should refuse an unknown consumer without verifying or looking up anything")
    void shouldRefuseExchange_whenConsumerIsUnknown() {
        when(provider.getClient(CONSUMER)).thenReturn(null);

        assertRefused();
        verifyNoInteractions(verifier);
        verify(provider, never()).getRequestToken(anyString());
    }

    @Test
    @DisplayName("should refuse a bad signature before the request token or its verifier is read")
    void shouldRefuseExchange_whenSignatureDoesNotVerify() {
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.ACCESS_TOKEN)))
                .thenThrow(new IllegalArgumentException("Invalid OAuth1 signature"));

        assertRefused();
        verify(provider, never()).getRequestToken(anyString());
        verify(provider, never()).createAccessToken(any());
    }

    @Test
    @DisplayName("should refuse a replayed nonce with the same body")
    void shouldRefuseExchange_whenNonceIsReplayed() {
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.ACCESS_TOKEN)))
                .thenThrow(new OAuth1Exception(401, "nonce_replayed"));

        assertRefused();
        verify(provider, never()).getRequestToken(anyString());
    }

    @Test
    @DisplayName("should refuse with the same body when verification fails unexpectedly, logging no message text")
    void shouldRefuseExchange_whenVerificationFailsUnexpectedly() {
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.ACCESS_TOKEN)))
                .thenThrow(new IllegalStateException("fixture-sensitive-detail"));

        try (LogCapture capture = LogCapture.forLogger(AccessTokenResource.class)) {
            assertRefused();
            assertThat(capture.events()).anyMatch(event -> event.getLevel() == Level.ERROR);
            assertThat(capture.messages()).noneMatch(message -> message.contains("fixture-sensitive-detail"));
            assertThat(capture.events()).allMatch(event -> event.getThrown() == null);
        }
        verify(provider, never()).getRequestToken(anyString());
    }

    @ParameterizedTest(name = "signed token ''{0}''")
    @NullSource
    @ValueSource(strings = {"another-request-token"})
    @DisplayName("should refuse when the signed token is not the presented request token")
    void shouldRefuseExchange_whenSignedTokenDiffersFromPresentedToken(String signedToken) {
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.ACCESS_TOKEN))).thenReturn(signedToken);

        assertRefused();
        verify(provider, never()).getRequestToken(anyString());
    }

    @Test
    @DisplayName("should refuse an unknown or expired request token")
    void shouldRefuseExchange_whenRequestTokenIsUnknown() {
        signatureVerifies();
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(null);

        assertRefused();
        verify(provider, never()).createAccessToken(any());
    }

    @Test
    @DisplayName("should refuse a request token issued to another client")
    void shouldRefuseExchange_whenRequestTokenBelongsToAnotherClient() {
        signatureVerifies();
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(
                requestToken(new Client("original-client", "original-secret", "Original", ""), VERIFIER));

        assertRefused();
        verify(provider, never()).createAccessToken(any());
    }

    @Test
    @DisplayName("should refuse a request token whose client row differs although the consumer key matches")
    void shouldRefuseExchange_whenRequestTokenClientIdDiffers() {
        signatureVerifies();
        client.setId(7);
        Client sameKeyOtherRow = new Client(CONSUMER, "fixture-consumer-secret", "Fixture", "");
        sameKeyOtherRow.setId(8);
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(requestToken(sameKeyOtherRow, VERIFIER));

        assertRefused();
        verify(provider, never()).createAccessToken(any());
    }

    @ParameterizedTest(name = "request token client id {0}")
    @CsvSource(value = {"7", "NULL"}, nullValues = "NULL")
    @DisplayName("should issue an access token when the request token's client row is the same or not recorded")
    void shouldIssueAccessToken_whenRequestTokenClientIdMatchesOrIsAbsent(Integer requestTokenClientId) {
        signatureVerifies();
        client.setId(7);
        Client owner = new Client(CONSUMER, "fixture-consumer-secret", "Fixture", "");
        owner.setId(requestTokenClientId);
        RequestToken rt = requestToken(owner, VERIFIER);
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(rt);
        when(provider.createAccessToken(rt)).thenReturn(new AccessToken(client, "issued", "secret", 3600, 0));

        ResponseEntity<String> response = endpoint.exchange();
        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("should refuse a request token that names no client")
    void shouldRefuseExchange_whenRequestTokenHasNoClient() {
        signatureVerifies();
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(requestToken(null, VERIFIER));

        assertRefused();
        verify(provider, never()).createAccessToken(any());
    }

    @ParameterizedTest(name = "presented ''{0}'', stored ''{1}''")
    @CsvSource(value = {
            "wrong-verifier, fixture-verifier",
            "fixture-verifie, fixture-verifier",
            "NULL, fixture-verifier",
            "fixture-verifier, NULL"
    }, nullValues = "NULL")
    @DisplayName("should refuse a verifier that does not match the one shown on approval")
    void shouldRefuseExchange_whenVerifierDoesNotMatch(String presented, String stored) {
        oauth.verifier = presented;
        signatureVerifies();
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(requestToken(client, stored));

        try (LogCapture capture = LogCapture.forLogger(AccessTokenResource.class)) {
            assertRefused();
            // The specific reason is in the server log only.
            assertThat(capture.messages()).anyMatch(message -> message.contains("verifier did not match"));
            assertThat(capture.messages()).noneMatch(message -> message.contains(VERIFIER));
        }
        verify(provider, never()).createAccessToken(any());
    }

    @Test
    @DisplayName("should refuse a request token already exchanged by an earlier or concurrent request")
    void shouldRefuseExchange_whenRequestTokenAlreadyExchanged() {
        signatureVerifies();
        RequestToken rt = requestToken(client, VERIFIER);
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(rt);
        when(provider.createAccessToken(rt)).thenThrow(new OAuth1Exception(401, "Invalid request token"));

        assertRefused();
    }

    @Test
    @DisplayName("should pass on an issuance error that is not an authentication refusal")
    void shouldPropagateIssuanceError_whenFailureIsNotAuthentication() {
        signatureVerifies();
        RequestToken rt = requestToken(client, VERIFIER);
        when(provider.getRequestToken(REQUEST_TOKEN)).thenReturn(rt);
        when(provider.createAccessToken(rt)).thenThrow(new OAuth1Exception(400, "invalid_token_lifetime"));

        assertThatThrownBy(() -> endpoint.exchange())
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_token_lifetime");
    }

    private void signatureVerifies() {
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.ACCESS_TOKEN))).thenReturn(REQUEST_TOKEN);
    }

    private static RequestToken requestToken(Client owner, String storedVerifier) {
        RequestToken rt = new RequestToken(owner, REQUEST_TOKEN, "fixture-request-secret");
        rt.setVerifier(storedVerifier);
        return rt;
    }

    private void assertRefused() {
        ResponseEntity<String> response = endpoint.exchange();
        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody()).isEqualTo(AccessTokenResource.REFUSED);
        assertThat(AccessTokenResource.REFUSED).isEqualTo("token_request_rejected");
    }
}
