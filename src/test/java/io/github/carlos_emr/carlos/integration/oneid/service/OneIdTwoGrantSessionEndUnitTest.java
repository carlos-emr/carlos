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

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdRevocationClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Disconnect and logout for a session that holds two ONE ID grants: the Direct ONE ID grant it
 * signed in with and a step-up grant made by a later reconnect or organisation switch.
 *
 * <p>The step-up grant is the one the gateway uses. Ending only the first grant found would leave
 * it active, with its sealed access token, after the user has logged out.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID disconnect and logout with two grants in one session")
class OneIdTwoGrantSessionEndUnitTest extends CarlosUnitTestBase {

    private static final Instant NOW = Instant.parse("2026-12-08T15:10:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String DEPLOY_ID = "carlos-on-clinic-1";
    private static final String DIRECT_HANDLE = "direct-grant-handle";
    private static final String STEP_UP_HANDLE = "step-up-grant-handle";
    private static final String DIRECT_SHA = sha(DIRECT_HANDLE);
    private static final String STEP_UP_SHA = sha(STEP_UP_HANDLE);

    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdBrowserGrantDao grantDao;
    private OneIdTokenCleanupQueueDao cleanupQueueDao;
    private OneIdTokenCleanupService cleanupService;
    private OneIdFederatedDenyLatch denyLatch;
    private OneIdSecurityAuditService auditService;
    private CdsImportMaintenanceService cdsMaintenanceService;
    private OneIdLogoutService logoutService;
    private OneIdBrowserGrant directGrant;
    private OneIdBrowserGrant stepUpGrant;

    @BeforeEach
    void setUp() {
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
        when(trustRoots.getDeploymentId()).thenReturn(DEPLOY_ID);
        when(profileLoader.getTrustRoots()).thenReturn(trustRoots);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

        grantDao = mock(OneIdBrowserGrantDao.class);
        cleanupQueueDao = mock(OneIdTokenCleanupQueueDao.class);
        cleanupService = mock(OneIdTokenCleanupService.class);
        denyLatch = new OneIdFederatedDenyLatch();
        auditService = mock(OneIdSecurityAuditService.class);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-REF-1");
        cdsMaintenanceService = mock(CdsImportMaintenanceService.class);

        logoutService = new OneIdLogoutService(
                profileLoader, grantDao, cleanupQueueDao, cleanupService, mock(OneIdAccountLinkService.class),
                mock(OneIdTokenValidator.class), mock(OneIdKeystoreAccess.class), denyLatch, auditService,
                mock(SecurityDao.class), mock(SecurityManager.class), cdsMaintenanceService, CLOCK);

        directGrant = grant(55L, DIRECT_SHA, OneIdDirectLoginService.FLOW_MODE_DIRECT);
        stepUpGrant = grant(77L, STEP_UP_SHA, OneIdStepUpService.FLOW_MODE_STEP_UP);
        when(grantDao.findByGrantHandleSha256(DIRECT_SHA)).thenReturn(Optional.of(directGrant));
        when(grantDao.findByGrantHandleSha256(STEP_UP_SHA)).thenReturn(Optional.of(stepUpGrant));
    }

    @Test
    @DisplayName("should end both grants when a Direct ONE ID session that also holds a step-up grant disconnects")
    void shouldEndBothGrants_whenDirectSessionWithStepUpGrantDisconnects() {
        MockHttpServletRequest request = disconnectRequest(true, true);
        MockHttpSession session = (MockHttpSession) request.getSession(false);

        OneIdLogoutService.DisconnectOutcome outcome =
                logoutService.disconnect(request, new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.localSessionInvalidated()).isTrue();
        assertThat(outcome.reasonCode()).isEqualTo("DIRECT_DISCONNECTED");
        assertThat(session.isInvalid()).isTrue();

        // The grant the gateway was using is ended, not left active with its token.
        assertThat(stepUpGrant.getStatus()).isEqualTo(OneIdLogoutService.GRANT_STATUS_DISCONNECTED);
        assertThat(stepUpGrant.getEncryptedAccessToken()).isNull();
        assertThat(directGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(directGrant.getEncryptedAccessToken()).isNull();
        verify(grantDao).merge(stepUpGrant);
        verify(grantDao).merge(directGrant);
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(77L, NOW);
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(55L, NOW);
        assertThat(denyLatch.isGrantHandleDenied(STEP_UP_SHA)).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(DIRECT_SHA)).isTrue();
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).isEmpty();
        // One audit row for the user's one action.
        verify(auditService, times(1)).record(
                eq(DEPLOY_ID), eq("ONEID_SESSION_DISCONNECTED"), eq("SUCCESS"), eq("DIRECT_LOGOUT"),
                any(), any(), any(), eq("127.0.0.1"), any(), any());
    }

    @Test
    @DisplayName("should end both grants in the store before making either revocation call")
    void shouldEndBothGrantsInStore_beforeEitherRevocationCall() {
        activeProfile();

        logoutService.disconnect(disconnectRequest(true, true), new MockHttpServletResponse(), "127.0.0.1");

        InOrder order = inOrder(grantDao, cleanupService);
        order.verify(grantDao).merge(stepUpGrant);
        order.verify(grantDao).merge(directGrant);
        order.verify(cleanupService).revokeGrantTokensNow(
                eq(77L), any(), eq(OneIdLogoutService.BROWSER_REVOKE_TIMEOUT), any());
        order.verify(cleanupService).revokeGrantTokensNow(
                eq(55L), any(), eq(OneIdLogoutService.BROWSER_REVOKE_TIMEOUT), any());
    }

    @Test
    @DisplayName("should refuse both handles for later reconciliation when disconnecting during CDS maintenance")
    void shouldLatchBothHandles_whenDisconnectingDuringMaintenance() {
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);

        OneIdLogoutService.DisconnectOutcome outcome =
                logoutService.disconnect(disconnectRequest(true, true), new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.success()).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(STEP_UP_SHA)).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(DIRECT_SHA)).isTrue();
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(STEP_UP_SHA, DIRECT_SHA);
        verify(grantDao, never()).merge(any());
    }

    @Test
    @DisplayName("should refuse both handles for later reconciliation when the store fails after the first grant was ended")
    void shouldLatchBothHandles_whenStoreFailsOnTheSecondGrant() {
        when(grantDao.findByGrantHandleSha256(DIRECT_SHA)).thenThrow(new IllegalStateException("store down"));
        MockHttpServletRequest request = disconnectRequest(true, true);
        MockHttpSession session = (MockHttpSession) request.getSession(false);

        OneIdLogoutService.DisconnectOutcome outcome =
                logoutService.disconnect(request, new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.reasonCode()).isEqualTo("DIRECT_DISCONNECTED_DEFERRED");
        assertThat(session.isInvalid()).isTrue();
        // The transaction that ended the first grant may roll back, so both are reconciled later.
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(STEP_UP_SHA, DIRECT_SHA);
    }

    @Test
    @DisplayName("should keep the local session and end only the step-up grant when the session holds no direct grant")
    void shouldKeepLocalSession_whenOnlyStepUpGrantIsHeld() {
        MockHttpServletRequest request = disconnectRequest(false, true);
        MockHttpSession session = (MockHttpSession) request.getSession(false);

        OneIdLogoutService.DisconnectOutcome outcome =
                logoutService.disconnect(request, new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.reasonCode()).isEqualTo("STEP_UP_DISCONNECTED");
        assertThat(outcome.localSessionInvalidated()).isFalse();
        assertThat(session.isInvalid()).isFalse();
        assertThat(session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE)).isNull();
        assertThat(stepUpGrant.getStatus()).isEqualTo(OneIdLogoutService.GRANT_STATUS_DISCONNECTED);
        assertThat(directGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        verify(grantDao, never()).merge(directGrant);
    }

    @Test
    @DisplayName("should end both grants on logout and build the broker redirect from the grant in use")
    void shouldEndBothGrants_whenLoggingOutWithTwoGrants() {
        activeProfile();
        OneIdTokenCleanupQueue stepUpQueueRow = new OneIdTokenCleanupQueue();
        when(cleanupQueueDao.findByGrantId(77L)).thenReturn(Optional.of(stepUpQueueRow));
        when(cleanupService.decryptIdTokenHint(stepUpQueueRow)).thenReturn(Optional.of("step.up.id.token"));
        when(cleanupService.revokeGrantTokensNow(eq(77L), any(), eq(OneIdLogoutService.BROWSER_REVOKE_TIMEOUT), any()))
                .thenReturn(OneIdRevocationClient.RevocationOutcome.ACKNOWLEDGED);

        OneIdLogoutService.FullLogoutOutcome outcome = logoutService.handleFullCarlosLogout(
                STEP_UP_HANDLE, DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.hadFederatedGrant()).isTrue();
        assertThat(outcome.revocationStatus()).isEqualTo("ACKNOWLEDGED");
        assertThat(outcome.endSessionRedirectUrl()).contains("id_token_hint=step.up.id.token");

        for (OneIdBrowserGrant grant : new OneIdBrowserGrant[] {stepUpGrant, directGrant}) {
            assertThat(grant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
            assertThat(grant.getEncryptedAccessToken()).isNull();
            verify(grantDao).merge(grant);
            verify(cleanupQueueDao).transitionHeldToPendingByGrantId(grant.getId(), NOW);
            verify(cleanupService).revokeGrantTokensNow(
                    eq(grant.getId()), any(), eq(OneIdLogoutService.BROWSER_REVOKE_TIMEOUT), any());
        }
        assertThat(denyLatch.isGrantHandleDenied(STEP_UP_SHA)).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(DIRECT_SHA)).isTrue();
        // An audit row for each grant that was ended.
        verify(auditService).record(
                any(), eq("ONEID_FULL_LOGOUT"), eq("SUCCESS"), eq("ACKNOWLEDGED"),
                eq(202), eq(202), eq(77L), eq("127.0.0.1"), any(), any());
        verify(auditService).record(
                any(), eq("ONEID_FULL_LOGOUT"), eq("SUCCESS"), eq("ADDITIONAL_SESSION_GRANT"),
                eq(202), eq(202), eq(55L), eq("127.0.0.1"), any(), any());
    }

    @Test
    @DisplayName("should still end the session's other grant when the grant in use is no longer stored")
    void shouldEndOtherGrant_whenGrantInUseIsNotFound() {
        when(grantDao.findByGrantHandleSha256(STEP_UP_SHA)).thenReturn(Optional.empty());

        OneIdLogoutService.FullLogoutOutcome outcome = logoutService.handleFullCarlosLogout(
                STEP_UP_HANDLE, DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.revocationStatus()).isEqualTo("GRANT_NOT_FOUND");
        assertThat(directGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(directGrant.getEncryptedAccessToken()).isNull();
        verify(cleanupQueueDao).transitionHeldToPendingByGrantId(55L, NOW);
        assertThat(denyLatch.isGrantHandleDenied(STEP_UP_SHA)).isTrue();
        assertThat(denyLatch.isGrantHandleDenied(DIRECT_SHA)).isTrue();
    }

    @Test
    @DisplayName("should refuse both handles for later reconciliation when logging out during CDS maintenance")
    void shouldLatchBothHandles_whenLoggingOutDuringMaintenance() {
        when(cdsMaintenanceService.isClinicalAccessBlocked()).thenReturn(true);

        OneIdLogoutService.FullLogoutOutcome outcome = logoutService.handleFullCarlosLogout(
                STEP_UP_HANDLE, DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.revocationStatus()).isEqualTo("DEFERRED_MAINTENANCE");
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(STEP_UP_SHA, DIRECT_SHA);
        verify(grantDao, never()).findByGrantHandleSha256(any());
    }

    @Test
    @DisplayName("should refuse both handles for later reconciliation when the store fails during logout")
    void shouldLatchBothHandles_whenStoreFailsDuringLogout() {
        when(grantDao.findByGrantHandleSha256(STEP_UP_SHA)).thenThrow(new IllegalStateException("store down"));

        OneIdLogoutService.FullLogoutOutcome outcome = logoutService.handleFullCarlosLogout(
                STEP_UP_HANDLE, DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.revocationStatus()).isEqualTo("DEFERRED_STORE_ERROR");
        assertThat(denyLatch.snapshotPendingGrantReconciliations()).contains(STEP_UP_SHA, DIRECT_SHA);
    }

    @Test
    @DisplayName("should treat a lone or repeated handle as one grant and a missing handle as an ordinary logout")
    void shouldEndOneGrant_whenOnlyOneDistinctHandleIsGiven() {
        // Only the second argument is set: it is the grant to end.
        OneIdLogoutService.FullLogoutOutcome onlyAdditional = logoutService.handleFullCarlosLogout(
                null, DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");
        assertThat(onlyAdditional.hadFederatedGrant()).isTrue();
        assertThat(directGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        verify(grantDao, times(1)).merge(directGrant);

        // The same handle twice: ended once.
        OneIdLogoutService.FullLogoutOutcome repeated = logoutService.handleFullCarlosLogout(
                STEP_UP_HANDLE, STEP_UP_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");
        assertThat(repeated.hadFederatedGrant()).isTrue();
        verify(grantDao, times(1)).merge(stepUpGrant);
        verify(auditService, never()).record(
                any(), any(), any(), eq("ADDITIONAL_SESSION_GRANT"), any(), any(), any(), any(), any(), any());

        // No handle at all: a password session, and no store access.
        OneIdLogoutService.FullLogoutOutcome none = logoutService.handleFullCarlosLogout(
                " ", null, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");
        assertThat(none.hadFederatedGrant()).isFalse();
        assertThat(none.revocationStatus()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("should end the one grant exactly as before through the earlier five-argument method")
    void shouldEndSingleGrant_throughEarlierMethod() {
        OneIdLogoutService.FullLogoutOutcome outcome = logoutService.handleFullCarlosLogout(
                DIRECT_HANDLE, 202, new MockHttpServletRequest("POST", "/carlos/logout"),
                new MockHttpServletResponse(), "127.0.0.1");

        assertThat(outcome.hadFederatedGrant()).isTrue();
        assertThat(directGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(stepUpGrant.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        verify(grantDao, never()).merge(stepUpGrant);
    }

    private void activeProfile() {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOY_ID);
        config.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOY_ID, OneIdEnvironment.PST);
        profile.setClientId("carlos-pst-client");
        profile.setPostLogoutRedirectUri("https://emr.example/carlos/oneId/logoutReturn");
        when(profileLoader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        when(profileLoader.decryptSecrets(config)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
    }

    private static MockHttpServletRequest disconnectRequest(boolean directHandle, boolean stepUpHandle) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/disconnect");
        request.setContextPath("/carlos");
        MockHttpSession session = (MockHttpSession) request.getSession(true);
        session.setAttribute("user", "999998");
        if (directHandle) {
            session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, DIRECT_HANDLE);
        }
        if (stepUpHandle) {
            session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);
        }
        return request;
    }

    private static OneIdBrowserGrant grant(long id, String handleSha, String flowMode) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(id);
        grant.setSecurityNo(202);
        grant.setGrantHandleSha256(handleSha);
        grant.setFlowMode(flowMode);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setEncryptedAccessToken("{ONEID1}sealed-token");
        return grant;
    }

    private static String sha(String rawHandle) {
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
    }
}
