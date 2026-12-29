/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License,
 * version 3 or any later version.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionRequest;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies release/2026.08 coexistence contracts between ONE ID, DB-backed MFA lockout,
 * Mobile OAuth 2.0 session rotation/maintenance boundaries, and non-Ontario region gating.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID release/2026.08 coexistence contracts")
class OneIdReleaseCoexistenceUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-20T05:00:00Z");
    private static final String BASE32_SECRET = "JBSWY3DPEHPK3PXP";
    private static final String MOBILE_VERIFIED_ATTR = MobileBrowser.class.getName() + ".verifiedLogin";
    private static final String[] STR_AUTH = {"999998", "Test", "Doctor", "", "doctor", "30"};

    @Test
    @DisplayName("should pass null matchedStep to SecurityDao.recordMfaAttempt for malformed OTPs so lockout cannot be bypassed")
    void shouldRecordNullMatchedStep_whenOtpIsMalformed() {
        SecurityDao securityDao = mock(SecurityDao.class);
        Security security = new Security();
        security.setSecurityNo(77);
        when(securityDao.recordMfaAttempt(eq(security), isNull()))
                .thenReturn(SecurityDao.MfaAttempt.INVALID);

        SecurityDao.MfaAttempt attempt = NativeLocalAuthBridge.verifyTotpWithReplayGuard(
                securityDao, security, BASE32_SECRET, "not-six-digits", NOW);

        assertThat(attempt).isEqualTo(SecurityDao.MfaAttempt.INVALID);
        verify(securityDao).recordMfaAttempt(security, null);
    }

    @Test
    @DisplayName("should accept valid TOTP step and propagate BLOCKED lockout from SecurityDao.recordMfaAttempt")
    void shouldAcceptValidTotpAndPropagateBlockedLockout_fromSecurityDao() throws Exception {
        SecurityDao securityDao = mock(SecurityDao.class);
        Security security = new Security();
        security.setSecurityNo(78);
        long step = NOW.toEpochMilli() / 30_000L;
        String otp = computeTotp(BASE32_SECRET, step);

        when(securityDao.recordMfaAttempt(security, step))
                .thenReturn(SecurityDao.MfaAttempt.ACCEPTED)
                .thenReturn(SecurityDao.MfaAttempt.BLOCKED);

        assertThat(NativeLocalAuthBridge.verifyTotpWithReplayGuard(
                securityDao, security, BASE32_SECRET, otp, NOW))
                .isEqualTo(SecurityDao.MfaAttempt.ACCEPTED);
        assertThat(NativeLocalAuthBridge.verifyTotpWithReplayGuard(
                securityDao, security, BASE32_SECRET, otp, NOW))
                .isEqualTo(SecurityDao.MfaAttempt.BLOCKED);
    }

    @Test
    @DisplayName("should preserve MobileBrowser pending handles and record MFA only when mfaVerified is true")
    void shouldPreserveMobilePendingHandlesAndGateRecordMfa_onPrimarySessionCompletion() {
        ProviderManager providerManager = mock(ProviderManager.class);
        ProviderPreferenceDao providerPreferenceDao = mock(ProviderPreferenceDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
        UserSessionManager userSessionManager = mock(UserSessionManager.class);

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Test");
        provider.setLastName("Doctor");
        provider.setStatus("1");
        provider.setProviderType("doctor");

        Security security = new Security();
        security.setSecurityNo(501);
        security.setProviderNo("999998");
        security.setUserName("doc1");

        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(providerPreferenceDao.find("999998")).thenReturn(null);

        PrimarySessionCompletionService service = new PrimarySessionCompletionService(
                providerManager, providerPreferenceDao, providerDao, userPropertyDao, userSessionManager);

        long futureExpiry = Instant.now().getEpochSecond() + 300;
        MobileBrowser.Attempt attempt = new MobileBrowser.Attempt(
                "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijk123456", futureExpiry);

        // 1. Direct ONE ID login (mfaVerified=false): restores pending handles, MUST NOT set verifiedLogin.
        MockHttpServletRequest oneIdReq = new MockHttpServletRequest("POST", "/carlos/oneId/directChallenge");
        MockHttpSession oneIdOldSession = (MockHttpSession) oneIdReq.getSession(true);
        MobileBrowser.restore(oneIdOldSession, List.of(attempt));

        PrimarySessionCompletionOutcome oneIdOutcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(oneIdReq, new MockHttpServletResponse(), security, STR_AUTH)
                        .mfaVerified(false)
                        .build());

        assertThat(oneIdOutcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        assertThat(MobileBrowser.pending(oneIdOutcome.getSession()))
                .extracting(MobileBrowser.Attempt::id)
                .containsExactly(attempt.id());
        assertThat(oneIdOutcome.getSession().getAttribute(MOBILE_VERIFIED_ATTR)).isNull();
        assertThat(oneIdOutcome.getSession().getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION)).isNull();

        // 2. Native password+MFA login (mfaVerified=true): restores pending handles AND sets verifiedLogin.
        MockHttpServletRequest nativeReq = new MockHttpServletRequest("POST", "/carlos/login");
        MockHttpSession nativeOldSession = (MockHttpSession) nativeReq.getSession(true);
        MobileBrowser.restore(nativeOldSession, List.of(attempt));

        PrimarySessionCompletionOutcome nativeOutcome = service.completePrimarySession(
                PrimarySessionCompletionRequest.builder(nativeReq, new MockHttpServletResponse(), security, STR_AUTH)
                        .mfaVerified(true)
                        .build());

        assertThat(nativeOutcome.getStatus()).isEqualTo(PrimarySessionCompletionOutcome.Status.COMPLETED);
        assertThat(MobileBrowser.pending(nativeOutcome.getSession()))
                .extracting(MobileBrowser.Attempt::id)
                .containsExactly(attempt.id());
        assertThat(nativeOutcome.getSession().getAttribute(MOBILE_VERIFIED_ATTR)).isEqualTo(501);
        assertThat(nativeOutcome.getSession().getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION)).isNull();
    }

    @Test
    @DisplayName("should short-circuit /oauth2/consent to ALLOW during maintenance or startup pending without querying oneid tables")
    void shouldShortCircuitOauth2ConsentToAllow_duringMaintenanceOrStartupPending() {
        OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdBrowserGrantDao browserGrantDao = mock(OneIdBrowserGrantDao.class);
        OneIdAccountLinkDao accountLinkDao = mock(OneIdAccountLinkDao.class);
        OneIdSecurityEpochDao securityEpochDao = mock(OneIdSecurityEpochDao.class);
        OneIdFederatedDenyLatch denyLatch = new OneIdFederatedDenyLatch();
        SecurityDao securityDao = mock(SecurityDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        CdsImportMaintenanceService cdsMaintenanceService = mock(CdsImportMaintenanceService.class);

        OneIdGrantEnforcementService service = new OneIdGrantEnforcementService(
                profileLoader, browserGrantDao, accountLinkDao, securityEpochDao, denyLatch,
                securityDao, providerDao, securityInfoManager, cdsMaintenanceService,
                Clock.fixed(NOW, ZoneOffset.UTC));

        // Case A: cdsMaintenanceService throws RuntimeException (e.g., CdsJdbcAdmissionGuard during drain).
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenThrow(new IllegalStateException("maintenance hold"));
        MockHttpServletRequest reqA = new MockHttpServletRequest("GET", "/carlos/oauth2/consent");
        reqA.setContextPath("/carlos");
        reqA.setServletPath("/oauth2/consent");
        MockHttpSession sessionA = (MockHttpSession) reqA.getSession(true);
        sessionA.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-secret-1");

        assertThat(service.enforceDirectPrimarySession(reqA, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        verifyNoInteractions(browserGrantDao, profileLoader);

        // Case B: ClinicalStartupCoordinator not yet ready.
        org.mockito.Mockito.doReturn(false).when(cdsMaintenanceService).isClinicalAccessBlocked();
        ClinicalStartupCoordinator coordinator = mock(ClinicalStartupCoordinator.class);
        when(coordinator.isReady()).thenReturn(false);
        MockServletContext servletContext = new MockServletContext();
        servletContext.setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, coordinator);
        MockHttpServletRequest reqB = new MockHttpServletRequest(servletContext, "GET", "/carlos/oauth2/consent");
        reqB.setContextPath("/carlos");
        reqB.setServletPath("/oauth2/consent");
        MockHttpSession sessionB = (MockHttpSession) reqB.getSession(true);
        sessionB.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "grant-handle-secret-2");

        assertThat(service.enforceDirectPrimarySession(reqB, new MockHttpServletResponse()))
                .isEqualTo(OneIdGrantEnforcementService.EnforcementAction.ALLOW);
        verifyNoInteractions(browserGrantDao, profileLoader);
    }

    @Test
    @DisplayName("should skip all ONE ID table queries in onAccountGrantsRevoked outside Ontario")
    void shouldSkipOneIdQueries_whenNotOntarioRegion() {
        OneIdFeatureAvailability availability = mock(OneIdFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(false);
        OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdProfileConfigDao profileConfigDao = mock(OneIdProfileConfigDao.class);
        OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
        OneIdAccountLinkHistoryDao linkHistoryDao = mock(OneIdAccountLinkHistoryDao.class);
        OneIdSecurityEpochDao epochDao = mock(OneIdSecurityEpochDao.class);
        OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
        SecurityDao securityDao = mock(SecurityDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        OneIdFederatedDenyLatch denyLatch = new OneIdFederatedDenyLatch();

        OneIdLifecycleInvalidationService service = new OneIdLifecycleInvalidationService(
                availability, profileLoader, profileConfigDao, linkDao, linkHistoryDao,
                epochDao, grantDao, cleanupQueueDao, denyLatch, auditService,
                securityDao, providerDao, Clock.fixed(NOW, ZoneOffset.UTC));

        service.onAccountGrantsRevoked(501, "PASSWORD_CHANGED", 42, "999998", "127.0.0.1", "synthetic-handle");

        verifyNoInteractions(profileLoader, profileConfigDao, linkDao, linkHistoryDao,
                epochDao, grantDao, cleanupQueueDao, auditService, securityDao, providerDao);
    }

    private static String computeTotp(String base32Secret, long step) throws Exception {
        byte[] keyBytes = new Base32().decode(base32Secret);
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(keyBytes, "HmacSHA1"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
        int offset = hash[hash.length - 1] & 0x0F;
        int truncated = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & 0x7FFFFFFF;
        return String.format(Locale.ROOT, "%06d", truncated % 1_000_000);
    }
}
