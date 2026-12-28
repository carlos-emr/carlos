/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceOAuthNonceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceOAuthNonce;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.webserv.oauth.AccessToken;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Permission;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import io.github.carlos_emr.carlos.webserv.oauth.RequestTokenRegistration;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// NOTE: this class predates the CarlosUnitTestBase convention and wires Mockito
// mocks directly. The nonce tests added for issue #2955 follow that existing
// style to avoid re-basing the pre-existing callback tests; migrating the whole
// class onto CarlosUnitTestBase is left as a separate test-hygiene follow-up.
@DisplayName("OscarOAuthDataProvider access token expiry")
@Tag("unit")
@Tag("security")
class OscarOAuthDataProviderUnitTest {

    @Test
    @DisplayName("should reject expired access token during secret lookup")
    void shouldRejectExpiredAccessToken_whenSecretLookupRequested() {
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("expired-token", "secret", "999998",
                (System.currentTimeMillis() / 1000) - 7200, 3600);
        when(accessTokenDao.findByTokenId("expired-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(accessTokenDao);

        String secret = provider.getAccessTokenSecret("expired-token", "consumer");

        assertThat(secret).isNull();
        verify(accessTokenDao).remove(token);
    }

    @Test
    @DisplayName("should return provider number when access token is current")
    void shouldReturnProviderNo_whenAccessTokenIsCurrent() {
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("current-token", "secret", "999998",
                System.currentTimeMillis() / 1000, 3600);
        when(accessTokenDao.findByTokenId("current-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(accessTokenDao);

        String providerNo = provider.getProviderNoByAccessToken("current-token");

        assertThat(providerNo).isEqualTo("999998");
        verify(accessTokenDao).findByTokenId("current-token");
    }

    @Test
    @DisplayName("should not remove access token when lookup misses")
    void shouldNotRemoveAccessToken_whenLookupMisses() {
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        OscarOAuthDataProvider provider = provider(accessTokenDao);

        assertThat(provider.getAccessTokenSecret("missing-token", "consumer")).isNull();

        verify(accessTokenDao).findByTokenId("missing-token");
        verifyNoMoreInteractions(accessTokenDao);
    }

    @Test
    @DisplayName("should reject request token callback outside registered callback")
    void shouldRejectRequestTokenCallback_whenOutsideRegisteredCallback() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/callback",
                "https://attacker.example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when registered callback is OOB")
    void shouldRejectRequestTokenCallback_whenRegisteredCallbackIsOob() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("oob", "https://trusted.example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when requested callback is OOB")
    void shouldRejectRequestTokenCallback_whenRequestedCallbackIsOob() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/callback", "oob");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when registered callback is missing")
    void shouldRejectRequestTokenCallback_whenRegisteredCallbackIsMissing() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration(null, "https://trusted.example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when path only shares prefix")
    void shouldRejectRequestTokenCallback_whenPathOnlySharesPrefix() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/app",
                "https://trusted.example/application");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when ampersand only shares path prefix")
    void shouldRejectRequestTokenCallback_whenAmpersandOnlySharesPathPrefix() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/app",
                "https://trusted.example/app&evil=1");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should allow request token creation when requested callback is null")
    void shouldAllowRequestToken_whenRequestedCallbackIsNull() {
        OscarOAuthDataProvider provider = providerWithCallbackDaos();
        RequestTokenRegistration registration = registration("https://trusted.example/callback", null);

        RequestToken rt = provider.createRequestToken(registration);

        assertThat(rt).isNotNull();
        assertThat(rt.getCallback()).isNull();
    }

    @Test
    @DisplayName("should reject request token callback when registered callback is blank")
    void shouldRejectRequestTokenCallback_whenRegisteredCallbackIsBlank() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("   ", "https://trusted.example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject request token callback when requested callback scheme is not http or https")
    void shouldRejectRequestTokenCallback_whenRequestedCallbackSchemeIsInvalid() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/callback",
                "ftp://trusted.example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_callback_scheme");
    }

    @Test
    @DisplayName("should reject request token callback when requested callback host is missing")
    void shouldRejectRequestTokenCallback_whenRequestedCallbackHostIsMissing() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/callback",
                "https:callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_callback");
    }

    @ParameterizedTest(name = "registered {0}, requested {1}")
    @CsvSource({
            "https://trusted.example/app?client=car, https://trusted.example/app?client=cart",
            "https://trusted.example/app?client=car, https://trusted.example/app?client=car=1",
            "https://trusted.example:80/callback, https://trusted.example/callback",
            "http://trusted.example:443/callback, http://trusted.example/callback"
    })
    @DisplayName("should reject a callback that only shares a registered query prefix or names another port")
    void shouldRejectRequestTokenCallback_whenQueryOrPortDiffers(String registeredCallback, String requestedCallback) {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration(registeredCallback, requestedCallback);

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("callback_uri not allowed");
    }

    @Test
    @DisplayName("should reject a requested callback that is not a valid URI")
    void shouldRejectRequestTokenCallback_whenRequestedCallbackIsNotAUri() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        RequestTokenRegistration registration = registration("https://trusted.example/callback",
                "https://trusted example/callback");

        assertThatThrownBy(() -> provider.createRequestToken(registration))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(400);
                    assertThat(error.getMessage()).isEqualTo("invalid_callback");
                });
    }

    @ParameterizedTest(name = "''{0}''")
    @CsvSource(value = {"%!0", "%:0", "%G0", "%`0", "%g0", "%0!"})
    @DisplayName("should refuse a percent escape whose digits are not hexadecimal")
    void shouldRefusePercentEscape_whenDigitIsNotHex(String raw) {
        assertThatThrownBy(() -> OscarOAuthDataProvider.canonicalizeRfc3986PercentEncoding(raw))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid percent escape");
    }

    @ParameterizedTest(name = "''{0}'' -> ''{1}''")
    @CsvSource({"%4a, J", "%2f, %2F", "%7E, ~", "%3A, %3A", "a%41z, aAz"})
    @DisplayName("should decode unreserved escapes and upper-case the rest, accepting either hex case")
    void shouldCanonicalizePercentEscape_forEitherHexCase(String raw, String expected) {
        assertThat(OscarOAuthDataProvider.canonicalizeRfc3986PercentEncoding(raw)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "''{0}''")
    @CsvSource(value = {"NULL", "''"}, nullValues = "NULL")
    @DisplayName("should canonicalize a missing or empty callback path to the root")
    void shouldCanonicalizeCallbackPath_toRootWhenPathMissing(String rawPath) {
        assertThat(OscarOAuthDataProvider.canonicalizeCallbackPath(rawPath)).isEqualTo("/");
    }

    @ParameterizedTest
    @CsvSource({
            "oob, oob, oob",
            "HTTPS://TRUSTED.EXAMPLE/callback, https://trusted.example/callback, https://trusted.example/callback",
            "HTTPS://TRUSTED.EXAMPLE:443/callback, https://trusted.example/callback, https://trusted.example/callback",
            "https://trusted.example/app, https://trusted.example/app/sub, https://trusted.example/app/sub",
            "https://trusted.example/app?client=car, https://trusted.example/app?client=car&state=ready, https://trusted.example/app?client=car&state=ready",
            "https://trusted.example/app?client=car, https://trusted.example/app?client=car#ready, https://trusted.example/app?client=car#ready",
            "http://trusted.example:80/callback, http://trusted.example/callback, http://trusted.example/callback",
            "https://trusted.example:80/callback, https://trusted.example:80/callback, https://trusted.example:80/callback",
            "http://trusted.example:443/callback, http://trusted.example:443/callback, http://trusted.example:443/callback"
    })
    @DisplayName("should allow request token creation when callback is allowed")
    void shouldAllowRequestToken_whenCallbackIsAllowed(String registeredCallback, String requestedCallback,
                                                       String expectedCallback) {
        OscarOAuthDataProvider provider = providerWithCallbackDaos();
        RequestTokenRegistration registration = registration(registeredCallback, requestedCallback);

        RequestToken rt = provider.createRequestToken(registration);

        assertThat(rt).isNotNull();
        assertThat(rt.getCallback()).isEqualTo(expectedCallback);
    }

    @Test
    @DisplayName("should return the unexpired access token entity for provider and scope reads")
    void shouldReturnUnexpiredAccessToken_forProviderAndScopeReads() {
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("live-token", "secret", "999998",
                System.currentTimeMillis() / 1000, 3600);
        token.setScopes("schedule.read");
        when(accessTokenDao.findByTokenId("live-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(accessTokenDao);

        ServiceAccessToken found = provider.findUnexpiredAccessToken("live-token");

        // The interceptor reads both the provider and the granted scopes off this one entity.
        assertThat(found).isNotNull();
        assertThat(found.getProviderNo()).isEqualTo("999998");
        assertThat(found.getScopes()).isEqualTo("schedule.read");
    }

    @Test
    @DisplayName("should return null from the unexpired lookup when the token is expired")
    void shouldReturnNull_whenAccessTokenExpired() {
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("expired-token", "secret", "999998",
                (System.currentTimeMillis() / 1000) - 7200, 3600);
        when(accessTokenDao.findByTokenId("expired-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(accessTokenDao);

        assertThat(provider.findUnexpiredAccessToken("expired-token")).isNull();
        verify(accessTokenDao).remove(token);
    }

    @Test
    @DisplayName("should persist a consumed nonce when seen for the first time")
    void shouldPersistConsumedNonce_whenSeenForFirstTime() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        provider.consumeNonce("consumer", "token", "abc", 1000L, 600L);

        ArgumentCaptor<ServiceOAuthNonce> captor = ArgumentCaptor.forClass(ServiceOAuthNonce.class);
        verify(nonceDao).persist(captor.capture());
        ServiceOAuthNonce stored = captor.getValue();
        assertThat(stored.getConsumerKey()).isEqualTo("consumer");
        assertThat(stored.getTokenId()).isEqualTo("token");
        assertThat(stored.getNonce()).isEqualTo("abc");
        assertThat(stored.getOauthTimestamp()).isEqualTo(1000L);
        assertThat(stored.getDateCreated()).isNotNull();
        // A SHA-256 hex digest is 64 lowercase hex characters.
        assertThat(stored.getNonceKeyHash()).matches("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("should reject a replayed nonce when the unique key is already persisted")
    void shouldRejectReplayedNonce_whenNonceKeyAlreadyPersisted() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        // The unique key on nonceKeyHash is the sole replay detector: a duplicate
        // (a prior or a concurrent request) trips it on flush, sequential or racing.
        org.mockito.Mockito.doThrow(new DataIntegrityViolationException("duplicate"))
                .when(nonceDao).flush();
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        assertThatThrownBy(() -> provider.consumeNonce("consumer", "token", "abc", 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("nonce_replayed");
    }

    @Test
    @DisplayName("should reject consumption when a mandatory parameter is blank")
    void shouldRejectNonce_whenMandatoryParameterBlank() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        assertThatThrownBy(() -> provider.consumeNonce("", "token", "abc", 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_oauth_parameters");
        assertThatThrownBy(() -> provider.consumeNonce("consumer", "token", null, 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_oauth_parameters");
        // Whitespace-only values are blank too and must not become replay keys.
        assertThatThrownBy(() -> provider.consumeNonce("   ", "token", "abc", 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_oauth_parameters");
        assertThatThrownBy(() -> provider.consumeNonce("consumer", "token", " ", 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_oauth_parameters");

        verify(nonceDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should reject consumption when the retention window is not positive")
    void shouldRejectNonce_whenRetentionWindowNotPositive() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        assertThatThrownBy(() -> provider.consumeNonce("consumer", "token", "abc", 1000L, 0L))
                .isInstanceOf(IllegalArgumentException.class);

        verify(nonceDao, never()).deleteOlderThan(org.mockito.ArgumentMatchers.anyLong());
        verify(nonceDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should reject a nonce field that exceeds the stored column length")
    void shouldRejectNonce_whenFieldExceedsMaxLength() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);
        String tooLong = "x".repeat(256);

        assertThatThrownBy(() -> provider.consumeNonce("consumer", "token", tooLong, 1000L, 600L))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("oauth_parameter_too_long");

        verify(nonceDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should derive a stable hash for the same tuple and distinct hashes for different tuples")
    void shouldDeriveStableHash_whenSameTupleConsumed() {
        String hashAbc1 = capturedKeyHash("consumer", "token", "abc");
        String hashAbc2 = capturedKeyHash("consumer", "token", "abc");
        String hashOther = capturedKeyHash("consumer", "token", "xyz");
        // Field boundaries must not be ambiguous: ("ab","c",..) != ("a","bc",..).
        String hashSplitA = capturedKeyHash("ab", "c", "abc");
        String hashSplitB = capturedKeyHash("a", "bc", "abc");

        assertThat(hashAbc1).isEqualTo(hashAbc2);
        assertThat(hashOther).isNotEqualTo(hashAbc1);
        assertThat(hashSplitA).isNotEqualTo(hashSplitB);
    }

    @Test
    @DisplayName("should prune nonces older than the retention window before recording")
    void shouldPruneNonces_whenRetentionWindowGiven() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        long retentionSeconds = 600L;
        long before = System.currentTimeMillis() / 1000;
        provider.consumeNonce("consumer", "token", "abc", 1000L, retentionSeconds);
        long after = System.currentTimeMillis() / 1000;

        ArgumentCaptor<Long> cutoff = ArgumentCaptor.forClass(Long.class);
        verify(nonceDao).deleteOlderThan(cutoff.capture());
        assertThat(cutoff.getValue())
                .isBetween(before - retentionSeconds, after - retentionSeconds);
    }

    @Test
    @DisplayName("should store an empty token id when the request carries no oauth_token")
    void shouldStoreEmptyTokenId_whenTokenIsNull() {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        OscarOAuthDataProvider provider = providerWithNonceDao(nonceDao);

        provider.consumeNonce("consumer", null, "abc", 1000L, 600L);

        ArgumentCaptor<ServiceOAuthNonce> captor = ArgumentCaptor.forClass(ServiceOAuthNonce.class);
        verify(nonceDao).persist(captor.capture());
        assertThat(captor.getValue().getTokenId()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {-1, 0, 1, 59, 900, 28800, 86400})
    @DisplayName("should issue the exact O19 client lifetime in memory and storage")
    void shouldIssueTokenWithClientLifetime_whenClientConfiguredLifetime(int seconds) {
        IssuedToken issued = issueAccessToken(seconds);
        assertThat(issued.token().getLifetime()).isEqualTo((long) seconds);
        assertThat(issued.persisted().getLifetime()).isEqualTo((long) seconds);
    }

    @Test
    @DisplayName("should consume the request token before looking up the client")
    void shouldConsumeRequestTokenBeforeClientLookup_whenIssuingAccessToken() {
        IssuedToken issued = issueAccessToken(28800);
        InOrder inOrder = inOrder(issued.requestTokenDao(), issued.clientDao());
        inOrder.verify(issued.requestTokenDao()).deleteByTokenId(LIFETIME_TOKEN_KEY);
        inOrder.verify(issued.clientDao()).findByKey(LIFETIME_CONSUMER_KEY);
        // InOrder alone could match a second lookup and overlook an earlier one.
        verify(issued.clientDao()).findByKey(LIFETIME_CONSUMER_KEY);
        verifyNoMoreInteractions(issued.clientDao());
    }

    @Test
    @DisplayName("should never read a client or mint a grant after losing request-token consumption")
    void shouldRejectIssuance_whenRequestTokenWasConsumedConcurrently() {
        ServiceRequestTokenDao requests = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clients = mock(ServiceClientDao.class);
        ServiceAccessTokenDao tokens = mock(ServiceAccessTokenDao.class);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requests);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clients);
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", tokens);
        when(requests.findByTokenIdForUpdate(LIFETIME_TOKEN_KEY)).thenReturn(new ServiceRequestToken());
        when(requests.deleteByTokenId(LIFETIME_TOKEN_KEY)).thenReturn(0);
        RequestToken request = new RequestToken(
                new Client(LIFETIME_CONSUMER_KEY, "fixture-secret", "App", ""),
                LIFETIME_TOKEN_KEY, "fixture-request-secret");
        assertThatThrownBy(() -> provider.createAccessToken(request))
                .isInstanceOf(OAuth1Exception.class).hasMessage("Invalid request token");
        org.mockito.Mockito.verifyNoInteractions(clients, tokens);
    }

    @Test
    @DisplayName("should refuse to mint an access token from a missing request token or one without a client")
    void shouldRejectIssuance_whenRequestTokenOrItsClientMissing() {
        ServiceRequestTokenDao requests = mock(ServiceRequestTokenDao.class);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requests);

        assertThatThrownBy(() -> provider.createAccessToken(null))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(401);
                    assertThat(error.getMessage()).isEqualTo("Invalid request token");
                });
        RequestToken clientless = new RequestToken(null, LIFETIME_TOKEN_KEY, "fixture-request-secret");
        assertThatThrownBy(() -> provider.createAccessToken(clientless))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("Invalid request token");
        org.mockito.Mockito.verifyNoInteractions(requests);
    }

    @ParameterizedTest(name = "stored key {0}, stored id {1}, presented id {2}")
    @CsvSource(value = {
            "FAKE-other-consumer, 7, NULL",
            "FAKE-other-consumer, 7, 7",
            "NULL, 7, 8",
            "FAKE-consumer, 7, 8"
    }, nullValues = "NULL")
    @DisplayName("should refuse to mint when the stored client is not the client presenting the request token")
    void shouldRejectIssuance_whenStoredClientDiffersFromPresentingClient(String storedKey, Integer storedId,
                                                                          Integer presentedId) {
        MintFixture fixture = mintFixture(storedKey, storedId, presentedId);

        assertThatThrownBy(() -> fixture.provider().createAccessToken(fixture.requestToken()))
                .isInstanceOfSatisfying(OAuth1Exception.class, error -> {
                    assertThat(error.getHttpCode()).isEqualTo(401);
                    assertThat(error.getMessage()).isEqualTo("Invalid request token");
                });
        verify(fixture.accessTokenDao(), never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest(name = "stored key {0}, presented id {1}")
    @CsvSource(value = {"FAKE-consumer, 7", "NULL, 7", "FAKE-consumer, NULL"}, nullValues = "NULL")
    @DisplayName("should mint a token with no scopes when the stored client is the presenting client and none were granted")
    void shouldIssueTokenWithoutScopes_whenStoredClientMatchesAndScopesAbsent(String storedKey, Integer presentedId) {
        MintFixture fixture = mintFixture(storedKey, 7, presentedId);
        fixture.requestToken().setScopes(null);

        AccessToken token = fixture.provider().createAccessToken(fixture.requestToken());

        assertThat(token.getScopes()).isEmpty();
        ArgumentCaptor<ServiceAccessToken> persisted = ArgumentCaptor.forClass(ServiceAccessToken.class);
        verify(fixture.accessTokenDao()).persist(persisted.capture());
        assertThat(persisted.getValue().getClientId()).isEqualTo(7);
    }

    @Test
    @DisplayName("should reject a missing setting rather than silently issue a one-hour token")
    void shouldRejectIssuance_whenLifetimeMissing() {
        assertThatThrownBy(() -> issueAccessToken(null))
                .isInstanceOf(OAuth1Exception.class).hasMessage("invalid_token_lifetime");
    }

    @Test
    @DisplayName("should retain an imported non-expiring O19 token without renewing or deleting it")
    void shouldPreserveImportedToken_whenLifetimeIsMinusOne() {
        ServiceAccessTokenDao dao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("imported-token", "original-secret", "999998", 1550000000L, -1);
        token.setClientId(OWNER_CLIENT_ID);
        when(dao.findByTokenId("imported-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(dao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientsWithOwner());
        assertThat(provider.getAccessTokenSecret("imported-token", OWNER_KEY)).isEqualTo("original-secret");
        assertThat(provider.getProviderNoByAccessToken("imported-token")).isEqualTo("999998");
        assertThat(provider.findUnexpiredAccessToken("imported-token")).isSameAs(token);
        assertThat(token.getIssued()).isEqualTo(1550000000L);
        assertThat(token.getLifetime()).isEqualTo(-1L);
        verify(dao, never()).remove(token);
    }

    @Test
    @DisplayName("should return the access token only to the consumer it was issued to")
    void shouldReturnAccessToken_whenIssuedToPresentingConsumer() {
        ServiceAccessTokenDao dao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("owned-token", "owned-secret", "999998",
                System.currentTimeMillis() / 1000, 3600);
        token.setClientId(OWNER_CLIENT_ID);
        when(dao.findByTokenId("owned-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(dao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientsWithOwner());

        assertThat(provider.findUnexpiredAccessToken("owned-token", OWNER_KEY)).isSameAs(token);
        assertThat(provider.getAccessTokenSecret("owned-token", OWNER_KEY)).isEqualTo("owned-secret");
    }

    @ParameterizedTest(name = "client id {0}, presented by ''{1}''")
    @CsvSource(value = {
            "41, FAKE-other-consumer",
            "41, FAKE-OWNER-CONSUMER",
            "41, NULL",
            "99, FAKE-owner-consumer",
            "NULL, FAKE-owner-consumer"
    }, nullValues = "NULL")
    @DisplayName("should refuse an access token to any consumer other than its owner")
    void shouldReturnNoAccessToken_whenPresentedByAnotherConsumer(Integer clientId, String presentedKey) {
        ServiceAccessTokenDao dao = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken token = accessToken("owned-token", "owned-secret", "999998",
                System.currentTimeMillis() / 1000, 3600);
        token.setClientId(clientId);
        when(dao.findByTokenId("owned-token")).thenReturn(token);
        OscarOAuthDataProvider provider = provider(dao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientsWithOwner());

        assertThat(provider.findUnexpiredAccessToken("owned-token", presentedKey)).isNull();
        assertThat(provider.getAccessTokenSecret("owned-token", presentedKey)).isNull();
        verify(dao, never()).remove(token);
    }

    @Test
    @DisplayName("should return the request token secret only to the consumer it was issued to")
    void shouldReturnRequestTokenSecret_whenIssuedToPresentingConsumer() {
        OscarOAuthDataProvider provider = providerWithRequestToken(new java.util.Date());

        assertThat(provider.getRequestTokenSecret("FAKE-request", OWNER_KEY)).isEqualTo("FAKE-request-secret");
        assertThat(provider.getRequestTokenSecret("FAKE-request", "FAKE-other-consumer")).isNull();
        assertThat(provider.getRequestTokenSecret("FAKE-request", null)).isNull();
        assertThat(provider.getRequestTokenSecret("FAKE-unknown", OWNER_KEY)).isNull();
    }

    @Test
    @DisplayName("should refuse and remove a request token older than one hour")
    void shouldReturnNoRequestTokenSecret_whenRequestTokenExpired() {
        java.util.Date twoHoursAgo = new java.util.Date(System.currentTimeMillis() - 2 * 3600_000L);
        OscarOAuthDataProvider provider = providerWithRequestToken(twoHoursAgo);
        ServiceRequestTokenDao requests =
                (ServiceRequestTokenDao) ReflectionTestUtils.getField(provider, "serviceRequestTokenDao");

        assertThat(provider.getRequestTokenSecret("FAKE-request", OWNER_KEY)).isNull();
        ArgumentCaptor<ServiceRequestToken> removed = ArgumentCaptor.forClass(ServiceRequestToken.class);
        verify(requests).remove(removed.capture());
        assertThat(removed.getValue().getTokenId()).isEqualTo("FAKE-request");
    }

    private static final int OWNER_CLIENT_ID = 41;
    private static final String OWNER_KEY = "FAKE-owner-consumer";

    /** A client DAO that knows one client, {@link #OWNER_CLIENT_ID} with key {@link #OWNER_KEY}. */
    private static ServiceClientDao clientsWithOwner() {
        ServiceClientDao clients = mock(ServiceClientDao.class);
        ServiceClient owner = new ServiceClient();
        owner.setId(OWNER_CLIENT_ID);
        owner.setKey(OWNER_KEY);
        when(clients.find(Integer.valueOf(OWNER_CLIENT_ID))).thenReturn(owner);
        return clients;
    }

    private static OscarOAuthDataProvider providerWithRequestToken(java.util.Date created) {
        ServiceRequestTokenDao requests = mock(ServiceRequestTokenDao.class);
        ServiceRequestToken srt = new ServiceRequestToken();
        srt.setClientId(OWNER_CLIENT_ID);
        srt.setTokenId("FAKE-request");
        srt.setTokenSecret("FAKE-request-secret");
        srt.setDateCreated(created);
        when(requests.findByTokenId("FAKE-request")).thenReturn(srt);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requests);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientsWithOwner());
        return provider;
    }

    private static final String LIFETIME_TOKEN_KEY = "FAKE-request-token";
    private static final String LIFETIME_CONSUMER_KEY = "FAKE-consumer";

    private record IssuedToken(AccessToken token, ServiceAccessToken persisted,
                               ServiceRequestTokenDao requestTokenDao, ServiceClientDao clientDao) {
    }

    /** Runs createAccessToken for a client stored with {@code clientLifetime}, with all three DAOs mocked. */
    private static IssuedToken issueAccessToken(Integer clientLifetime) {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", accessTokenDao);

        ServiceRequestToken stored = new ServiceRequestToken();
        stored.setProviderNo("999998");
        when(requestTokenDao.findByTokenIdForUpdate(LIFETIME_TOKEN_KEY)).thenReturn(stored);
        when(requestTokenDao.deleteByTokenId(LIFETIME_TOKEN_KEY)).thenReturn(1);

        ServiceClient serviceClient = new ServiceClient();
        serviceClient.setId(7);
        serviceClient.setLifetime(clientLifetime);
        when(clientDao.findByKey(LIFETIME_CONSUMER_KEY)).thenReturn(serviceClient);

        Client client = new Client(LIFETIME_CONSUMER_KEY, "FAKE-secret", "App", "https://trusted.example");
        RequestToken requestToken = new RequestToken(client, LIFETIME_TOKEN_KEY, "FAKE-token-secret");
        requestToken.setScopes(List.of(new OAuth1Permission("read", "read")));

        AccessToken token = provider.createAccessToken(requestToken);

        ArgumentCaptor<ServiceAccessToken> persisted = ArgumentCaptor.forClass(ServiceAccessToken.class);
        verify(accessTokenDao).persist(persisted.capture());
        return new IssuedToken(token, persisted.getValue(), requestTokenDao, clientDao);
    }

    private record MintFixture(OscarOAuthDataProvider provider, RequestToken requestToken,
                               ServiceAccessTokenDao accessTokenDao) {
    }

    /**
     * A provider whose request token row is bound to stored client {@code storedId} (key {@code storedKey}),
     * presented by a client with consumer key {@link #LIFETIME_CONSUMER_KEY} and id {@code presentedId}.
     */
    private static MintFixture mintFixture(String storedKey, Integer storedId, Integer presentedId) {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", accessTokenDao);

        ServiceRequestToken stored = new ServiceRequestToken();
        stored.setProviderNo("999998");
        stored.setClientId(storedId);
        when(requestTokenDao.findByTokenIdForUpdate(LIFETIME_TOKEN_KEY)).thenReturn(stored);
        when(requestTokenDao.deleteByTokenId(LIFETIME_TOKEN_KEY)).thenReturn(1);

        ServiceClient serviceClient = new ServiceClient();
        serviceClient.setId(storedId);
        serviceClient.setKey(storedKey);
        serviceClient.setLifetime(3600);
        when(clientDao.find(storedId)).thenReturn(serviceClient);

        Client presenting = new Client(LIFETIME_CONSUMER_KEY, "FAKE-secret", "App", "https://trusted.example");
        presenting.setId(presentedId);
        RequestToken requestToken = new RequestToken(presenting, LIFETIME_TOKEN_KEY, "FAKE-token-secret");
        requestToken.setScopes(List.of(new OAuth1Permission("read", "read")));
        return new MintFixture(provider, requestToken, accessTokenDao);
    }

    /** Runs consumeNonce and returns the nonceKeyHash it stored. */
    private static String capturedKeyHash(String consumerKey, String tokenId, String nonce) {
        ServiceOAuthNonceDao nonceDao = mock(ServiceOAuthNonceDao.class);
        providerWithNonceDao(nonceDao).consumeNonce(consumerKey, tokenId, nonce, 1000L, 600L);
        ArgumentCaptor<ServiceOAuthNonce> stored = ArgumentCaptor.forClass(ServiceOAuthNonce.class);
        verify(nonceDao).persist(stored.capture());
        return stored.getValue().getNonceKeyHash();
    }

    private static OscarOAuthDataProvider providerWithNonceDao(ServiceOAuthNonceDao nonceDao) {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceOAuthNonceDao", nonceDao);
        return provider;
    }

    private static OscarOAuthDataProvider provider(ServiceAccessTokenDao accessTokenDao) {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", accessTokenDao);
        return provider;
    }

    private static ServiceAccessToken accessToken(String tokenId, String secret, String providerNo,
                                                  long issued, long lifetime) {
        ServiceAccessToken token = new ServiceAccessToken();
        token.setTokenId(tokenId);
        token.setTokenSecret(secret);
        token.setProviderNo(providerNo);
        token.setIssued(issued);
        token.setLifetime(lifetime);
        return token;
    }

    @Test
    @DisplayName("should finalize pending request token once and reject duplicate authorization with 409")
    void shouldFinalizeAuthorizationOnce_andRejectDuplicateWith409() {
        OscarOAuthDataProvider provider = providerWithCallbackDaos();
        ServiceRequestTokenDao dao = (ServiceRequestTokenDao) ReflectionTestUtils.getField(provider, "serviceRequestTokenDao");
        ServiceRequestToken pending = new ServiceRequestToken();
        pending.setTokenId("tok-once");
        when(dao.findByTokenIdForUpdate("tok-once")).thenReturn(pending);
        // Fail-closed fallback after a zero-row update: the row still exists, so it is a 409.
        when(dao.findByTokenId("tok-once")).thenReturn(pending);
        when(dao.setVerifierIfUnset(org.mockito.ArgumentMatchers.eq("tok-once"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("999")))
                .thenReturn(1)
                .thenReturn(0);

        RequestToken rt = new RequestToken(new Client("consumer", "secret", "App", "https://trusted.example"),
                "tok-once", "tok-secret");
        String verifier = provider.finalizeAuthorization(rt, "999");
        assertThat(verifier).isNotBlank();
        assertThat(rt.getVerifier()).isEqualTo(verifier);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> provider.finalizeAuthorization(rt, "999"))
                .isInstanceOf(OAuth1Exception.class)
                .satisfies(ex -> assertThat(((OAuth1Exception) ex).getHttpCode()).isEqualTo(409));

        pending.setProviderNo("999");
        pending.setVerifier(verifier);
        var later = new RequestToken(rt.getClient(), "tok-once", "tok-secret");
        assertThatThrownBy(() -> provider.finalizeAuthorization(later, "888"))
                .isInstanceOf(OAuth1Exception.class)
                .satisfies(ex -> assertThat(((OAuth1Exception) ex).getHttpCode()).isEqualTo(409));
        assertThat(pending.getProviderNo()).isEqualTo("999");
        assertThat(pending.getVerifier()).isEqualTo(verifier);
        assertThat(later.getVerifier()).isNull();
        verify(dao, never()).setVerifierIfUnset(org.mockito.ArgumentMatchers.eq("tok-once"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("888"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> provider.finalizeAuthorization(rt, "999"))
                .isInstanceOf(OAuth1Exception.class)
                .satisfies(ex -> assertThat(((OAuth1Exception) ex).getHttpCode()).isEqualTo(409));

        ServiceRequestToken pendingNoProvider = new ServiceRequestToken();
        pendingNoProvider.setTokenId("tok-blank-prov");
        pendingNoProvider.setVerifier("   ");
        when(dao.findByTokenIdForUpdate("tok-blank-prov")).thenReturn(pendingNoProvider);
        when(dao.setVerifierIfUnset(org.mockito.ArgumentMatchers.eq("tok-blank-prov"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(1);
        RequestToken rtBlankProv = new RequestToken(
                new Client("consumer", "secret", "App", "https://trusted.example"),
                "tok-blank-prov", "tok-secret");
        assertThat(provider.finalizeAuthorization(rtBlankProv, "   ")).isNotBlank();

        when(dao.findByTokenIdForUpdate("tok-missing")).thenReturn(null);
        RequestToken rtMissing = new RequestToken(
                new Client("consumer", "secret", "App", "https://trusted.example"),
                "tok-missing", "tok-secret");
        assertThatThrownBy(() -> provider.finalizeAuthorization(rtMissing))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_request_token")
                .satisfies(ex -> assertThat(((OAuth1Exception) ex).getHttpCode()).isEqualTo(400));
        assertThat(rtMissing.getVerifier()).isNull();
        verify(dao, never()).setVerifierIfUnset(
                org.mockito.ArgumentMatchers.eq("tok-missing"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());

        ServiceRequestToken vanished = new ServiceRequestToken();
        vanished.setTokenId("tok-vanished");
        // The locked read finds the row; the fail-closed fallback classification finds it gone.
        when(dao.findByTokenIdForUpdate("tok-vanished")).thenReturn(vanished);
        when(dao.findByTokenId("tok-vanished")).thenReturn(null);
        when(dao.setVerifierIfUnset(
                org.mockito.ArgumentMatchers.eq("tok-vanished"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.eq("999")))
                .thenReturn(0);
        RequestToken rtVanished = new RequestToken(
                new Client("consumer", "secret", "App", "https://trusted.example"),
                "tok-vanished", "tok-secret");
        assertThatThrownBy(() -> provider.finalizeAuthorization(rtVanished, "999"))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("invalid_request_token")
                .satisfies(ex -> assertThat(((OAuth1Exception) ex).getHttpCode()).isEqualTo(400));
        assertThat(rtVanished.getVerifier()).isNull();
    }

    private static RequestTokenRegistration registration(String registeredCallback, String requestedCallback) {
        Client client = new Client("consumer", "secret", "App", "https://trusted.example");
        client.setCallbackUri(registeredCallback);
        RequestTokenRegistration registration = new RequestTokenRegistration(client);
        registration.setCallback(requestedCallback);
        return registration;
    }

    private static OscarOAuthDataProvider providerWithCallbackDaos() {
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        when(clientDao.findByKey("consumer")).thenReturn(mock(ServiceClient.class));
        return provider;
    }

    @Test
    @DisplayName("should remove orphaned request token and return null when backing client is missing")
    void shouldRemoveOrphanedRequestTokenAndReturnNull_whenBackingClientMissing() {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestToken orphaned = new ServiceRequestToken();
        orphaned.setId(55);
        orphaned.setClientId(999);
        orphaned.setTokenId("orphan-tok");
        orphaned.setTokenSecret("orphan-sec");
        orphaned.setDateCreated(new java.util.Date());
        when(requestTokenDao.findByTokenId("orphan-tok")).thenReturn(orphaned);
        when(clientDao.find(Integer.valueOf(999))).thenReturn(null);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);

        assertThat(provider.getRequestToken("orphan-tok")).isNull();
        verify(requestTokenDao).remove(orphaned);
    }

    @Test
    @DisplayName("should remove orphaned request token and return null when clientId is null")
    void shouldRemoveOrphanedRequestTokenAndReturnNull_whenClientIdIsNull() {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestToken orphaned = new ServiceRequestToken();
        orphaned.setId(56);
        orphaned.setClientId(null);
        orphaned.setTokenId("null-client-tok");
        orphaned.setDateCreated(new java.util.Date());
        when(requestTokenDao.findByTokenId("null-client-tok")).thenReturn(orphaned);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);

        assertThat(provider.getRequestToken("null-client-tok")).isNull();
        verify(requestTokenDao).remove(orphaned);
    }

    @Test
    @DisplayName("should treat request token with null dateCreated as expired without NPE")
    void shouldTreatNullDateCreatedAsExpired_whenFetchingRequestToken() {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceRequestToken noDate = new ServiceRequestToken();
        noDate.setId(57);
        noDate.setTokenId("nodate-tok");
        noDate.setDateCreated(null);
        when(requestTokenDao.findByTokenId("nodate-tok")).thenReturn(noDate);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);

        assertThat(provider.getRequestToken("nodate-tok")).isNull();
        verify(requestTokenDao).remove(noDate);
    }

    @Test
    @DisplayName("should return request token cleanly when scopes are null")
    void shouldReturnRequestToken_whenScopesAreNull() {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestToken token = new ServiceRequestToken();
        token.setId(58);
        token.setClientId(7);
        token.setTokenId("noscope-tok");
        token.setTokenSecret("sec");
        token.setDateCreated(new java.util.Date());
        token.setScopes(null);
        ServiceClient sc = new ServiceClient();
        sc.setId(7);
        sc.setKey("ck");
        sc.setSecret("cs");
        sc.setName("App");
        sc.setUri("https://app.example/cb");
        when(requestTokenDao.findByTokenId("noscope-tok")).thenReturn(token);
        when(clientDao.find(Integer.valueOf(7))).thenReturn(sc);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);

        RequestToken rt = provider.getRequestToken("noscope-tok");
        assertThat(rt).isNotNull();
        assertThat(rt.getScopes()).isEmpty();
    }

    @Test
    @DisplayName("should parse space-separated scopes while skipping blank tokens in getRequestToken")
    void shouldParseNonBlankScopes_whenRequestTokenHasExtraSpaces() {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestToken token = new ServiceRequestToken();
        token.setId(59);
        token.setClientId(8);
        token.setTokenId("scoped-tok");
        token.setTokenSecret("sec");
        token.setDateCreated(new java.util.Date());
        token.setScopes("demographic.read  provider.read");
        ServiceClient sc = new ServiceClient();
        sc.setId(8);
        sc.setKey("ck8");
        sc.setSecret("cs8");
        sc.setName("App8");
        sc.setUri("https://app8.example/cb");
        when(requestTokenDao.findByTokenId("scoped-tok")).thenReturn(token);
        when(clientDao.find(Integer.valueOf(8))).thenReturn(sc);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);

        RequestToken rt = provider.getRequestToken("scoped-tok");
        assertThat(rt).isNotNull();
        assertThat(rt.getScopes()).extracting(OAuth1Permission::getPermission)
                .containsExactly("demographic.read", "provider.read");
    }

    @Test
    @DisplayName("should throw 401 Invalid client when client disappears before createRequestToken or createAccessToken")
    void shouldThrow401InvalidClient_whenClientRowMissingDuringTokenMint() {
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceAccessTokenDao accessTokenDao = mock(ServiceAccessTokenDao.class);
        when(clientDao.findByKey("vanished")).thenReturn(null);
        when(requestTokenDao.deleteByTokenId("req-1")).thenReturn(1);

        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceAccessTokenDao", accessTokenDao);

        Client client = new Client("vanished", "secret", "VanishedApp", "https://vanished.example/cb");
        client.setCallbackUri("oob");
        RequestTokenRegistration reg = new RequestTokenRegistration(client);
        reg.setCallback("oob");
        reg.setScopes(new String[]{"demographic.read"});

        assertThatThrownBy(() -> provider.createRequestToken(reg))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("Invalid client");

        RequestTokenRegistration nullClientReg = new RequestTokenRegistration(null);
        assertThatThrownBy(() -> provider.createRequestToken(nullClientReg))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("Invalid client");

        ServiceRequestToken stored = new ServiceRequestToken();
        stored.setProviderNo("999998");
        // createAccessToken starts with the locking read of the request token.
        when(requestTokenDao.findByTokenIdForUpdate("req-1")).thenReturn(stored);
        RequestToken rt = new RequestToken(client, "req-1", "req-sec");
        rt.setVerifier("ver-1");
        rt.setScopes(java.util.List.of(new OAuth1Permission("demographic.read", "demographic.read")));
        assertThatThrownBy(() -> provider.createAccessToken(rt))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("Invalid client");

        when(requestTokenDao.findByTokenIdForUpdate("req-missing")).thenReturn(null);
        RequestToken missingRt = new RequestToken(client, "req-missing", "req-sec");
        assertThatThrownBy(() -> provider.createAccessToken(missingRt))
                .isInstanceOf(OAuth1Exception.class)
                .hasMessage("Invalid request token");

        ServiceRequestToken blankProviderToken = new ServiceRequestToken();
        blankProviderToken.setTokenId("req-blank");
        when(requestTokenDao.findByTokenIdForUpdate("req-blank")).thenReturn(blankProviderToken);
        when(requestTokenDao.setVerifierIfUnset(org.mockito.ArgumentMatchers.eq("req-blank"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.isNull())).thenReturn(1);
        RequestToken blankRt = new RequestToken(client, "req-blank", "req-sec");
        assertThat(provider.finalizeAuthorization(blankRt, "   ")).isNotBlank();
        assertThat(provider.finalizeAuthorization(blankRt, null)).isNotBlank();
    }
}
