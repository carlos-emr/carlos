/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.io.DelegatingInputStream;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the CXF status-code propagation for OAuth 1.0a authentication failures
 * (issue #2954). Without {@code Fault.setStatusCode(...)} CXF defaults an
 * in-interceptor fault to HTTP 500, so bad credentials would appear to API callers
 * as a server error instead of a clean 400/401.
 */
@DisplayName("OAuthInterceptor auth-failure status codes")
@Tag("unit")
@Tag("security")
class OAuthInterceptorUnitTest {

    private static final String TEST_CONSUMER_KEY = "consumer-key";

    @Test
    @DisplayName("should raise fault with HTTP 400 when consumer key is missing")
    void shouldRaiseFault_withHttp400WhenConsumerKeyMissing() {
        OAuthInterceptor interceptor = new OAuthInterceptor();
        Message message = messageWith(oauthRequestWithoutCredentials());

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(400);
    }

    @Test
    @DisplayName("should raise fault with HTTP 401 when consumer is unknown")
    void shouldRaiseFault_withHttp401WhenConsumerUnknown() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient("nope")).thenReturn(null);

        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);

        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", "nope");
        request.addParameter("oauth_token", "some-token");
        Message message = messageWith(request);
        var response = new MockHttpServletResponse();
        message.put(AbstractHTTPDestination.HTTP_RESPONSE, response);
        message.setContent(DelegatingInputStream.class,
                new DelegatingInputStream(java.io.InputStream.nullInputStream()));

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(message.getContent(DelegatingInputStream.class)).isNull();
        assertThat(response.getHeader("Connection")).isEqualTo("close");
    }

    @Test
    @DisplayName("should raise fault with HTTP 401 when signature verification fails")
    void shouldRaiseFault_withHttp401WhenSignatureVerificationFails() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY)).thenReturn(mock(Client.class));
        // Verifier rejects the signature/timestamp the way it does for a real bad request.
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), any()))
                .thenThrow(new IllegalArgumentException("bad signature"));

        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
        ReflectionTestUtils.setField(interceptor, "verifier", verifier);

        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");
        Message message = messageWith(request);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("should raise fault with HTTP 401 when the signature verifies a different token than the one sent")
    void shouldRaiseFault_withHttp401WhenSignedTokenDiffersFromSentToken() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY)).thenReturn(mock(Client.class));
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), any())).thenReturn("other-token");

        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
        ReflectionTestUtils.setField(interceptor, "verifier", verifier);

        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");
        Message message = messageWith(request);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(fault.getCause()).hasMessage("invalid_signature");
        verify(dataProvider, never()).findUnexpiredAccessToken(any(), any());
    }

    @Test
    @DisplayName("should raise fault with HTTP 500 when an unexpected error occurs")
    void shouldRaiseFault_withHttp500WhenUnexpectedError() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        // A data-access style failure is a server error, not an authentication failure.
        when(dataProvider.getClient(TEST_CONSUMER_KEY))
                .thenThrow(new RuntimeException("database unavailable"));

        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);

        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");
        Message message = messageWith(request);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(500);
    }

    @Test
    @DisplayName("should raise fault with HTTP 401 when request carries no OAuth credentials")
    void shouldRaiseFault_withHttp401WhenNoOAuthCredentials() {
        OAuthInterceptor interceptor = new OAuthInterceptor();
        // No Authorization header and no oauth_consumer_key param: the request is
        // not OAuth-authenticated. The OAuth-only /ws/services surface must fail
        // closed rather than let an anonymous caller reach the handler (#2798).
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/ws/services/notes/getGroupNoteExt/94");
        Message message = messageWith(request);

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("should raise fault with HTTP 401 when no HTTP request is present")
    void shouldRaiseFault_withHttp401WhenRequestIsNull() {
        OAuthInterceptor interceptor = new OAuthInterceptor();
        // No HttpServletRequest on the message (e.g. a non-HTTP transport): the
        // request cannot be authenticated, so it must fail closed rather than NPE.
        Message message = new MessageImpl();

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("should run in the READ phase, before CXF selects a resource or reads the body")
    void shouldRunInReadPhase_beforeResourceSelection() {
        // At PRE_INVOKE an anonymous caller's body had already been read and its resource matched.
        assertThat(new OAuthInterceptor().getPhase()).isEqualTo(Phase.READ);
    }

    @Test
    @DisplayName("should refuse with HTTP 401 an access token issued to another consumer, even with a verified signature")
    void shouldRaiseFault_withHttp401WhenAccessTokenBelongsToAnotherConsumer() {
        // Defence in depth: the verifier is stubbed to accept, so only the interceptor's own
        // consumer-bound token lookup stands between this consumer and another consumer's grant.
        ServiceClientDao clients = mock(ServiceClientDao.class);
        ServiceClient caller = serviceClient(1, "caller-consumer");
        ServiceClient owner = serviceClient(2, "owner-consumer");
        when(clients.findByKey("caller-consumer")).thenReturn(caller);
        when(clients.find(Integer.valueOf(1))).thenReturn(caller);
        when(clients.find(Integer.valueOf(2))).thenReturn(owner);
        ServiceAccessTokenDao tokens = mock(ServiceAccessTokenDao.class);
        ServiceAccessToken ownersToken = new ServiceAccessToken();
        ownersToken.setClientId(2);
        ownersToken.setTokenId("owners-token");
        ownersToken.setProviderNo("999998");
        ownersToken.setIssued(System.currentTimeMillis() / 1000);
        ownersToken.setLifetime(3600);
        when(tokens.findByTokenId("owners-token")).thenReturn(ownersToken);
        OscarOAuthDataProvider dataProvider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(dataProvider, "serviceClientDao", clients);
        ReflectionTestUtils.setField(dataProvider, "serviceAccessTokenDao", tokens);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn("owners-token");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(active);
        // The fixture is sound: the same grant does resolve for the consumer it was issued to.
        assertThat(dataProvider.findUnexpiredAccessToken("owners-token", "owner-consumer")).isSameAs(ownersToken);
        OAuthInterceptor interceptor = interceptor(dataProvider, verifier, providerDao);
        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", "caller-consumer");
        request.addParameter("oauth_token", "owners-token");

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(messageWith(request)), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(fault.getCause()).hasMessage("unknown_provider");
        verifyNoInteractions(providerDao);
        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("should refuse with HTTP 401 a token whose authorizing provider is inactive")
    void shouldRaiseFault_withHttp401WhenProviderIsInactive() {
        String status = "0";
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY))
                .thenReturn(new Client(TEST_CONSUMER_KEY, "consumer-secret", "test-app", "http://localhost"));
        ServiceAccessToken token = new ServiceAccessToken();
        token.setProviderNo("999998");
        when(dataProvider.findUnexpiredAccessToken("some-token", TEST_CONSUMER_KEY)).thenReturn(token);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn("some-token");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider inactive = new Provider();
        inactive.setStatus(status);
        when(providerDao.getProvider("999998")).thenReturn(inactive);
        OAuthInterceptor interceptor = interceptor(dataProvider, verifier, providerDao);
        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(messageWith(request)), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(fault.getCause()).hasMessage("unknown_provider");
        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("should refuse with HTTP 401 when authorizing provider has no live login")
    void shouldRaiseFault_withHttp401WhenProviderIsNotLive() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY))
                .thenReturn(new Client(TEST_CONSUMER_KEY, "consumer-secret", "test-app", "http://localhost"));
        ServiceAccessToken token = new ServiceAccessToken();
        token.setProviderNo("999998");
        when(dataProvider.findUnexpiredAccessToken("some-token", TEST_CONSUMER_KEY)).thenReturn(token);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn("some-token");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(active);
        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        when(liveness.isProviderLive("999998")).thenReturn(false);

        OAuthInterceptor interceptor = interceptor(dataProvider, verifier, providerDao, liveness);
        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(messageWith(request)), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(fault.getCause()).hasMessage("unknown_provider");
        assertThat(request.getAttributeNames().hasMoreElements()).isFalse();
    }

    @Test
    @DisplayName("should raise fault with HTTP 500 when liveness lookup throws unexpected database error")
    void shouldRaiseFault_withHttp500WhenLivenessLookupThrows() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY))
                .thenReturn(new Client(TEST_CONSUMER_KEY, "consumer-secret", "test-app", "http://localhost"));
        ServiceAccessToken token = new ServiceAccessToken();
        token.setProviderNo("999998");
        when(dataProvider.findUnexpiredAccessToken("some-token", TEST_CONSUMER_KEY)).thenReturn(token);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn("some-token");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(active);
        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        when(liveness.isProviderLive("999998")).thenThrow(new RuntimeException("FAKE-db-unavailable"));

        OAuthInterceptor interceptor = interceptor(dataProvider, verifier, providerDao, liveness);
        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(messageWith(request)), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(500);
    }

    @Test
    @DisplayName("should fail closed with 401 when accountLivenessResolver is not wired")
    void shouldFailClosedWith401_whenAccountLivenessResolverIsNull() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        when(dataProvider.getClient(TEST_CONSUMER_KEY))
                .thenReturn(new Client(TEST_CONSUMER_KEY, "consumer-secret", "test-app", "http://localhost"));
        ServiceAccessToken token = new ServiceAccessToken();
        token.setProviderNo("999998");
        when(dataProvider.findUnexpiredAccessToken("some-token", TEST_CONSUMER_KEY)).thenReturn(token);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn("some-token");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(active);

        OAuthInterceptor interceptor = interceptor(dataProvider, verifier, providerDao, null);
        MockHttpServletRequest request = oauthRequestWithoutCredentials();
        request.addParameter("oauth_consumer_key", TEST_CONSUMER_KEY);
        request.addParameter("oauth_token", "some-token");

        Fault fault = catchThrowableOfType(() -> interceptor.handleMessage(messageWith(request)), Fault.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(fault.getCause()).hasMessage("unknown_provider");
    }

    private static OAuthInterceptor interceptor(OscarOAuthDataProvider dataProvider, OAuth1SignatureVerifier verifier,
                                                ProviderDao providerDao) {
        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        when(liveness.isProviderLive(any())).thenReturn(true);
        return interceptor(dataProvider, verifier, providerDao, liveness);
    }

    private static OAuthInterceptor interceptor(OscarOAuthDataProvider dataProvider, OAuth1SignatureVerifier verifier,
                                                ProviderDao providerDao, AccountLivenessResolver liveness) {
        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
        ReflectionTestUtils.setField(interceptor, "verifier", verifier);
        ReflectionTestUtils.setField(interceptor, "providerDao", providerDao);
        interceptor.setAccountLivenessResolver(liveness);
        return interceptor;
    }

    private static ServiceClient serviceClient(int id, String key) {
        ServiceClient client = new ServiceClient();
        client.setId(id);
        client.setKey(key);
        client.setSecret(key + "-secret");
        return client;
    }

    /** A request that looks like OAuth1 (has an Authorization header) but carries no usable params. */
    private static MockHttpServletRequest oauthRequestWithoutCredentials() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/rest/example");
        request.addHeader("Authorization", "OAuth realm=\"carlos\"");
        return request;
    }

    private static Message messageWith(MockHttpServletRequest request) {
        Message message = new MessageImpl();
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        return message;
    }
}
