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
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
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
        assertThat(wrapped.getSession()).isNull();
        assertThat(wrapped.getSession(true)).isNull();
        assertThatThrownBy(wrapped::changeSessionId).isInstanceOf(IllegalStateException.class);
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
        assertThat(seenLogout.get().getSession(true)).isNull();
    }

    @Test
    @DisplayName("should execute zero SQL on ordinary password sessions in OneIdGrantEnforcementFilter")
    void shouldExecuteZeroSql_onOrdinaryPasswordSessions() throws Exception {
        OneIdGrantEnforcementService mockService = mock(OneIdGrantEnforcementService.class);
        OneIdGrantEnforcementFilter filter = new OneIdGrantEnforcementFilter(mockService);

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
        OneIdGrantEnforcementFilter filter = new OneIdGrantEnforcementFilter(enforcementService);
        AtomicBoolean chainCalled = new AtomicBoolean(false);
        filter.doFilter(req, resp, (r, s) -> chainCalled.set(true));

        assertThat(chainCalled.get()).isFalse();
        assertThat(session.isInvalid()).isTrue();
        assertThat(resp.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        verifyNoInteractions(grantDao, linkDao, epochDao, profileLoader);
    }

    @Test
    @DisplayName("should invalidate revoked Direct ONE ID on SessionHeartbeat and allow heartbeat action to run")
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
        OneIdGrantEnforcementFilter filter = new OneIdGrantEnforcementFilter(enforcementService);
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
    @DisplayName("should move the end of a direct session's idle time by the CARLOS inactivity limit, up to its fixed end")
    void shouldAdvanceIdleByTheCarlosLimit_forADirectSession() {
        String rawHandle = "active-direct-handle";
        OneIdBrowserGrant grant = arrangeLiveDirectGrant(rawHandle);
        grant.setBrokerExpiresAt(grant.getAbsoluteExpiresAt());
        MockHttpServletRequest click = new MockHttpServletRequest("GET", "/carlos/demographic/DemographicSearch");
        click.setContextPath("/carlos");
        click.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, rawHandle);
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
}
