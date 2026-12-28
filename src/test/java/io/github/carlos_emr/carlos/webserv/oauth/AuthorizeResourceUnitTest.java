/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.dao.ServiceClientDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.ServiceClient;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.login.OAuthData;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Date;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("AuthorizeResource consent nonce")
@Tag("unit")
@Tag("security")
class AuthorizeResourceUnitTest {

    @ParameterizedTest
    @CsvSource(value = {"NULL,false", "true,true", "false,false"}, nullValues = "NULL")
    @DisplayName("should tell the consent page whether the listed scopes are enforced")
    void shouldFlagScopeEnforcement_whenShowingConsent(String flag, boolean expectedEnforced) throws Exception {
        // #4419: the page says what limits the app; the restricted legacy access is the default.
        CarlosProperties props = CarlosProperties.getInstance();
        String previous = props.getProperty(OAuthScopeEnforcement.PROPERTY, null);
        try {
            if (flag == null) {
                props.remove(OAuthScopeEnforcement.PROPERTY);
            } else {
                props.setProperty(OAuthScopeEnforcement.PROPERTY, flag);
            }
            OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
            when(provider.getRequestToken("request-token")).thenReturn(requestToken("request-token"));
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
            request.setContextPath("/carlos");
            AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider);

            resource.showConsent("request-token");

            assertThat(((OAuthData) request.getAttribute("oauthData")).isScopesEnforced())
                    .isEqualTo(expectedEnforced);
        } finally {
            if (previous == null) {
                props.remove(OAuthScopeEnforcement.PROPERTY);
            } else {
                props.setProperty(OAuthScopeEnforcement.PROPERTY, previous);
            }
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,true", "restricted,true", "full,false"}, nullValues = "NULL")
    @DisplayName("should tell the consent page which legacy access applies when enforcement is off")
    void shouldFlagLegacyAccess_whenEnforcementOff(String legacyAccess, boolean expectedRestricted) throws Exception {
        CarlosProperties props = CarlosProperties.getInstance();
        String previousFlag = props.getProperty(OAuthScopeEnforcement.PROPERTY, null);
        String previousAccess = props.getProperty(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, null);
        try {
            props.setProperty(OAuthScopeEnforcement.PROPERTY, "false");
            if (legacyAccess == null) {
                props.remove(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY);
            } else {
                props.setProperty(OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, legacyAccess);
            }
            OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
            when(provider.getRequestToken("request-token")).thenReturn(requestToken("request-token"));
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
            request.setContextPath("/carlos");
            AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider);

            resource.showConsent("request-token");

            OAuthData data = (OAuthData) request.getAttribute("oauthData");
            assertThat(data.isScopesEnforced()).isFalse();
            assertThat(data.isLegacyRestricted()).isEqualTo(expectedRestricted);
        } finally {
            restore(props, OAuthScopeEnforcement.PROPERTY, previousFlag);
            restore(props, OAuthScopeEnforcement.LEGACY_ACCESS_PROPERTY, previousAccess);
        }
    }

    private static void restore(CarlosProperties props, String key, String value) {
        if (value == null) {
            props.remove(key);
        } else {
            props.setProperty(key, value);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should reject consent and approval without a token before calling the provider")
    void shouldRejectMissingToken_beforeLookup(String tokenId) throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        var response = new MockHttpServletResponse();
        resource(request, response, provider).showConsent(tokenId);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Missing oauth_token");
        assertThat(request.getSession(false)).isNull();

        var approval = resource(approveRequest(), new MockHttpServletResponse(), provider)
                .approve(tokenId, "nonce-123", "allow");
        assertThat(approval.getStatusCode().value()).isEqualTo(400);
        assertThat(approval.getBody()).isEqualTo("missing oauth_token");
        verifyNoInteractions(provider);
    }

    @Test
    @DisplayName("should render the current request's consent page without optional client or scope data")
    void shouldRenderConsentFromDispatch_whenTokenHasNoClientOrScopes() throws Exception {
        var provider = mock(OscarOAuthDataProvider.class);
        var token = new RequestToken(null, "request-token", "secret");
        token.setScopes(null);
        when(provider.getRequestToken("request-token")).thenReturn(token);
        var resource = new AuthorizeResource(provider, activeProviderDao(), activeSecurityDao());
        var request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        var response = new MockHttpServletResponse();

        RestRequestContext.bind(request, response).call(() -> {
            resource.showConsent("request-token");
            return null;
        });

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/login/3rdpartyLogin.jsp");
        OAuthData data = (OAuthData) request.getAttribute("oauthData");
        assertThat(data.getApplicationName()).isNull();
        assertThat(data.getApplicationURI()).isNull();
        assertThat(data.getPermissions()).isEmpty();
        assertThat(data.getAuthenticityToken()).isNotBlank();
    }

    @Test
    @DisplayName("should stage nonce without binding provider on GET")
    void shouldStageNonce_whenShowingConsent() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.setContextPath("/carlos");
        request.getSession().setAttribute("user", "999");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        resource.showConsent("request-token");

        OAuthData data = (OAuthData) request.getAttribute("oauthData");
        assertThat(data.getAuthenticityToken()).isNotBlank();
        assertThat(request.getSession().getAttribute("oauth.authorize.nonce.request-token"))
                .isEqualTo(data.getAuthenticityToken());
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should cap newly created anonymous consent session at 300s without shortening existing sessions")
    void shouldCapAnonymousSessionTimeout_withoutShorteningExistingSession() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        when(provider.getRequestToken("request-token")).thenReturn(requestToken("request-token"));

        MockHttpServletRequest anonRequest = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        anonRequest.setContextPath("/carlos");
        resource(anonRequest, new MockHttpServletResponse(), provider).showConsent("request-token");
        assertThat(anonRequest.getSession(false)).isNotNull();
        assertThat(anonRequest.getSession(false).getMaxInactiveInterval()).isEqualTo(300);

        MockHttpServletRequest authRequest = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        authRequest.setContextPath("/carlos");
        MockHttpSession existingSession = new MockHttpSession();
        existingSession.setMaxInactiveInterval(7200);
        existingSession.setAttribute("user", "999");
        authRequest.setSession(existingSession);
        resource(authRequest, new MockHttpServletResponse(), provider).showConsent("request-token");
        assertThat(existingSession.getMaxInactiveInterval()).isEqualTo(7200);
    }

    @Test
    @DisplayName("should mark the response as written after forwarding the consent page")
    void shouldMarkResponseWritten_whenConsentPageForwarded() throws Exception {
        // The outer servlet filters may still be buffering the forwarded page.
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken pending = requestToken("request-token");
        pending.setVerifier(" ");
        when(provider.getRequestToken("request-token")).thenReturn(pending);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthorizeResource resource = resource(request, response, provider);
        try (var dispatch = org.mockito.Mockito.mockStatic(RestServlet.class)) {
            resource.showConsent("request-token");
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/login/3rdpartyLogin.jsp");
            dispatch.verify(RestServlet::markResponseWritten);
        }
    }

    @Test
    @DisplayName("should refuse an already approved request before staging a new nonce")
    void shouldRefuseConsent_whenRequestTokenHasVerifier() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setVerifier("existing");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();

        resource(request, response, provider).showConsent("request-token");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).isEqualTo("request_token_already_authorized");
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getSession(false)).isNull();
        assertThat(token.getVerifier()).isEqualTo("existing");
    }

    @Test
    void shouldRefuseToRenderAgain_whenADifferentProviderSignsInAfterApproval() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken approved = requestToken("request-token");
        approved.setVerifier("original");
        when(provider.getRequestToken("request-token")).thenReturn(approved);
        var request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "888");
        var response = new MockHttpServletResponse();

        resource(request, response, provider).showConsent("request-token");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getAttribute("oauthData")).isNull();
        assertThat(approved.getVerifier()).isEqualTo("original");
        verify(provider, never()).finalizeAuthorization(approved, "888");
    }

    @Test
    void shouldSkipRendering_whenAnotherTabApprovesDuringPagePreparation() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken approved = requestToken("request-token");
        approved.setVerifier("other-tab");
        when(provider.getRequestToken("request-token")).thenReturn(requestToken("request-token"), approved);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();

        resource(request, response, provider).showConsent("request-token");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getSession(false)).isNull();
        assertThat(request.getAttribute("oauthData")).isNull();
    }

    @Test
    @DisplayName("should leave the servlet response alone when the request token is unknown")
    void shouldNotMarkResponseWritten_whenRequestTokenUnknown() throws Exception {
        // The 400 is an ordinary error response, which the REST servlet must finish as usual.
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthorizeResource resource = resource(request, response, provider);
        try (var dispatch = org.mockito.Mockito.mockStatic(RestServlet.class)) {
            resource.showConsent("unknown-token");
            assertThat(response.getStatus()).isEqualTo(400);
            dispatch.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should reject approve when nonce is invalid")
    void shouldRejectApprove_whenNonceInvalid() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "wrong", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("invalid_authorization_nonce");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should reject approval of an unknown token without consuming the staged nonce")
    void shouldRejectUnknownToken_beforeConsumingNonce() {
        var provider = mock(OscarOAuthDataProvider.class);
        var request = approveRequest();
        var resource = resource(request, new MockHttpServletResponse(), provider);

        var result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(400);
        assertThat(result.getBody()).isEqualTo("invalid_request_token");
        assertThat(result.getHeaders().getLocation()).isNull();
        assertThat(request.getSession().getAttribute("oauth.authorize.nonce.request-token")).isEqualTo("nonce-123");
        verify(provider).getRequestToken("request-token");
    }

    @Test
    @DisplayName("should bind provider and verifier when nonce is valid")
    void shouldBindProviderAndVerifier_whenNonceValid() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isEqualTo("oauth_verifier=verifier-123");
        assertThat(request.getSession().getAttribute("oauth.authorize.nonce.request-token")).isNull();
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should redirect to HTTPS callback when nonce is valid")
    void shouldRedirectToHttpsCallback_whenNonceValid() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("HTTPS://APP.EXAMPLE/callback");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(303);
        assertThat(result.getHeaders().getLocation())
                .hasToString("HTTPS://APP.EXAMPLE/callback?oauth_token=request-token&oauth_verifier=verifier-123");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should redirect to HTTP callback when nonce is valid")
    void shouldRedirectToHttpCallback_whenNonceValid() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("http://app.example/callback");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(303);
        assertThat(result.getHeaders().getLocation())
                .hasToString("http://app.example/callback?oauth_token=request-token&oauth_verifier=verifier-123");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should append redirect parameters with ampersand when callback already has query")
    void shouldAppendRedirectParameters_whenCallbackAlreadyHasQuery() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("https://app.example/callback?existing=1");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(303);
        assertThat(result.getHeaders().getLocation())
                .hasToString("https://app.example/callback?existing=1&oauth_token=request-token"
                        + "&oauth_verifier=verifier-123");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should append verifier before callback fragment")
    void shouldAppendVerifierBeforeCallbackFragment_whenNonceValid() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("https://app.example/callback?next=1#done");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(303);
        assertThat(result.getHeaders().getLocation())
                .hasToString("https://app.example/callback?next=1&oauth_token=request-token"
                        + "&oauth_verifier=verifier-123#done");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @ParameterizedTest
    @CsvSource({
            "?state=YWJjZA==&a=1&b=%2Ftwo%26more&a=3, ?state=YWJjZA==&a=1&b=%2Ftwo%26more&a=3&",
            "?a=1&b=2&a=3, ?a=1&b=2&a=3&",
            "?, ?",
            "'', ?"
    })
    @DisplayName("should preserve raw callback state, query order and fragment when adding OAuth parameters")
    void shouldPreserveRawCallback_whenRedirectingAfterApproval(String query, String expectedPrefix) {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request+token");
        token.setCallback("https://app.example/callback" + query + "#done%2Fhere");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        String nonce = OAuthAuthorizationSessionState.stageNonce(request.getSession(), "request+token");
        when(provider.getRequestToken("request+token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verify=&done");
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider);

        ResponseEntity<String> result = resource.approve("request+token", nonce, "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(303);
        assertThat(result.getHeaders().getLocation())
                .hasToString("https://app.example/callback" + expectedPrefix
                        + "oauth_token=request%2Btoken&oauth_verifier=verify%3D%26done#done%2Fhere");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @ParameterizedTest
    @CsvSource({
            "javascript:alert(1), invalid_callback_scheme",
            "/callback, invalid_callback_scheme",
            "htt0://app.example/callback, invalid_callback_scheme",
            "https:callback, invalid_callback",
            "http://[::1, invalid_callback"
    })
    @DisplayName("should reject invalid callback before finalizing authorization")
    void shouldRejectCallback_whenCallbackIsInvalid(String callback, String expectedEntity) {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback(callback);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(400);
        assertThat(result.getBody()).isEqualTo(expectedEntity);
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should preserve nonce when consent login rotates session")
    void shouldPreserveNonce_whenConsentLoginRotatesSession() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        resource.showConsent("request-token");
        OAuthData data = (OAuthData) request.getAttribute("oauthData");
        MockHttpSession oldSession = (MockHttpSession) request.getSession(false);
        Map<String, String> nonces = OAuthAuthorizationSessionState.snapshotNonces(oldSession);
        oldSession.invalidate();
        MockHttpSession rotatedSession = new MockHttpSession();
        rotatedSession.setAttribute("user", "999");
        rotatedSession.setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        OAuthAuthorizationSessionState.restoreNonces(rotatedSession, nonces);
        request.setSession(rotatedSession);
        request.setMethod("POST");

        ResponseEntity<String> result = resource.approve("request-token", data.getAuthenticityToken(), "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody()).isEqualTo("oauth_verifier=verifier-123");
        assertThat(rotatedSession.getAttribute("oauth.authorize.nonce.request-token")).isNull();
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should reject approve when decision denies consent")
    void shouldRejectApprove_whenDecisionDeniesConsent() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "deny");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("authorization_denied");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"1", ""})
    @DisplayName("should approve a provider whose status is anything but 0, as sign-in does")
    void shouldApprove_whenProviderStatusIsNotInactive(String status) {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider legacy = new Provider();
        legacy.setProviderNo("999");
        legacy.setStatus(status);
        when(providerDao.getProvider("999")).thenReturn(legacy);
        MockHttpServletRequest request = approveRequest();
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider, providerDao, activeSecurityDao());

        // provider.status is char(1) DEFAULT NULL: a provider with NULL status signs in, so consent
        // must not answer account_inactive for the same account.
        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        verify(provider).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when provider is inactive (status 0)")
    void shouldRefuseApprove_whenProviderIsInactive() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        ProviderDao providerDao = mock(ProviderDao.class);
        Provider inactive = new Provider();
        inactive.setProviderNo("999");
        inactive.setStatus("0");
        when(providerDao.getProvider("999")).thenReturn(inactive);
        SecurityDao securityDao = activeSecurityDao();
        MockHttpServletRequest request = approveRequest();
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider, providerDao, securityDao);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("account_inactive");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when security record was deleted")
    void shouldRefuseApprove_whenSecurityRecordDeleted() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        SecurityDao securityDao = mock(SecurityDao.class);
        when(securityDao.find(Integer.valueOf(42))).thenReturn(null);
        MockHttpServletRequest request = approveRequest();
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider, activeProviderDao(), securityDao);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("account_inactive");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when security record is expired")
    void shouldRefuseApprove_whenSecurityRecordExpired() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        Security expired = activeSecurity();
        expired.setBExpireset(1);
        expired.setDateExpiredate(new Date(0));
        SecurityDao securityDao = mock(SecurityDao.class);
        when(securityDao.find(Integer.valueOf(42))).thenReturn(expired);
        MockHttpServletRequest request = approveRequest();
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider, activeProviderDao(), securityDao);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("account_inactive");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when security record requires forced password reset")
    void shouldRefuseApprove_whenSecurityRequiresForcedPasswordReset() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        Security forcedReset = activeSecurity();
        forcedReset.setForcePasswordReset(Boolean.TRUE);
        SecurityDao securityDao = mock(SecurityDao.class);
        when(securityDao.find(Integer.valueOf(42))).thenReturn(forcedReset);
        MockHttpServletRequest request = approveRequest();
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider, activeProviderDao(), securityDao);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("account_inactive");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when session lacks UserSecurityCode attribute")
    void shouldRefuseApprove_whenSessionLacksSecurityCode() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        AuthorizeResource resource = resource(request, new MockHttpServletResponse(), provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(403);
        assertThat(result.getBody()).isEqualTo("account_inactive");
        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should refuse approve when DAOs are unwired, security code non-positive, provider missing, or security bound to another provider")
    void shouldRefuseApprove_forAdditionalInactiveAccountEdgeCases() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);

        // Unwired ProviderDao / SecurityDao fail closed
        assertThat(resource(approveRequest(), new MockHttpServletResponse(), provider, null, activeSecurityDao())
                .approve("request-token", "nonce-123", "allow").getStatusCode().value()).isEqualTo(403);
        assertThat(resource(approveRequest(), new MockHttpServletResponse(), provider, activeProviderDao(), null)
                .approve("request-token", "nonce-123", "allow").getStatusCode().value()).isEqualTo(403);

        // Non-positive security code
        MockHttpServletRequest zeroCodeReq = approveRequest();
        zeroCodeReq.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 0);
        assertThat(resource(zeroCodeReq, new MockHttpServletResponse(), provider)
                .approve("request-token", "nonce-123", "allow").getStatusCode().value()).isEqualTo(403);

        // Missing provider row
        ProviderDao missingProviderDao = mock(ProviderDao.class);
        when(missingProviderDao.getProvider("999")).thenReturn(null);
        assertThat(resource(approveRequest(), new MockHttpServletResponse(), provider, missingProviderDao, activeSecurityDao())
                .approve("request-token", "nonce-123", "allow").getStatusCode().value()).isEqualTo(403);

        // Security record rebound to a different providerNo
        Security rebound = activeSecurity();
        rebound.setProviderNo("888");
        SecurityDao reboundDao = mock(SecurityDao.class);
        when(reboundDao.find(Integer.valueOf(42))).thenReturn(rebound);
        assertThat(resource(approveRequest(), new MockHttpServletResponse(), provider, activeProviderDao(), reboundDao)
                .approve("request-token", "nonce-123", "allow").getStatusCode().value()).isEqualTo(403);

        verify(provider, never()).finalizeAuthorization(token, "999");
    }

    @Test
    @DisplayName("should allow approve for forced-reset security row when mandatory_password_reset is disabled")
    void shouldAllowApprove_whenMandatoryPasswordResetDisabled() {
        CarlosProperties props = CarlosProperties.getInstance();
        String previous = props.getProperty("mandatory_password_reset", null);
        try {
            props.setProperty("mandatory_password_reset", "false");
            OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
            RequestToken token = requestToken("request-token");
            when(provider.getRequestToken("request-token")).thenReturn(token);
            when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
            Security forcedReset = activeSecurity();
            forcedReset.setForcePasswordReset(Boolean.TRUE);
            SecurityDao securityDao = mock(SecurityDao.class);
            when(securityDao.find(Integer.valueOf(42))).thenReturn(forcedReset);
            AuthorizeResource resource = resource(approveRequest(), new MockHttpServletResponse(),
                    provider, activeProviderDao(), securityDao);

            ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

            assertThat(result.getStatusCode().value()).isEqualTo(200);
            assertThat(result.getBody()).isEqualTo("oauth_verifier=verifier-123");
        } finally {
            if (previous == null) {
                props.remove("mandatory_password_reset");
            } else {
                props.setProperty("mandatory_password_reset", previous);
            }
        }
    }

    @Test
    @DisplayName("should reject approve with 401 before reading tokens when session is unauthenticated")
    void shouldRejectApprove_whenSessionIsUnauthenticated() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> noSessionResult = resource.approve("request-token", "nonce-123", "allow");

        assertThat(noSessionResult.getStatusCode().value()).isEqualTo(401);
        assertThat(noSessionResult.getBody()).isEqualTo("login_required");
        assertThat(request.getSession(false)).isNull();
        verify(provider, never()).getRequestToken("request-token");

        request.getSession().setAttribute("user", "   ");
        ResponseEntity<String> blankUserResult = resource.approve("request-token", "nonce-123", "allow");
        assertThat(blankUserResult.getStatusCode().value()).isEqualTo(401);
        assertThat(blankUserResult.getBody()).isEqualTo("login_required");
        verify(provider, never()).getRequestToken("request-token");
    }

    @Test
    @DisplayName("should allow only one concurrent caller to consume a staged authorization nonce")
    void shouldConsumeNonceAtomically_whenSubmittedConcurrently() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String nonce = OAuthAuthorizationSessionState.stageNonce(session, "race-token");

        int threads = 8;
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger successes = new java.util.concurrent.atomic.AtomicInteger();
        java.util.List<Thread> workers = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Thread t = new Thread(() -> {
                ready.countDown();
                try {
                    start.await();
                    if (OAuthAuthorizationSessionState.consumeNonce(session, "race-token", nonce)) {
                        successes.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            workers.add(t);
            t.start();
        }
        ready.await();
        start.countDown();
        for (Thread t : workers) {
            t.join(5_000L);
        }

        assertThat(successes.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should reject approve with 409 when request token already has a verifier or finalization conflicts")
    void shouldRejectApproveWith409_whenRequestTokenAlreadyAuthorized() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken alreadyFinalized = requestToken("req-done");
        alreadyFinalized.setVerifier("existing-verifier");
        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        req1.getSession().setAttribute("user", "999");
        req1.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        String nonce1 = OAuthAuthorizationSessionState.stageNonce(req1.getSession(), "req-done");
        when(provider.getRequestToken("req-done")).thenReturn(alreadyFinalized);

        ResponseEntity<String> res1 = resource(req1, new MockHttpServletResponse(), provider)
                .approve("req-done", nonce1, "allow");
        assertThat(res1.getStatusCode().value()).isEqualTo(409);
        assertThat(res1.getBody()).isEqualTo("request_token_already_authorized");
        assertThat(req1.getSession().getAttribute("oauth.authorize.nonce.req-done")).isEqualTo(nonce1);
        verify(provider, never()).finalizeAuthorization(alreadyFinalized, "999");

        RequestToken racing = requestToken("req-race");
        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        req2.getSession().setAttribute("user", "999");
        req2.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        String nonce2 = OAuthAuthorizationSessionState.stageNonce(req2.getSession(), "req-race");
        when(provider.getRequestToken("req-race")).thenReturn(racing);
        when(provider.finalizeAuthorization(racing, "999"))
                .thenThrow(new OAuth1Exception(409, "request_token_already_authorized"));

        ResponseEntity<String> res2 = resource(req2, new MockHttpServletResponse(), provider)
                .approve("req-race", nonce2, "allow");
        assertThat(res2.getStatusCode().value()).isEqualTo(409);
        assertThat(res2.getBody()).isEqualTo("request_token_already_authorized");

        RequestToken blankVerifier = requestToken("req-blank");
        blankVerifier.setVerifier("   ");
        MockHttpServletRequest req3 = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        req3.getSession().setAttribute("user", "999");
        req3.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        String nonce3 = OAuthAuthorizationSessionState.stageNonce(req3.getSession(), "req-blank");
        when(provider.getRequestToken("req-blank")).thenReturn(blankVerifier);
        when(provider.finalizeAuthorization(blankVerifier, "999")).thenReturn("fresh-verifier");

        ResponseEntity<String> res3 = resource(req3, new MockHttpServletResponse(), provider)
                .approve("req-blank", nonce3, "allow");
        assertThat(res3.getStatusCode().value()).isEqualTo(200);
        assertThat(res3.getBody()).isEqualTo("oauth_verifier=fresh-verifier");
    }

    @Test
    @DisplayName("should scope form-action CSP to exact registered callback origin on consent page")
    void shouldScopeFormActionCsp_whenShowingConsentForWebCallback() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("http://127.0.0.1:41234/callback?fixture=demo&k=1");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        resource.showConsent("request-token");

        assertThat(response.getHeader("Content-Security-Policy"))
                .isEqualTo("frame-ancestors 'self'; base-uri 'self'; object-src 'none'; "
                        + "form-action 'self' http://127.0.0.1:41234");
    }

    @Test
    @DisplayName("should keep strict default form-action when showing consent for OOB callback")
    void shouldKeepDefaultFormAction_whenShowingConsentForOobCallback() throws Exception {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("oob");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws/oauth/authorize");
        request.setContextPath("/carlos");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        AuthorizeResource resource = resource(request, response, provider);

        resource.showConsent("request-token");

        assertThat(response.getHeader("Content-Security-Policy")).isNull();
    }

    @Test
    @DisplayName("should format exact origin without default ports or paths and reject unsafe callbacks")
    void shouldFormatExactOrigin_forCallbackOriginForCsp() {
        assertThat(AuthorizeResource.callbackOriginForCsp("HTTPS://Partner.Example:443/cb?x=1"))
                .isEqualTo("https://partner.example");
        assertThat(AuthorizeResource.callbackOriginForCsp("https://Partner.Example:443/cb?x=1"))
                .isEqualTo("https://partner.example");
        assertThat(AuthorizeResource.callbackOriginForCsp("http://partner.example:80/cb"))
                .isEqualTo("http://partner.example");
        assertThat(AuthorizeResource.callbackOriginForCsp("https://partner.example:8443/cb?a=b#frag"))
                .isEqualTo("https://partner.example:8443");
        assertThat(AuthorizeResource.callbackOriginForCsp("http://partner.example:8080/cb"))
                .isEqualTo("http://partner.example:8080");
        assertThat(AuthorizeResource.callbackOriginForCsp("https://partner.example:80/cb"))
                .isEqualTo("https://partner.example:80");
        assertThat(AuthorizeResource.callbackOriginForCsp("https://Partner.Example/cb"))
                .isEqualTo("https://partner.example");
        assertThat(AuthorizeResource.callbackOriginForCsp("https:///cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("http://[::1]:8080/cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("https://partner.example:0/cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("https://partner.example:65536/cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("https://partner.example:99999/cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("oob")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp(null)).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("ftp://partner.example/cb")).isNull();
        assertThat(AuthorizeResource.callbackOriginForCsp("not a valid uri")).isNull();
    }

    @Test
    @DisplayName("should return a same-origin no-store meta-refresh completion page for IPv6 literal callbacks")
    void shouldReturnSameOriginMetaRefreshPage_whenCallbackUsesIpv6Literal() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = requestToken("request-token");
        token.setCallback("http://[::1]:8080/cb?mode=test");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier-123");
        AuthorizeResource resource = resource(request, response, provider);

        ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
        assertThat(result.getHeaders().getContentType().toString()).isEqualTo("text/html;charset=UTF-8");
        assertThat(result.getBody())
                .contains("<meta name=\"referrer\" content=\"no-referrer\">")
                .contains("<meta http-equiv=\"refresh\" content=\"0; url=http://[::1]:8080/cb?mode=test&amp;oauth_token=request-token&amp;oauth_verifier=verifier-123\">")
                .contains("<a href=\"http://[::1]:8080/cb?mode=test&amp;oauth_token=request-token&amp;oauth_verifier=verifier-123\" rel=\"noopener noreferrer\">");
        verify(provider).finalizeAuthorization(token, "999");
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "empty", "missingInfo", "missingSecurity", "missingId",
            "unavailable", "rejected", "verified"})
    void shouldRequireIndependentProof_forDirectOneIdConsent(String scenario) {
        var request = approveRequest();
        var session = request.getSession();
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "fixture");
        if (!scenario.equals("absent")) {
            request.setParameter("localPassword", scenario.equals("empty") ? "" : "fixture");
        }
        if (!scenario.equals("missingInfo")) {
            var info = new LoggedInInfo();
            if (!scenario.equals("missingSecurity")) {
                info.setLoggedInSecurity(scenario.equals("missingId") ? new Security() : activeSecurity());
            }
            LoggedInInfo.setLoggedInInfoIntoSession(session, info);
        }
        var provider = mock(OscarOAuthDataProvider.class);
        var token = requestToken("request-token");
        when(provider.getRequestToken("request-token")).thenReturn(token);
        when(provider.finalizeAuthorization(token, "999")).thenReturn("verifier");
        var account = activeSecurity();
        account.setPassword("fixture-hash");
        var accounts = mock(SecurityDao.class);
        when(accounts.find(Integer.valueOf(42))).thenReturn(account);
        when(accounts.find(42)).thenReturn(account);
        var resource = resource(request, new MockHttpServletResponse(), provider, activeProviderDao(), accounts);
        var verifier = mock(SecurityManager.class);
        when(verifier.matchesPassword("fixture", account.getPassword())).thenReturn(scenario.equals("verified"));
        try (var spring = org.mockito.Mockito.mockStatic(SpringUtils.class)) {
            if (scenario.equals("unavailable")) {
                spring.when(() -> SpringUtils.getBean(SecurityManager.class)).thenThrow(new IllegalStateException());
            } else {
                spring.when(() -> SpringUtils.getBean(SecurityManager.class)).thenReturn(verifier);
            }
            ResponseEntity<String> result = resource.approve("request-token", "nonce-123", "allow");
            if (scenario.equals("verified")) {
                assertThat(result.getStatusCode().value()).isEqualTo(200);
                verify(provider).finalizeAuthorization(token, "999");
            } else {
                assertThat(result.getStatusCode().value()).isEqualTo(403);
                assertThat(result.getBody()).isEqualTo("local_credential_proof_required");
                verify(provider, never()).finalizeAuthorization(token, "999");
            }
        }
    }

    private static MockHttpServletRequest approveRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        request.getSession().setAttribute("oauth.authorize.nonce.request-token", "nonce-123");
        return request;
    }

    private static ProviderDao activeProviderDao() {
        ProviderDao dao = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setProviderNo("999");
        active.setStatus("1");
        when(dao.getProvider("999")).thenReturn(active);
        return dao;
    }

    private static Security activeSecurity() {
        Security security = new Security();
        security.setId(42);
        security.setProviderNo("999");
        security.setBExpireset(0);
        security.setForcePasswordReset(Boolean.FALSE);
        return security;
    }

    private static SecurityDao activeSecurityDao() {
        SecurityDao dao = mock(SecurityDao.class);
        when(dao.find(Integer.valueOf(42))).thenReturn(activeSecurity());
        return dao;
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://partner.example/callback", "oob"})
    @DisplayName("should return 400 invalid_request_token for callback and OOB flows when token vanishes before finalization")
    void shouldReturnInvalidRequestToken_whenTokenDisappearsBeforeFinalization(String callback) {
        ServiceRequestTokenDao requestTokenDao = mock(ServiceRequestTokenDao.class);
        ServiceClientDao clientDao = mock(ServiceClientDao.class);
        OscarOAuthDataProvider provider = new OscarOAuthDataProvider();
        ReflectionTestUtils.setField(provider, "serviceRequestTokenDao", requestTokenDao);
        ReflectionTestUtils.setField(provider, "serviceClientDao", clientDao);

        ServiceClient client = new ServiceClient();
        client.setId(7);
        client.setKey("consumer-key");
        client.setSecret("consumer-secret");
        client.setName("Partner App");
        client.setUri(callback);

        ServiceRequestToken stored = new ServiceRequestToken();
        stored.setTokenId("vanishing-token");
        stored.setTokenSecret("token-secret");
        stored.setClientId(7);
        stored.setCallback(callback);
        stored.setScopes("read");
        stored.setDateCreated(new Date());

        when(clientDao.find(Integer.valueOf(7))).thenReturn(client);
        // approve() -> getRequestToken() finds the token; the locked read in finalizeAuthorization()
        // finds it consumed or expired by a concurrent request.
        when(requestTokenDao.findByTokenId("vanishing-token")).thenReturn(stored);
        when(requestTokenDao.findByTokenIdForUpdate("vanishing-token")).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        request.getSession().setAttribute("user", "999");
        request.getSession().setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        String nonce = OAuthAuthorizationSessionState.stageNonce(request.getSession(), "vanishing-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseEntity<String> result = resource(request, response, provider)
                .approve("vanishing-token", nonce, "allow");

        assertThat(result.getStatusCode().value()).isEqualTo(400);
        assertThat(result.getBody()).isEqualTo("invalid_request_token");
        assertThat(result.getHeaders().getLocation()).isNull();
        verify(requestTokenDao, never()).setVerifierIfUnset(
                org.mockito.ArgumentMatchers.eq("vanishing-token"),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    private static AuthorizeResource resource(MockHttpServletRequest request,
                                              MockHttpServletResponse response,
                                              OscarOAuthDataProvider provider) {
        return resource(request, response, provider, activeProviderDao(), activeSecurityDao());
    }

    private static AuthorizeResource resource(MockHttpServletRequest request,
                                              MockHttpServletResponse response,
                                              OscarOAuthDataProvider provider,
                                              ProviderDao providerDao,
                                              SecurityDao securityDao) {
        AuthorizeResource resource = new AuthorizeResource(provider, providerDao, securityDao);
        ReflectionTestUtils.setField(resource, "request", request);
        ReflectionTestUtils.setField(resource, "response", response);
        return resource;
    }

    private static RequestToken requestToken(String tokenId) {
        RequestToken token = new RequestToken(new Client("consumer", "secret", "App", "https://app.example"),
                tokenId, "secret");
        token.setCallback("oob");
        return token;
    }
}
