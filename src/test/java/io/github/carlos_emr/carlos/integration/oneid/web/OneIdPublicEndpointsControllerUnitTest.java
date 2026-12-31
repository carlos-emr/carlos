/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLaunchNonceValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for public Ontario ONE ID endpoints: {@link OneIdJwksController},
 * {@link OneIdLoginController}, {@link OneIdCallbackController}, {@link OneIdCallbackContinueController},
 * and {@link OneIdLogoutReturnController}.
 *
 * <p>Verifies HTTP method restrictions, off-state responses, rate-limit HTTP 429 + Retry-After
 * handling, stateless CSRF origin/Fetch-Metadata/HMAC launch validation, and active-profile gating.</p>
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("Ontario ONE ID public endpoints")
class OneIdPublicEndpointsControllerUnitTest {

    private static final String DEPLOYMENT = "fake-deployment-pub";
    private static final Instant NOW = Instant.parse("2026-12-27T18:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static OneIdKeyring sampleKeyring() {
        byte[] k1 = new byte[32];
        for (int i = 0; i < k1.length; i++) {
            k1[i] = (byte) (i + 11);
        }
        return new OneIdKeyring(1, Map.of(1, k1));
    }

    private static void login(OneIdActionScenario page, OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService flow, OneIdKeyring keyring, OneIdDeploymentTrustRoots roots)
            throws Exception {
        page.send(OneIdLoginController.class, () -> new OneIdLoginController(availability, providerOf(flow),
                providerOf(new OneIdLaunchNonceValidator(keyring, FIXED_CLOCK)), providerOf(roots)), "/oneId/login");
    }

    private static void jwks(OneIdActionScenario page, OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader loader, OneIdKeystoreAccess keys, OneIdRateLimiter limiter) throws Exception {
        page.send(OneIdJwksController.class, () -> new OneIdJwksController(availability, providerOf(loader),
                providerOf(keys), providerOf(limiter)), "/oneId/jwks");
    }

    private static void callback(OneIdActionScenario page, OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService flow, String address) throws Exception {
        page.send(OneIdCallbackController.class,
                () -> new OneIdCallbackController(availability, providerOf(flow)), address);
    }

    /** @return the page that is shown, or {@code null} */
    private static String logoutReturn(OneIdActionScenario page, OneIdFeatureAvailability availability,
            OneIdLogoutService endings, OneIdProfileRuntimeLoader loader) throws Exception {
        return page.send(OneIdLogoutController.class, () -> new OneIdLogoutController(availability,
                providerOf(endings), providerOf(loader)), "/oneId/logoutReturn");
    }

    // ---- OneIdJwksController ----

    @Test
    @DisplayName("should enforce method, region, rate limit, and cached JWKS serving on /oneId/jwks")
    void shouldServeCachedJwksAndEnforceGuards_onJwksEndpoint() throws Exception {
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        OneIdKeystoreAccess ksAccess = mock(OneIdKeystoreAccess.class);
        OneIdRateLimiter limiter = mock(OneIdRateLimiter.class);

        try (OneIdActionScenario post = new OneIdActionScenario("POST")) {
            jwks(post, OneIdActionScenario.ontario(), loader, ksAccess, limiter);
            assertThat(post.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(post.response.getHeader("Allow")).isEqualTo("GET, HEAD");
        }

        try (OneIdActionScenario bc = new OneIdActionScenario("GET")) {
            jwks(bc, OneIdActionScenario.notOntario(), loader, ksAccess, limiter);
            assertThat(bc.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(limiter, loader, ksAccess);
        }

        when(limiter.tryAcquirePerMinute(eq("jwks"), anyString(), eq(OneIdRateLimiter.JWKS_PER_IP_PER_MINUTE)))
                .thenReturn(false);
        try (OneIdActionScenario throttled = new OneIdActionScenario("GET")) {
            jwks(throttled, OneIdActionScenario.ontario(), loader, ksAccess, limiter);
            assertThat(throttled.response.getStatus()).isEqualTo(429);
            assertThat(throttled.response.getHeader("Retry-After")).isEqualTo("60");
            verifyNoInteractions(loader, ksAccess);
        }

        when(limiter.tryAcquirePerMinute(eq("jwks"), anyString(), anyInt())).thenReturn(true);
        when(ksAccess.getOrLoadPublishedJwksJson(loader)).thenReturn(Optional.empty());
        try (OneIdActionScenario disabled = new OneIdActionScenario("GET")) {
            jwks(disabled, OneIdActionScenario.ontario(), loader, ksAccess, limiter);
            assertThat(disabled.response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }

        when(ksAccess.getOrLoadPublishedJwksJson(loader)).thenReturn(Optional.of("{\"keys\":[]}"));
        try (OneIdActionScenario getOk = new OneIdActionScenario("GET")) {
            jwks(getOk, OneIdActionScenario.ontario(), loader, ksAccess, limiter);
            assertThat(getOk.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(getOk.response.getContentType()).isEqualTo("application/jwk-set+json; charset=UTF-8");
            assertThat(getOk.response.getHeader("Cache-Control")).isEqualTo("public, max-age=300");
            assertThat(getOk.response.getContentAsString()).isEqualTo("{\"keys\":[]}");
            assertThat(getOk.request.getSession(false)).isNull();
        }

        try (OneIdActionScenario headOk = new OneIdActionScenario("HEAD")) {
            jwks(headOk, OneIdActionScenario.ontario(), loader, ksAccess, limiter);
            assertThat(headOk.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(headOk.response.getContentAsString()).isEmpty();
        }
    }

    // ---- OneIdLoginController ----

    @ParameterizedTest
    @CsvSource({"same-origin,false,303", "same-origin,true,403", "cross-site,false,403",
            "same-site,false,403", "none,false,403", ",false,403"})
    void shouldOfferRetryOnlyForExpiredSameOriginForm_whenLoginPagePredatesUpgrade(
            String from, boolean liveSession, int expected) throws Exception {
        OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);
        try (OneIdActionScenario page = new OneIdActionScenario("POST")) {
            if (from != null) page.request.addHeader("Sec-Fetch-Site", from);
            if (liveSession) page.request.getSession(true);
            page.request.setParameter("CSRF-TOKEN", "FAKE-OLD-SESSION-TOKEN");
            login(page, OneIdActionScenario.ontario(), flow, sampleKeyring(), mock(OneIdDeploymentTrustRoots.class));
            assertThat(page.response.getStatus()).isEqualTo(expected);
            assertThat(page.response.getHeader("Location"))
                    .isEqualTo(expected == 303 ? "/carlos/index?login=oneIdExpired" : null);
            assertThat(page.request.getSession(false) != null).isEqualTo(liveSession);
            verifyNoInteractions(flow);
        }
    }

    @Test
    @DisplayName("should enforce POST, Ontario, session state, origin/Fetch-Metadata, and stateless HMAC launch token on /oneId/login")
    void shouldValidateStatelessLaunchGuards_onLoginEndpoint() throws Exception {
        OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        OneIdKeyring keyring = sampleKeyring();
        String validToken = keyring.mintLaunchNonce(DEPLOYMENT, NOW);

        try (OneIdActionScenario get = new OneIdActionScenario("GET")) {
            login(get, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(get.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        try (OneIdActionScenario bc = new OneIdActionScenario("POST")) {
            login(bc, OneIdActionScenario.notOntario(), flow, keyring, roots);
            assertThat(bc.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }

        try (OneIdActionScenario signedIn = new OneIdActionScenario("POST")) {
            signedIn.request.getSession(true).setAttribute("user", "999998");
            login(signedIn, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(signedIn.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(signedIn.response.getHeader("Location")).contains("ALREADY_AUTHENTICATED");
        }

        // Cross-site Fetch Metadata rejected with 403
        try (OneIdActionScenario crossSite = new OneIdActionScenario("POST")) {
            crossSite.request.setScheme("https");
            crossSite.request.setServerName("emr.example.org");
            crossSite.request.setServerPort(443);
            crossSite.request.addHeader("Sec-Fetch-Site", "cross-site");
            crossSite.request.addHeader("Origin", "https://emr.example.org");
            crossSite.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);

            login(crossSite, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(crossSite.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            verifyNoInteractions(flow);
        }

        // Missing origin and Fetch Metadata rejected with 403
        try (OneIdActionScenario missingOrigin = new OneIdActionScenario("POST")) {
            missingOrigin.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(missingOrigin, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(missingOrigin.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        // Bad origin host rejected with 403
        try (OneIdActionScenario badOrigin = new OneIdActionScenario("POST")) {
            badOrigin.request.setScheme("https");
            badOrigin.request.setServerName("emr.example.org");
            badOrigin.request.setServerPort(443);
            badOrigin.request.addHeader("Origin", "https://evil.example.org");
            badOrigin.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(badOrigin, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(badOrigin.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        // Tampered / missing launch nonce rejected with 403
        try (OneIdActionScenario badNonce = new OneIdActionScenario("POST")) {
            badNonce.request.setScheme("https");
            badNonce.request.setServerName("emr.example.org");
            badNonce.request.setServerPort(443);
            badNonce.request.addHeader("Sec-Fetch-Site", "same-origin");
            badNonce.request.addHeader("Origin", "https://emr.example.org");
            badNonce.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, "1.123.deadbeef.bad");
            login(badNonce, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(badNonce.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        // Valid same-origin Referer + valid HMAC nonce -> launches and handles 429 / 503 / redirect outcomes
        when(flow.launchAuthorization(any(), any(), eq(OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN),
                eq(null), eq(null), eq(OneIdReturnDestination.ONEID_DIRECT_CHALLENGE), eq(null), anyString()))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(false, null, "RATE_LIMITED", "ONEID-REF1"))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(false, null, "DIRECT_LOGIN_DISABLED", null))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(false, null, "OTHER_ERROR", "ONEID-REF2"))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(true, "https://oneid.example.invalid/auth", null, null));

        try (OneIdActionScenario rateLimited = new OneIdActionScenario("POST")) {
            rateLimited.request.setScheme("https");
            rateLimited.request.setServerName("emr.example.org");
            rateLimited.request.setServerPort(443);
            rateLimited.request.addHeader("Referer", "https://emr.example.org/carlos/index");
            rateLimited.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(rateLimited, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(rateLimited.response.getStatus()).isEqualTo(429);
            assertThat(rateLimited.response.getHeader("Retry-After")).isEqualTo("60");
        }

        try (OneIdActionScenario disabled = new OneIdActionScenario("POST")) {
            disabled.request.setScheme("https");
            disabled.request.setServerName("emr.example.org");
            disabled.request.setServerPort(443);
            disabled.request.addHeader("Sec-Fetch-Site", "same-origin");
            disabled.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(disabled, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(disabled.response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }

        try (OneIdActionScenario otherErr = new OneIdActionScenario("POST")) {
            otherErr.request.setScheme("https");
            otherErr.request.setServerName("emr.example.org");
            otherErr.request.setServerPort(443);
            otherErr.request.addHeader("Origin", "https://emr.example.org:443");
            otherErr.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(otherErr, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(otherErr.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(otherErr.response.getHeader("Location")).contains("reason=OTHER_ERROR");
        }

        try (OneIdActionScenario launched = new OneIdActionScenario("POST")) {
            launched.request.setScheme("https");
            launched.request.setServerName("emr.example.org");
            launched.request.setServerPort(443);
            launched.request.addHeader("Sec-Fetch-Site", "same-origin");
            launched.request.addHeader("Origin", "https://emr.example.org");
            launched.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(launched, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(launched.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(launched.response.getContentAsString()).contains("https://oneid.example.invalid/auth");
            assertThat(launched.request.getSession(false)).isNull();
        }

        // Behind Referrer-Policy: no-referrer, real browsers send Origin: null with Sec-Fetch-Site: same-origin
        when(flow.launchAuthorization(any(), any(), eq(OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN),
                eq(null), eq(null), eq(OneIdReturnDestination.ONEID_DIRECT_CHALLENGE), eq(null), anyString()))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(true, "https://oneid.example.invalid/auth", null, null));
        try (OneIdActionScenario nullOriginSameSite = new OneIdActionScenario("POST")) {
            nullOriginSameSite.request.setScheme("https");
            nullOriginSameSite.request.setServerName("emr.example.org");
            nullOriginSameSite.request.setServerPort(443);
            nullOriginSameSite.request.addHeader("Sec-Fetch-Site", "same-origin");
            nullOriginSameSite.request.addHeader("Origin", "null");
            nullOriginSameSite.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(nullOriginSameSite, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(nullOriginSameSite.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }

        // Origin: null without Sec-Fetch-Site: same-origin must be refused with 403
        try (OneIdActionScenario nullOriginUntrusted = new OneIdActionScenario("POST")) {
            nullOriginUntrusted.request.setScheme("https");
            nullOriginUntrusted.request.setServerName("emr.example.org");
            nullOriginUntrusted.request.setServerPort(443);
            nullOriginUntrusted.request.addHeader("Origin", "null");
            nullOriginUntrusted.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, validToken);
            login(nullOriginUntrusted, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(nullOriginUntrusted.response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        // Expired validly-signed launch nonce on a same-origin login page redirects cleanly to /index?login=oneIdExpired
        String expiredToken = keyring.mintLaunchNonce(
                DEPLOYMENT, FIXED_CLOCK.instant().minus(OneIdLoginPageBootstrap.LAUNCH_TOKEN_TTL).minusSeconds(10));
        try (OneIdActionScenario expiredPage = new OneIdActionScenario("POST")) {
            expiredPage.request.setContextPath("/carlos");
            expiredPage.request.setScheme("https");
            expiredPage.request.setServerName("emr.example.org");
            expiredPage.request.setServerPort(443);
            expiredPage.request.addHeader("Sec-Fetch-Site", "same-origin");
            expiredPage.request.addHeader("Origin", "null");
            expiredPage.request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, expiredToken);
            login(expiredPage, OneIdActionScenario.ontario(), flow, keyring, roots);
            assertThat(expiredPage.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(expiredPage.response.getHeader("Location")).isEqualTo("/carlos/index?login=oneIdExpired");
            assertThat(expiredPage.request.getSession(false)).isNull();
        }
    }

    // ---- OneIdCallbackController ----

    @Test
    @DisplayName("should enforce method, region, 503, 429, and 303 redirect on /oneId/callback")
    void shouldHandleCallbackOutcomes_onCallbackEndpoint() throws Exception {
        OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);

        try (OneIdActionScenario put = new OneIdActionScenario("PUT")) {
            callback(put, OneIdActionScenario.ontario(), flow, "/oneId/callback");
            assertThat(put.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        try (OneIdActionScenario bc = new OneIdActionScenario("GET")) {
            callback(bc, OneIdActionScenario.notOntario(), flow, "/oneId/callback");
            assertThat(bc.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }

        when(flow.handleCallback(any(), any(), anyString()))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(false, "/carlos/oneId/status?code=ONEID_UNAVAILABLE", "ONEID_UNAVAILABLE", null))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(false, "/carlos/oneId/status?code=RATE_LIMITED", "RATE_LIMITED", "ONEID-R"))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(true, "/carlos/oneId/callbackContinue?ct=abc", null, null));

        try (OneIdActionScenario unavail = new OneIdActionScenario("GET")) {
            callback(unavail, OneIdActionScenario.ontario(), flow, "/oneId/callback");
            assertThat(unavail.response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }

        try (OneIdActionScenario throttled = new OneIdActionScenario("POST")) {
            callback(throttled, OneIdActionScenario.ontario(), flow, "/oneId/callback");
            assertThat(throttled.response.getStatus()).isEqualTo(429);
            assertThat(throttled.response.getHeader("Retry-After")).isEqualTo("60");
        }

        try (OneIdActionScenario ok = new OneIdActionScenario("POST")) {
            callback(ok, OneIdActionScenario.ontario(), flow, "/oneId/callback");
            assertThat(ok.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(ok.response.getHeader("Location")).isEqualTo("/carlos/oneId/callbackContinue?ct=abc");
        }
    }

    @Test
    @DisplayName("should enforce GET, region, 503, 429, and continuation token passing on /oneId/callbackContinue")
    void shouldHandleContinuationOutcomes_onCallbackContinueEndpoint() throws Exception {
        OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);

        try (OneIdActionScenario post = new OneIdActionScenario("POST")) {
            callback(post, OneIdActionScenario.ontario(), flow, "/oneId/callbackContinue");
            assertThat(post.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        try (OneIdActionScenario bc = new OneIdActionScenario("GET")) {
            callback(bc, OneIdActionScenario.notOntario(), flow, "/oneId/callbackContinue");
            assertThat(bc.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }

        when(flow.handleFormPostContinuation(any(), any(), eq("tok-throttled"), anyString()))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(false, "/carlos/oneId/status?code=RATE_LIMITED", "RATE_LIMITED", "ONEID-R"));
        try (OneIdActionScenario throttled = new OneIdActionScenario("GET")) {
            throttled.request.setParameter("ct", "tok-throttled");
            callback(throttled, OneIdActionScenario.ontario(), flow, "/oneId/callbackContinue");
            assertThat(throttled.response.getStatus()).isEqualTo(429);
            assertThat(throttled.response.getHeader("Retry-After")).isEqualTo("60");
        }

        when(flow.handleFormPostContinuation(any(), any(), eq("tok-from-query"), anyString()))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(false, "/carlos/oneId/status?code=ONEID_UNAVAILABLE", "ONEID_UNAVAILABLE", null))
                .thenReturn(new OneIdAuthorizationFlowService.CallbackOutcome(true, "/carlos/provider/oneIdAccount", null, null));

        try (OneIdActionScenario unavail = new OneIdActionScenario("GET")) {
            unavail.request.setParameter("ct", "tok-from-query");
            callback(unavail, OneIdActionScenario.ontario(), flow, "/oneId/callbackContinue");
            assertThat(unavail.response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }

        try (OneIdActionScenario ok = new OneIdActionScenario("GET")) {
            ok.request.setParameter("ct", "tok-from-query");
            callback(ok, OneIdActionScenario.ontario(), flow, "/oneId/callbackContinue");
            assertThat(ok.response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
            assertThat(ok.response.getHeader("Location")).isEqualTo("/carlos/provider/oneIdAccount");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/oneId/callback", "/oneId/callbackContinue"})
    @DisplayName("should refuse HEAD, because an answer of ONE ID can be used only once")
    void shouldRefuseHead_forAnAnswerOfOneId(String address) throws Exception {
        OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);
        try (OneIdActionScenario head = new OneIdActionScenario("HEAD")) {
            head.request.setParameter("state", "FAKE");
            head.request.setParameter("ct", "FAKE");

            callback(head, OneIdActionScenario.ontario(), flow, address);

            assertThat(head.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(flow);
        }
    }

    // ---- OneIdLogoutController: the page after the sign-out at ONE ID ----

    @Test
    @DisplayName("should gate /oneId/logoutReturn on active ONE ID profile and skip service when inactive")
    void shouldGateOnActiveProfile_onLogoutReturnEndpoint() throws Exception {
        OneIdLogoutService logoutService = mock(OneIdLogoutService.class);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);

        try (OneIdActionScenario post = new OneIdActionScenario("POST")) {
            logoutReturn(post, OneIdActionScenario.ontario(), logoutService, loader);
            assertThat(post.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }

        try (OneIdActionScenario bc = new OneIdActionScenario("GET")) {
            logoutReturn(bc, OneIdActionScenario.notOntario(), logoutService, loader);
            assertThat(bc.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(loader, logoutService);
        }

        // Inactive Ontario profile returns 503 without calling inspectLogoutReturn
        when(loader.loadActiveProfile()).thenReturn(Optional.empty());
        try (OneIdActionScenario inactive = new OneIdActionScenario("GET")) {
            logoutReturn(inactive, OneIdActionScenario.ontario(), logoutService, loader);
            assertThat(inactive.response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            verifyNoInteractions(logoutService);
        }

        // Active profile invokes inspectLogoutReturn and sets attribute
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOYMENT);
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        when(loader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        OneIdLogoutService.LogoutReturnState state = new OneIdLogoutService.LogoutReturnState(true, "ACKNOWLEDGED", "CONFIRMED", true);
        when(logoutService.inspectLogoutReturn("state-123")).thenReturn(state);

        try (OneIdActionScenario active = new OneIdActionScenario("GET")) {
            active.request.setParameter("state", "state-123");
            assertThat(logoutReturn(active, OneIdActionScenario.ontario(), logoutService, loader))
                    .isEqualTo("/WEB-INF/jsp/login/oneIdLogoutReturn.jsp");
            assertThat(active.response.getHeader("Cache-Control")).contains("no-store");
            assertThat(active.request.getAttribute("oneIdLogoutState")).isSameAs(state);
            assertThat(active.request.getSession(false)).isNull();
            verify(logoutService).inspectLogoutReturn("state-123");
        }

        try (OneIdActionScenario head = new OneIdActionScenario("HEAD")) {
            assertThat(logoutReturn(head, OneIdActionScenario.ontario(), logoutService, loader))
                    .isEqualTo("/WEB-INF/jsp/login/oneIdLogoutReturn.jsp");
        }
    }

    @Test
    @DisplayName("should reject blank, non-http(s), and control-character external navigation URLs")
    void shouldRejectInvalidExternalUrls_beforeLeavingCarlos() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, null))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, "   "))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, "javascript:alert(1)"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, "https://oneid.example.invalid/a\rb"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, "https://oneid.example.invalid/a\nb"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(
                    () -> OneIdWebReplies.externalNavigation(scenario.response, "https://oneid.example.invalid/a\0b"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(OneIdWebReplies.externalNavigation(scenario.response, "http://oneid.example.invalid/ok"))
                    .isNull();
        }
    }
}
