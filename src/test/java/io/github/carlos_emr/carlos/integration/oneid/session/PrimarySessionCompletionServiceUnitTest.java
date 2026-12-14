/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAuthorizationSessionState;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PrimarySessionCompletionService} covering pre-load ordering, 3-way
 * facility parity, atomic {@code PENDING_PRIMARY_COMPLETION} guard, compensating pre-activation
 * cleanup, post-commit redirect reconciliation, legacy attribute isolation, and Direct ONE ID
 * {@code PENDING_FACILITY -> ACTIVE} promotion.
 *
 * @since 2026-12-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("PrimarySessionCompletionService guarded completion")
class PrimarySessionCompletionServiceUnitTest extends CarlosUnitTestBase {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-05T06:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
    private static final String[] STR_AUTH = {"999998", "Jane", "Clinician", "", "doctor", "30"};

    private ProviderManager providerManager;
    private FacilityDao facilityDao;
    private ProviderPreferenceDao providerPreferenceDao;
    private ProviderDao providerDao;
    private UserPropertyDAO userPropertyDao;
    private UserSessionManager userSessionManager;
    private OneIdBrowserGrantDao browserGrantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneIdSecurityAuditService auditService;
    private OneIdAccountLinkDao accountLinkDao;
    private OneIdSecurityEpochDao securityEpochDao;
    private PrimarySessionCompletionService service;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private Security security;
    private Provider provider;

    @BeforeEach
    void setUp() {
        providerManager = mock(ProviderManager.class);
        facilityDao = mock(FacilityDao.class);
        providerPreferenceDao = mock(ProviderPreferenceDao.class);
        providerDao = mock(ProviderDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        userSessionManager = mock(UserSessionManager.class);
        browserGrantDao = mock(OneIdBrowserGrantDao.class);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        auditService = mock(OneIdSecurityAuditService.class);
        accountLinkDao = mock(OneIdAccountLinkDao.class);
        securityEpochDao = mock(OneIdSecurityEpochDao.class);

        service = new PrimarySessionCompletionService(
                providerManager,
                facilityDao,
                providerPreferenceDao,
                providerDao,
                userPropertyDao,
                userSessionManager,
                browserGrantDao,
                cleanupQueueDao,
                auditService,
                accountLinkDao,
                securityEpochDao,
                FIXED_CLOCK);

        request = new MockHttpServletRequest("POST", "/carlos/login");
        request.setContextPath("/carlos");
        request.setRemoteAddr("127.0.0.1");
        response = new MockHttpServletResponse();

        security = new Security();
        security.setSecurityNo(101);
        security.setProviderNo("999998");
        security.setUserName("jclinician");

        provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Jane");
        provider.setLastName("Clinician");
        provider.setStatus("1");

        when(providerPreferenceDao.find("999998")).thenReturn(new ProviderPreference());
        when(providerManager.getProvider("999998")).thenReturn(provider);
    }

    @Test
    @DisplayName("should pre-load records and never rotate session or register user when facility lookup throws")
    void shouldLeaveNoRegisteredSession_whenPreLoadFacilityLookupFails() {
        MockHttpSession preAuthSession = (MockHttpSession) request.getSession(true);
        when(providerDao.getFacilityIds("999998")).thenThrow(new IllegalStateException("DB unreachable"));
        AtomicBoolean failureCallbackInvoked = new AtomicBoolean(false);

        PrimarySessionCompletionRequest req = PrimarySessionCompletionRequest
                .builder(request, response, security, STR_AUTH)
                .remoteIp("127.0.0.1")
                .oneIdPreActivationFailureCallback(grant -> failureCallbackInvoked.set(true))
                .build();

        assertThatThrownBy(() -> service.completePrimarySession(req))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("DB unreachable");

        assertThat(preAuthSession.isInvalid()).isTrue();
        assertThat(request.getSession(false)).isNull();
        verify(userSessionManager, never()).registerUserSession(any(), any());
        assertThat(failureCallbackInvoked).isTrue();
    }

    @Test
    @DisplayName("should hold PENDING_PRIMARY_COMPLETION during attribute population and clear it after registration")
    void shouldHoldPendingPrimaryCompletion_duringActivationAndClearAfterCommit() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        AtomicBoolean pendingObservedDuringRegistration = new AtomicBoolean(false);
        doAnswer(invocation -> {
            HttpSession active = invocation.getArgument(1);
            pendingObservedDuringRegistration.set(
                    Boolean.TRUE.equals(active.getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION)));
            return null;
        }).when(userSessionManager).registerUserSession(eq(101), any(HttpSession.class));

        CommittedOneIdPrimaryGrant committed =
                new CommittedOneIdPrimaryGrant("handle-abc", 55L, "deploy-on", 101);
        PrimarySessionCompletionRequest req = PrimarySessionCompletionRequest
                .builder(request, response, security, STR_AUTH)
                .remoteIp("127.0.0.1")
                .oneIdGrantCommitCallback((pending, fid) -> {
                    assertThat(pending).isFalse();
                    assertThat(fid).isEqualTo(10);
                    return committed;
                })
                .build();

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(req);

        assertThat(pendingObservedDuringRegistration).isTrue();
        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        HttpSession session = outcome.getSession();
        assertThat(session.getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION)).isNull();
        assertThat(session.getAttribute("user")).isEqualTo("999998");
        assertThat(session.getAttribute(SessionConstants.CURRENT_FACILITY)).isSameAs(facility);
        assertThat(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE)).isEqualTo("handle-abc");
        assertThat(LoggedInInfo.getLoggedInInfoFromSession(session)).isNotNull();
        assertThat(session.getMaxInactiveInterval()).isEqualTo(7200);
        // Legacy ONE ID session keys MUST remain strictly null.
        assertThat(session.getAttribute("oneid_token")).isNull();
        assertThat(session.getAttribute("oneIdEmail")).isNull();
        assertThat(session.getAttribute("delegateOneIdEmail")).isNull();
    }

    @Test
    @DisplayName("should reject concurrent LoginFilter check while PENDING_PRIMARY_COMPLETION is held")
    void shouldRejectConcurrentRequest_whenPendingPrimaryCompletionIsTrue() throws Exception {
        MockHttpServletRequest concurrentReq = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        concurrentReq.setContextPath("/carlos");
        MockHttpServletResponse concurrentResp = new MockHttpServletResponse();
        HttpSession incomplete = concurrentReq.getSession(true);
        incomplete.setAttribute("user", "999998");
        incomplete.setAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION, Boolean.TRUE);
        FilterChain chain = mock(FilterChain.class);

        new LoginFilter().doFilter(concurrentReq, concurrentResp, chain);

        verify(chain, never()).doFilter(any(), any());
        assertThat(concurrentResp.getRedirectedUrl()).contains("/logoutPage");
    }

    @Test
    @DisplayName("should preserve OAuth 1 nonces across session rotation and discard unrelated pre-auth attributes")
    void shouldPreserveOAuthNonces_acrossSessionRotation() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        MockHttpSession oldSession = (MockHttpSession) request.getSession(true);
        String nonce = OAuthAuthorizationSessionState.stageNonce(oldSession, "req-token-1");
        oldSession.setAttribute("stalePreAuthAttr", "should-be-dropped");

        PrimarySessionCompletionRequest req = PrimarySessionCompletionRequest
                .builder(request, response, security, STR_AUTH)
                .build();

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(req);
        HttpSession rotated = outcome.getSession();

        assertThat(oldSession.isInvalid()).isTrue();
        assertThat(rotated).isNotSameAs(oldSession);
        assertThat(rotated.getAttribute("stalePreAuthAttr")).isNull();
        assertThat(OAuthAuthorizationSessionState.consumeNonce(rotated, "req-token-1", nonce)).isTrue();
    }

    @Test
    @DisplayName("should handle zero assigned facilities with deferred fallback assignment and zero-active null guard")
    void shouldHandleZeroAssignedFacilities_forActiveFallbackAndZeroActiveNullGuard() {
        // Case 0: If grant commit fails, fallback facility MUST NOT be assigned to provider!
        Facility fallback = new Facility();
        fallback.setId(42);
        when(providerDao.getFacilityIds("999998")).thenReturn(Collections.emptyList());
        when(facilityDao.findAll(true)).thenReturn(List.of(fallback));
        when(facilityDao.find(42)).thenReturn(fallback);

        assertThatThrownBy(() -> service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdGrantCommitCallback((pending, fid) -> {
                            throw new IllegalStateException("grant commit failed");
                        })
                        .build()))
                .isInstanceOf(IllegalStateException.class);
        verify(providerDao, never()).addProviderToFacility("999998", 42);

        // Case 1: >= 1 active facility assigns first active facility after activation succeeds
        MockHttpServletRequest req1 = new MockHttpServletRequest("POST", "/carlos/login");
        req1.setContextPath("/carlos");
        PrimarySessionCompletionOutcome assigned = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(req1, new MockHttpServletResponse(), security, STR_AUTH).build());

        verify(providerDao).addProviderToFacility("999998", 42);
        assertThat(assigned.getResolvedFacility()).isSameAs(fallback);
        assertThat(assigned.getSession().getAttribute(SessionConstants.CURRENT_FACILITY)).isSameAs(fallback);

        // Case 2: 0 active facilities leaves currentFacility strictly null
        MockHttpServletRequest req2 = new MockHttpServletRequest("POST", "/carlos/login");
        req2.setContextPath("/carlos");
        when(facilityDao.findAll(true)).thenReturn(Collections.emptyList());

        PrimarySessionCompletionOutcome noneActive = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(req2, new MockHttpServletResponse(), security, STR_AUTH).build());

        assertThat(noneActive.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        assertThat(noneActive.getResolvedFacility()).isNull();
        assertThat(noneActive.getSession().getAttribute(SessionConstants.CURRENT_FACILITY)).isNull();
    }

    @Test
    @DisplayName("should stage multi-facility Direct ONE ID session, revalidate link/epoch/expiry, and promote atomically")
    void shouldStagePendingFacilityAndPromote_whenMultiFacilityDirectOneIdCompletes() {
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10, 11));
        CommittedOneIdPrimaryGrant staged =
                new CommittedOneIdPrimaryGrant("opaque-multi-handle", 77L, "deploy-on", 101);

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdGrantCommitCallback((pending, fid) -> {
                            assertThat(pending).isTrue();
                            assertThat(fid).isNull();
                            return staged;
                        })
                        .build());

        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.PENDING_FACILITY);
        assertThat(outcome.getSession().getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))
                .isEqualTo(Boolean.TRUE);
        assertThat(outcome.getSession().getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE))
                .isEqualTo("opaque-multi-handle");

        // Promote grant PENDING_FACILITY -> ACTIVE on /select_facility POST
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes("deploy-on");
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("opaque-multi-handle"));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(77L);
        grant.setDeploymentId(deployBytes);
        grant.setSecurityNo(101);
        grant.setExpectedProviderNo("999998");
        grant.setAccountGeneration(3L);
        grant.setLinkGeneration(3L);
        grant.setIdleExpiresAt(FIXED_NOW.plusSeconds(600));
        grant.setAbsoluteExpiresAt(FIXED_NOW.plusSeconds(3600));
        grant.setBrokerExpiresAt(FIXED_NOW.plusSeconds(1800));
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY);

        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(deployBytes);
        link.setSecurityNo(101);
        link.setExpectedProviderNo("999998");
        link.setLinkGeneration(3L);

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(101);
        epoch.setAccountGeneration(3L);

        when(browserGrantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));
        when(accountLinkDao.findByDeploymentAndSecurityNo(eq(deployBytes), eq(101))).thenReturn(Optional.of(link));
        when(securityEpochDao.findBySecurityNo(101)).thenReturn(Optional.of(epoch));
        when(browserGrantDao.promotePendingFacilityIfValid(77L, 11, FIXED_NOW)).thenReturn(1);

        // Expired grant MUST be refused!
        grant.setIdleExpiresAt(FIXED_NOW.minusSeconds(1));
        assertThat(service.promotePendingFacilityGrant("opaque-multi-handle", "999998", 11, "127.0.0.1")).isFalse();
        grant.setIdleExpiresAt(FIXED_NOW.plusSeconds(600));

        // Unlinked account MUST be refused!
        when(accountLinkDao.findByDeploymentAndSecurityNo(eq(deployBytes), eq(101))).thenReturn(Optional.empty());
        assertThat(service.promotePendingFacilityGrant("opaque-multi-handle", "999998", 11, "127.0.0.1")).isFalse();
        when(accountLinkDao.findByDeploymentAndSecurityNo(eq(deployBytes), eq(101))).thenReturn(Optional.of(link));

        // Valid grant + live link + matching epoch promotes atomically!
        boolean promoted = service.promotePendingFacilityGrant("opaque-multi-handle", "999998", 11, "127.0.0.1");
        assertThat(promoted).isTrue();
        assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        verify(browserGrantDao).promotePendingFacilityIfValid(77L, 11, FIXED_NOW);
        verify(auditService).record(
                eq("deploy-on"),
                eq("ONEID_FACILITY_SELECTED"),
                eq("SUCCESS"),
                eq(null),
                eq(101),
                eq(101),
                eq(77L),
                eq("127.0.0.1"),
                eq(null),
                eq("facilityId=11"));
    }

    @Test
    @DisplayName("should unregister and invalidate the new session without auditing or assigning a facility when revoked mid-login")
    void shouldAuditNothingAndAssignNoFacility_whenRevokedAfterRegistration() {
        Facility fallback = new Facility();
        fallback.setId(42);
        when(providerDao.getFacilityIds("999998")).thenReturn(Collections.emptyList());
        when(facilityDao.findAll(true)).thenReturn(List.of(fallback));
        when(facilityDao.find(42)).thenReturn(fallback);

        AtomicReference<HttpSession> registered = new AtomicReference<>();
        doAnswer(invocation -> {
            registered.set(invocation.getArgument(1));
            return null;
        }).when(userSessionManager).registerUserSession(eq(101), any(HttpSession.class));
        AtomicBoolean revocationAskedAfterRegistration = new AtomicBoolean(false);
        AtomicBoolean audited = new AtomicBoolean(false);

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .nativeAuditRecorder(data -> audited.set(true))
                        .revokedSinceAuthentication(() -> {
                            revocationAskedAfterRegistration.set(registered.get() != null);
                            return true;
                        })
                        .build());

        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.REVOKED);
        assertThat(outcome.getSession()).isNull();
        assertThat(revocationAskedAfterRegistration).isTrue();
        assertThat(audited).isFalse();
        verify(providerDao, never()).addProviderToFacility(any(), anyInt());
        verify(userSessionManager).unregisterUserSession(101, registered.get());
        assertThat(((MockHttpSession) registered.get()).isInvalid()).isTrue();
    }

    @Test
    @DisplayName("should write the ONE ID sign-in audit after registration and the revocation check, beside the native audit")
    void shouldWriteOneIdSignInAudit_afterRegistrationAndRevocationCheck() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);
        AtomicReference<HttpSession> registered = new AtomicReference<>();
        doAnswer(invocation -> {
            registered.set(invocation.getArgument(1));
            return null;
        }).when(userSessionManager).registerUserSession(eq(101), any(HttpSession.class));
        List<String> steps = new ArrayList<>();

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdGrantCommitCallback((pending, fid) -> {
                            steps.add("grant");
                            return new CommittedOneIdPrimaryGrant("handle-audit", 77L, "deploy-on", 101);
                        })
                        .revokedSinceAuthentication(() -> {
                            steps.add(registered.get() != null ? "revocation-check-after-registration" : "early");
                            return false;
                        })
                        .nativeAuditRecorder(data -> steps.add("native-audit"))
                        .oneIdActivationAuditRecorder(() -> steps.add("oneid-audit"))
                        .build());

        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        assertThat(steps).containsExactly(
                "grant", "revocation-check-after-registration", "native-audit", "oneid-audit");
    }

    @Test
    @DisplayName("should write no ONE ID sign-in audit and clean up the grant when the sign-in is revoked during completion")
    void shouldWriteNoOneIdSignInAudit_whenRevokedDuringCompletion() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);
        CommittedOneIdPrimaryGrant committed =
                new CommittedOneIdPrimaryGrant("handle-revoked", 78L, "deploy-on", 101);
        AtomicReference<CommittedOneIdPrimaryGrant> compensated = new AtomicReference<>();
        AtomicBoolean audited = new AtomicBoolean(false);

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdGrantCommitCallback((pending, fid) -> committed)
                        .oneIdPreActivationFailureCallback(compensated::set)
                        .revokedSinceAuthentication(() -> true)
                        .oneIdActivationAuditRecorder(() -> audited.set(true))
                        .build());

        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.REVOKED);
        assertThat(audited).isFalse();
        assertThat(compensated.get()).isEqualTo(committed);
    }

    @Test
    @DisplayName("should run no ONE ID sign-in audit for a sign-in that committed no ONE ID grant")
    void shouldSkipOneIdSignInAudit_whenNoGrantWasCommitted() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);
        AtomicBoolean audited = new AtomicBoolean(false);

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdActivationAuditRecorder(() -> audited.set(true))
                        .build());

        assertThat(outcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        assertThat(audited).isFalse();
    }

    @Test
    @DisplayName("should invalidate and unregister failed new session and run ONE ID compensating cleanup on mid-activation failure")
    void shouldCleanUpFailedNewSessionAndGrant_whenMidActivationFails() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        CommittedOneIdPrimaryGrant committed =
                new CommittedOneIdPrimaryGrant("handle-rollback", 88L, "deploy-on", 101);
        AtomicReference<CommittedOneIdPrimaryGrant> compensated = new AtomicReference<>();
        AtomicReference<HttpSession> capturedNewSession = new AtomicReference<>();

        doAnswer(invocation -> {
            capturedNewSession.set(invocation.getArgument(1));
            return null;
        }).when(userSessionManager).registerUserSession(eq(101), any(HttpSession.class));

        PrimarySessionCompletionRequest req = PrimarySessionCompletionRequest
                .builder(request, response, security, STR_AUTH)
                .oneIdGrantCommitCallback((pending, fid) -> committed)
                .nativeAuditRecorder(data -> {
                    throw new IllegalStateException("audit failure after registration");
                })
                .oneIdPreActivationFailureCallback(compensated::set)
                .build();

        assertThatThrownBy(() -> service.completePrimarySession(req))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("audit failure after registration");

        HttpSession failedSession = capturedNewSession.get();
        assertThat(failedSession).isNotNull();
        verify(userSessionManager).unregisterUserSession(101, failedSession);
        assertThat(((MockHttpSession) failedSession).isInvalid()).isTrue();
        assertThat(compensated.get()).isEqualTo(committed);
    }

    @Test
    @DisplayName("should preserve committed session and ONE ID grant handle when post-commit redirect delivery fails")
    void shouldPreserveCommittedState_whenPostCommitRedirectThrowsIOException() throws Exception {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        CommittedOneIdPrimaryGrant committed =
                new CommittedOneIdPrimaryGrant("handle-survives-io", 91L, "deploy-on", 101);
        AtomicBoolean failureCallbackInvoked = new AtomicBoolean(false);

        PrimarySessionCompletionOutcome outcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .oneIdGrantCommitCallback((pending, fid) -> committed)
                        .oneIdPreActivationFailureCallback(g -> failureCallbackInvoked.set(true))
                        .build());

        HttpServletResponse failingResponse = mock(HttpServletResponse.class);
        doThrow(new IOException("client disconnected")).when(failingResponse).sendRedirect(any());

        assertThatThrownBy(() -> service.deliverPostCommitRedirect(
                failingResponse, "/carlos/provider/providercontrol", null))
                .isInstanceOf(IOException.class)
                .hasMessage("client disconnected");

        // Committed session, ONE ID grant handle, and durable grant remain intact for reconciliation.
        assertThat(((MockHttpSession) outcome.getSession()).isInvalid()).isFalse();
        assertThat(outcome.getSession().getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE))
                .isEqualTo("handle-survives-io");
        assertThat(outcome.getCommittedGrant()).isEqualTo(committed);
        assertThat(failureCallbackInvoked).isFalse();
        verify(userSessionManager, never()).unregisterUserSession(anyInt(), any());
        verify(browserGrantDao, never()).revokePendingFacilityGrant(any(), any());
    }

    @Test
    @DisplayName("should atomically revoke only PENDING_FACILITY grant and never destroy ACTIVE grant on failure")
    void shouldRevokeStagedGrantAndQueueCleanup_whenFacilitySelectionDenied() {
        String handle = "denied-facility-handle";
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(handle));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(99L);
        grant.setDeploymentId(OneIdExactBytes.toUtf8Bytes("deploy-on"));
        grant.setSecurityNo(101);
        grant.setExpectedProviderNo("999998");
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY);
        grant.setEncryptedAccessToken("{ONEID1}sealed");
        when(browserGrantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));
        when(browserGrantDao.revokePendingFacilityGrant(99L, FIXED_NOW)).thenReturn(1);

        service.revokePendingFacilityGrantOnFailure(handle, "UNAUTHORIZED_FACILITY", "127.0.0.1");

        assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(grant.getEncryptedAccessToken()).isNull();
        verify(browserGrantDao).revokePendingFacilityGrant(99L, FIXED_NOW);
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(99L, FIXED_NOW);

        // Already-ACTIVE grant MUST NOT be revoked by revokePendingFacilityGrantOnFailure!
        OneIdBrowserGrant activeGrant = new OneIdBrowserGrant();
        activeGrant.setId(100L);
        activeGrant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        String activeSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes("active-handle"));
        when(browserGrantDao.findByGrantHandleSha256(activeSha)).thenReturn(Optional.of(activeGrant));
        service.revokePendingFacilityGrantOnFailure("active-handle", "UNAUTHORIZED_FACILITY", "127.0.0.1");
        verify(browserGrantDao, never()).revokePendingFacilityGrant(eq(100L), any());
        verify(cleanupQueueDao, never()).transitionHeldToPendingByGrantId(eq(100L), any());
    }

    @Test
    @DisplayName("should apply mobileOptimized and fullSite flags consistently")
    void shouldSetMobileOrFullSiteFlag_whenMobileOptimizedRequested() {
        Facility facility = new Facility();
        facility.setId(10);
        when(providerDao.getFacilityIds("999998")).thenReturn(List.of(10));
        when(facilityDao.find(10)).thenReturn(facility);

        PrimarySessionCompletionOutcome mobileOutcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(request, response, security, STR_AUTH)
                        .mobileOptimized(true)
                        .submitType("Mobile")
                        .build());
        assertThat(mobileOutcome.getSession().getAttribute("mobileOptimized")).isEqualTo("true");
        assertThat(mobileOutcome.getSession().getAttribute("fullSite")).isNull();

        MockHttpServletRequest fullReq = new MockHttpServletRequest("POST", "/carlos/login");
        fullReq.setContextPath("/carlos");
        PrimarySessionCompletionOutcome fullOutcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(fullReq, new MockHttpServletResponse(), security, STR_AUTH)
                        .mobileOptimized(true)
                        .submitType("Full")
                        .build());
        assertThat(fullOutcome.getSession().getAttribute("fullSite")).isEqualTo("true");
        assertThat(fullOutcome.getSession().getAttribute("mobileOptimized")).isNull();
    }
}
