/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceOAuthNonceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceOAuthNonce;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.OscarRequestTokenService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1ParamParser;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuth1SignatureVerifierImplementation;
import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthInterceptor;

import jakarta.ws.rs.core.Response;

import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Drives the OAuth 1.0a three-legged handshake end to end through the real request-token service,
 * access-token resource, signature verifier, data provider and {@code /ws/services} interceptor, with
 * only the persistence layer replaced by in-memory stores.
 *
 * <p>The negative cases pin the token-secret and consumer-ownership bypass: the verifier must never pick
 * the OAuth leg from the request URI (a resource URI containing {@code /initiate} used to be signed with
 * no token secret, which also skipped the check that the access token belongs to the signing consumer),
 * a resource call must belong to an active provider, and the token exchange must answer every refusal
 * with one body after checking the signature first.
 *
 * <p>Runs in the full legacy access mode so the scope gate admits every endpoint; only authentication
 * decides the outcome.
 */
@DisplayName("OAuth 1.0a three-legged flow")
@Tag("unit")
@Tag("security")
class OAuth1ThreeLeggedFlowUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final String ORIGIN = "http://localhost";
    private static final String INITIATE_URI = "/carlos/ws/oauth/initiate";
    private static final String TOKEN_URI = "/carlos/ws/oauth/token";
    private static final String INFO_URI = "/carlos/ws/services/oauth/info";
    private static final String LOGGED_IN_INFO_KEY = new LoggedInInfo().getLoggedInInfoKey();

    private final Map<String, ServiceClient> clientsByKey = new HashMap<>();
    private final Map<Integer, ServiceClient> clientsById = new HashMap<>();
    private final Map<String, ServiceRequestToken> requestTokens = new HashMap<>();
    private final Map<String, ServiceAccessToken> accessTokens = new HashMap<>();
    private final Set<String> consumedNonces = new HashSet<>();

    private OscarOAuthDataProvider dataProvider;
    private OAuth1SignatureVerifierImplementation verifier;
    private OAuth1ParamParser parser;
    private Provider authorizingProvider;
    private OAuthInterceptor interceptor;

    private String previousEnforcement;
    private String previousLegacyAccess;

    private record TestClient(String key, String secret) {
    }

    private record Credentials(String token, String secret) {
    }

    @BeforeEach
    void setUp() {
        previousEnforcement = CarlosProperties.getInstance().getProperty(OAuthScopeEnforcement.PROPERTY, null);
        previousLegacyAccess = CarlosProperties.getInstance()
                .getProperty(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, null);
        CarlosProperties.getInstance().remove(OAuthScopeEnforcement.PROPERTY);
        CarlosProperties.getInstance().setProperty(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, "full");

        OscarOAuthDataProvider real = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(real, "serviceClientDao", clientDao());
        ReflectionTestUtils.setField(real, "serviceRequestTokenDao", requestTokenDao());
        ReflectionTestUtils.setField(real, "serviceAccessTokenDao", accessTokenDao());
        ReflectionTestUtils.setField(real, "serviceOAuthNonceDao", nonceDao());
        dataProvider = spy(real);
        verifier = new OAuth1SignatureVerifierImplementation(dataProvider);
        parser = new OAuth1ParamParser();

        authorizingProvider = new Provider();
        authorizingProvider.setProviderNo(PROVIDER_NO);
        authorizingProvider.setStatus("1");
        ProviderDao providerDao = mock(ProviderDao.class);
        when(providerDao.getProvider(PROVIDER_NO)).thenReturn(authorizingProvider);

        io.github.carlos_emr.carlos.security.AccountLivenessResolver livenessResolver =
                mock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class);
        when(livenessResolver.isProviderLive(PROVIDER_NO)).thenReturn(true);

        interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
        ReflectionTestUtils.setField(interceptor, "providerDao", providerDao);
        ReflectionTestUtils.setField(interceptor, "accountLivenessResolver", livenessResolver);
        ReflectionTestUtils.setField(interceptor, "verifier", verifier);
    }

    @AfterEach
    void restoreAccessMode() {
        restore(OAuthScopeEnforcement.PROPERTY, previousEnforcement);
        restore(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, previousLegacyAccess);
    }

    @Test
    @DisplayName("should authenticate a signed resource call after initiate, authorize and token exchange")
    void shouldAuthenticateResourceCall_afterCompleteThreeLeggedHandshake() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");

        Credentials access = grant(app);
        MockHttpServletRequest call = resourceCall(INFO_URI, app, access.token(), access.secret());

        assertThat(authenticate(call)).isNull();
        LoggedInInfo info = (LoggedInInfo) call.getAttribute(LOGGED_IN_INFO_KEY);
        assertThat(info).isNotNull();
        assertThat(info.getLoggedInProvider()).isSameAs(authorizingProvider);
    }

    @ParameterizedTest(name = "{0} signed with token secret ''{1}''")
    @CsvSource({
        "/carlos/ws/services/providerService/provider/initiate, ''",
        "/carlos/ws/services/providerService/provider/INITIATE-anything, ''",
        "/carlos/ws/services/initiate/../oauth/info, ''",
        "/carlos/ws/services/providerService/provider/initiate, not-the-token-secret"
    })
    @DisplayName("should refuse a resource call whose URI contains /initiate unless it is signed with the token secret")
    void shouldRefuseResourceCall_whenUriContainsInitiateWithoutTheTokenSecret(String uri, String signingSecret) {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        Credentials access = grant(app);

        MockHttpServletRequest call = resourceCall(uri, app, access.token(), signingSecret);

        assertRefused(call);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "/carlos/ws/services/oauth/info, true",
        "/carlos/ws/services/providerService/provider/initiate, false"
    })
    @DisplayName("should refuse a consumer presenting an access token issued to another consumer")
    void shouldRefuseResourceCall_whenConsumerPresentsAnotherConsumersToken(String uri, boolean knowsTokenSecret) {
        TestClient victim = registerClient(1, "fixture-consumer-victim", "fixture-consumer-victim-secret");
        TestClient attacker = registerClient(2, "fixture-consumer-attacker", "fixture-consumer-attacker-secret");
        Credentials victimAccess = grant(victim);

        MockHttpServletRequest call = resourceCall(uri, attacker, victimAccess.token(),
                knowsTokenSecret ? victimAccess.secret() : "");

        assertRefused(call);
    }

    @Test
    @DisplayName("should refuse a valid token once its provider is no longer active")
    void shouldRefuseResourceCall_whenAuthorizingProviderIsInactive() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        Credentials access = grant(app);
        authorizingProvider.setStatus("0");

        MockHttpServletRequest call = resourceCall(INFO_URI, app, access.token(), access.secret());

        assertRefused(call);
    }

    @Test
    @DisplayName("should keep a token working when its provider has no status, as interactive login does")
    void shouldAuthenticateResourceCall_whenAuthorizingProviderHasNoStatus() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        Credentials access = grant(app);
        // Login2Action refuses only status "0"; a provider row imported without a status still signs in, so its
        // OAuth grants must not stop working on upgrade.
        authorizingProvider.setStatus(null);

        MockHttpServletRequest call = resourceCall(INFO_URI, app, access.token(), access.secret());

        assertThat(authenticate(call)).isNull();
        assertThat(call.getAttribute(LOGGED_IN_INFO_KEY)).isInstanceOf(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should answer every refused token exchange with one body and still exchange the right request")
    void shouldAnswerIdenticalRefusal_forEveryRejectedTokenExchange() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        TestClient other = registerClient(2, "fixture-consumer-b", "fixture-consumer-b-secret");
        Credentials requestToken = initiate(app);
        String oauthVerifier = authorize(requestToken);

        Map<String, Response> refusals = new LinkedHashMap<>();
        refusals.put("wrong verifier", exchange(app, requestToken, requestToken.secret(), oauthVerifier + "x"));
        refusals.put("bad signature", exchange(new TestClient(app.key(), "wrong-consumer-secret"),
                requestToken, requestToken.secret(), oauthVerifier));
        refusals.put("unknown consumer", exchange(new TestClient("fixture-unregistered", "any-secret"),
                requestToken, requestToken.secret(), oauthVerifier));
        refusals.put("another consumer's request token", exchange(other, requestToken, requestToken.secret(),
                oauthVerifier));
        refusals.put("unknown request token", exchange(app, new Credentials("fixture-unknown", "unknown-secret"),
                "unknown-secret", oauthVerifier));

        List<Object> bodies = new ArrayList<>();
        refusals.forEach((reason, response) -> {
            assertThat(response.getStatus()).as(reason).isEqualTo(401);
            bodies.add(response.getEntity());
            response.close();
        });
        assertThat(bodies).as("refusal bodies").containsOnly(bodies.get(0));

        try (Response granted = exchange(app, requestToken, requestToken.secret(), oauthVerifier)) {
            assertThat(granted.getStatus()).isEqualTo(200);
            assertThat(formFields((String) granted.getEntity())).containsKeys("oauth_token", "oauth_token_secret");
        }
    }

    @Test
    @DisplayName("should refuse a badly signed exchange before reading the request token or its verifier")
    void shouldNotReadRequestToken_whenExchangeSignatureIsInvalid() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        Credentials requestToken = initiate(app);
        String oauthVerifier = authorize(requestToken);
        String uniform;
        try (Response wrongVerifier = exchange(app, requestToken, requestToken.secret(), oauthVerifier + "x")) {
            uniform = (String) wrongVerifier.getEntity();
        }
        org.mockito.Mockito.clearInvocations(dataProvider);

        try (Response response = exchange(new TestClient(app.key(), "wrong-consumer-secret"), requestToken,
                "wrong-token-secret", oauthVerifier + "x")) {
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getEntity()).isEqualTo(uniform);
        }
        verify(dataProvider, never()).getRequestToken(anyString());
        verify(dataProvider, never()).createAccessToken(any());
        verify(dataProvider, never()).consumeNonce(anyString(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should refuse a second exchange of a request token that was already exchanged")
    void shouldRefuseSecondExchange_whenRequestTokenAlreadyExchanged() {
        TestClient app = registerClient(1, "fixture-consumer-a", "fixture-consumer-a-secret");
        Credentials requestToken = initiate(app);
        String oauthVerifier = authorize(requestToken);
        try (Response first = exchange(app, requestToken, requestToken.secret(), oauthVerifier)) {
            assertThat(first.getStatus()).isEqualTo(200);
        }

        try (Response second = exchange(app, requestToken, requestToken.secret(), oauthVerifier)) {
            assertThat(second.getStatus()).isEqualTo(401);
        }
        assertThat(accessTokens).hasSize(1);
    }

    // ---- the three legs ----

    private Credentials grant(TestClient client) {
        Credentials requestToken = initiate(client);
        String oauthVerifier = authorize(requestToken);
        try (Response response = exchange(client, requestToken, requestToken.secret(), oauthVerifier)) {
            assertThat(response.getStatus()).as("token exchange").isEqualTo(200);
            Map<String, String> fields = formFields((String) response.getEntity());
            return new Credentials(fields.get("oauth_token"), fields.get("oauth_token_secret"));
        }
    }

    private Credentials initiate(TestClient client) {
        MockHttpServletRequest request = signed("POST", INITIATE_URI, client, null, null,
                Map.of("oauth_callback", "oob"));
        OscarRequestTokenService service = new OscarRequestTokenService(dataProvider, parser);
        ReflectionTestUtils.setField(service, "verifier", verifier);
        try (Response response = service.initiatePost(request)) {
            assertThat(response.getStatus()).as("initiate").isEqualTo(200);
            Map<String, String> fields = formFields((String) response.getEntity());
            return new Credentials(fields.get("oauth_token"), fields.get("oauth_token_secret"));
        }
    }

    /** The consent step: the provider approves the request token, which receives its verifier. */
    private String authorize(Credentials requestToken) {
        RequestToken pending = dataProvider.getRequestToken(requestToken.token());
        return dataProvider.finalizeAuthorization(pending, PROVIDER_NO);
    }

    private Response exchange(TestClient client, Credentials requestToken, String signingSecret,
                              String oauthVerifier) {
        MockHttpServletRequest request = signed("POST", TOKEN_URI, client, requestToken.token(), signingSecret,
                Map.of("oauth_verifier", oauthVerifier));
        AccessTokenResource resource = new AccessTokenResource(dataProvider, parser, verifier);
        ReflectionTestUtils.setField(resource, "req", request);
        return resource.exchange();
    }

    private MockHttpServletRequest resourceCall(String uri, TestClient client, String token, String signingSecret) {
        MockHttpServletRequest request = signed("GET", uri, client, token, signingSecret, Map.of());
        request.setPathInfo(uri.substring("/carlos/ws".length()));
        return request;
    }

    private Fault authenticate(MockHttpServletRequest request) {
        Message message = new MessageImpl();
        message.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        return catchThrowableOfType(() -> interceptor.handleMessage(message), Fault.class);
    }

    private void assertRefused(MockHttpServletRequest call) {
        Fault fault = authenticate(call);
        assertThat(fault).as("the call must be refused").isNotNull();
        assertThat(fault.getStatusCode()).isEqualTo(401);
        assertThat(call.getAttribute(LOGGED_IN_INFO_KEY)).isNull();
    }

    // ---- signing (RFC 5849 HMAC-SHA1, independent of the verifier under test) ----

    private static MockHttpServletRequest signed(String method, String uri, TestClient client, String token,
                                                 String tokenSecret, Map<String, String> extra) {
        Map<String, String> params = new TreeMap<>();
        params.put("oauth_consumer_key", client.key());
        params.put("oauth_nonce", UUID.randomUUID().toString());
        params.put("oauth_signature_method", "HMAC-SHA1");
        params.put("oauth_timestamp", Long.toString(System.currentTimeMillis() / 1000));
        params.put("oauth_version", "1.0");
        if (token != null) {
            params.put("oauth_token", token);
        }
        params.putAll(extra);
        String normalized = params.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .collect(Collectors.joining("&"));
        String base = method + "&" + enc(ORIGIN + uri) + "&" + enc(normalized);
        String key = enc(client.secret()) + "&" + enc(tokenSecret == null ? "" : tokenSecret);
        params.put("oauth_signature", hmacSha1(base, key));

        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr("192.0.2.10");
        request.addHeader("Authorization", "OAuth " + params.entrySet().stream()
                .map(e -> e.getKey() + "=\"" + enc(e.getValue()) + "\"")
                .collect(Collectors.joining(", ")));
        return request;
    }

    private static String hmacSha1(String base, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(base.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A")
                .replace("%7E", "~");
    }

    private static Map<String, String> formFields(String body) {
        Map<String, String> fields = new HashMap<>();
        for (String pair : body.split("&")) {
            String[] kv = pair.split("=", 2);
            fields.put(URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                    kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "");
        }
        return fields;
    }

    // ---- in-memory persistence ----

    private TestClient registerClient(int id, String key, String secret) {
        ServiceClient client = new ServiceClient();
        client.setId(id);
        client.setKey(key);
        client.setSecret(secret);
        client.setName(key);
        client.setUri("oob");
        client.setLifetime(3600);
        clientsByKey.put(key, client);
        clientsById.put(id, client);
        return new TestClient(key, secret);
    }

    private ServiceClientDao clientDao() {
        ServiceClientDao dao = mock(ServiceClientDao.class);
        when(dao.findByKey(anyString())).thenAnswer(call -> clientsByKey.get(call.<String>getArgument(0)));
        when(dao.find(any(Integer.class))).thenAnswer(call -> clientsById.get(call.<Integer>getArgument(0)));
        return dao;
    }

    private ServiceRequestTokenDao requestTokenDao() {
        ServiceRequestTokenDao dao = mock(ServiceRequestTokenDao.class);
        when(dao.findByTokenId(anyString())).thenAnswer(call -> requestTokens.get(call.<String>getArgument(0)));
        when(dao.findByTokenIdForUpdate(anyString())).thenAnswer(call -> requestTokens.get(call.<String>getArgument(0)));
        when(dao.deleteByTokenId(anyString()))
                .thenAnswer(call -> requestTokens.remove(call.<String>getArgument(0)) == null ? 0 : 1);
        when(dao.setVerifierIfUnset(anyString(), anyString(), any()))
                .thenAnswer(call -> {
                    String tokenId = call.getArgument(0);
                    String verifier = call.getArgument(1);
                    String providerNo = call.getArgument(2);
                    ServiceRequestToken token = requestTokens.get(tokenId);
                    if (token == null || (token.getVerifier() != null && !token.getVerifier().isBlank())) {
                        return 0;
                    }
                    token.setVerifier(verifier);
                    if (providerNo != null && !providerNo.isBlank()) {
                        token.setProviderNo(providerNo);
                    }
                    return 1;
                });
        doAnswer(call -> {
            ServiceRequestToken token = call.getArgument(0);
            requestTokens.put(token.getTokenId(), token);
            return null;
        }).when(dao).persist(any(ServiceRequestToken.class));
        doAnswer(call -> {
            ServiceRequestToken token = call.getArgument(0);
            requestTokens.put(token.getTokenId(), token);
            return null;
        }).when(dao).merge(any(ServiceRequestToken.class));
        doAnswer(call -> {
            ServiceRequestToken token = call.getArgument(0);
            requestTokens.remove(token.getTokenId());
            return null;
        }).when(dao).remove(any(ServiceRequestToken.class));
        return dao;
    }

    private ServiceAccessTokenDao accessTokenDao() {
        ServiceAccessTokenDao dao = mock(ServiceAccessTokenDao.class);
        when(dao.findByTokenId(anyString())).thenAnswer(call -> accessTokens.get(call.<String>getArgument(0)));
        doAnswer(call -> {
            ServiceAccessToken token = call.getArgument(0);
            accessTokens.put(token.getTokenId(), token);
            return null;
        }).when(dao).persist(any(ServiceAccessToken.class));
        doAnswer(call -> {
            ServiceAccessToken token = call.getArgument(0);
            accessTokens.remove(token.getTokenId());
            return null;
        }).when(dao).remove(any(ServiceAccessToken.class));
        return dao;
    }

    private ServiceOAuthNonceDao nonceDao() {
        ServiceOAuthNonceDao dao = mock(ServiceOAuthNonceDao.class);
        doAnswer(call -> {
            ServiceOAuthNonce nonce = call.getArgument(0);
            if (!consumedNonces.add(nonce.getNonceKeyHash())) {
                throw new DataIntegrityViolationException("duplicate fixture nonce");
            }
            return null;
        }).when(dao).persist(any(ServiceOAuthNonce.class));
        return dao;
    }

    private static void restore(String key, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, value);
        }
    }
}
