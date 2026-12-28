/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.dao.ProviderDao;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService.Reason;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService.Revoked;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AccountAccessRevocationService} covering single-login revocation,
 * provider-wide deactivation revocation, conditional deactivation transitions, and session
 * rotation after self-service password change.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("AccountAccessRevocationService")
class AccountAccessRevocationServiceUnitTest extends CarlosUnitTestBase {

    private UserSessionManager sessions;
    private SoapTokenService soapTokens;
    private ServiceAccessTokenDao accessTokens;
    private ServiceRequestTokenDao requestTokens;
    private SecurityDao securityDao;
    private SecurityArchiveDao securityArchives;
    private CasemgmtNoteLockDao noteLocks;
    private AccountLivenessResolver liveness;
    private AccountAccessRevocationService service;
    private LoggedInInfo actor;

    @BeforeEach
    void setUp() {
        sessions = mock(UserSessionManager.class);
        soapTokens = mock(SoapTokenService.class);
        accessTokens = mock(ServiceAccessTokenDao.class);
        requestTokens = mock(ServiceRequestTokenDao.class);
        securityDao = mock(SecurityDao.class);
        liveness = mock(AccountLivenessResolver.class);
        securityArchives = mock(SecurityArchiveDao.class);
        noteLocks = mock(CasemgmtNoteLockDao.class);
        service = new AccountAccessRevocationService(
                sessions, soapTokens, accessTokens, requestTokens, securityDao, liveness, securityArchives, noteLocks);

        actor = new LoggedInInfo();
        Security actorSec = new Security();
        actorSec.setId(99);
        actorSec.setProviderNo("999998");
        actor.setLoggedInSecurity(actorSec);
        io.github.carlos_emr.carlos.commn.model.Provider actorProv = new io.github.carlos_emr.carlos.commn.model.Provider();
        actorProv.setProviderNo("999998");
        actor.setLoggedInProvider(actorProv);
    }

    @Test
    void shouldTransferOnlyTheKeptSessionsNoteLocks_afterCredentialTransactionCommits() {
        Security verified = actor.getLoggedInSecurity();
        verified.setPassword("FAKE-old");
        when(securityDao.findForUpdate(99)).thenReturn(verified);
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession keep = (MockHttpSession) request.getSession();
        String oldSessionId = keep.getId();
        CasemgmtNoteLock cached = new CasemgmtNoteLock();
        cached.setId(41L);
        cached.setSessionId(oldSessionId);
        keep.setAttribute("casemgmtNoteLock10", cached);
        CasemgmtNoteLock displaced = new CasemgmtNoteLock();
        displaced.setId(42L);
        displaced.setSessionId(oldSessionId);
        keep.setAttribute("casemgmtNoteLock11", displaced);
        when(noteLocks.transferSessionOwnership(org.mockito.ArgumentMatchers.eq(oldSessionId), anyString()))
                .thenReturn(List.of(41L));

        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.updateOwnCredentials(actor, verified, "FAKE-new", "0000", request)).isFalse();
            String hashedPin = new io.github.carlos_emr.carlos.managers.SecurityManager().encodePassword("0000");
            assertThat(service.updateOwnCredentials(actor, verified, "FAKE-new", hashedPin, request)).isTrue();
            assertThat(verified.getPassword()).isEqualTo("FAKE-new");
            verify(securityArchives).archiveRecord(verified);
            verify(accessTokens).deleteByProviderNo("999998");
            verify(sessions, never()).invalidateUserSessions(99, keep);
            assertThat(keep.getId()).isEqualTo(oldSessionId);
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());

            verify(sessions).invalidateUserSessions(99, keep);
            assertThat(keep.getId()).isNotEqualTo(oldSessionId);
            assertThat(cached.getSessionId()).isEqualTo(keep.getId());
            assertThat(displaced.getSessionId()).isEqualTo(oldSessionId);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRevokeOnlyAfterCommit_whenAForcedResetSucceeds() {
        Security updated = actor.getLoggedInSecurity();
        updated.setPassword("FAKE-old-hash");
        when(securityDao.findForUpdate(99)).thenReturn(updated);
        when(securityDao.resetPasswordIfCurrent(99, "current", "FAKE-hash")).thenReturn(updated);
        String cacheToken = io.github.carlos_emr.carlos.login.LoginCredentialCache.getInstance().store(
                new io.github.carlos_emr.carlos.login.LoginCredentialCache.LoginCredentials(
                        "user", "FAKE-old-hash", "", null, 99, "999998", "current"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.resetPasswordAndRevoke(99, "current", "FAKE-hash")).isTrue();
            verify(securityArchives).persist(any());
            verify(accessTokens).deleteByProviderNo("999998");
            verify(sessions, never()).invalidateUserSessions(99, null);
            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
            verify(sessions).invalidateUserSessions(99, null);
            assertThat(io.github.carlos_emr.carlos.login.LoginCredentialCache.getInstance().peek(cacheToken)).isNull();
        } finally {
            io.github.carlos_emr.carlos.login.LoginCredentialCache.getInstance().invalidate(cacheToken);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRejectAMismatchedOrReboundLogin_whenStartingASelfServiceChange() {
        var request = new MockHttpServletRequest();
        Security verified = actor.getLoggedInSecurity();
        var other = new Security();
        other.setId(100);
        assertThat(service.updateOwnCredentials(actor, other, "FAKE-hash", null, request)).isFalse();

        assertThat(service.updateOwnCredentials(actor, verified, "FAKE-hash", null, request)).isFalse();
        when(securityDao.findForUpdate(99)).thenReturn(other);
        assertThat(service.updateOwnCredentials(actor, verified, "FAKE-hash", null, request)).isFalse();
        verifyNoInteractions(securityArchives, accessTokens, sessions);
    }

    @Test
    void shouldSkipAllGrantDeletion_whenForcedResetHasBecomeStale() {
        assertThat(service.resetPasswordAndRevoke(null, "stale", "FAKE-hash")).isFalse();
        assertThat(service.resetPasswordAndRevoke(99, "stale", null)).isFalse();
        assertThat(service.resetPasswordAndRevoke(99, "stale", "FAKE-hash")).isFalse();
        when(securityDao.findForUpdate(99)).thenReturn(actor.getLoggedInSecurity());
        assertThat(service.resetPasswordAndRevoke(99, "stale", "FAKE-hash")).isFalse();
        verifyNoInteractions(soapTokens, accessTokens, requestTokens, sessions, securityArchives);
    }

    @Test
    @DisplayName("should revoke sessions, SOAP tokens, OAuth grants, cache, and audit on login revocation")
    void shouldRevokeAllAccessAndAudit_whenRevokingLogin() {
        when(sessions.invalidateUserSessions(42, null)).thenReturn(2);
        when(soapTokens.revokeAllForAccountChange(42)).thenReturn(1);
        when(accessTokens.deleteByProviderNo("100")).thenReturn(3);

        Revoked result = service.revokeLogin(actor, 42, "100", Reason.LOGIN_DELETED, null);

        assertThat(result).isEqualTo(new Revoked(2, 1, 3));
        verify(requestTokens).deleteByProviderNo("100");
        verify(liveness).evict(42, "100");
        logActionMock.verify(() -> LogAction.addLogSynchronous(
                eq("999998"),
                eq("AccountAccess.revoke"),
                eq("LOGIN_DELETED"),
                eq("securityNo=42 sessions=2 soap=1 oauth=3"),
                isNull()));
    }

    @Test
    @DisplayName("should skip OAuth token revocation when providerNo is blank")
    void shouldSkipOAuthRevocation_whenProviderNoBlank() {
        when(sessions.invalidateUserSessions(42, null)).thenReturn(1);
        when(soapTokens.revokeAllForAccountChange(42)).thenReturn(2);

        Revoked result = service.revokeLogin(actor, 42, "  ", Reason.ADMIN_EDIT, null);

        assertThat(result).isEqualTo(new Revoked(1, 2, 0));
        verifyNoInteractions(accessTokens, requestTokens);
        verify(liveness).evict(42, "  ");
    }

    @Test
    @DisplayName("should revoke all logins for a provider when status transitions to inactive")
    void shouldRevokeEveryLoginOfProvider_whenDeactivated() {
        Security first = new Security();
        first.setId(41);
        first.setProviderNo("200");
        Security second = new Security();
        second.setId(42);
        second.setProviderNo("200");
        when(securityDao.findByProviderNo("200")).thenReturn(List.of(first, second));
        when(sessions.invalidateUserSessions(41, null)).thenReturn(1);
        when(sessions.invalidateUserSessions(42, null)).thenReturn(2);
        when(soapTokens.revokeAllForAccountChange(41)).thenReturn(1);
        when(soapTokens.revokeAllForAccountChange(42)).thenReturn(0);
        when(accessTokens.deleteByProviderNo("200")).thenReturn(4);

        Revoked result = service.revokeIfDeactivated(actor, "200", "1", "0", null);

        assertThat(result).isEqualTo(new Revoked(3, 1, 4));
        verify(accessTokens).deleteByProviderNo("200");
        verify(requestTokens).deleteByProviderNo("200");
        verify(liveness).evict(41, "200");
        verify(liveness).evict(42, "200");
        logActionMock.verify(() -> LogAction.addLogSynchronous(
                eq("999998"),
                eq("AccountAccess.revoke"),
                eq("PROVIDER_DEACTIVATED"),
                eq("providerNo=200 sessions=3 soap=1 oauth=4"),
                isNull()));
    }

    @Test
    @DisplayName("should do nothing when provider status does not toggle between active and inactive")
    void shouldDoNothing_whenProviderNotDeactivated() {
        assertThat(service.revokeIfDeactivated(actor, "200", "1", "1", null)).isEqualTo(new Revoked(0, 0, 0));
        assertThat(service.revokeIfDeactivated(actor, "200", "0", "0", null)).isEqualTo(new Revoked(0, 0, 0));
        verifyNoInteractions(sessions, soapTokens, accessTokens, requestTokens, securityDao, liveness);
    }

    @Test
    @DisplayName("should clear stale sessions and negative liveness cache when provider reactivates")
    void shouldRevokeStaleAccessAndEvictCache_whenProviderReactivated() {
        Security login = new Security();
        login.setId(41);
        login.setProviderNo("200");
        when(securityDao.findByProviderNo("200")).thenReturn(List.of(login));
        when(sessions.invalidateUserSessions(41, null)).thenReturn(1);

        Revoked result = service.revokeIfDeactivated(actor, "200", "0", "1", null);

        assertThat(result).isEqualTo(new Revoked(1, 0, 0));
        verify(liveness).evict(41, "200");
        verify(liveness).evict(null, "200");
        logActionMock.verify(() -> LogAction.addLogSynchronous(
                eq("999998"),
                eq("AccountAccess.revoke"),
                eq("PROVIDER_REACTIVATED"),
                eq("providerNo=200 sessions=1 soap=0 oauth=0"),
                isNull()));
    }

    @Test
    @DisplayName("should delete bearer/OAuth tokens before invalidating sessions and isolate audit failures")
    void shouldDeleteTokensBeforeSessionsAndIsolateAuditFailures_whenRevokingLogin() {
        when(soapTokens.revokeAllForAccountChange(42)).thenReturn(1);
        when(accessTokens.deleteByProviderNo("100")).thenReturn(2);
        when(sessions.invalidateUserSessions(42, null)).thenReturn(1);
        logActionMock.when(() -> LogAction.addLogSynchronous(any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("FAKE-audit-db-down"));

        long beforeEpoch = service.currentRevocationEpoch();
        Revoked result = service.revokeLogin(actor, 42, "100", Reason.ADMIN_EDIT, null);

        assertThat(result).isEqualTo(new Revoked(1, 1, 2));
        assertThat(service.wasRevokedSince(42, "100", beforeEpoch)).isTrue();
        assertThat(service.wasRevokedSince(999, "999", beforeEpoch)).isFalse();
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(soapTokens, accessTokens, requestTokens, sessions, liveness);
        order.verify(soapTokens).revokeAllForAccountChange(42);
        order.verify(accessTokens).deleteByProviderNo("100");
        order.verify(requestTokens).deleteByProviderNo("100");
        order.verify(sessions).invalidateUserSessions(42, null);
        order.verify(liveness).evict(42, "100");
    }

    @Test
    @DisplayName("should still evict liveness cache in finally when token DAO throws")
    void shouldEvictLivenessCacheInFinally_whenTokenDeletionThrows() {
        when(accessTokens.deleteByProviderNo("100")).thenThrow(new RuntimeException("FAKE-oauth-dao-error"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.revokeLogin(actor, 42, "100", Reason.ADMIN_EDIT, null))
                .isInstanceOf(RuntimeException.class);
        verify(liveness).evict(42, "100");
        verifyNoInteractions(sessions);

        service.evictLiveness(42, "200");
        verify(liveness).evict(42, "200");
    }

    @Test
    @DisplayName("should keep current session, revoke sibling access, and rotate session ID on own password change")
    void shouldKeepCurrentSessionAndRotateId_afterOwnPasswordChange() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession current = (MockHttpSession) request.getSession(true);
        String originalId = current.getId();
        when(sessions.invalidateUserSessions(99, current)).thenReturn(2);
        when(soapTokens.revokeAllForAccountChange(99)).thenReturn(1);
        when(accessTokens.deleteByProviderNo("999998")).thenReturn(1);

        Revoked result = service.rotateAfterOwnPasswordChange(actor, request);

        assertThat(result).isEqualTo(new Revoked(2, 1, 1));
        assertThat(current.isInvalid()).isFalse();
        assertThat(current.getId()).isNotEqualTo(originalId);
        verify(sessions).invalidateUserSessions(99, current);
        verify(sessions, never()).invalidateUserSessions(eq(99), isNull());
        verify(soapTokens).revokeAllForAccountChange(99);
        verify(accessTokens).deleteByProviderNo("999998");
        verify(requestTokens).deleteByProviderNo("999998");
        verify(liveness).evict(99, "999998");
    }

    @Test
    void shouldRevokeUpdatedLoginAndLeaveOtherCurrentSession_whenProviderHasMultipleLogins() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpSession current = (MockHttpSession) request.getSession(true);
        String originalId = current.getId();
        Security updated = new Security();
        updated.setId(100);
        updated.setProviderNo("999998");

        service.rotateAfterOwnPasswordChange(actor, updated, request);

        assertThat(current.isInvalid()).isFalse();
        assertThat(current.getId()).isEqualTo(originalId);
        verify(sessions).invalidateUserSessions(100, null);
        verify(sessions, never()).invalidateUserSessions(eq(99), any());
        verify(soapTokens).revokeAllForAccountChange(100);
        verify(accessTokens).deleteByProviderNo("999998");
        verify(liveness).evict(100, "999998");
    }

    @Test
    void shouldDeleteGrantsInAdminEditAndInvalidateSessionsAfterCommit() {
        long before = service.currentRevocationEpoch();
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.revokeAfterAdminEdit(actor, 42, "100", "101");

            verify(soapTokens).revokeAllForAccountChange(42);
            verify(accessTokens).deleteByProviderNo("100");
            verify(requestTokens).deleteByProviderNo("100");
            verifyNoInteractions(sessions, liveness);
            assertThat(service.wasRevokedSince(42, "100", before)).isFalse();

            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertThat(callbacks).hasSize(1);
            callbacks.getFirst().afterCommit();

            verify(sessions).invalidateUserSessions(42, null);
            verify(liveness).evict(42, "100");
            verify(liveness).evict(42, "101");
            assertThat(service.wasRevokedSince(42, "100", before)).isTrue();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should name the administrator, the changed login and the address in the ONE ID audit")
    void shouldNameTheAdministrator_inTheOneIdAudit() {
        OneIdProfileRuntimeLoader profiles = mock(OneIdProfileRuntimeLoader.class);
        OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
        when(profiles.getTrustRoots()).thenReturn(trustRoots);
        when(trustRoots.getDeploymentId()).thenReturn("fake-clinic");
        OneIdSecurityAuditService audit = mock(OneIdSecurityAuditService.class);
        var lifecycle = new OneIdLifecycleInvalidationService(new OneIdFeatureAvailability(() -> "ON"), profiles,
                mock(OneIdProfileConfigDao.class), mock(OneIdAccountLinkDao.class),
                mock(OneIdAccountLinkHistoryDao.class), mock(OneIdSecurityEpochDao.class),
                mock(OneIdBrowserGrantDao.class), mock(OneIdTokenCleanupQueueDao.class),
                mock(OneIdFederatedDenyLatch.class), audit, securityDao,
                mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class), Clock.systemUTC());
        ObjectProvider<OneIdLifecycleInvalidationService> provider = mock();
        when(provider.getIfAvailable()).thenReturn(lifecycle);
        service.setOneIdLifecycle(provider);
        when(securityDao.findForUpdate(42)).thenReturn(mfaLogin("FAKE-enc-secret"));
        actor.setIp("192.0.2.7");
        String region = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.revokeAfterAdminEdit(actor, 42, "100", "100");
            service.revokeAfterAdminEdit(actor, 42, "100", "101");
            service.resetMfaAndRevoke(actor, mfaLogin("FAKE-enc-secret"), null);
            service.deleteLoginAndRevoke(actor, 42, null);
            service.revokeLogin(actor, 42, "100", Reason.PASSWORD_CHANGED, null);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            if (region == null) {
                CarlosProperties.getInstance().remove("billregion");
            } else {
                CarlosProperties.getInstance().setProperty("billregion", region);
            }
        }

        for (String reason : List.of("ADMIN_EDIT", "SECURITY_PROVIDER_REASSIGNED", "MFA_RESET",
                "SECURITY_DELETED", "PASSWORD_CHANGED")) {
            verify(audit).record("fake-clinic", "ONEID_LIFECYCLE_INVALIDATION", "SUCCESS", reason, 42, 99, null,
                    "192.0.2.7", null, "reasonCode=" + reason + " actorProviderNo=999998");
        }
    }

    @Test
    void shouldEvictLivenessAfterCommittedEditEvenIfSessionInvalidationFails() {
        when(sessions.invalidateUserSessions(42, null)).thenThrow(new IllegalStateException("Session store failed"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.revokeAfterAdminEdit(actor, 42, "100", "100");
            TransactionSynchronizationManager.getSynchronizations().getFirst().afterCommit();
            verify(liveness).evict(42, "100");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldClearMfaAndDeleteGrantsBeforeCommit_whenResetMatchesTheStoredLogin() {
        Security verified = mfaLogin("FAKE-enc-secret");
        Security current = mfaLogin("FAKE-enc-secret");
        when(securityDao.findForUpdate(42)).thenReturn(current);
        HttpSession keep = new MockHttpSession();
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.resetMfaAndRevoke(actor, verified, keep)).isTrue();

            assertThat(current.getMfaSecret()).isNull();
            assertThat(current.getLastUpdateUser()).isEqualTo("999998");
            verify(securityArchives).archiveRecord(current);
            verify(accessTokens).deleteByProviderNo("100");
            verify(requestTokens).deleteByProviderNo("100");
            verify(soapTokens).revokeAllForAccountChange(42);
            verify(sessions, never()).invalidateUserSessions(eq(42), any());
            logActionMock.verify(() -> LogAction.addLogSynchronous(actor,
                    "SecurityManager.updateSecurityRecord", "id=42"));

            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());

            verify(sessions).invalidateUserSessions(42, keep);
            verify(liveness).evict(42, "100");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldChangeNothing_whenMfaResetReadAnOlderLogin() {
        Security verified = mfaLogin("FAKE-enc-secret");
        Security reEnrolled = mfaLogin("FAKE-enc-other-secret");
        when(securityDao.findForUpdate(42)).thenReturn(reEnrolled);
        Security renamed = mfaLogin("FAKE-enc-secret");
        renamed.setUserName("renamed");

        assertThat(service.resetMfaAndRevoke(actor, verified, null)).isFalse();
        when(securityDao.findForUpdate(42)).thenReturn(renamed);
        assertThat(service.resetMfaAndRevoke(actor, verified, null)).isFalse();
        when(securityDao.findForUpdate(42)).thenReturn(null);
        assertThat(service.resetMfaAndRevoke(actor, verified, null)).isFalse();

        assertThat(reEnrolled.getMfaSecret()).isEqualTo("FAKE-enc-other-secret");
        verifyNoInteractions(securityArchives, accessTokens, requestTokens, soapTokens, sessions);
    }

    @Test
    void shouldPropagateGrantFailure_soTheMfaResetRollsBack() {
        Security current = mfaLogin("FAKE-enc-secret");
        when(securityDao.findForUpdate(42)).thenReturn(current);
        when(requestTokens.deleteByProviderNo("100")).thenThrow(new IllegalStateException("Grant deletion failed"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThatThrownBy(() -> service.resetMfaAndRevoke(actor, mfaLogin("FAKE-enc-secret"), null))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
            verifyNoInteractions(sessions, liveness);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldDeleteLoginAndGrantsTogether_thenExpireSessionsAfterCommit() {
        Security current = mfaLogin("FAKE-enc-secret");
        when(securityDao.findForUpdate(42)).thenReturn(current);
        HttpSession keep = new MockHttpSession();
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.deleteLoginAndRevoke(actor, 42, keep)).isSameAs(current);

            verify(securityDao).remove(current);
            verify(accessTokens).deleteByProviderNo("100");
            verify(requestTokens).deleteByProviderNo("100");
            verify(sessions, never()).invalidateUserSessions(eq(42), any());

            TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());

            verify(sessions).invalidateUserSessions(42, keep);
            verify(liveness).evict(42, "100");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldReturnNullWithoutRevoking_whenLoginToDeleteIsGone() {
        assertThat(service.deleteLoginAndRevoke(actor, 42, null)).isNull();

        verify(securityDao, never()).remove(any(Security.class));
        verifyNoInteractions(accessTokens, requestTokens, soapTokens, sessions);
    }

    @Test
    void shouldPropagateGrantFailure_soTheLoginDeletionRollsBack() {
        when(securityDao.findForUpdate(42)).thenReturn(mfaLogin("FAKE-enc-secret"));
        when(accessTokens.deleteByProviderNo("100")).thenThrow(new IllegalStateException("Grant deletion failed"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThatThrownBy(() -> service.deleteLoginAndRevoke(actor, 42, null))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
            verifyNoInteractions(sessions, liveness);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static Security mfaLogin(String encryptedSecret) {
        Security login = new Security();
        login.setId(42);
        login.setUserName("FAKE-login");
        login.setProviderNo("100");
        login.setPassword("{test-fixture-mfa-login}");
        login.setMfaSecret(encryptedSecret);
        login.setLastUpdateDate(new java.util.Date(1_700_000_000_000L));
        return login;
    }

    @Test
    void shouldLeaveInMemoryAccessAlone_whenGrantDeletionAbortsAdminEdit() {
        when(requestTokens.deleteByProviderNo("100")).thenThrow(new IllegalStateException("Grant deletion failed"));
        long before = service.currentRevocationEpoch();
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThatThrownBy(() -> service.revokeAfterAdminEdit(actor, 42, "100", "100"))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
            assertThat(service.wasRevokedSince(42, "100", before)).isFalse();
            verifyNoInteractions(sessions, liveness);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should preserve kept session when passing keep parameter to revokeLogin")
    void shouldPassKeptSession_whenRevokingLoginWithKeep() {
        HttpSession keep = new MockHttpSession();
        when(sessions.invalidateUserSessions(42, keep)).thenReturn(1);

        Revoked result = service.revokeLogin(actor, 42, "100", Reason.ADMIN_EDIT, keep);

        assertThat(result).isEqualTo(new Revoked(1, 0, 0));
        verify(sessions).invalidateUserSessions(42, keep);
    }

    @Test
    void shouldKeepPasswordHistory_whenOnlyTheProviderPinChanges() {
        Security verified = actor.getLoggedInSecurity();
        verified.setPassword("FAKE-old");
        verified.setPin("525043");
        when(securityDao.findForUpdate(99)).thenReturn(verified);
        var passwords = org.mockito.Mockito.spy(new io.github.carlos_emr.carlos.managers.SecurityManager());
        var changes = new SelfServiceCredentialService(securityDao, passwords, service);
        var request = new MockHttpServletRequest();
        request.getSession();
        request.setParameter("pin", "525043");
        request.setParameter("newpin", "752817");
        request.setParameter("confirmpin", "752817");
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(changes.change(actor, request)).isTrue();
            assertThat(verified.getPassword()).isEqualTo("FAKE-old");
            assertThat(passwords.matchesPassword("752817", verified.getPin())).isTrue();
            verify(passwords, never()).checkPasswordAgainstPrevious(any(), any());
            verify(securityArchives, never()).archiveRecord(any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("should drop cached liveness when ending sessions fails after a provider status change commits")
    void shouldEvictLiveness_whenEndingSessionsFailsAfterProviderStatusCommit() {
        Security login = new Security();
        login.setId(42);
        login.setProviderNo("100");
        // A login row without an id cannot be revoked by key and is skipped in both passes.
        when(securityDao.findByProviderNo("100")).thenReturn(Arrays.asList(login, null, new Security()));
        when(sessions.invalidateUserSessions(42, null))
                .thenReturn(1)
                .thenThrow(new IllegalStateException("Session store failed"));
        long before = service.currentRevocationEpoch();
        TransactionSynchronizationManager.initSynchronization();
        try {
            Revoked revoked = service.revokeProvider(actor, "100", Reason.PROVIDER_DEACTIVATED, null);

            assertThat(revoked.sessions()).isEqualTo(1);
            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertThat(callbacks).hasSize(1);
            callbacks.getFirst().afterCommit();

            // The repeat after commit failed while ending sessions; the stale answers still go.
            verify(sessions, times(2)).invalidateUserSessions(42, null);
            verify(liveness, times(2)).evict(42, "100");
            verify(liveness, times(2)).evict(null, "100");
            assertThat(service.wasRevokedSince(42, "100", before)).isTrue();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldShareAttemptLimit_acrossSelfServiceRequestsForOneLogin() {
        Security verified = actor.getLoggedInSecurity();
        verified.setPin("525043");
        when(securityDao.findForUpdate(99)).thenReturn(verified);
        var changes = new SelfServiceCredentialService(securityDao,
                new io.github.carlos_emr.carlos.managers.SecurityManager(), service);
        for (int i = 0; i < 5; i++) {
            var request = new MockHttpServletRequest();
            request.setParameter("pin", i == 4 ? "525043" : "510700");
            request.setParameter("newpin", "752817");
            request.setParameter("confirmpin", "752817");
            if (i == 3) {
                request.setParameter("current_password", "wrong");
                request.setParameter("new_password", "SyntheticChange1!");
                verified.setPassword(new io.github.carlos_emr.carlos.managers.SecurityManager().encodePassword("SyntheticOld1!"));
                assertThat(changes.changePreferencePassword(actor, request)).isFalse();
            }
            assertThat(changes.change(actor, request)).isFalse();
        }
        assertThat(verified.getPin()).isEqualTo("525043");
        verify(securityArchives, never()).archiveRecord(any());
    }

    /**
     * A login whose stored password is blank (the column's default is empty) has no current
     * password to prove, so neither self-service form may set one from an empty or blank "current
     * password" (#7055). Sign-in refuses such a login before its plaintext rule; these forms never
     * had that rule: they refuse an empty entry and check any other through the real encoder,
     * which this test uses.
     */
    @Test
    void shouldRefusePasswordChange_whenStoredPasswordIsBlank() {
        for (String stored : new String[] {"", " "}) {
            Security verified = actor.getLoggedInSecurity();
            verified.setPassword(stored);
            when(securityDao.findForUpdate(99)).thenReturn(verified);
            var passwords = org.mockito.Mockito.spy(new io.github.carlos_emr.carlos.managers.SecurityManager());
            // Should the current-password check ever let an attempt through, the reuse check after
            // it refuses the change without touching a database, and the verification below names
            // the call.
            org.mockito.Mockito.doReturn(true).when(passwords).checkPasswordAgainstPrevious(any(), any());
            // A new service per stored value: each starts below the five-attempt limit, and its
            // four refusals stay under it, so the current-password check refused every one.
            var changes = new SelfServiceCredentialService(securityDao, passwords, service);
            for (String current : new String[] {"", " "}) {
                var provider = new MockHttpServletRequest();
                provider.setParameter("oldpassword", current);
                provider.setParameter("mypassword", "SyntheticChange1!");
                provider.setParameter("confirmpassword", "SyntheticChange1!");
                assertThat(changes.change(actor, provider))
                        .as("provider form, stored [%s], current [%s]", stored, current).isFalse();
                var preferences = new MockHttpServletRequest();
                preferences.setParameter("current_password", current);
                preferences.setParameter("new_password", "SyntheticChange1!");
                assertThat(changes.changePreferencePassword(actor, preferences))
                        .as("preferences form, stored [%s], current [%s]", stored, current).isFalse();
            }
            // The empty entry is refused before the encoder; the blank one reaches it once per form.
            verify(passwords, org.mockito.Mockito.times(2)).matchesPassword(" ", stored);
            verify(passwords, never()).checkPasswordAgainstPrevious(any(), any());
            verify(passwords, never()).encodePassword(any());
            assertThat(verified.getPassword()).isEqualTo(stored);
        }
        verify(securityArchives, never()).archiveRecord(any());
    }
}
