/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the retry of note-lock transfers after a session identifier rotation: one failed
 * transfer must not leave an open note's later autosaves reporting a lost lock.
 */
@Tag("unit")
@Tag("security")
@DisplayName("NoteLockSessionHandoff")
class NoteLockSessionHandoffUnitTest {

    private CasemgmtNoteLockDao noteLocks;
    private MockHttpServletRequest request;
    private MockHttpSession session;
    private String previousSessionId;

    @BeforeEach
    void setUp() {
        noteLocks = mock(CasemgmtNoteLockDao.class);
        request = new MockHttpServletRequest();
        session = new MockHttpSession();
        request.setSession(session);
        previousSessionId = session.getId();
        request.changeSessionId();
    }

    @Test
    @DisplayName("should move the locks and update the cached lock when the transfer succeeds")
    void shouldMoveLocksAndCachedLock_whenTransferSucceeds() {
        CasemgmtNoteLock cached = lock(41L, previousSessionId);
        session.setAttribute("casemgmtNoteLock7", cached);
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId())).thenReturn(List.of(41L));

        boolean moved = NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        assertThat(moved).isTrue();
        assertThat(cached.getSessionId()).isEqualTo(session.getId());
        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should leave a cached lock alone when the database did not move it")
    void shouldKeepCachedLock_whenItWasNotAmongTheMovedLocks() {
        CasemgmtNoteLock cached = lock(41L, previousSessionId);
        session.setAttribute("casemgmtNoteLock7", cached);
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId())).thenReturn(List.of(99L));

        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        assertThat(cached.getSessionId()).isEqualTo(previousSessionId);
    }

    @Test
    @DisplayName("should remember the previous identifier when the transfer fails")
    void shouldRememberPreviousIdentifier_whenTransferFails() {
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));

        boolean moved = NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        assertThat(moved).isFalse();
        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .isEqualTo(List.of(previousSessionId));
    }

    @Test
    @DisplayName("should recover the open note's lock on the next save after one failed transfer")
    void shouldRecoverOpenNoteLock_whenRetryAfterFailedTransferSucceeds() {
        CasemgmtNoteLock cached = lock(41L, previousSessionId);
        session.setAttribute("casemgmtNoteLock7", cached);
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"))
                .thenReturn(List.of(41L));
        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        boolean settled = NoteLockSessionHandoff.resumePending(noteLocks, session);

        assertThat(settled).isTrue();
        assertThat(cached.getSessionId()).isEqualTo(session.getId());
        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE)).isNull();
        verify(noteLocks, times(2)).transferSessionOwnership(previousSessionId, session.getId());
    }

    @Test
    @DisplayName("should keep the transfer pending when the retry fails again")
    void shouldKeepTransferPending_whenRetryFailsAgain() {
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));
        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        boolean settled = NoteLockSessionHandoff.resumePending(noteLocks, session);

        assertThat(settled).isFalse();
        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .isEqualTo(List.of(previousSessionId));
    }

    @Test
    @DisplayName("should retry every pending identifier against the latest session identifier")
    void shouldRetryEveryPendingIdentifier_afterASecondRotation() {
        String firstPrevious = previousSessionId;
        when(noteLocks.transferSessionOwnership(firstPrevious, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));
        NoteLockSessionHandoff.transfer(noteLocks, session, firstPrevious);
        String secondPrevious = session.getId();
        request.changeSessionId();
        when(noteLocks.transferSessionOwnership(secondPrevious, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));
        NoteLockSessionHandoff.transfer(noteLocks, session, secondPrevious);
        doReturn(List.of()).when(noteLocks).transferSessionOwnership(firstPrevious, session.getId());
        doReturn(List.of()).when(noteLocks).transferSessionOwnership(secondPrevious, session.getId());

        boolean settled = NoteLockSessionHandoff.resumePending(noteLocks, session);

        assertThat(settled).isTrue();
        verify(noteLocks).transferSessionOwnership(firstPrevious, session.getId());
        // Once in the failed transfer, once in the retry.
        verify(noteLocks, times(2)).transferSessionOwnership(secondPrevious, session.getId());
    }

    @Test
    @DisplayName("should do nothing when no transfer is pending")
    void shouldDoNothing_whenNoTransferIsPending() {
        assertThat(NoteLockSessionHandoff.resumePending(noteLocks, session)).isTrue();
        assertThat(NoteLockSessionHandoff.resumePending(noteLocks, null)).isTrue();

        verifyNoInteractions(noteLocks);
    }

    @Test
    @DisplayName("should not query the database when the identifier did not change")
    void shouldSkipTransfer_whenIdentifierIsUnchanged() {
        assertThat(NoteLockSessionHandoff.transfer(noteLocks, session, session.getId())).isTrue();

        verify(noteLocks, never()).transferSessionOwnership(session.getId(), session.getId());
    }

    @Test
    @DisplayName("should not query the database when there is no previous identifier")
    void shouldSkipTransfer_whenPreviousIdentifierIsMissing() {
        assertThat(NoteLockSessionHandoff.transfer(noteLocks, session, null)).isTrue();

        verifyNoInteractions(noteLocks);
        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should leave cached locks alone when the database reports no moved locks")
    void shouldKeepCachedLock_whenTransferReportsNothingMoved() {
        CasemgmtNoteLock cached = lock(41L, previousSessionId);
        session.setAttribute("casemgmtNoteLock7", cached);
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId())).thenReturn(null);

        assertThat(NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId)).isTrue();

        assertThat(cached.getSessionId()).isEqualTo(previousSessionId);
    }

    @Test
    @DisplayName("should update only cached locks of the previous session that the database moved")
    void shouldUpdateOnlyMatchingCachedLocks_whenSeveralAttributesArePresent() {
        CasemgmtNoteLock moved = lock(41L, previousSessionId);
        CasemgmtNoteLock otherOwner = lock(41L, "another-session");
        CasemgmtNoteLock unprefixed = lock(41L, previousSessionId);
        session.setAttribute("casemgmtNoteLock7", moved);
        session.setAttribute("casemgmtNoteLock8", otherOwner);
        session.setAttribute("casemgmtNoteLock9", "not a lock");
        session.setAttribute("unrelatedLock", unprefixed);
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId())).thenReturn(List.of(41L));

        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        assertThat(moved.getSessionId()).isEqualTo(session.getId());
        assertThat(otherOwner.getSessionId()).isEqualTo("another-session");
        assertThat(unprefixed.getSessionId()).isEqualTo(previousSessionId);
    }

    @Test
    @DisplayName("should remember a previous identifier only once when its transfer fails repeatedly")
    void shouldRememberIdentifierOnce_whenTransferFailsTwice() {
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));

        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);
        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        assertThat(session.getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE))
                .isEqualTo(List.of(previousSessionId));
    }

    @Test
    @DisplayName("should ignore a pending-transfer attribute that holds no identifiers")
    void shouldIgnoreMalformedPendingState_whenResuming() {
        session.setAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE, "not-a-list");
        assertThat(NoteLockSessionHandoff.resumePending(noteLocks, session)).isTrue();

        session.setAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE, new java.util.ArrayList<>(List.of(7, 8L)));
        assertThat(NoteLockSessionHandoff.resumePending(noteLocks, session)).isTrue();

        verifyNoInteractions(noteLocks);
    }

    @Test
    @DisplayName("should expose the pending previous identifiers so the session listener can release their locks")
    void shouldExposePendingIdentifiers_whenATransferFailed() {
        assertThat(NoteLockSessionHandoff.pendingPreviousSessionIds(null)).isEmpty();
        assertThat(NoteLockSessionHandoff.pendingPreviousSessionIds(session)).isEmpty();
        when(noteLocks.transferSessionOwnership(previousSessionId, session.getId()))
                .thenThrow(new DataAccessResourceFailureException("connection reset"));
        NoteLockSessionHandoff.transfer(noteLocks, session, previousSessionId);

        List<String> pending = NoteLockSessionHandoff.pendingPreviousSessionIds(session);

        assertThat(pending).containsExactly(previousSessionId);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> pending.add("other"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static CasemgmtNoteLock lock(Long id, String sessionId) {
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(id);
        lock.setSessionId(sessionId);
        return lock;
    }
}
