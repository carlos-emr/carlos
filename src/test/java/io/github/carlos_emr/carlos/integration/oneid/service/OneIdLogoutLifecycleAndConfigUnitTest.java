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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdDiscoveryClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAuthorizationSessionState;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit and contract tests for Slice E logout/disconnect/back-channel logout, lifecycle
 * invalidation hooks, Draft/Validate/Activate profile workflow, OAuth 1.0a durable-token guard,
 * and edge/WAF/Tomcat/nginx redaction invariants.
 *
 * @since 2026-12-05
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID logout, lifecycle hooks, admin config, OAuth guard, and edge redaction")
class OneIdLogoutLifecycleAndConfigUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-05T07:10:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";

    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneIdTokenCleanupService cleanupService;
    private OneIdAccountLinkService linkService;
    private OneIdTokenValidator tokenValidator;
    private OneIdKeystoreAccess keystoreAccess;
    private OneIdFederatedDenyLatch denyLatch;
    private OneIdSecurityAuditService auditService;
    private SecurityDao securityDao;
    private SecurityManager securityManager;
    private CdsImportMaintenanceService cdsMaintenanceService;
    private OneIdLogoutService logoutService;

    @BeforeEach
    void setUp() {
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
        when(trustRoots.getDeploymentId()).thenReturn(DEPLOY_ID);
        when(profileLoader.getTrustRoots()).thenReturn(trustRoots);

        grantDao = mock(OneIdBrowserGrantDao.class);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        cleanupService = mock(OneIdTokenCleanupService.class);
        linkService = mock(OneIdAccountLinkService.class);
        tokenValidator = mock(OneIdTokenValidator.class);
        keystoreAccess = mock(OneIdKeystoreAccess.class);
        denyLatch = new OneIdFederatedDenyLatch();
        auditService = mock(OneIdSecurityAuditService.class);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-REF-E1");
        securityDao = mock(SecurityDao.class);
        securityManager = mock(SecurityManager.class);
        cdsMaintenanceService = mock(CdsImportMaintenanceService.class);

        logoutService = new OneIdLogoutService(
                profileLoader, grantDao, cleanupQueueDao, cleanupService, linkService,
                tokenValidator, keystoreAccess, denyLatch, auditService, securityDao,
                securityManager, cdsMaintenanceService, CLOCK);
    }

    @Test
    @DisplayName("should disconnect Step-Up without killing local CARLOS password session, and handle DB errors fail-closed")
    void shouldDisconnectStepUp_whilePreservingLocalPasswordSession() {
        String rawHandle = "stepup-handle-42";
        String handleSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(88L);
        grant.setGrantHandleSha256(handleSha);
        grant.setFlowMode(OneIdStepUpService.FLOW_MODE_STEP_UP);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        when(grantDao.findByGrantHandleSha256(handleSha)).thenReturn(Optional.of(grant));
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/oneId/disconnect");
        req.setContextPath("/carlos");
        MockHttpSession session = (MockHttpSession) req.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, rawHandle);

        MockHttpServletResponse resp = new MockHttpServletResponse();
        OneIdLogoutService.DisconnectOutcome out = logoutService.disconnect(req, resp, "127.0.0.1");

        assertThat(out.success()).isTrue();
        assertThat(out.localSessionInvalidated()).isFalse();
        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getAttribute("user")).isEqualTo("999998");
        assertThat(session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE)).isNull();
        assertThat(grant.getStatus()).isEqualTo(OneIdLogoutService.GRANT_STATUS_DISCONNECTED);
        assertThat(grant.getEncryptedAccessToken()).isNull();
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(88L, NOW);
        assertThat(resp.getHeaders("Set-Cookie")).anyMatch(h -> h.contains("Max-Age=0") && h.contains("Path=/carlos"));

        // Store exception during Direct disconnect still latches handle and invalidates session.
        String brokenHandle = "broken-direct-handle";
        String brokenSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(brokenHandle));
        when(grantDao.findByGrantHandleSha256(brokenSha)).thenThrow(new RuntimeException("DB outage"));
        MockHttpServletRequest directReq = new MockHttpServletRequest("POST", "/carlos/oneId/disconnect");
        directReq.setContextPath("/carlos");
        MockHttpSession directSession = (MockHttpSession) directReq.getSession(true);
        directSession.setAttribute("user", "999998");
        directSession.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, brokenHandle);

        OneIdLogoutService.DisconnectOutcome directOut =
                logoutService.disconnect(directReq, new MockHttpServletResponse(), "127.0.0.1");
        assertThat(directOut.success()).isTrue();
        assertThat(directOut.localSessionInvalidated()).isTrue();
        assertThat(directSession.isInvalid()).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(brokenSha)).isTrue();
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(brokenSha);
    }

    @Test
    @DisplayName("should defer broker logout via deny-latch during CDS maintenance and verify logoutReturn state across nodes")
    void shouldLatchDenyDuringCdsMaintenance_andValidateEndSessionReturnState() {
        // 1. CDS maintenance active -> latch handle with deferred reconciliation and avoid 503 redirect.
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);
        String maintHandle = "maint-handle-1";
        String maintSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(maintHandle));
        OneIdLogoutService.FullLogoutOutcome deferred = logoutService.handleFullCarlosLogout(
                maintHandle, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");
        assertThat(deferred.hadFederatedGrant()).isTrue();
        assertThat(deferred.brokerLogoutDeferred()).isTrue();
        assertThat(deferred.endSessionRedirectUrl()).isNull();
        assertThat(denyLatch.isGrantHandleDenied(maintSha)).isTrue();
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(maintSha);

        // 2. Normal flow with shared OneIdAuthAttemptDao -> verify logoutReturn works from a second node instance.
        OneIdAuthAttemptDao attemptDao = mock(OneIdAuthAttemptDao.class);
        AtomicReference<OneIdAuthAttempt> storedAttempt = new AtomicReference<>();
        doAnswer(inv -> {
            OneIdAuthAttempt a = inv.getArgument(0);
            a.setId(777L);
            storedAttempt.set(a);
            return null;
        }).when(attemptDao).persist(any(OneIdAuthAttempt.class));
        when(attemptDao.findByStateSha256(any())).thenAnswer(inv -> {
            OneIdAuthAttempt a = storedAttempt.get();
            return (a != null && a.getStateSha256().equals(inv.getArgument(0))) ? Optional.of(a) : Optional.empty();
        });
        when(attemptDao.claimAtomically(eq(777L), eq(OneIdLogoutService.STATUS_LOGOUT_PENDING),
                eq(OneIdLogoutService.STATUS_LOGOUT_CONFIRMED), eq(NOW))).thenReturn(1, 0);

        OneIdLogoutService node1 = new OneIdLogoutService(
                profileLoader, grantDao, cleanupQueueDao, cleanupService, linkService,
                tokenValidator, keystoreAccess, denyLatch, auditService, securityDao,
                securityManager, cdsMaintenanceService, attemptDao, CLOCK);
        OneIdLogoutService node2 = new OneIdLogoutService(
                profileLoader, grantDao, cleanupQueueDao, cleanupService, linkService,
                tokenValidator, keystoreAccess, denyLatch, auditService, securityDao,
                securityManager, cdsMaintenanceService, attemptDao, CLOCK);

        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(false);
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setClientId("carlos-pst-client");
        profile.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        when(profileLoader.decryptSecrets(cfg)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);

        String normalHandle = "normal-handle-1";
        String normalSha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(normalHandle));
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(99L);
        grant.setSecurityNo(202);
        grant.setGrantHandleSha256(normalSha);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        when(grantDao.findByGrantHandleSha256(normalSha)).thenReturn(Optional.of(grant));

        OneIdTokenCleanupQueue qRow = new OneIdTokenCleanupQueue();
        when(cleanupQueueDao.findByGrantId(99L)).thenReturn(Optional.of(qRow));
        when(cleanupService.decryptIdTokenHint(qRow)).thenReturn(Optional.of("outer.jwe.id.token"));
        when(cleanupService.revokeGrantTokensNow(eq(99L), any(), eq(OneIdLogoutService.BROWSER_REVOKE_TIMEOUT), any()))
                .thenReturn(OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED);

        OneIdLogoutService.FullLogoutOutcome fullOut = node1.handleFullCarlosLogout(
                normalHandle, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(fullOut.brokerLogoutDeferred()).isFalse();
        assertThat(fullOut.endSessionRedirectUrl())
                .startsWith("https://login.pst.oneidfederation.ehealthontario.ca/oidc/connect/endSession?")
                .contains("client_id=carlos-pst-client")
                .contains("id_token_hint=outer.jwe.id.token")
                .contains("post_logout_redirect_uri=");

        String stateParam = fullOut.endSessionRedirectUrl().replaceAll(".*state=([0-9a-f]{32}).*", "$1");
        // Verify consumption works on a DIFFERENT node (node2) via shared DB storage!
        OneIdLogoutService.LogoutReturnState first = node2.inspectLogoutReturn(stateParam);
        assertThat(first.stateVerified()).isTrue();
        assertThat(first.localLogoutComplete()).isTrue();
        assertThat(first.revocationStatus()).isEqualTo("ACKNOWLEDGED");
        assertThat(first.brokerLogoutStatus()).isEqualTo("CONFIRMED");

        // Replayed / stale return state is passive and never confirmed twice.
        OneIdLogoutService.LogoutReturnState replay = node2.inspectLogoutReturn(stateParam);
        assertThat(replay.stateVerified()).isFalse();
        assertThat(replay.brokerLogoutStatus()).isEqualTo("UNCONFIRMED");
    }

    @Test
    @DisplayName("should enforce disabled default and revoke grants by broker_sid on Back-Channel Logout 1.0")
    void shouldGateBackchannelLogoutByConfig_andRevokeGrantsWhenEnabled() {
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileGeneration(1L);
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setInboundBackchannelLogoutEnabled(false);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        when(profileLoader.decryptSecrets(cfg)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);

        String validLogoutJws = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                + ".e30.c2ln";

        // Disabled by default -> 404.
        assertThat(logoutService.handleBackchannelLogout(validLogoutJws, "127.0.0.1").httpStatus()).isEqualTo(404);

        // Enabled -> malformed token is rejected before touching keystore/decryptSecrets.
        profile.setInboundBackchannelLogoutEnabled(true);
        assertThat(logoutService.handleBackchannelLogout("not-a-jwt", "127.0.0.1").httpStatus()).isEqualTo(400);
        verify(profileLoader, never()).decryptSecrets(any());

        // Valid compact JWS -> validates logout_token and revokes active grant matching broker_sid.
        byte[] sid = OneIdExactBytes.toUtf8Bytes("broker-sid-77");
        byte[] iss = OneIdExactBytes.toUtf8Bytes(profile.getIssuer());
        when(tokenValidator.verifyLogoutTokenClaims(eq(profile), eq(1L), eq(validLogoutJws), any(), any()))
                .thenReturn(new OneIdVerifiedLogoutToken(iss, null, sid, "jti-bcl-1", NOW, NOW.plusSeconds(300)));

        OneIdBrowserGrant active = new OneIdBrowserGrant();
        active.setId(301L);
        active.setGrantHandleSha256("a".repeat(64));
        active.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        active.setEncryptedAccessToken("{ONEID1}secret");
        when(grantDao.findActiveByBrokerSid(cfg.getDeploymentId(), sid)).thenReturn(List.of(active));

        OneIdLogoutService.BackchannelLogoutOutcome ok = logoutService.handleBackchannelLogout(validLogoutJws, "127.0.0.1");
        assertThat(ok.httpStatus()).isEqualTo(200);
        assertThat(active.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(active.getEncryptedAccessToken()).isNull();
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(301L, NOW);
    }

    @Test
    @DisplayName("should sever links scoped to deployment with supportRef, and keep MFA reset scoped to single user")
    void shouldSeverLinksAndBumpGenerations_onLifecycleInvalidationHooks() {
        OneIdFeatureAvailability availability = mock(OneIdFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdAccountLinkDao lDao = mock(OneIdAccountLinkDao.class);
        OneIdAccountLinkHistoryDao hDao = mock(OneIdAccountLinkHistoryDao.class);
        OneIdSecurityEpochDao eDao = mock(OneIdSecurityEpochDao.class);
        ProviderDao provDao = mock(ProviderDao.class);

        OneIdLifecycleInvalidationService lifecycle = new OneIdLifecycleInvalidationService(
                availability, profileLoader, cfgDao, lDao, hDao, eDao, grantDao, cleanupQueueDao,
                denyLatch, auditService, securityDao, provDao, CLOCK);

        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(DEPLOY_ID);
        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(deployBytes);
        link.setSecurityNo(202);
        link.setExpectedProviderNo("999998");
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://login.pst.oneidfederation.ehealthontario.ca"));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes("sub-202"));
        link.setSubjectFingerprint("f".repeat(64));
        when(lDao.findByDeploymentAndSecurityNo(deployBytes, 202)).thenReturn(Optional.of(link));

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(202);
        epoch.setAccountGeneration(3L);
        when(eDao.findBySecurityNoForUpdate(202)).thenReturn(Optional.of(epoch));

        // Reassigning provider_no severs ONLY this deployment's link, sets supportRef on history, bumps epoch to 4.
        lifecycle.onSecurityUpdated(202, "999998", "777777", false, 907, "admin1", "127.0.0.1");
        ArgumentCaptor<OneIdAccountLinkHistory> histCaptor = ArgumentCaptor.forClass(OneIdAccountLinkHistory.class);
        verify(hDao).persist(histCaptor.capture());
        assertThat(histCaptor.getValue().getSupportRef()).isNotBlank();
        assertThat(histCaptor.getValue().getReasonNote()).isNull();
        assertThat(histCaptor.getValue().getActorSecurityNo()).isEqualTo(907);
        verify(lDao).deleteByDeploymentAndSecurityNo(deployBytes, 202);
        verify(lDao, never()).deleteBySecurityNo(any());
        verify(grantDao).revokeByDeploymentAndSecurityNo(deployBytes, 202, NOW);
        assertThat(epoch.getAccountGeneration()).isEqualTo(4L);

        // Per-user MFA reset bumps ONLY that user's account_generation (4 -> 5), NEVER deployment-wide direct_mode_generation.
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setDirectModeGeneration(2L);
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(cfg));
        lifecycle.onMfaReset(202, "admin1", "127.0.0.1");
        assertThat(epoch.getAccountGeneration()).isEqualTo(5L);
        assertThat(cfg.getDirectModeGeneration()).isEqualTo(2L);
    }

    @Test
    @DisplayName("Disable and Reconcile hides Direct ONE ID login as soon as the change commits")
    void shouldHideDirectLogin_whenReconciliationCommits() {
        OneIdFeatureAvailability ontario = new OneIdFeatureAvailability(() -> "ON");
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        cfg.setActiveProfileJson("{}");
        cfg.setDirectLoginEnabled(true);
        when(cfgDao.findByDeploymentId(cfg.getDeploymentId())).thenReturn(Optional.of(cfg));
        when(cfgDao.findByDeploymentIdForUpdate(cfg.getDeploymentId())).thenReturn(Optional.of(cfg));
        OneIdLifecycleInvalidationService lifecycle = new OneIdLifecycleInvalidationService(
                ontario, profileLoader, cfgDao, mock(OneIdAccountLinkDao.class), mock(OneIdAccountLinkHistoryDao.class),
                mock(OneIdSecurityEpochDao.class), grantDao, cleanupQueueDao, denyLatch, auditService,
                securityDao, mock(ProviderDao.class), CLOCK);
        OneIdKeyring keyring = OneIdKeyring.generate(1, new java.security.SecureRandom());
        BooleanSupplier buttonVisible = () -> OneIdLoginPageBootstrap.prepareWithDependencies(
                new MockHttpServletRequest("GET", "/carlos/index"), ontario, profileLoader.getTrustRoots(),
                cfgDao, keyring, CLOCK).directLoginEnabled();

        OneIdLoginPageBootstrap.invalidateCache();
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(buttonVisible.getAsBoolean()).isTrue();
            lifecycle.disableAndReconcileLinks(907, "ADMIN_RECOVERY", "192.0.2.7");
            assertThat(cfg.isDirectLoginEnabled()).isFalse();
            assertThat(buttonVisible.getAsBoolean()).isTrue();
            TransactionSynchronizationUtils.triggerAfterCommit();
            assertThat(buttonVisible.getAsBoolean()).isFalse();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            OneIdLoginPageBootstrap.invalidateCache();
        }
    }

    @Test
    @DisplayName("should name the affected account as subject and the administrator as actor in the audit")
    void shouldNameTheAccountAndTheAdministrator_inTheAudit() {
        OneIdAccountLinkDao links = mock(OneIdAccountLinkDao.class);
        OneIdAccountLinkHistoryDao history = mock(OneIdAccountLinkHistoryDao.class);
        OneIdFeatureAvailability ontario = mock(OneIdFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        OneIdLifecycleInvalidationService lifecycle = new OneIdLifecycleInvalidationService(
                ontario, profileLoader, mock(OneIdProfileConfigDao.class), links, history,
                mock(OneIdSecurityEpochDao.class), grantDao, cleanupQueueDao, denyLatch, auditService,
                securityDao, mock(ProviderDao.class), CLOCK);
        byte[] deployment = OneIdExactBytes.toUtf8Bytes(DEPLOY_ID);

        lifecycle.onAccountGrantsRevoked(202, "ADMIN_EDIT", 907, "900907", "192.0.2.7", null);
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_LIFECYCLE_INVALIDATION"), eq("SUCCESS"),
                eq("ADMIN_EDIT"), eq(202), eq(907), isNull(), eq("192.0.2.7"), isNull(), contains("900907"));

        // An account whose login is gone is unlinked by the maintenance run.
        OneIdAccountLink orphan = new OneIdAccountLink();
        orphan.setDeploymentId(deployment);
        orphan.setSecurityNo(203);
        orphan.setExpectedProviderNo("900203");
        when(links.findAllByDeploymentId(deployment)).thenReturn(List.of(orphan));
        when(links.findByDeploymentAndSecurityNo(deployment, 203)).thenReturn(Optional.of(orphan));
        lifecycle.disableAndReconcileLinks(907, "ADMIN_RECOVERY", "192.0.2.7");
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_LIFECYCLE_INVALIDATION"), eq("SUCCESS"),
                eq("BULK_RECONCILE_MISMATCH"), eq(203), eq(907), isNull(), eq("192.0.2.7"), isNull(), any());
        verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_DISABLE_AND_RECONCILE"), eq("SUCCESS"),
                eq("ADMIN_RECOVERY"), isNull(), eq(907), isNull(), eq("192.0.2.7"), isNull(), any());
        ArgumentCaptor<OneIdAccountLinkHistory> kept = ArgumentCaptor.forClass(OneIdAccountLinkHistory.class);
        verify(history).persist(kept.capture());
        assertThat(kept.getValue().getActorSecurityNo()).isEqualTo(907);
    }

    @Test
    @DisplayName("should leave an audit row naming the account when the password for removing the link is wrong")
    void shouldLeaveAnAuditRow_whenThePasswordForUnlinkingIsWrong() {
        Security login = new Security();
        login.setSecurityNo(202);
        login.setPassword(UUID.randomUUID().toString());
        when(securityDao.find(202)).thenReturn(login);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInSecurity(login);
        MockHttpServletRequest unlink = new MockHttpServletRequest("POST", "/carlos/oneId/unlink");
        LoggedInInfo.setLoggedInInfoIntoSession(unlink.getSession(true), user);

        try {
            OneIdLogoutService.UnlinkOutcome outcome = logoutService.unlinkSelf(
                    unlink, new MockHttpServletResponse(), "FAKE-guess", null, "192.0.2.8");

            assertThat(outcome.success()).isFalse();
            assertThat(outcome.supportRef()).isEqualTo("ONEID-REF-E1");
            verify(auditService).record(eq(DEPLOY_ID), eq("ONEID_UNLINK_PROOF_FAILED"), eq("DENIED"),
                    eq("INVALID_LOCAL_PASSWORD"), eq(202), eq(202), isNull(), eq("192.0.2.8"), isNull(), any());
            verify(linkService, never()).unlinkAccount(any());
        } finally {
            io.github.carlos_emr.carlos.login.LoginList.getLoginListInstance().remove("192.0.2.8");
        }
    }

    @Test
    @DisplayName("should hold a draft to the gateway checks at activation while the gateway is on, and to the identity checks alone while it is off")
    void shouldApplyGatewayChecksAtActivation_whenGatewayIsOn() {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) (i + 7);
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"),
                null,
                null,
                "https://emr.example/carlos",
                true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdProfileRuntimeLoader realLoader = new OneIdProfileRuntimeLoader(
                cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), cipher, null);
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                realLoader, new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);

        OneIdRegistrationProfile active = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        active.setClientId("carlos-pst-client");
        active.setCallbackUri("https://emr.example/carlos/oneId/callback");
        active.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        active.setSigningKeystorePath("/tmp/oneid-keystores/sign.p12");
        active.setActiveSigningKeyAlias("sign-2026");
        active.setProvisionalFields(Set.of());
        active.setGatewayClientId("gtwy-client-01");
        active.setGatewayMtlsKeystorePath("/tmp/oneid-keystores/gateway-mtls.p12");
        active.setGatewayMtlsKeyAlias("gtwy-mtls-2026");
        active.setGatewaySubscribedProductVersions(Map.of("DHDR", "1.0.0.0"));

        OneIdProfileConfig existing = new OneIdProfileConfig();
        existing.setDeploymentIdFromString(DEPLOY_ID);
        existing.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        existing.setProfileGeneration(3L);
        existing.setConfigVersion(9L);
        existing.setGatewayEnabled(true);
        existing.setActiveProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(active));
        existing.setEncryptedSecretsJson(realLoader.encryptSecrets(DEPLOY_ID,
                new OneIdProfileRuntimeLoader.ProfileSecrets("sign-pw", null, null, null, null, "mtls-pw", "gtwy-secret")));
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(existing));

        // A draft that is a valid identity profile but names a gateway product no request could
        // ever carry. Activated with the gateway on, it would close the gateway for everyone.
        OneIdRegistrationProfile draft = OneIdProfileRuntimeLoader.parseProfileJson(
                OneIdProfileRuntimeLoader.serializeProfileJson(active));
        draft.setGatewaySubscribedProductVersions(Map.of("DHDR 1.0.0.0", ""));
        existing.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));

        OneIdProfileConfigService.ConfigActionOutcome refused =
                configService.activateDraft(false, 1, "admin", "127.0.0.1");

        assertThat(refused.success()).isFalse();
        assertThat(refused.errors()).anyMatch(e -> e.contains("Gateway API product names"));
        // Nothing was activated: the profile in force, its generation and the grants are untouched.
        assertThat(existing.getActiveProfileJson()).isEqualTo(OneIdProfileRuntimeLoader.serializeProfileJson(active));
        assertThat(existing.getProfileGeneration()).isEqualTo(3L);
        verify(grantDao, never()).revokeAllNonRevokedByDeployment(any(), any());
        verify(grantDao, never()).clearAccessTokensByDeployment(any(), any());

        // The same draft activates while the gateway is off: identity activation does not look
        // at gateway fields, as before. Switching the gateway on later applies the gateway checks.
        existing.setGatewayEnabled(false);
        OneIdProfileConfigService.ConfigActionOutcome identityOnly =
                configService.activateDraft(false, 1, "admin", "127.0.0.1");
        assertThat(identityOnly.success()).isTrue();
        assertThat(configService.updateModeSwitches(false, true, true, 1, "admin", "127.0.0.1").success()).isFalse();

        // With the gateway on, a draft that passes the gateway checks activates.
        existing.setGatewayEnabled(true);
        draft.setGatewaySubscribedProductVersions(Map.of("DHDR", "1.0.0.0", "DHIR", "2.0.0.1"));
        draft.setApprovedResourceProfiles(List.of("http://fake.example/StructureDefinition/a"));
        existing.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        OneIdProfileConfigService.ConfigActionOutcome activated =
                configService.activateDraft(false, 1, "admin", "127.0.0.1");
        assertThat(activated.success()).isTrue();
        assertThat(OneIdProfileRuntimeLoader.parseProfileJson(existing.getActiveProfileJson())
                .getApprovedResourceProfiles()).containsExactly("http://fake.example/StructureDefinition/a");
    }

    @Test
    @DisplayName("should switch the gateway on and activate without a gateway client secret, which Ontario Health no longer issues")
    void shouldActivateWithTheGatewayOn_whenNoGatewaySecretIsStored() {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) (i + 9);
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"),
                null,
                null,
                "https://emr.example/carlos",
                true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdProfileRuntimeLoader realLoader = new OneIdProfileRuntimeLoader(
                cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), cipher, null);
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                realLoader, new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);

        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        draft.setClientId("carlos-pst-client");
        draft.setCallbackUri("https://emr.example/carlos/oneId/callback");
        draft.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        draft.setSigningKeystorePath("/tmp/oneid-keystores/sign.p12");
        draft.setActiveSigningKeyAlias("sign-2026");
        draft.setProvisionalFields(Set.of());
        draft.setGatewayClientId("gtwy-client-01");
        draft.setGatewayMtlsKeystorePath("/tmp/oneid-keystores/gateway-mtls.p12");
        draft.setGatewayMtlsKeyAlias("gtwy-mtls-2026");
        draft.setGatewaySubscribedProductVersions(Map.of("DHDR", "1.0.0.0"));

        OneIdProfileConfig existing = new OneIdProfileConfig();
        existing.setDeploymentIdFromString(DEPLOY_ID);
        existing.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        existing.setProfileGeneration(1L);
        existing.setConfigVersion(2L);
        existing.setActiveProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        existing.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        // The secrets hold a signing password but no gateway client secret.
        existing.setEncryptedSecretsJson(realLoader.encryptSecrets(DEPLOY_ID,
                new OneIdProfileRuntimeLoader.ProfileSecrets("sign-pw", null, null, null, null, null, null)));
        when(cfgDao.findByDeploymentId(any())).thenReturn(Optional.of(existing));
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(existing));

        assertThat(configService.updateModeSwitches(true, true, true, 1, "admin", "127.0.0.1").errors()).isEmpty();
        assertThat(existing.isGatewayEnabled()).isTrue();
        assertThat(configService.validateDraft(true, 1, "127.0.0.1").errors()).isEmpty();
        assertThat(configService.activateDraft(false, 1, "admin", "127.0.0.1").errors()).isEmpty();
        assertThat(existing.getProfileGeneration()).isEqualTo(2L);
    }

    @Test
    @DisplayName("should enforce optimistic locking, draft secret isolation, schema readiness on activate, and provisional-field refusal")
    void shouldEnforceConfigWorkflowRules_inOneIdProfileConfigService() {
        byte[] key = new byte[32];
        for (int i = 0; i < 32; i++) key[i] = (byte) (i + 5);
        OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(new OneIdKeyring(1, Map.of(1, key)));
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"),
                null,
                null,
                "https://emr.example/carlos",
                true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdProfileRuntimeLoader realLoader = new OneIdProfileRuntimeLoader(
                cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), cipher, null);
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));

        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                realLoader, new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);

        OneIdProfileConfig existing = new OneIdProfileConfig();
        existing.setDeploymentIdFromString(DEPLOY_ID);
        existing.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        existing.setConfigVersion(5L);
        existing.setEncryptedSecretsJson(realLoader.encryptSecrets(DEPLOY_ID,
                new OneIdProfileRuntimeLoader.ProfileSecrets("orig-sign-pw", null, null, null, null, null, "orig-gtwy-secret")));
        when(cfgDao.findByDeploymentId(any())).thenReturn(Optional.of(existing));
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(existing));

        // Build an otherwise completely valid profile so provisionalFields rejection is tested in isolation.
        OneIdRegistrationProfile validProfile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        validProfile.setClientId("carlos-pst-client");
        validProfile.setCallbackUri("https://emr.example/carlos/oneId/callback");
        validProfile.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        validProfile.setSigningKeystorePath("/tmp/oneid-keystores/sign.p12");
        validProfile.setActiveSigningKeyAlias("sign-2026");
        validProfile.setProvisionalFields(Set.of());

        // 1. Stale configVersion rejected.
        OneIdProfileConfigService.ConfigActionOutcome stale = configService.saveDraft(
                4L, validProfile, OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY, 1, "admin", "127.0.0.1");
        assertThat(stale.success()).isFalse();

        // 2. Masked sentinel preserves existing secrets on unrelated edit.
        OneIdProfileConfigService.ConfigActionOutcome saved = configService.saveDraft(
                5L, validProfile,
                new OneIdProfileRuntimeLoader.ProfileSecrets(
                        OneIdProfileConfigService.MASKED_SECRET_SENTINEL, null, null, null, null, null, ""),
                1, "admin", "127.0.0.1");
        assertThat(saved.success()).isTrue();
        assertThat(existing.getConfigVersion()).isEqualTo(6L);
        OneIdProfileRuntimeLoader.ProfileSecrets decrypted = realLoader.decryptSecrets(existing);
        assertThat(decrypted.signingKeystorePassword()).isEqualTo("orig-sign-pw");
        assertThat(decrypted.gatewayClientSecret()).isEqualTo("orig-gtwy-secret");

        // 3. Otherwise-valid profile with an unresolved provisionalField is specifically rejected for that field.
        validProfile.setProvisionalFields(Set.of("clientId"));
        existing.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(validProfile));
        OneIdProfileConfigService.ConfigActionOutcome invalid = configService.validateDraft(false, 1, "127.0.0.1");
        assertThat(invalid.success()).isFalse();
        assertThat(invalid.errors()).anyMatch(e -> e.contains("provisional") && e.contains("clientId"));
        assertThat(existing.getProfileStatus()).isEqualTo(OneIdProfileStatus.DRAFT.name());

        // 4. Activation rejects unready schema even if profile fields are valid.
        validProfile.setProvisionalFields(Set.of());
        existing.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(validProfile));
        when(schemaVerifier.verify()).thenReturn(
                new OneIdSchemaReadinessVerifier.ReadinessReport(false, List.of("oneid_browser_grant")));
        OneIdProfileConfigService.ConfigActionOutcome unready = configService.activateDraft(false, 1, "admin", "127.0.0.1");
        assertThat(unready.success()).isFalse();
        assertThat(unready.errors()).anyMatch(e -> e.contains("schema"));

        // 5. Draft secret edits while ACTIVE never overwrite active secrets until activateDraft() promotes them.
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService.ConfigActionOutcome firstActive = configService.activateDraft(false, 1, "admin", "127.0.0.1");
        assertThat(firstActive.success()).isTrue();
        assertThat(existing.getProfileStatus()).isEqualTo(OneIdProfileStatus.ACTIVE.name());

        long verAfterActive = existing.getConfigVersion();
        OneIdProfileConfigService.ConfigActionOutcome draftWhileActive = configService.saveDraft(
                verAfterActive, validProfile,
                new OneIdProfileRuntimeLoader.ProfileSecrets("new-draft-sign-pw", null, null, null, null, null, "new-draft-gtwy"),
                1, "admin", "127.0.0.1");
        assertThat(draftWhileActive.success()).isTrue();
        assertThat(realLoader.decryptSecrets(existing).signingKeystorePassword()).isEqualTo("orig-sign-pw");
        assertThat(realLoader.decryptDraftSecrets(existing).signingKeystorePassword()).isEqualTo("new-draft-sign-pw");

        OneIdProfileConfigService.ConfigActionOutcome promoted = configService.activateDraft(false, 1, "admin", "127.0.0.1");
        assertThat(promoted.success()).isTrue();
        assertThat(realLoader.decryptSecrets(existing).signingKeystorePassword()).isEqualTo("new-draft-sign-pw");
        verify(grantDao).revokeAllNonRevokedByDeployment(eq(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID)), eq(NOW));
        verify(cleanupQueueDao).transitionHeldToPendingByDeployment(eq(OneIdExactBytes.toUtf8Bytes(DEPLOY_ID)), eq(NOW));
    }

    /** A configuration service over one stored draft, with the published metadata read through {@code discovery}. */
    private OneIdProfileConfigService configServiceOver(OneIdProfileConfig stored, OneIdDiscoveryClient discovery) {
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"),
                null,
                null,
                "https://emr.example/carlos",
                true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        when(cfgDao.findByDeploymentId(any())).thenReturn(Optional.of(stored));
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(stored));
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                new OneIdProfileRuntimeLoader(cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), null, null),
                new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);
        configService.setDiscoveryClient(discovery);
        return configService;
    }

    private static OneIdRegistrationProfile confirmedPstDraft() {
        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        draft.setClientId("carlos-pst-client");
        draft.setCallbackUri("https://emr.example/carlos/oneId/callback");
        draft.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        draft.setSigningKeystorePath("/tmp/oneid-keystores/sign.p12");
        draft.setActiveSigningKeyAlias("sign-2026");
        draft.setProvisionalFields(Set.of());
        return draft;
    }

    private static OneIdProfileConfig storedDraft(OneIdRegistrationProfile draft) {
        OneIdProfileConfig stored = new OneIdProfileConfig();
        stored.setDeploymentIdFromString(DEPLOY_ID);
        stored.setProfileStatus(OneIdProfileStatus.DRAFT.name());
        stored.setConfigVersion(1L);
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(draft));
        return stored;
    }

    @Test
    @DisplayName("should compare the draft's issuer with the published one when a draft is validated, and never take it over")
    void shouldCompareTheIssuer_whenADraftIsValidated() {
        OneIdDiscoveryClient discovery = mock(OneIdDiscoveryClient.class);
        OneIdRegistrationProfile draft = confirmedPstDraft();

        // The published issuer is another one.
        OneIdProfileConfig stored = storedDraft(draft);
        String before = stored.getDraftProfileJson();
        OneIdDiscoveryClient.IssuerMismatchException mismatch = mock(OneIdDiscoveryClient.IssuerMismatchException.class);
        when(discovery.fetchAndValidate(any(), any())).thenThrow(mismatch);
        OneIdProfileConfigService.ConfigActionOutcome refused =
                configServiceOver(stored, discovery).validateDraft(false, 1, "127.0.0.1");
        assertThat(refused.success()).isFalse();
        assertThat(refused.errors()).containsExactly("oneid.admin.settings.error.issuerMismatch");
        assertThat(stored.getProfileStatus()).isEqualTo(OneIdProfileStatus.DRAFT.name());
        assertThat(stored.getDraftProfileJson()).isEqualTo(before);

        // The published settings cannot be read: that is said, and is not called a mismatch.
        org.mockito.Mockito.reset(discovery);
        when(discovery.fetchAndValidate(any(), any())).thenThrow(new IllegalStateException("HTTP 503"));
        OneIdProfileConfigService.ConfigActionOutcome unchecked =
                configServiceOver(stored, discovery).validateDraft(false, 1, "127.0.0.1");
        assertThat(unchecked.success()).isFalse();
        assertThat(unchecked.errors()).containsExactly("oneid.admin.settings.error.issuerUnchecked");

        // The published issuer is the draft's.
        org.mockito.Mockito.reset(discovery);
        OneIdProfileConfigService.ConfigActionOutcome valid =
                configServiceOver(stored, discovery).validateDraft(false, 1, "127.0.0.1");
        assertThat(valid.success()).isTrue();
        verify(discovery).fetchAndValidate(any(), any());
        assertThat(stored.getProfileStatus()).isEqualTo(OneIdProfileStatus.VALIDATED.name());

        // A draft that has other faults is not worth a call to the broker.
        org.mockito.Mockito.reset(discovery);
        draft.setClientId(null);
        assertThat(configServiceOver(storedDraft(draft), discovery).validateDraft(false, 1, "127.0.0.1").success())
                .isFalse();
        verify(discovery, never()).fetchAndValidate(any(), any());
    }

    @Test
    @DisplayName("should not activate a stored draft with a bare host as issuer until the corrected issuer is confirmed")
    void shouldAskForTheCorrectedIssuer_whenAStoredDraftHoldsTheBareHost() {
        OneIdRegistrationProfile draft = confirmedPstDraft();
        draft.setIssuer("https://login.pst.oneidfederation.ehealthontario.ca");
        OneIdProfileConfig stored = storedDraft(draft);
        OneIdProfileConfigService configService = configServiceOver(stored, mock(OneIdDiscoveryClient.class));

        for (OneIdProfileConfigService.ConfigActionOutcome outcome : List.of(
                configService.validateDraft(false, 1, "127.0.0.1"),
                configService.activateDraft(true, 1, "admin", "127.0.0.1"))) {
            assertThat(outcome.success()).isFalse();
            assertThat(outcome.errors()).singleElement().asString().contains("provisional").contains("issuer");
        }
        assertThat(stored.getActiveProfileJson()).isNull();

        // Saved from the page with the confirmation, the published issuer goes into force.
        OneIdRegistrationProfile confirmed =
                OneIdProfileRuntimeLoader.parseDraftProfileJson(stored.getDraftProfileJson());
        confirmed.setProvisionalFields(Set.of());
        stored.setDraftProfileJson(OneIdProfileRuntimeLoader.serializeProfileJson(confirmed));
        assertThat(configService.activateDraft(true, 1, "admin", "127.0.0.1").success()).isTrue();
        assertThat(OneIdProfileRuntimeLoader.parseProfileJson(stored.getActiveProfileJson()).getIssuer())
                .isEqualTo("https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc");
    }

    @Test
    @DisplayName("should skip outbox delivery without exhausting notices when mail sender is unconfigured")
    void shouldSkipOutboxDeliveryWithoutExhaustion_whenMailSenderUnconfigured() {
        OneIdFeatureAvailability avail = mock(OneIdFeatureAvailability.class);
        when(avail.isOntarioBillingRegion()).thenReturn(true);
        OneIdNotificationOutboxService outbox = mock(OneIdNotificationOutboxService.class);
        JavaMailSenderImpl blankMail = new JavaMailSenderImpl();
        blankMail.setHost("");

        OneIdCleanupScheduler scheduler = new OneIdCleanupScheduler(
                avail, profileLoader, mock(OneIdAuthAttemptDao.class), mock(OneIdConsumedTokenJtiDao.class),
                grantDao, cleanupQueueDao, cleanupService, outbox, keystoreAccess, denyLatch,
                auditService, cdsMaintenanceService, blankMail, CLOCK);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

        OneIdCleanupScheduler.CleanupCycleSummary summary = scheduler.runCleanupCycle();
        assertThat(summary.skipped()).isFalse();
        assertThat(summary.notificationsDelivered()).isZero();
        verify(outbox, never()).processDueDeliveries(any(), anyInt());
    }

    @Test
    @DisplayName("should queue the tokens of ended grants before revoking what is due, and go on when that fails")
    void shouldQueueTokensOfEndedGrants_beforeRevokingDueTokens() {
        OneIdFeatureAvailability avail = mock(OneIdFeatureAvailability.class);
        when(avail.isOntarioBillingRegion()).thenReturn(true);
        OneIdCleanupScheduler scheduler = new OneIdCleanupScheduler(
                avail, profileLoader, mock(OneIdAuthAttemptDao.class), mock(OneIdConsumedTokenJtiDao.class),
                grantDao, cleanupQueueDao, cleanupService, mock(OneIdNotificationOutboxService.class), keystoreAccess,
                denyLatch, auditService, cdsMaintenanceService, CLOCK);
        OneIdProfileConfig config = new OneIdProfileConfig();
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST))));
        when(profileLoader.decryptSecrets(config)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);

        assertThat(scheduler.runCleanupCycle().skipped()).isFalse();
        InOrder order = inOrder(cleanupQueueDao, cleanupService);
        order.verify(cleanupQueueDao).transitionHeldToPendingByEndedGrant(eq(NOW), anyInt());
        order.verify(cleanupService).processDueRevocations(any(), anyInt(), any());

        when(cleanupQueueDao.transitionHeldToPendingByEndedGrant(any(), anyInt()))
                .thenThrow(new IllegalStateException("synthetic failure"));
        assertThat(scheduler.runCleanupCycle().skipped()).isFalse();
        verify(cleanupService, times(2)).processDueRevocations(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should run the clean-up again after a run that ended in a Java error, and say so in the log")
    void shouldKeepTheScheduleAlive_afterAJavaError() {
        OneIdFeatureAvailability avail = mock(OneIdFeatureAvailability.class);
        when(avail.isOntarioBillingRegion()).thenThrow(new NoClassDefFoundError("FAKE missing class"));
        OneIdCleanupScheduler scheduler = new OneIdCleanupScheduler(
                avail, profileLoader, mock(OneIdAuthAttemptDao.class), mock(OneIdConsumedTokenJtiDao.class),
                grantDao, cleanupQueueDao, cleanupService, mock(OneIdNotificationOutboxService.class), keystoreAccess,
                denyLatch, auditService, cdsMaintenanceService, CLOCK);

        // An executor never runs a periodic task again once it has thrown anything.
        try (LogCapture log = LogCapture.forLogger(OneIdCleanupScheduler.class)) {
            assertThatCode(() -> ReflectionTestUtils.invokeMethod(scheduler, "invokeScheduledCycleSafely"))
                    .doesNotThrowAnyException();
            assertThat(log.messages()).singleElement().asString().contains("NoClassDefFoundError");
        }
    }

    @Test
    @DisplayName("should erase tokens a day after their end, and revoke what is due when that fails")
    void shouldEraseTokens_aDayAfterTheirEnd() {
        OneIdFeatureAvailability avail = mock(OneIdFeatureAvailability.class);
        when(avail.isOntarioBillingRegion()).thenReturn(true);
        OneIdCleanupScheduler scheduler = new OneIdCleanupScheduler(
                avail, profileLoader, mock(OneIdAuthAttemptDao.class), mock(OneIdConsumedTokenJtiDao.class),
                grantDao, cleanupQueueDao, cleanupService, mock(OneIdNotificationOutboxService.class), keystoreAccess,
                denyLatch, auditService, cdsMaintenanceService, CLOCK);
        OneIdProfileConfig config = new OneIdProfileConfig();
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST))));
        when(profileLoader.decryptSecrets(config)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        when(cleanupQueueDao.eraseTokensRetainedBefore(any(), any(), anyInt()))
                .thenThrow(new IllegalStateException("synthetic failure"));

        assertThat(scheduler.runCleanupCycle().skipped()).isFalse();

        verify(cleanupQueueDao).eraseTokensRetainedBefore(eq(NOW.minus(Duration.ofHours(24))), eq(NOW), anyInt());
        verify(cleanupQueueDao).transitionHeldToPendingByEndedGrant(eq(NOW), anyInt());
        verify(cleanupService).processDueRevocations(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should require independent local proof for OAuth 1.0a approval on Direct ONE ID primary sessions")
    void shouldRequireLocalProofForOAuth1Approval_onDirectOneIdPrimarySession() {
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken rt = new RequestToken(
                new io.github.carlos_emr.carlos.webserv.oauth.Client("consumer", "secret", "App", "https://app.example"),
                "rt-1", "secret");
        rt.setCallback("oob");
        when(provider.getRequestToken("rt-1")).thenReturn(rt);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/ws/oauth/authorize");
        MockHttpSession session = (MockHttpSession) req.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "direct-grant-handle");
        String nonce = OAuthAuthorizationSessionState.stageNonce(session, "rt-1");

        // The account must still be active, or approval stops at account_inactive before the
        // ONE ID proof check this test is about.
        ProviderDao accountProviderDao = mock(ProviderDao.class);
        Provider activeProvider = new Provider();
        activeProvider.setProviderNo("999998");
        activeProvider.setStatus("1");
        when(accountProviderDao.getProvider("999998")).thenReturn(activeProvider);
        SecurityDao accountSecurityDao = mock(SecurityDao.class);
        Security activeSecurity = new Security();
        activeSecurity.setId(42);
        activeSecurity.setProviderNo("999998");
        activeSecurity.setBExpireset(0);
        activeSecurity.setForcePasswordReset(Boolean.FALSE);
        when(accountSecurityDao.find(Integer.valueOf(42))).thenReturn(activeSecurity);

        AuthorizeResource resource = new AuthorizeResource(provider, accountProviderDao, accountSecurityDao);
        ReflectionTestUtils.setField(resource, "request", req);
        ReflectionTestUtils.setField(resource, "response", new MockHttpServletResponse());

        ResponseEntity<String> blocked = resource.approve("rt-1", nonce, "allow");
        assertThat(blocked.getStatusCode().value()).isEqualTo(403);
        assertThat(blocked.getBody()).isEqualTo("local_credential_proof_required");
        verify(provider, never()).finalizeAuthorization(any(), any());
    }

    @Test
    @DisplayName("should enforce Tomcat, nginx, ModSecurity, and JavaMelody redaction contracts")
    void shouldEnforceEdgeAndTelemetryRedaction_acrossConfigs() throws Exception {
        String serverXml = Files.readString(Path.of(".devcontainer/development/config/tomcat/conf/server.xml"), StandardCharsets.UTF_8);
        assertThat(serverXml).contains("%m %U %H").doesNotContain("&quot;%r&quot;");

        // The log format and ONE ID zones live in carlos-emr-oneid-http.conf: carlos-emr-limits.conf and
        // carlos-emr-site-http.conf are conffiles releases have shipped, so a declaration the site needs
        // is never added to them.
        String nginxLimits = Files.readString(Path.of("debian/assets/nginx/conf.d/carlos-emr-oneid-http.conf"), StandardCharsets.UTF_8);
        String nginxNonComments = nginxLimits.lines()
                .filter(line -> !line.trim().startsWith("#"))
                .reduce("", (a, b) -> a + "\n" + b);
        assertThat(nginxNonComments)
                .contains("log_format carlos_query_free")
                .contains("zone=carlos_oneid_browser:")
                .contains("\"-\" \"$http_user_agent\"")
                .doesNotContain("$http_referer");

        String nginxSite = Files.readString(Path.of("debian/assets/nginx/carlos-emr.conf"), StandardCharsets.UTF_8);
        assertThat(nginxSite)
                .contains("large_client_header_buffers 4 16k;")
                .contains("carlos_query_free;")
                .contains("limit_req zone=carlos_oneid_browser");

        String beforeCrs = Files.readString(Path.of("debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf"), StandardCharsets.UTF_8);
        // Check the ONE ID and logout rules independently of other routes' audit settings.
        String activeRules = String.join("\n", beforeCrs.lines().filter(line -> !line.stripLeading().startsWith("#")).toList());
        var rules = List.of(activeRules.split("\\R\\h*\\R"));
        for (int id : List.of(1091, 1092, 1093, 1094)) {
            var matches = rules.stream().filter(rule -> rule.contains("\"id:" + id + ",")).toList();
            assertThat(matches).as("ModSecurity rule %s", id).hasSize(1);
            String rule = matches.getFirst();
            assertThat(rule).doesNotContain("ctl:auditLogParts=");
            if (id == 1091 || id == 1094) {
                assertThat(rule).contains("ctl:auditEngine=Off");
            }
        }

        String webXml = Files.readString(Path.of("src/main/webapp/WEB-INF/web.xml"), StandardCharsets.UTF_8);
        assertThat(webXml)
                .contains("<param-name>url-exclude-pattern</param-name>")
                .contains("<param-value>/oneId/.*|/fhir/r4(?:/.*)?|/oauth2/.*|/mobile/v1/.*|/\\.well-known/oauth-authorization-server</param-value>")
                .contains("<filter-name>OneIdProtocolBoundaryFilter</filter-name>")
                .contains("<filter-name>OneIdGrantEnforcementFilter</filter-name>");
    }

    @Test
    @DisplayName("should fetch discovery outside the row lock and reject concurrent draft edits in validateDraft")
    void shouldFetchDiscoveryOutsideRowLock_andRejectConcurrentDraftEdit() {
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"), null, null, "https://emr.example/carlos", true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdDiscoveryClient discovery = mock(OneIdDiscoveryClient.class);
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                new OneIdProfileRuntimeLoader(cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), null, null),
                new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);
        configService.setDiscoveryClient(discovery);

        OneIdProfileConfig unlocked = storedDraft(confirmedPstDraft());
        OneIdProfileConfig lockedSame = storedDraft(confirmedPstDraft());
        when(cfgDao.findByDeploymentId(any())).thenReturn(Optional.of(unlocked));
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(lockedSame));

        assertThat(configService.validateDraft(false, 1, "127.0.0.1").success()).isTrue();
        InOrder order = inOrder(cfgDao, discovery);
        order.verify(cfgDao).findByDeploymentId(any());
        order.verify(discovery).fetchAndValidate(any(), any());
        order.verify(cfgDao).findByDeploymentIdForUpdate(any());

        // Concurrent edit bumps configVersion while discovery ran -> validation must refuse to overwrite.
        OneIdProfileConfig lockedChanged = storedDraft(confirmedPstDraft());
        lockedChanged.setConfigVersion(2L);
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(lockedChanged));

        OneIdProfileConfigService.ConfigActionOutcome stale = configService.validateDraft(false, 1, "127.0.0.1");
        assertThat(stale.success()).isFalse();
        assertThat(lockedChanged.getProfileStatus()).isEqualTo(OneIdProfileStatus.DRAFT.name());
    }

    @Test
    @DisplayName("should revoke only the disabled flow mode's grants when toggling one mode switch off")
    void shouldRevokeOnlyDisabledModeGrants_whenTogglingSingleModeSwitchOff() {
        OneIdDeploymentTrustRoots trustRoots = new OneIdDeploymentTrustRoots(
                DEPLOY_ID,
                Set.of("https://login.pst.oneidfederation.ehealthontario.ca"),
                Set.of("https://provider.pst.ontariohealth.ca"),
                Path.of("/tmp/oneid-keystores"), null, null, "https://emr.example/carlos", true);
        OneIdProfileConfigDao cfgDao = mock(OneIdProfileConfigDao.class);
        OneIdSchemaReadinessVerifier schemaVerifier = mock(OneIdSchemaReadinessVerifier.class);
        when(schemaVerifier.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService configService = new OneIdProfileConfigService(
                cfgDao, grantDao, cleanupQueueDao, mock(OneIdAccountLinkDao.class),
                new OneIdProfileRuntimeLoader(cfgDao, trustRoots, mock(OneIdFeatureAvailability.class), null, null),
                new OneIdRegistrationProfileValidator(), schemaVerifier,
                keystoreAccess, auditService, (p, a, c, cid, ip, d) -> { }, CLOCK);
        var smartRevoker = mock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator> smartProvider =
                mock(org.springframework.beans.factory.ObjectProvider.class);
        when(smartProvider.getIfAvailable()).thenReturn(smartRevoker);
        configService.setSmartGrantRevocation(smartProvider);

        OneIdProfileConfig active = storedDraft(confirmedPstDraft());
        active.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        active.setActiveProfileJson(active.getDraftProfileJson());
        active.setDirectLoginEnabled(true);
        active.setStepUpEnabled(true);
        when(cfgDao.findByDeploymentIdForUpdate(any())).thenReturn(Optional.of(active));

        Object previousRegion = io.github.carlos_emr.CarlosProperties.getInstance().put("billregion", "ON");
        try {
            // Disabling ONLY step-up must revoke ONLY STEP_UP_SUPPLEMENT grants and keep direct login & SMART alive.
            assertThat(configService.updateModeSwitches(true, false, false, 1, "admin", "127.0.0.1").success()).isTrue();
            verify(grantDao).revokeAllNonRevokedByDeploymentAndFlowMode(
                    eq(active.getDeploymentId()), eq(OneIdStepUpService.FLOW_MODE_STEP_UP), eq(NOW));
            verify(cleanupQueueDao).transitionHeldToPendingByDeploymentAndFlowMode(
                    eq(active.getDeploymentId()), eq(OneIdStepUpService.FLOW_MODE_STEP_UP), eq(NOW));
            verify(grantDao, never()).revokeAllNonRevokedByDeployment(any(), any());
            verify(smartRevoker, never()).revokeAllOneIdBacked(any());

            // Disabling ONLY direct login revokes ONLY DIRECT_LOGIN grants and revokes ONE ID-backed SMART grants.
            org.mockito.Mockito.clearInvocations(grantDao, cleanupQueueDao, smartRevoker);
            active.setDirectLoginEnabled(true);
            active.setStepUpEnabled(true);
            assertThat(configService.updateModeSwitches(false, true, false, 1, "admin", "127.0.0.1").success()).isTrue();
            verify(grantDao).revokeAllNonRevokedByDeploymentAndFlowMode(
                    eq(active.getDeploymentId()), eq(OneIdDirectLoginService.FLOW_MODE_DIRECT), eq(NOW));
            verify(cleanupQueueDao).transitionHeldToPendingByDeploymentAndFlowMode(
                    eq(active.getDeploymentId()), eq(OneIdDirectLoginService.FLOW_MODE_DIRECT), eq(NOW));
            verify(grantDao, never()).revokeAllNonRevokedByDeployment(any(), any());
            verify(smartRevoker).revokeAllOneIdBacked("ONEID_MODE_DISABLED");
        } finally {
            if (previousRegion == null) {
                io.github.carlos_emr.CarlosProperties.getInstance().remove("billregion");
            } else {
                io.github.carlos_emr.CarlosProperties.getInstance().put("billregion", previousRegion);
            }
        }
    }

    @Test
    @DisplayName("should lock out unlinkSelf after repeated wrong local passwords")
    void shouldLockOutUnlinkSelf_afterRepeatedWrongLocalPasswords() {
        OneIdRateLimiter limiter = new OneIdRateLimiter();
        logoutService.setRateLimiter(limiter);
        Security login = new Security();
        login.setSecurityNo(209);
        login.setUserName("fakeuser209");
        login.setPassword(UUID.randomUUID().toString());
        when(securityDao.find(209)).thenReturn(login);
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInSecurity(login);
        MockHttpServletRequest unlink = new MockHttpServletRequest("POST", "/carlos/oneId/unlink");
        LoggedInInfo.setLoggedInInfoIntoSession(unlink.getSession(true), user);

        try {
            // Test per-account OneIdRateLimiter lockout (without native IP threshold pre-empting it).
            for (int i = 1; i < OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES; i++) {
                OneIdLogoutService.UnlinkOutcome wrong = logoutService.unlinkSelf(
                        unlink, new MockHttpServletResponse(), "FAKE-bad-" + i, null, null);
                assertThat(wrong.success()).isFalse();
                assertThat(wrong.reasonCode()).isEqualTo("INVALID_LOCAL_PASSWORD");
            }
            OneIdLogoutService.UnlinkOutcome locked = logoutService.unlinkSelf(
                    unlink, new MockHttpServletResponse(), "FAKE-bad-final", null, null);
            assertThat(locked.success()).isFalse();
            assertThat(locked.reasonCode()).isEqualTo(OneIdLocalProofReservation.LOCKED_OUT);
            // Subsequent attempt with an IP is also refused immediately while account is locked.
            OneIdLogoutService.UnlinkOutcome blockedAfterLock = logoutService.unlinkSelf(
                    unlink, new MockHttpServletResponse(), "FAKE-bad-after", null, "198.51.100.77");
            assertThat(blockedAfterLock.success()).isFalse();
            assertThat(blockedAfterLock.reasonCode()).isEqualTo(OneIdLocalProofReservation.LOCKED_OUT);
            verify(linkService, never()).unlinkAccount(any());
        } finally {
            io.github.carlos_emr.carlos.login.LoginList.getLoginListInstance().remove("198.51.100.77");
        }
    }

    @Test
    @DisplayName("should validate backchannel logout outside transaction and revoke only sid when both sid and sub exist")
    void shouldValidateOutsideTxAndRevokeOnlySid_whenBothSidAndSubPresentInBackchannelLogout() {
        org.springframework.transaction.PlatformTransactionManager txManager =
                mock(org.springframework.transaction.PlatformTransactionManager.class);
        org.springframework.transaction.TransactionStatus txStatus =
                mock(org.springframework.transaction.TransactionStatus.class);
        when(txManager.getTransaction(any())).thenReturn(txStatus);
        logoutService.setTransactionManager(txManager);

        OneIdProfileConfig cfg = new OneIdProfileConfig();
        cfg.setDeploymentIdFromString(DEPLOY_ID);
        cfg.setProfileGeneration(1L);
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setInboundBackchannelLogoutEnabled(true);
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(cfg, profile)));
        when(profileLoader.decryptSecrets(cfg)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);

        String structuralLogoutJwt = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}".getBytes(StandardCharsets.UTF_8))
                + ".e30.c2ln";
        byte[] sid = OneIdExactBytes.toUtf8Bytes("broker-sid-only");
        byte[] sub = OneIdExactBytes.toUtf8Bytes("broker-sub-both");
        byte[] iss = OneIdExactBytes.toUtf8Bytes(profile.getIssuer());
        when(tokenValidator.verifyLogoutTokenClaims(eq(profile), eq(1L), eq(structuralLogoutJwt), any(), any()))
                .thenReturn(new OneIdVerifiedLogoutToken(iss, sub, sid, "jti-both", NOW, NOW.plusSeconds(300)));

        OneIdBrowserGrant active = new OneIdBrowserGrant();
        active.setId(401L);
        active.setGrantHandleSha256("b".repeat(64));
        active.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        when(grantDao.findActiveByBrokerSid(cfg.getDeploymentId(), sid)).thenReturn(List.of(active));

        assertThat(logoutService.handleBackchannelLogout(structuralLogoutJwt, "127.0.0.1").httpStatus()).isEqualTo(200);

        InOrder order = inOrder(tokenValidator, txManager, grantDao);
        order.verify(tokenValidator).verifyLogoutTokenClaims(eq(profile), eq(1L), eq(structuralLogoutJwt), any(), any());
        order.verify(txManager).getTransaction(any());
        order.verify(tokenValidator).consumeLogoutToken(eq(profile), any(OneIdVerifiedLogoutToken.class));
        order.verify(grantDao).findActiveByBrokerSid(cfg.getDeploymentId(), sid);
        verify(grantDao, never()).findActiveByIdentity(any(), any(), any());
    }

    @Test
    @DisplayName("should bind UTC LocalDateTime parameters when recording a consumed token JTI")
    void shouldBindUtcLocalDateTime_whenRecordingConsumedTokenJti() {
        java.util.TimeZone previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
            jakarta.persistence.EntityManager em = mock(jakarta.persistence.EntityManager.class);
            jakarta.persistence.Query nativeQuery = mock(jakarta.persistence.Query.class);
            when(em.createNativeQuery(any(String.class))).thenReturn(nativeQuery);
            when(nativeQuery.setParameter(any(String.class), any())).thenReturn(nativeQuery);
            when(nativeQuery.executeUpdate()).thenReturn(1);

            io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDaoImpl dao =
                    new io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", em);

            Instant consumedAt = Instant.parse("2026-12-05T15:30:00Z");
            Instant expiresAt = Instant.parse("2026-12-05T16:30:00Z");
            boolean inserted = dao.tryRecordConsumed(
                    OneIdExactBytes.toUtf8Bytes("https://issuer.example.test"),
                    "ID_TOKEN",
                    OneIdExactBytes.toUtf8Bytes("jti-utc-check"),
                    consumedAt,
                    expiresAt);

            assertThat(inserted).isTrue();
            verify(nativeQuery).setParameter("consumedAt", java.time.LocalDateTime.of(2026, 12, 5, 15, 30, 0));
            verify(nativeQuery).setParameter("expiresAt", java.time.LocalDateTime.of(2026, 12, 5, 16, 30, 0));
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }
}
