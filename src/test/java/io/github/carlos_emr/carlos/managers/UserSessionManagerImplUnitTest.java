/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.exception.UserSessionNotFoundException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import jakarta.servlet.http.HttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("UserSessionManagerImpl")
class UserSessionManagerImplUnitTest {

    @Test
    @DisplayName("should allow multiple sessions for the same user")
    void shouldAllowMultipleSessions_forSameUser() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2565;
        MockHttpSession firstSession = new MockHttpSession();
        MockHttpSession secondSession = new MockHttpSession();

        manager.registerUserSession(securityCode, firstSession);
        manager.registerUserSession(securityCode, secondSession);

        assertThatCode(firstSession::getId).doesNotThrowAnyException();
        assertThatCode(secondSession::getId).doesNotThrowAnyException();
        assertThat(firstSession.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .isEqualTo(securityCode);
        assertThat(secondSession.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .isEqualTo(securityCode);
    }

    @Test
    @DisplayName("should unregister only the destroyed session")
    void shouldUnregisterOnlyDestroyedSession_forSameUser() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2566;
        MockHttpSession firstSession = new MockHttpSession();
        MockHttpSession secondSession = new MockHttpSession();

        manager.registerUserSession(securityCode, firstSession);
        manager.registerUserSession(securityCode, secondSession);

        assertThat(manager.unregisterUserSession(securityCode, firstSession)).isSameAs(firstSession);

        assertThat(firstSession.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE)).isNull();
        assertThat(secondSession.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE))
                .isEqualTo(securityCode);
        assertThat(manager.getRegisteredSession(securityCode)).isSameAs(secondSession);
    }

    @Test
    @DisplayName("should invalidate all sessions when unregistering a security code")
    void shouldInvalidateAllSessions_whenUnregisteringSecurityCode() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2569;
        MockHttpSession firstSession = new MockHttpSession();
        MockHttpSession secondSession = new MockHttpSession();

        manager.registerUserSession(securityCode, firstSession);
        manager.registerUserSession(securityCode, secondSession);

        HttpSession unregisteredSession = manager.unregisterUserSession(securityCode);

        assertThat(unregisteredSession).isIn(firstSession, secondSession);
        assertThat(firstSession.isInvalid()).isTrue();
        assertThat(secondSession.isInvalid()).isTrue();
        assertThat(manager.getRegisteredSession(securityCode)).isNull();
    }

    @Test
    @DisplayName("should unregister matching session id when session object differs")
    void shouldUnregisterMatchingSessionId_whenSessionObjectDiffers() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2570;
        HttpSession registeredSession = mock(HttpSession.class);
        HttpSession destroyedSession = mock(HttpSession.class);
        when(registeredSession.getId()).thenReturn("same-session-id");
        when(destroyedSession.getId()).thenReturn("same-session-id");

        manager.registerUserSession(securityCode, registeredSession);

        assertThat(manager.unregisterUserSession(securityCode, destroyedSession)).isSameAs(destroyedSession);

        assertThat(manager.getRegisteredSession(securityCode)).isNull();
        verify(destroyedSession).removeAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE);
    }

    @Test
    @DisplayName("should return null when no session is registered")
    void shouldReturnNull_whenNoSessionIsRegistered() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();

        assertThat(manager.getRegisteredSession(2568)).isNull();
    }

    @Test
    @DisplayName("should throw when unregistering an unknown session")
    void shouldThrow_whenUnregisteringUnknownSession() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        MockHttpSession unknownSession = new MockHttpSession();

        assertThatThrownBy(() -> manager.unregisterUserSession(2567, unknownSession))
                .isInstanceOf(UserSessionNotFoundException.class);
    }

    @Test
    @DisplayName("should invalidate all sessions except kept session when bulk invalidating")
    void shouldInvalidateAllSessionsExceptKept_whenBulkInvalidating() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2571;
        MockHttpSession keepSession = new MockHttpSession();
        MockHttpSession otherSession1 = new MockHttpSession();
        MockHttpSession otherSession2 = new MockHttpSession();

        manager.registerUserSession(securityCode, keepSession);
        manager.registerUserSession(securityCode, otherSession1);
        manager.registerUserSession(securityCode, otherSession2);

        int invalidated = manager.invalidateUserSessions(securityCode, keepSession);

        assertThat(invalidated).isEqualTo(2);
        assertThat(keepSession.isInvalid()).isFalse();
        assertThat(otherSession1.isInvalid()).isTrue();
        assertThat(otherSession2.isInvalid()).isTrue();
        assertThat(manager.getRegisteredSession(securityCode)).isSameAs(keepSession);

        assertThat(manager.invalidateUserSessions(securityCode, null)).isEqualTo(1);
        assertThat(keepSession.isInvalid()).isTrue();
        assertThat(manager.getRegisteredSession(securityCode)).isNull();
        // Calling on unknown or null code returns 0 without throwing.
        assertThat(manager.invalidateUserSessions(securityCode, null)).isZero();
        assertThat(manager.invalidateUserSessions(null, null)).isZero();
    }

    @Test
    @DisplayName("should purge expired session when getCreationTime throws even if getId still returns value")
    void shouldPurgeExpiredSession_whenGetCreationTimeThrows() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer staleCode = 2572;
        Integer freshCode = 2573;
        HttpSession tomcatExpiredSession = mock(HttpSession.class);
        // Tomcat StandardSession#getId() continues returning the ID after invalidation, while
        // getCreationTime() throws IllegalStateException per Jakarta Servlet spec (#6799).
        when(tomcatExpiredSession.getId()).thenReturn("EXPIRED-SESSION-TOKEN-9999");
        when(tomcatExpiredSession.getCreationTime()).thenThrow(new IllegalStateException("Session invalidated"));

        manager.registerUserSession(staleCode, tomcatExpiredSession);
        MockHttpSession liveSession = new MockHttpSession();
        manager.registerUserSession(freshCode, liveSession);

        assertThat(manager.getRegisteredSession(staleCode)).isNull();
        assertThat(manager.getRegisteredSession(freshCode)).isSameAs(liveSession);
        manager.invalidateUserSessions(freshCode, null);
    }

    @Test
    @DisplayName("should never emit raw session IDs in debug registry diagnostics")
    void shouldRedactRawSessionTokens_fromRegistryDiagnostics() {
        UserSessionManagerImpl manager = new UserSessionManagerImpl();
        Integer securityCode = 2574;
        String rawToken = "SENSITIVE-JSESSIONID-TOKEN-1234567890";
        HttpSession session = mock(HttpSession.class);
        when(session.getId()).thenReturn(rawToken);
        when(session.getCreationTime()).thenReturn(System.currentTimeMillis());

        try (LogCapture logs = LogCapture.forLogger(UserSessionManagerImpl.class)) {
            manager.registerUserSession(securityCode, session);
            manager.unregisterUserSession(securityCode, session);

            assertThat(logs.messages().toString()).doesNotContain(rawToken);
            assertThat(logs.messages()).anyMatch(m -> m.contains(String.valueOf(securityCode)));
        }
    }
}
