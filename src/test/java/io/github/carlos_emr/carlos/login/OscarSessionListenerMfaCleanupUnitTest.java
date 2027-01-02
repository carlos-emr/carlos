/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.fax.action.FaxPreviewClaimLocks;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.web.OscarSessionListener;
import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Session-listener coverage for pending MFA cache cleanup on timeout or container teardown.
 */
@Tag("unit")
@Tag("security")
@DisplayName("OscarSessionListener pending MFA cleanup")
class OscarSessionListenerMfaCleanupUnitTest extends CarlosUnitTestBase {
    private CasemgmtNoteLockDao casemgmtNoteLockDao;
    private EFormRenderApprovalService eFormRenderApprovalService;

    @BeforeEach
    void setUp() {
        casemgmtNoteLockDao = mock(CasemgmtNoteLockDao.class);
        registerMock(CasemgmtNoteLockDao.class, casemgmtNoteLockDao);
        registerMock(UserSessionManager.class, mock(UserSessionManager.class));
        eFormRenderApprovalService = mock(EFormRenderApprovalService.class);
        registerMock(EFormRenderApprovalService.class, eFormRenderApprovalService);
    }

    @Test
    @DisplayName("should invalidate pending MFA cache when session is destroyed")
    void shouldInvalidatePendingMfaCache_whenSessionIsDestroyed() {
        MockHttpSession session = new MockHttpSession();
        String token = PendingMfaChallengeCache.getInstance().store(challenge());
        session.setAttribute(PendingMfaChallenges.AUTH_ATTR, Boolean.TRUE);
        session.setAttribute(PendingMfaChallenges.PROVIDER_NO_ATTR, "999998");
        session.setAttribute(PendingMfaChallenges.TOKEN_ATTR, token);

        try {
            new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNull();
            verify(eFormRenderApprovalService).invalidateStagedFaxPreviewsForSession(session.getId());
        } finally {
            PendingMfaChallengeCache.getInstance().invalidate(token);
        }
    }

    @Test
    @DisplayName("should not throw when session has no pending MFA token")
    void shouldNotThrow_whenSessionHasNoToken() {
        MockHttpSession session = new MockHttpSession();

        assertThatCode(() -> new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session)))
                .doesNotThrowAnyException();
        verify(eFormRenderApprovalService).invalidateStagedFaxPreviewsForSession(session.getId());
    }

    @Test
    @DisplayName("should drop the session's lock for claimed fax previews when the session is destroyed")
    void shouldForgetTheFaxPreviewLock_whenSessionIsDestroyed() {
        MockHttpSession session = new MockHttpSession();
        Object lock = FaxPreviewClaimLocks.lockFor(session);

        new OscarSessionListener().sessionDestroyed(new HttpSessionEvent(session));

        // Another lock for the same session: the first is not kept for the life of the JVM.
        assertThat(FaxPreviewClaimLocks.lockFor(session)).isNotSameAs(lock);
    }

    private static PendingMfaChallengeCache.PendingMfaChallenge challenge() {
        return new PendingMfaChallengeCache.PendingMfaChallenge(
                12345, "999998", new String[]{"999998", "Test"}, "secret");
    }
}
