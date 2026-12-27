/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.web;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.exception.UserSessionNotFoundException;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.fax.action.Fax2Action;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("OscarSessionListener logging")
class OscarSessionListenerLoggingUnitTest extends CarlosUnitTestBase {

    private static final String RAW_SESSION_ID = "abcdefgh1234567890";
    private static final String EXPECTED_SESSION_LOG_REFERENCE = "abcdefgh...";

    private CasemgmtNoteLockDao casemgmtNoteLockDao;
    private UserSessionManager userSessionManager;
    private EFormRenderApprovalService approvalService;
    private LogCapture logs;

    @BeforeEach
    void setUp() {
        casemgmtNoteLockDao = mock(CasemgmtNoteLockDao.class);
        userSessionManager = mock(UserSessionManager.class);
        approvalService = mock(EFormRenderApprovalService.class);
        registerMock(CasemgmtNoteLockDao.class, casemgmtNoteLockDao);
        registerMock(UserSessionManager.class, userSessionManager);
        registerMock(EFormRenderApprovalService.class, approvalService);
        // Session destruction also initializes Fax2Action. Mocking MiscUtils.getLogger()
        // here would permanently replace that class's static logger with the test mock.
        logs = LogCapture.forLogger(OscarSessionListener.class);
    }

    @AfterEach
    void tearDown() {
        if (logs != null) {
            logs.close();
        }
    }

    @Test
    @DisplayName("should redact session identifier when session is created")
    void shouldRedactSessionIdentifier_whenSessionIsCreated() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);

        new OscarSessionListener().sessionCreated(new HttpSessionEvent(session));

        assertThat(logs.messages()).contains("Creating new OSCAR session.",
                "Session id: " + EXPECTED_SESSION_LOG_REFERENCE);
        assertThat(logs.messages().toString()).doesNotContain(RAW_SESSION_ID);
        assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
    }

    @Test
    @DisplayName("should keep lock details private when destroying an authenticated session with an open chart")
    void shouldKeepLockDetailsPrivate_whenSessionHasOpenChart() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute("user")).thenReturn("1001");
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(7L);
        lock.setSessionId(RAW_SESSION_ID);
        lock.setDemographicNo(987654);
        lock.setProviderNo("1001");
        lock.setNoteId(0L);
        lock.setIpAddress("192.0.2.123");
        when(casemgmtNoteLockDao.findBySession(RAW_SESSION_ID)).thenReturn(List.of(lock));
        when(casemgmtNoteLockDao.removeAllForSession(RAW_SESSION_ID)).thenReturn(1);

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        assertThat(logs.messages().toString()).doesNotContain(RAW_SESSION_ID, "987654", "192.0.2.123");
        assertThat(logs.messages()).contains("Removed 1 note locks for destroyed session");
        assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        verify(casemgmtNoteLockDao).removeAllForSession(RAW_SESSION_ID);
        verify(casemgmtNoteLockDao, never()).findBySession(RAW_SESSION_ID);
        verify(casemgmtNoteLockDao, never()).remove(lock.getId());
    }

    @Test
    @DisplayName("should skip note-lock database cleanup when unauthenticated session expires")
    void shouldSkipNoteLockCleanup_whenUnauthenticatedSessionExpires() {
        for (Object user : new Object[]{null, "", "   "}) {
            HttpSession session = mock(HttpSession.class);
            when(session.getId()).thenReturn(RAW_SESSION_ID);
            when(session.getAttribute("user")).thenReturn(user);

            new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));
        }

        verify(casemgmtNoteLockDao, never()).removeAllForSession(RAW_SESSION_ID);
        verify(casemgmtNoteLockDao, never()).findBySession(RAW_SESSION_ID);
    }

    @Test
    @DisplayName("should redact session identifier when session is destroyed")
    void shouldRedactSessionIdentifier_whenSessionIsDestroyed() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        assertThat(logs.messages()).contains("session is being destroyed - " + EXPECTED_SESSION_LOG_REFERENCE);
        assertThat(logs.messages().toString()).doesNotContain(RAW_SESSION_ID);
        assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        verify(casemgmtNoteLockDao, never()).removeAllForSession(RAW_SESSION_ID);

        // Exercise real fax diagnostics after the exact session-destruction sequence
        // that formerly poisoned its static logger in a shared Surefire fork.
        try (var faxLogs = LogCapture.forLogger(Fax2Action.class)) {
            Fax2Action action = mock(Fax2Action.class, org.mockito.Mockito.CALLS_REAL_METHODS);
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(action,
                    "deleteRejectedClaimedFaxFile", "PRIVATE_CLINICAL_PATH\u0000.pdf");
            assertThat(faxLogs.messages()).anyMatch(message -> message.contains("InvalidPathException"));
            assertThat(faxLogs.messages().toString()).doesNotContain("PRIVATE_CLINICAL_PATH");
            assertThat(faxLogs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("should still unregister session from registry when note-lock database cleanup throws")
    void shouldUnregisterSession_whenDatabaseCleanupFails() throws Exception {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute("user")).thenReturn("1001");
        when(session.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenReturn(42);
        when(casemgmtNoteLockDao.removeAllForSession(RAW_SESSION_ID))
                .thenThrow(new RuntimeException("FAKE-database-unavailable"));

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        verify(userSessionManager).unregisterUserSession(42, session);
        verify(casemgmtNoteLockDao).removeAllForSession(RAW_SESSION_ID);
        assertThat(logs.messages().toString()).doesNotContain(RAW_SESSION_ID);
    }

    @Test
    @DisplayName("should run independent cleanup steps when preview invalidation throws")
    void shouldRunRemainingCleanup_whenFaxPreviewInvalidationFails() throws Exception {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute("user")).thenReturn("1001");
        when(session.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenReturn(42);
        doThrow(new RuntimeException("FAKE-preview-failure"))
                .when(approvalService).invalidateStagedFaxPreviewsForSession(RAW_SESSION_ID);

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        verify(userSessionManager).unregisterUserSession(42, session);
        verify(casemgmtNoteLockDao).removeAllForSession(RAW_SESSION_ID);
        assertThat(logs.messages().toString()).doesNotContain(RAW_SESSION_ID);
    }

    @Test
    @DisplayName("should release locks left under previous session identifiers whose transfer failed")
    void shouldReleasePendingHandoffLocks_whenSessionEndsBeforeTheTransferIsRetried() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute("user")).thenReturn("1001");
        when(session.getAttribute(io.github.carlos_emr.carlos.security.NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .thenReturn(new java.util.ArrayList<>(List.of("FAKE-previous-1", "FAKE-previous-2")));
        // One previous identifier failing must not keep the other's locks.
        when(casemgmtNoteLockDao.removeAllForSession("FAKE-previous-1"))
                .thenThrow(new RuntimeException("FAKE-database-unavailable"));

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        verify(casemgmtNoteLockDao).removeAllForSession(RAW_SESSION_ID);
        verify(casemgmtNoteLockDao).removeAllForSession("FAKE-previous-1");
        verify(casemgmtNoteLockDao).removeAllForSession("FAKE-previous-2");
        assertThat(logs.messages().toString())
                .doesNotContain(RAW_SESSION_ID)
                .doesNotContain("FAKE-previous");
    }

    @Test
    @DisplayName("should not touch the database for pending handoffs when the session held no provider")
    void shouldSkipPendingHandoffCleanup_whenSessionHeldNoProvider() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute(io.github.carlos_emr.carlos.security.NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .thenReturn(new java.util.ArrayList<>(List.of("FAKE-previous-1")));

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        org.mockito.Mockito.verifyNoInteractions(casemgmtNoteLockDao);
    }

    @Test
    @DisplayName("should still release the current identifier's locks when the pending handoffs cannot be read")
    void shouldReleaseCurrentLocks_whenPendingHandoffsCannotBeRead() {
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(RAW_SESSION_ID);
        when(session.getAttribute("user")).thenReturn("1001");
        when(session.getAttribute(io.github.carlos_emr.carlos.security.NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .thenThrow(new IllegalStateException("FAKE-session-invalidated"));

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        verify(casemgmtNoteLockDao).removeAllForSession(RAW_SESSION_ID);
        verify(casemgmtNoteLockDao, org.mockito.Mockito.times(1)).removeAllForSession(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    @DisplayName("should revoke native-session SMART grants when clinician's last active session ends")
    void shouldRevokeSmartSessionGrants_whenLastActiveSessionIsDestroyed() {
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var beanFactory = mock(org.springframework.beans.factory.BeanFactory.class);
        when(beanFactory.containsBean("smartGrantRevocationCollaborator")).thenReturn(true);
        springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(beanFactory);
        registerMock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class,
                smartRevocation);

        HttpSession expiringSession = mock(HttpSession.class);
        when(expiringSession.getId()).thenReturn(RAW_SESSION_ID);
        when(expiringSession.getAttribute("user")).thenReturn("1001");
        when(expiringSession.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenReturn(42);
        when(userSessionManager.getRegisteredSession(42)).thenReturn(null);

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(expiringSession));

        verify(smartRevocation).revokeNativeSessionOnLogout(42);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should preserve SMART grants when another session for the same clinician remains active")
    void shouldSkipSmartSessionRevocation_whenAnotherClinicianSessionRemainsRegistered(
            boolean alreadyUnregistered) {
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var beanFactory = mock(org.springframework.beans.factory.BeanFactory.class);
        when(beanFactory.containsBean("smartGrantRevocationCollaborator")).thenReturn(true);
        springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(beanFactory);
        registerMock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class,
                smartRevocation);

        HttpSession expiringSession = mock(HttpSession.class);
        when(expiringSession.getId()).thenReturn(RAW_SESSION_ID);
        when(expiringSession.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenReturn(42);
        if (alreadyUnregistered) {
            doThrow(new UserSessionNotFoundException("already removed"))
                    .when(userSessionManager).unregisterUserSession(42, expiringSession);
        }
        when(userSessionManager.getRegisteredSession(42)).thenReturn(mock(HttpSession.class));

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(expiringSession));

        verify(userSessionManager).getRegisteredSession(42);
        verify(smartRevocation, never()).revokeNativeSessionOnLogout(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("should safely ignore missing SMART bean, revocation errors, and unreadable session attributes")
    void shouldHandleMissingSmartBeanAndSessionErrors_whenSessionIsDestroyed() {
        // 1. BeanFactory does not contain smartGrantRevocationCollaborator -> no error.
        var beanFactory = mock(org.springframework.beans.factory.BeanFactory.class);
        when(beanFactory.containsBean("smartGrantRevocationCollaborator")).thenReturn(false);
        springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory).thenReturn(beanFactory);

        HttpSession missingBeanSession = mock(HttpSession.class);
        when(missingBeanSession.getId()).thenReturn(RAW_SESSION_ID);
        when(missingBeanSession.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenReturn(42);
        when(userSessionManager.getRegisteredSession(42)).thenReturn(null);
        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(missingBeanSession));

        // 2. SMART revocation collaborator throws RuntimeException -> caught and logged safely.
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        when(beanFactory.containsBean("smartGrantRevocationCollaborator")).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class,
                smartRevocation);
        when(smartRevocation.revokeNativeSessionOnLogout(42)).thenThrow(new IllegalStateException("db down"));
        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(missingBeanSession));

        // 3. Session throwing on security code attribute lookup and non-String user attribute -> handled safely.
        HttpSession failingSession = mock(HttpSession.class);
        when(failingSession.getId()).thenReturn(RAW_SESSION_ID);
        when(failingSession.getAttribute("user")).thenReturn(Integer.valueOf(1001));
        when(failingSession.getAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .thenThrow(new IllegalStateException("invalidated"));
        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(failingSession));
    }
}
