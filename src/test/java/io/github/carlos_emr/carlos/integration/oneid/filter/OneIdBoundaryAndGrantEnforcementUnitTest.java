/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.filter;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for Slice E split request-boundary filters ({@link OneIdProtocolBoundaryFilter},
 * {@link SessionCreationForbiddenRequestWrapper}, {@link OneIdGrantEnforcementFilter}) and
 * {@link OneIdGrantEnforcementService}.
 *
 * @since 2026-12-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID split boundary and grant enforcement filters")
class OneIdBoundaryAndGrantEnforcementUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-05T07:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";

    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdBrowserGrantDao grantDao;
    private OneIdAccountLinkDao linkDao;
    private OneIdSecurityEpochDao epochDao;
    private OneIdUaoAuthorityDao uaoAuthorityDao;
    private OneIdFederatedDenyLatch denyLatch;
    private SecurityDao securityDao;
    private ProviderDao providerDao;
    private SecurityInfoManager securityInfoManager;
    private CdsImportMaintenanceService cdsMaintenanceService;
    private OneIdGrantEnforcementService enforcementService;

    @BeforeEach
    void setUp() {
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        grantDao = mock(OneIdBrowserGrantDao.class);
        linkDao = mock(OneIdAccountLinkDao.class);
        epochDao = mock(OneIdSecurityEpochDao.class);
        uaoAuthorityDao = mock(OneIdUaoAuthorityDao.class);
        denyLatch = new OneIdFederatedDenyLatch();
        securityDao = mock(SecurityDao.class);
        providerDao = mock(ProviderDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        cdsMaintenanceService = mock(CdsImportMaintenanceService.class);
        enforcementService = new OneIdGrantEnforcementService(
                profileLoader, grantDao, linkDao, epochDao, denyLatch,
                securityDao, providerDao, securityInfoManager, cdsMaintenanceService,
                uaoAuthorityDao, CLOCK);
    }

    @Test
    @DisplayName("should strip legacy CARLOS auth params, decode encoded ONE ID paths, capture raw form_post body, and forbid session creation")
    void shouldStripLegacyParamsAndForbidSessionCreation_onOneIdProtocolRoutes() throws Exception {
        OneIdProtocolBoundaryFilter filter = new OneIdProtocolBoundaryFilter();

        // 1. POST /%6fneId/callback (percent-encoded) decodes to /oneid/callback, captures raw form_post body,
        //    preserves OIDC code while stripping legacy params, and forbids session creation.
        MockHttpServletRequest cbReq = new MockHttpServletRequest("POST", "/carlos/%6fneId/callback");
        cbReq.setContextPath("/carlos");
        cbReq.setContentType("application/x-www-form-urlencoded");
        cbReq.setContent("code=oidc-auth-code&state=oidc-state".getBytes(StandardCharsets.UTF_8));
        cbReq.setParameter("code", "oidc-auth-code");
        cbReq.setParameter("state", "oidc-state");
        cbReq.setParameter("token", "legacy-token");
        cbReq.setParameter("request_token", "legacy-req-token");
        cbReq.setParameter("oauth_token", "legacy-oauth-token");
        cbReq.setParameter("forcedpasswordchange", "1");
        cbReq.setParameter("nameId", "legacy-name");
        cbReq.setParameter("request_locale", "fr");

        MockHttpServletResponse cbResp = new MockHttpServletResponse();
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
        filter.doFilter(cbReq, cbResp, (req, resp) -> seen.set((HttpServletRequest) req));

        HttpServletRequest wrapped = seen.get();
        assertThat(wrapped).isInstanceOf(SessionCreationForbiddenRequestWrapper.class);
        assertThat(wrapped.getAttribute(OneIdAuthorizationFlowService.ATTR_CAPTURED_FORM_POST_BODY))
                .isEqualTo("code=oidc-auth-code&state=oidc-state".getBytes(StandardCharsets.UTF_8));
        assertThatNobodyGetsASession(wrapped);
        assertThat(wrapped.getParameter("code")).isEqualTo("oidc-auth-code");
        assertThat(wrapped.getParameter("state")).isEqualTo("oidc-state");
        assertThat(wrapped.getParameter("token")).isNull();
        assertThat(wrapped.getParameter("request_token")).isNull();
        assertThat(wrapped.getParameter("oauth_token")).isNull();
        assertThat(wrapped.getParameter("forcedpasswordchange")).isNull();
        assertThat(wrapped.getParameter("nameId")).isNull();
        assertThat(wrapped.getParameter("request_locale")).isNull();
        assertThat(cbResp.getHeader("Cache-Control")).contains("no-store");
        assertThat(cbResp.getHeader("Referrer-Policy")).isEqualTo("no-referrer");

        // 2. Non-callback /oneId/status strips legacy MFA code too; GET /oneId/logoutReturn forbids session creation.
        MockHttpServletRequest logoutRetReq = new MockHttpServletRequest("GET", "/carlos/oneId/logoutReturn");
        logoutRetReq.setContextPath("/carlos");
        logoutRetReq.setParameter("code", "mfa-code-smuggle");
        AtomicReference<HttpServletRequest> seenLogout = new AtomicReference<>();
        filter.doFilter(logoutRetReq, new MockHttpServletResponse(), (req, resp) -> seenLogout.set((HttpServletRequest) req));
        assertThat(seenLogout.get()).isInstanceOf(SessionCreationForbiddenRequestWrapper.class);
        assertThat(seenLogout.get().getParameter("code")).isNull();
        assertThatNobodyGetsASession(seenLogout.get());
    }

    /** A clinician may be signed in: the request says that there is no session, and refuses to make or rename one. */
    private static void assertThatNobodyGetsASession(HttpServletRequest request) {
        assertThat(request.getSession(false)).isNull();
        // null here would be an answer that the servlet contract rules out: the caller fails later, at another place.
        assertThatThrownBy(request::getSession).isInstanceOf(IllegalStateException.class).hasMessageContaining("getSession(false)");
        assertThatThrownBy(() -> request.getSession(true)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("getSession(false)");
        assertThatThrownBy(request::changeSessionId).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "callback, multipart/form-data; boundary=FAKE, 415",
            "callback, application/json, 415",
            "callback, '', 415",
            "backchannelLogout, multipart/form-data; boundary=FAKE, 400",
            "backchannelLogout, application/jwt, 400",
            "backchannelLogout, '', 400"})
    @DisplayName("should refuse a body that is no form before anything reads it")
    void shouldRefuseWithoutReading_whenBodyIsNoForm(String route, String contentType, int status) throws Exception {
        CountingRequest request = new CountingRequest(route, contentType.isEmpty() ? null : contentType, 40_000_000L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        new OneIdProtocolBoundaryFilter().doFilter(request, response, (req, resp) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isFalse();
        assertThat(request.bytesRead).isZero();
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should refuse a logout notice over 32 KiB after reading no more than that")
    void shouldRefuseLogoutNotice_whenBodyIsTooLarge() throws Exception {
        CountingRequest request = new CountingRequest("backchannelLogout", "application/x-www-form-urlencoded", 40_000_000L);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        new OneIdProtocolBoundaryFilter().doFilter(request, response, (req, resp) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isFalse();
        assertThat(request.bytesRead).isLessThanOrEqualTo(32 * 1024 + 1);
        // OpenID Connect Back-Channel Logout 1.0, 2.8: an invalid logout request is answered with 400.
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"invalid_request\"}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/x-www-form-urlencoded ; charset=UTF-8", "Application/X-WWW-Form-Urlencoded"})
    @DisplayName("should take every spelling of the form type that HTTP allows")
    void shouldAcceptForm_whateverItsTypeIsSpelledLike(String contentType) throws Exception {
        for (String path : new String[] {"callback", "backchannelLogout"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/" + path);
            request.setContextPath("/carlos");
            request.setContentType(contentType);
            request.setContent("state=FAKE&logout_token=FAKE".getBytes(StandardCharsets.US_ASCII));
            AtomicReference<HttpServletRequest> seen = new AtomicReference<>();

            new OneIdProtocolBoundaryFilter().doFilter(request, new MockHttpServletResponse(),
                    (req, resp) -> seen.set((HttpServletRequest) req));

            assertThat(seen.get()).as(path).isNotNull();
        }
    }

    @Test
    @DisplayName("should hand on the largest logout token the logout service accepts, with the values around it")
    void shouldKeepLogoutToken_withinTheLimit() throws Exception {
        String token = "a.b".repeat(5461) + "c";
        assertThat(token).hasSize(16_384);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout") {
            // As in Tomcat: the container parses no form body once the stream was read.
            @Override
            public String getParameter(String name) {
                return null;
            }
        };
        request.setContextPath("/carlos");
        request.setContentType("application/x-www-form-urlencoded;charset=UTF-8");
        request.setContent(("extra=x%20y&logout_token=" + token + "&token=legacy&flag").getBytes(StandardCharsets.US_ASCII));
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();

        new OneIdProtocolBoundaryFilter().doFilter(request, new MockHttpServletResponse(),
                (req, resp) -> seen.set((HttpServletRequest) req));

        assertThat(seen.get()).isInstanceOf(SessionCreationForbiddenRequestWrapper.class);
        assertThat(seen.get().getParameter("logout_token")).isEqualTo(token);
        assertThat(seen.get().getParameterValues("extra")).containsExactly("x y");
        assertThat(seen.get().getParameterMap()).containsOnlyKeys("extra", "logout_token", "flag");
        assertThat(seen.get().getParameter("token")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"callback", "backchannelLogout", "connect"})
    @DisplayName("should pass a POST without a body on, so that the page answers it itself")
    void shouldPassOn_whenThereIsNoBody(String route) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/" + route);
        request.setContextPath("/carlos");
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        new OneIdProtocolBoundaryFilter().doFilter(request, new MockHttpServletResponse(), (req, resp) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isTrue();
    }

    /** A POST whose body never ends: it counts what the filter reads and declares {@code length} bytes. */
    private static final class CountingRequest extends MockHttpServletRequest {

        private final long length;
        private long bytesRead;

        CountingRequest(String route, String contentType, long length) {
            super("POST", "/carlos/oneId/" + route);
            this.length = length;
            setContextPath("/carlos");
            setContentType(contentType);
        }

        @Override
        public long getContentLengthLong() {
            return length;
        }

        @Override
        public ServletInputStream getInputStream() {
            return new ServletInputStream() {
                @Override
                public int read() {
                    bytesRead++;
                    return 'a';
                }

                @Override
                public boolean isFinished() {
                    return false;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }

    @Test
    @DisplayName("should reject multipart on /oneId/* with 415, enforce form-urlencoded and capture bounded backchannelLogout body")
    void shouldEnforceContentTypeAndBodyBounds_onOneIdProtocolRoutes() throws Exception {
        OneIdProtocolBoundaryFilter filter = new OneIdProtocolBoundaryFilter();

        // Multipart anywhere under /oneId/* -> 415 before chain runs.
        MockHttpServletRequest multipartReq = new MockHttpServletRequest("POST", "/carlos/oneId/login");
        multipartReq.setContextPath("/carlos");
        multipartReq.setContentType("multipart/form-data; boundary=abc");
        MockHttpServletResponse multipartResp = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean(false);
        filter.doFilter(multipartReq, multipartResp, (r, s) -> reached.set(true));
        assertThat(reached.get()).isFalse();
        assertThat(multipartResp.getStatus()).isEqualTo(415);

        // Non-form-urlencoded POST /oneId/callback -> 415.
        MockHttpServletRequest badCbType = new MockHttpServletRequest("POST", "/carlos/oneId/callback");
        badCbType.setContextPath("/carlos");
        badCbType.setContentType("application/json");
        MockHttpServletResponse badCbResp = new MockHttpServletResponse();
        filter.doFilter(badCbType, badCbResp, (r, s) -> reached.set(true));
        assertThat(reached.get()).isFalse();
        assertThat(badCbResp.getStatus()).isEqualTo(415);

        // Oversized POST /oneId/callback (> 16 KiB) -> 413.
        MockHttpServletRequest bigCb = new MockHttpServletRequest("POST", "/carlos/oneId/callback");
        bigCb.setContextPath("/carlos");
        bigCb.setContentType("application/x-www-form-urlencoded");
        bigCb.setContent(new byte[OneIdAuthorizationFlowService.MAX_CALLBACK_BYTES + 1]);
        MockHttpServletResponse bigCbResp = new MockHttpServletResponse();
        filter.doFilter(bigCb, bigCbResp, (r, s) -> reached.set(true));
        assertThat(reached.get()).isFalse();
        assertThat(bigCbResp.getStatus()).isEqualTo(413);

        // Non-form-urlencoded POST /oneId/backchannelLogout -> 400 invalid_request (OIDC Back-Channel Logout 1.0 §2.8).
        MockHttpServletRequest badBclType = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        badBclType.setContextPath("/carlos");
        badBclType.setContentType("text/plain");
        MockHttpServletResponse badBclResp = new MockHttpServletResponse();
        filter.doFilter(badBclType, badBclResp, (r, s) -> reached.set(true));
        assertThat(reached.get()).isFalse();
        assertThat(badBclResp.getStatus()).isEqualTo(400);
        assertThat(badBclResp.getContentAsString()).isEqualTo("{\"error\":\"invalid_request\"}");

        // Oversized POST /oneId/backchannelLogout (> 32 KiB) -> 400 invalid_request.
        MockHttpServletRequest bigBcl = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        bigBcl.setContextPath("/carlos");
        bigBcl.setContentType("application/x-www-form-urlencoded");
        bigBcl.setContent(new byte[OneIdProtocolBoundaryFilter.MAX_BACKCHANNEL_LOGOUT_BYTES + 1]);
        MockHttpServletResponse bigBclResp = new MockHttpServletResponse();
        filter.doFilter(bigBcl, bigBclResp, (r, s) -> reached.set(true));
        assertThat(reached.get()).isFalse();
        assertThat(bigBclResp.getStatus()).isEqualTo(400);
        assertThat(bigBclResp.getContentAsString()).isEqualTo("{\"error\":\"invalid_request\"}");

        // Valid 16 KiB logout_token with logout_token= prefix (16,397 B <= 20 KiB) is captured cleanly.
        byte[] validBclBody = ("logout_token=" + "a".repeat(16_384)).getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest validBcl = new MockHttpServletRequest("POST", "/carlos/oneId/backchannelLogout");
        validBcl.setContextPath("/carlos");
        validBcl.setContentType("application/x-www-form-urlencoded; charset=UTF-8");
        validBcl.setContent(validBclBody);
        AtomicReference<HttpServletRequest> seenBcl = new AtomicReference<>();
        filter.doFilter(validBcl, new MockHttpServletResponse(), (r, s) -> seenBcl.set((HttpServletRequest) r));
        assertThat(seenBcl.get()).isInstanceOf(SessionCreationForbiddenRequestWrapper.class);
        assertThat(seenBcl.get().getAttribute(OneIdProtocolBoundaryFilter.ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY))
                .isEqualTo(validBclBody);
    }

    @Test
    @DisplayName("should execute zero SQL on ordinary password sessions in OneIdGrantEnforcementFilter")
    void shouldExecuteZeroSql_onOrdinaryPasswordSessions() throws Exception {
        OneIdGrantEnforcementService mockService = mock(OneIdGrantEnforcementService.class);
        OneIdGrantEnforcementFilter filter = grantEnforcement(mockService);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute("user", "999998");

        AtomicBoolean chainCalled = new AtomicBoolean(false);
        FilterChain chain = (r, s) -> chainCalled.set(true);
        filter.doFilter(req, new MockHttpServletResponse(), chain);

        assertThat(chainCalled.get()).isTrue();
        verifyNoInteractions(mockService);
    }

    @Test
    @DisplayName("should check CDS maintenance barrier before touching oneid_* DAOs and reject Direct ONE ID")
    void shouldCheckCdsMaintenanceFirst_andRejectDirectSessionWithoutSql() throws Exception {
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        req.setContextPath("/carlos");
        MockHttpSession session = (MockHttpSession) req.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "raw-direct-handle-1");
        req.setCookies(new Cookie(OneIdAssuranceCookie.cookieName(DEPLOY_ID), OneIdAssuranceCookie.mintValue()));

        MockHttpServletResponse resp = new MockHttpServletResponse();
        OneIdGrantEnforcementFilter filter = grantEnforcement(enforcementService);
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        filter.doFilter(req, resp, (r, s) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isFalse();
        assertThat(session.isInvalid()).isTrue();
        assertThat(resp.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(grantDao, linkDao, epochDao, profileLoader);
    }

    @Test
    @DisplayName("should invalidate revoked Direct ONE ID on SessionHeartbeat and let the heartbeat page answer")
    void shouldInvalidateAndAllowHeartbeat_whenDirectGrantRevoked() throws Exception {
        String rawHandle = "revoked-direct-handle";
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        denyLatch.denyGrantHandle(handleSha, false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/status/SessionHeartbeat");
        req.setContextPath("/carlos");
        MockHttpSession session = (MockHttpSession) req.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);

        MockHttpServletResponse resp = new MockHttpServletResponse();
        OneIdGrantEnforcementFilter filter = grantEnforcement(enforcementService);
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        filter.doFilter(req, resp, (r, s) -> chainCalled.set(true));

        assertThat(session.isInvalid()).isTrue();
        assertThat(chainCalled.get()).isTrue();
        verifyNoInteractions(grantDao);
    }

    @Test
    @DisplayName("should advance idle expiry atomically only on genuine user activity and permit fresh post-invalidation grants")
    void shouldAdvanceIdleExpiry_onlyOnGenuineUserActivity() {
        String rawHandle = "active-direct-handle";
        arrangeLiveDirectGrant(rawHandle);

        // 1. Background autoRefresh=true MUST NOT extend idle_expires_at.
        MockHttpServletRequest pollReq = new MockHttpServletRequest("GET", "/carlos/demographic/DemographicSearch");
        pollReq.setContextPath("/carlos");
        pollReq.setParameter("autoRefresh", "true");
        pollReq.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);
        assertThat(enforcementService.enforceDirectPrimarySession(pollReq, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        verify(grantDao, never()).advanceIdleExpiryIfActive(any(), any(), any());
        verify(grantDao, never()).merge(any());

        // 2. LoginFilter inactivity-exempt schedule refresh (/provider/providercontrol) MUST NOT extend idle_expires_at.
        MockHttpServletRequest exemptReq = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        exemptReq.setContextPath("/carlos");
        exemptReq.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);
        assertThat(enforcementService.enforceDirectPrimarySession(exemptReq, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        verify(grantDao, never()).advanceIdleExpiryIfActive(any(), any(), any());

        // 3. Genuine clinician click extends idle_expires_at via atomic conditional UPDATE (never merge).
        MockHttpServletRequest realReq = new MockHttpServletRequest("GET", "/carlos/demographic/DemographicSearch");
        realReq.setContextPath("/carlos");
        realReq.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);
        assertThat(enforcementService.enforceDirectPrimarySession(realReq, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        verify(grantDao).advanceIdleExpiryIfActive(eq(55L), any(Instant.class), eq(NOW));
        verify(grantDao, never()).merge(any());

        // 4. Gateway verification rejects deactivated local UAO immediately.
        OneIdUaoAuthority inactiveUao = new OneIdUaoAuthority();
        inactiveUao.setActive(false);
        when(uaoAuthorityDao.findByProviderNoAndUaoUpi("999998", OneIdExactBytes.toUtf8Bytes("UAO-HIC-001")))
                .thenReturn(Optional.of(inactiveUao));
        assertThat(enforcementService.verifyActiveGrantForGateway(realReq)).isEmpty();
    }

    @Test
    @DisplayName("should take a click on another day of the old schedule for user activity, unlike the page's own refresh")
    void shouldAdvanceIdleExpiry_forAClickOnAnotherDayOfTheSchedule() {
        arrangeLiveDirectGrant("active-direct-handle");
        MockHttpServletRequest click = clickWith("active-direct-handle");
        click.setRequestURI("/carlos/provider/providercontrol");
        click.addHeader("Sec-Fetch-User", "?1");

        assertThat(enforcementService.enforceDirectPrimarySession(click, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);

        verify(grantDao).advanceIdleExpiryIfActive(eq(55L), any(Instant.class), eq(NOW));
    }

    @Test
    @DisplayName("should move the end of a direct session's idle time by the CARLOS inactivity limit, up to its fixed end")
    void shouldAdvanceIdleByTheCarlosLimit_forADirectSession() {
        String rawHandle = "active-direct-handle";
        OneIdBrowserGrant grant = arrangeLiveDirectGrant(rawHandle);
        grant.setBrokerExpiresAt(grant.getAbsoluteExpiresAt());
        MockHttpServletRequest click = clickWith(rawHandle);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn("45");

        try (MockedStatic<CarlosProperties> carlosProperties = mockStatic(CarlosProperties.class)) {
            carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);

            assertThat(enforcementService.enforceDirectPrimarySession(click, new MockHttpServletResponse()))
                    .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
            verify(grantDao).advanceIdleExpiryIfActive(55L, NOW.plusSeconds(45 * 60), NOW);

            // Twenty minutes before the end only those twenty minutes are left.
            grant.setAbsoluteExpiresAt(NOW.plusSeconds(1200));
            grant.setBrokerExpiresAt(NOW.plusSeconds(1200));
            assertThat(enforcementService.enforceDirectPrimarySession(click, new MockHttpServletResponse()))
                    .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
            verify(grantDao).advanceIdleExpiryIfActive(55L, NOW.plusSeconds(1200), NOW);
        }
    }

    @Test
    @DisplayName("should keep the session and serve the request when an overlapping request moved the idle time first")
    void shouldKeepTheSession_whenAnOverlappingRequestMovedTheIdleTime() throws Exception {
        arrangeLiveDirectGrant("active-direct-handle");
        // MariaDB error 1020, as the losing transaction of two overlapping requests gets it.
        when(grantDao.advanceIdleExpiryIfActive(any(), any(), any())).thenThrow(
                new JpaSystemException(new PersistenceException("Record has changed since last read")));
        MockHttpServletRequest click = clickWith("active-direct-handle");
        AtomicBoolean served = new AtomicBoolean(false);

        grantEnforcement(enforcementService)
                .doFilter(click, new MockHttpServletResponse(), (r, s) -> served.set(true));

        assertThat(served.get()).isTrue();
        assertThat(((MockHttpSession) click.getSession(false)).isInvalid()).isFalse();
    }

    @ParameterizedTest(name = "the update fails: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should end the session when the write that came first was a revocation")
    void shouldEndTheSession_whenTheGrantWasRevokedMeanwhile(boolean updateFails) {
        OneIdBrowserGrant grant = arrangeLiveDirectGrant("active-direct-handle");
        when(grantDao.advanceIdleExpiryIfActive(any(), any(), any())).thenAnswer(invocation -> {
            grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            if (updateFails) {
                throw new JpaSystemException(new PersistenceException("Record has changed since last read"));
            }
            return 0;
        });
        MockHttpServletRequest click = clickWith("active-direct-handle");
        MockHttpSession session = (MockHttpSession) click.getSession(false);

        assertThat(enforcementService.enforceDirectPrimarySession(click, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.REJECT_UNAUTHENTICATED);
        assertThat(session.isInvalid()).isTrue();
    }

    @ParameterizedTest(name = "{0} cannot be read, request for {1}")
    @CsvSource({
            "the maintenance state, /carlos/demographic/demographiccontrol",
            "the maintenance state, /carlos/status/SessionHeartbeat",
            "the ONE ID profile, /carlos/demographic/demographiccontrol",
            "the ONE ID profile, /carlos/status/SessionHeartbeat",
            "the grant, /carlos/demographic/demographiccontrol",
            "the grant, /carlos/status/SessionHeartbeat"})
    @DisplayName("should answer 503 and keep the session when the database cannot be read for a moment")
    void shouldAnswer503AndKeepTheSession_whenAReadFails(String unreadable, String address) throws Exception {
        arrangeLiveDirectGrant("active-direct-handle");
        RuntimeException outage = new JpaSystemException(new PersistenceException("FAKE store failure"));
        switch (unreadable) {
            case "the maintenance state" -> when(cdsMaintenanceService.isClinicalAccessBlocked()).thenThrow(outage);
            case "the ONE ID profile" -> when(profileLoader.loadActiveProfile()).thenThrow(outage);
            default -> when(grantDao.findByGrantHandleSha256(any())).thenThrow(outage);
        }
        MockHttpServletRequest click = clickWith("active-direct-handle");
        click.setRequestURI(address);
        click.setCookies(new Cookie("CARLOS_ONEID_ASSURANCE_FAKE", "FAKE"));
        MockHttpServletResponse answer = new MockHttpServletResponse();
        AtomicBoolean served = new AtomicBoolean(false);

        grantEnforcement(enforcementService).doFilter(click, answer, (r, s) -> served.set(true));

        assertThat(answer.getStatus()).isEqualTo(503);
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(served).isFalse();
        assertThat(((MockHttpSession) click.getSession(false)).isInvalid()).isFalse();
        assertThat(answer.getCookies()).as("the ONE ID cookies stay").isEmpty();
    }

    @Test
    @DisplayName("should let a consent page answer for itself when the maintenance state cannot be read")
    void shouldLetTheConsentPageAnswer_whenTheMaintenanceStateCannotBeRead() throws Exception {
        arrangeLiveDirectGrant("active-direct-handle");
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenThrow(new IllegalStateException("FAKE store failure"));
        MockHttpServletRequest consent = clickWith("active-direct-handle");
        consent.setRequestURI("/carlos/oauth2/consent");
        AtomicBoolean served = new AtomicBoolean(false);

        grantEnforcement(enforcementService)
                .doFilter(consent, new MockHttpServletResponse(), (r, s) -> served.set(true));

        assertThat(served).isTrue();
        assertThat(((MockHttpSession) consent.getSession(false)).isInvalid()).isFalse();
    }

    @Test
    @DisplayName("should keep the session and answer 503 when the grant cannot be read again after a failed update")
    void shouldKeepTheSession_whenTheGrantCannotBeReadAgain() {
        OneIdBrowserGrant grant = arrangeLiveDirectGrant("active-direct-handle");
        when(grantDao.findByGrantHandleSha256(any())).thenReturn(Optional.of(grant))
                .thenThrow(new JpaSystemException(new PersistenceException("FAKE store failure")));
        when(grantDao.advanceIdleExpiryIfActive(any(), any(), any())).thenThrow(
                new JpaSystemException(new PersistenceException("FAKE store failure")));

        MockHttpServletRequest click = clickWith("active-direct-handle");

        assertThat(enforcementService.enforceDirectPrimarySession(click, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.TEMPORARILY_UNAVAILABLE);
        assertThat(((MockHttpSession) click.getSession(false)).isInvalid()).isFalse();
    }

    @Test
    @DisplayName("should move the idle time in a transaction of its own that has read nothing before")
    void shouldMoveTheIdleTime_inATransactionOfItsOwn() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        OneIdGrantEnforcementService service = new OneIdGrantEnforcementService(
                profileLoader, grantDao, linkDao, epochDao, denyLatch, securityDao, providerDao,
                securityInfoManager, cdsMaintenanceService, uaoAuthorityDao, CLOCK, transactions);
        arrangeLiveDirectGrant("active-direct-handle");
        when(grantDao.advanceIdleExpiryIfActive(any(), any(), any())).thenReturn(1);

        assertThat(service.enforceDirectPrimarySession(
                clickWith("active-direct-handle"), new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);

        InOrder order = inOrder(transactions, grantDao, linkDao);
        order.verify(transactions).getTransaction(any());
        order.verify(grantDao).findByGrantHandleSha256(any());
        order.verify(linkDao).findByDeploymentAndSecurityNo(any(), any());
        order.verify(transactions).commit(any());
        order.verify(transactions).getTransaction(argThat(definition ->
                definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        order.verify(grantDao).advanceIdleExpiryIfActive(eq(55L), any(), any());
        order.verify(transactions).commit(any());
        order.verifyNoMoreInteractions();
    }

    @ParameterizedTest(name = "limit {0} min, idle time moved {1} s ago: written again = {2}")
    @CsvSource({"60, 59, false", "60, 60, true", "2, 11, false", "2, 12, true"})
    @DisplayName("should write the idle time at most about once a minute, and more often only for a short limit")
    void shouldLeaveTheIdleTimeAlone_whenItWasMovedJustBefore(int limitMinutes, int movedSecondsAgo, boolean written) {
        OneIdBrowserGrant grant = arrangeLiveDirectGrant("active-direct-handle");
        grant.setIdleExpiresAt(NOW.plusSeconds(limitMinutes * 60L - movedSecondsAgo));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("INACTIVITY_LIMIT_MINS")).thenReturn(String.valueOf(limitMinutes));

        try (MockedStatic<CarlosProperties> carlosProperties = mockStatic(CarlosProperties.class)) {
            carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(enforcementService.enforceDirectPrimarySession(
                    clickWith("active-direct-handle"), new MockHttpServletResponse()))
                    .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        }

        verify(grantDao, times(written ? 1 : 0)).advanceIdleExpiryIfActive(any(), any(), any());
    }

    @Test
    @DisplayName("should give the enforcement bean the application's transaction manager")
    void shouldWireTheTransactionManager_forTheEnforcementBean() throws Exception {
        String context = Files.readString(Path.of("src/main/resources/applicationContextOneId.xml"));
        int bean = context.indexOf("<bean id=\"oneIdGrantEnforcementService\"");

        assertThat(bean).isPositive();
        assertThat(context.substring(bean, context.indexOf("</bean>", bean)))
                .contains("<constructor-arg ref=\"transactionManager\"/>");
    }

    /** A request that counts as the user's own activity, in a session opened with the given grant. */
    private static MockHttpServletRequest clickWith(String rawHandle) {
        MockHttpServletRequest click = new MockHttpServletRequest("GET", "/carlos/demographic/DemographicSearch");
        click.setContextPath("/carlos");
        click.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);
        return click;
    }

    /** An active direct sign-in grant 55 of login 202, eight hours from its end, with a live link and account. */
    private OneIdBrowserGrant arrangeLiveDirectGrant(String rawHandle) {
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        cfg.setProfileGeneration(1L);
        cfg.setDirectLoginEnabled(true);
        cfg.setDirectModeGeneration(1L);
        cfg.setGatewayEnabled(true);
        cfg.setGatewayModeGeneration(1L);

        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));

        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(55L);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID));
        grant.setGrantHandleSha256(handleSha);
        grant.setSecurityNo(202);
        grant.setExpectedProviderNo("999998");
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(1L);
        grant.setAccountGeneration(2L);
        grant.setLinkGeneration(1L);
        grant.setSelectedUaoUpi("UAO-HIC-001");
        grant.setIdleExpiresAt(NOW.plusSeconds(300));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(28_800));
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));

        // Latch prior generation 1L: grant at newer generation 2L MUST still be allowed!
        denyLatch.denySecurityNoUpToGeneration(202, 1L, false);

        OneIdAccountLink link = new OneIdAccountLink();
        link.setLinkGeneration(1L);
        when(linkDao.findByDeploymentAndSecurityNo(cfg.getDeploymentId(), 202)).thenReturn(Optional.of(link));
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setAccountGeneration(2L);
        when(epochDao.findBySecurityNo(202)).thenReturn(Optional.of(epoch));

        Security sec = new Security();
        sec.setSecurityNo(202);
        sec.setProviderNo("999998");
        sec.setBExpireset(0);
        when(securityDao.find(202)).thenReturn(sec);
        Provider prov = new Provider();
        prov.setProviderNo("999998");
        prov.setStatus("1");
        when(providerDao.getProvider("999998")).thenReturn(prov);
        when(securityInfoManager.hasPrivilegeReadOnly(any(), eq(OneIdPrivileges.USE), eq("r"), eq(null)))
                .thenReturn(true);
        return grant;
    }

    private static OneIdGrantEnforcementFilter grantEnforcement(OneIdGrantEnforcementService service) {
        var beans = new StaticListableBeanFactory(Map.of("oneIdGrantEnforcementService", service));
        return new OneIdGrantEnforcementFilter(beans.getBeanProvider(OneIdGrantEnforcementService.class));
    }
}
