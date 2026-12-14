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
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;

/**
 * The lease rules of a chart note lock (issues #3423 and #6992): who is answered "being edited",
 * who is asked to continue in this window, and when a lock nobody renews is handed on.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("fast")
@Tag("casemgmt")
@DisplayName("Note lock lease")
class NoteLockLeaseUnitTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final long TIMEOUT = 5 * 60_000L;
    private static final String ME = "999998";
    private static final String OTHER = "888888";
    private static final String MY_SESSION = "this-session";
    private static final String IP = "192.0.2.10";

    private CasemgmtNoteLockDao dao;

    @BeforeEach
    void createDao() {
        dao = mock(CasemgmtNoteLockDao.class);
    }

    private static CasemgmtNoteLock lock(long id, long noteId, String provider, String session, Long renewedMillisAgo) {
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(id);
        lock.setNoteId(noteId);
        lock.setDemographicNo(7);
        lock.setProviderNo(provider);
        lock.setSessionId(session);
        lock.setIpAddress("198.51.100.20");
        lock.setLockAcquired(renewedMillisAgo == null ? null : new Date(NOW - renewedMillisAgo));
        return lock;
    }

    private CasemgmtNoteLock acquire(long noteId) {
        return NoteLockLease.acquire(dao, noteId, 7, ME, IP, MY_SESSION, NOW, TIMEOUT);
    }

    @Nested
    @DisplayName("lease length")
    class LeaseLength {

        @ParameterizedTest(name = "\"{0}\" is {1} minutes")
        @CsvSource(value = {"NULL,5", "'',5", "'  ',5", "five,5", "2.5,5", "10,10", "' 15 ',15", "2,2", "1,2", "0,2", "-3,2",
                "1440,1440", "100000,1440"}, nullValues = "NULL")
        @DisplayName("should read the configured minutes within the supported range")
        void shouldReadConfiguredMinutes_withinTheSupportedRange(String configured, long minutes) {
            assertThat(NoteLockLease.parseTimeoutMillis(configured)).isEqualTo(minutes * 60_000L);
        }

        @ParameterizedTest(name = "configured \"{0}\" is {1} minutes")
        @CsvSource(value = {"NULL,5", "12,12"}, nullValues = "NULL")
        @DisplayName("should read the lease from carlos.properties, and use five minutes when it is not set")
        void shouldReadTheLeaseFromTheServerSettings_whenConfiguredOrNot(String configured, long minutes) {
            CarlosProperties properties = mock(CarlosProperties.class);
            when(properties.hasProperty(NoteLockLease.TIMEOUT_PROPERTY)).thenReturn(configured != null);
            when(properties.getProperty(NoteLockLease.TIMEOUT_PROPERTY)).thenReturn(configured);
            try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
                settings.when(CarlosProperties::getInstance).thenReturn(properties);

                assertThat(NoteLockLease.timeoutMillis()).isEqualTo(minutes * 60_000L);
            }
        }

        @ParameterizedTest(name = "renewed {0} ms ago is idle: {1}")
        @CsvSource({"0,false", "299999,false", "300000,true", "86400000,true", "-60000,false", "-300000,false",
                "-300001,true", "-28800000,true"})
        @DisplayName("should call a lock idle once a whole lease has passed without a renewal, or when it is dated further ahead than one")
        void shouldCallALockIdle_onceAWholeLeasePassedWithoutRenewal(long renewedMillisAgo, boolean idle) {
            assertThat(NoteLockLease.isIdle(lock(1, 42, OTHER, "s", renewedMillisAgo), NOW, TIMEOUT)).isEqualTo(idle);
        }

        @Test
        @DisplayName("should call a lock with no time idle")
        void shouldCallALockIdle_whenItHasNoTime() {
            assertThat(NoteLockLease.isIdle(lock(1, 42, OTHER, "s", null), NOW, TIMEOUT)).isTrue();
        }
    }

    @Nested
    @DisplayName("a saved note")
    class SavedNote {

        @Test
        @DisplayName("should take the lock when nobody holds it")
        void shouldTakeTheLock_whenNobodyHoldsIt() {
            CasemgmtNoteLock taken = acquire(42);

            verify(dao).persist(taken);
            assertThat(taken.getNoteId()).isEqualTo(42L);
            assertThat(taken.getDemographicNo()).isEqualTo(7);
            assertThat(taken.getProviderNo()).isEqualTo(ME);
            assertThat(taken.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(taken.getIpAddress()).isEqualTo(IP);
            assertThat(taken.getLockAcquired()).isEqualTo(new Date(NOW));
            assertThat(taken.isLocked()).isFalse();
            assertThat(taken.isLockedBySameUser()).isFalse();
        }

        @Test
        @DisplayName("should answer being edited when another provider's editor is still renewing")
        void shouldAnswerBeingEdited_whenAnotherProvidersEditorIsStillRenewing() {
            CasemgmtNoteLock theirs = lock(5, 42, OTHER, "their-session", 60_000L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(theirs);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer).isSameAs(theirs);
            assertThat(answer.isLocked()).isTrue();
            assertThat(answer.isLockedBySameUser()).isFalse();
            assertThat(answer.getProviderNo()).isEqualTo(OTHER);
            assertThat(answer.getSessionId()).isEqualTo("their-session");
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).persist(any());
        }

        // A negative age is a time ahead of this server's clock: a clock set back, or a row
        // carried over from a server in another time zone. No renewal wrote it.
        @ParameterizedTest(name = "renewed {0} ms ago")
        @CsvSource(value = {"300000", "86400000", "NULL", "-28800000"}, nullValues = "NULL")
        @DisplayName("should hand on another provider's lock that nobody renews")
        void shouldHandOnAnotherProvidersLock_whenNobodyRenewsIt(Long renewedMillisAgo) {
            CasemgmtNoteLock abandoned = lock(5, 42, OTHER, "their-session", renewedMillisAgo);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(abandoned);
            when(dao.claimIdle(5L, 42L, new Date(NOW - TIMEOUT), new Date(NOW + TIMEOUT), ME, IP, MY_SESSION, new Date(NOW))).thenReturn(1);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer).isSameAs(abandoned);
            assertThat(answer.isLocked()).isFalse();
            assertThat(answer.isLockedBySameUser()).isFalse();
            assertThat(answer.getProviderNo()).isEqualTo(ME);
            assertThat(answer.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(answer.getIpAddress()).isEqualTo(IP);
            assertThat(answer.getLockAcquired()).isEqualTo(new Date(NOW));
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should not treat a lock with no provider as this provider's own")
        void shouldAnswerBeingEdited_whenALiveLockHasNoProvider() {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, null, "their-session", 1_000L));

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer.isLocked()).isTrue();
            assertThat(answer.isLockedBySameUser()).isFalse();
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("should ask to continue here when the same provider's other window is still renewing")
        void shouldAskToContinueHere_whenTheSameProvidersOtherWindowIsStillRenewing() {
            CasemgmtNoteLock elsewhere = lock(5, 42, ME, "my-other-session", 20_000L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(elsewhere);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer).isSameAs(elsewhere);
            assertThat(answer.isLockedBySameUser()).isTrue();
            assertThat(answer.isLocked()).isFalse();
            // The lock stays with the other window until the provider chooses to continue here.
            assertThat(answer.getSessionId()).isEqualTo("my-other-session");
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).renewForSession(any(), any(), any(), any());
        }

        @Test
        @DisplayName("should move the same provider's lock here without asking when the other window is gone")
        void shouldMoveTheLockHereWithoutAsking_whenTheSameProvidersOtherWindowIsGone() {
            CasemgmtNoteLock leftBehind = lock(5, 42, ME, "my-closed-session", 3_600_000L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(leftBehind);
            when(dao.claimIdle(5L, 42L, new Date(NOW - TIMEOUT), new Date(NOW + TIMEOUT), ME, IP, MY_SESSION, new Date(NOW))).thenReturn(1);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer.isLockedBySameUser()).isFalse();
            assertThat(answer.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(answer.getIpAddress()).isEqualTo(IP);
        }

        @Test
        @DisplayName("should keep and renew the lock this window already holds")
        void shouldKeepAndRenewTheLock_whenThisWindowAlreadyHoldsIt() {
            CasemgmtNoteLock mine = lock(5, 42, ME, MY_SESSION, 3_600_000L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(mine);
            when(dao.renewForSession(5L, ME, MY_SESSION, new Date(NOW))).thenReturn(1);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer).isSameAs(mine);
            assertThat(answer.isLockedBySameUser()).isTrue();
            assertThat(answer.getLockAcquired()).isEqualTo(new Date(NOW));
            // However long it sat, its holder is never made to claim it back.
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should answer being edited when the holder renews at the moment of the claim")
        void shouldAnswerBeingEdited_whenTheHolderRenewsAtTheMomentOfTheClaim() {
            CasemgmtNoteLock idle = lock(5, 42, OTHER, "their-session", 400_000L);
            CasemgmtNoteLock renewed = lock(5, 42, OTHER, "their-session", 0L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(idle, renewed);
            when(dao.claimIdle(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer).isSameAs(renewed);
            assertThat(answer.isLocked()).isTrue();
            assertThat(idle.getProviderNo()).isEqualTo(OTHER);
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should take a fresh lock when the holder releases at the moment of the claim")
        void shouldTakeAFreshLock_whenTheHolderReleasesAtTheMomentOfTheClaim() {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, OTHER, "their-session", 400_000L), (CasemgmtNoteLock) null);
            when(dao.claimIdle(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

            CasemgmtNoteLock answer = acquire(42);

            verify(dao).persist(answer);
            assertThat(answer.getProviderNo()).isEqualTo(ME);
            assertThat(answer.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(answer.isLocked()).isFalse();
        }
    }

    @Nested
    @DisplayName("a new note")
    class NewNote {

        @Test
        @DisplayName("should take a lock of its own whatever other providers hold")
        void shouldTakeALockOfItsOwn_whateverOtherProvidersHold() {
            when(dao.findNewNoteLocks(7, ME)).thenReturn(List.of());

            CasemgmtNoteLock taken = acquire(0);

            verify(dao).persist(taken);
            assertThat(taken.getNoteId()).isZero();
            assertThat(taken.getProviderNo()).isEqualTo(ME);
            assertThat(taken.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(taken.isLocked()).isFalse();
            // Another provider's new note is a different note: it is not even read.
            verify(dao, never()).findByNoteDemo(any(), any());
        }

        @Test
        @DisplayName("should reuse this window's own lock among several")
        void shouldReuseThisWindowsOwnLock_amongSeveral() {
            CasemgmtNoteLock elsewhere = lock(4, 0, ME, "my-other-session", 1_000L);
            CasemgmtNoteLock mine = lock(6, 0, ME, MY_SESSION, 1_000L);
            when(dao.findNewNoteLocks(7, ME)).thenReturn(List.of(elsewhere, mine));

            CasemgmtNoteLock answer = acquire(0);

            assertThat(answer).isSameAs(mine);
            assertThat(answer.isLockedBySameUser()).isTrue();
            assertThat(answer.getSessionId()).isEqualTo(MY_SESSION);
            verify(dao, never()).persist(any());
            // Renewed a second ago: nothing to write.
            verify(dao, never()).renewForSession(any(), any(), any(), any());
        }

        @Test
        @DisplayName("should ask to continue here when another window of this provider is writing one")
        void shouldAskToContinueHere_whenAnotherWindowOfThisProviderIsWritingOne() {
            CasemgmtNoteLock leftBehind = lock(3, 0, ME, "my-closed-session", 3_600_000L);
            CasemgmtNoteLock open = lock(4, 0, ME, "my-other-session", 1_000L);
            when(dao.findNewNoteLocks(7, ME)).thenReturn(List.of(leftBehind, open));

            CasemgmtNoteLock answer = acquire(0);

            assertThat(answer).isSameAs(open);
            assertThat(answer.isLockedBySameUser()).isTrue();
            assertThat(answer.getSessionId()).isEqualTo("my-other-session");
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should ask about the first open window when two other windows of this provider are writing one")
        void shouldAskAboutTheFirstOpenWindow_whenTwoOthersAreWritingOne() {
            CasemgmtNoteLock first = lock(4, 0, ME, "my-second-window", 1_000L);
            CasemgmtNoteLock second = lock(5, 0, ME, "my-third-window", 2_000L);
            when(dao.findNewNoteLocks(7, ME)).thenReturn(List.of(first, second));

            CasemgmtNoteLock answer = acquire(0);

            assertThat(answer).isSameAs(first);
            assertThat(answer.isLockedBySameUser()).isTrue();
            assertThat(answer.getSessionId()).isEqualTo("my-second-window");
            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should take over the oldest lock left behind instead of adding a row")
        void shouldTakeOverTheOldestLockLeftBehind_insteadOfAddingARow() {
            CasemgmtNoteLock oldest = lock(3, 0, ME, "my-closed-session", 3_600_000L);
            CasemgmtNoteLock undated = lock(4, 0, ME, "an-imported-session", null);
            when(dao.findNewNoteLocks(7, ME)).thenReturn(List.of(oldest, undated));
            when(dao.claimIdle(3L, 0L, new Date(NOW - TIMEOUT), new Date(NOW + TIMEOUT), ME, IP, MY_SESSION, new Date(NOW))).thenReturn(1);

            CasemgmtNoteLock answer = acquire(0);

            assertThat(answer).isSameAs(oldest);
            assertThat(answer.getSessionId()).isEqualTo(MY_SESSION);
            assertThat(answer.isLockedBySameUser()).isFalse();
            verify(dao, never()).persist(any());
        }
    }

    @Nested
    @DisplayName("renewal")
    class Renewal {

        @Test
        @DisplayName("should not write again within half a minute")
        void shouldNotWriteAgain_withinHalfAMinute() {
            CasemgmtNoteLock mine = lock(5, 42, ME, MY_SESSION, 29_999L);

            assertThat(NoteLockLease.renew(dao, mine, NOW)).isTrue();

            verify(dao, never()).renewForSession(any(), any(), any(), any());
            assertThat(mine.getLockAcquired()).isEqualTo(new Date(NOW - 29_999L));
        }

        @ParameterizedTest(name = "renewed {0} ms ago")
        @CsvSource(value = {"30000", "3600000", "NULL", "-5000"}, nullValues = "NULL")
        @DisplayName("should record the time when a renewal is due")
        void shouldRecordTheTime_whenARenewalIsDue(Long renewedMillisAgo) {
            CasemgmtNoteLock mine = lock(5, 42, ME, MY_SESSION, renewedMillisAgo);
            when(dao.renewForSession(5L, ME, MY_SESSION, new Date(NOW))).thenReturn(1);

            assertThat(NoteLockLease.renew(dao, mine, NOW)).isTrue();

            assertThat(mine.getLockAcquired()).isEqualTo(new Date(NOW));
        }

        @Test
        @DisplayName("should report the lock gone when it no longer belongs to this session")
        void shouldReportTheLockGone_whenItNoLongerBelongsToThisSession() {
            CasemgmtNoteLock mine = lock(5, 42, ME, MY_SESSION, 120_000L);
            when(dao.renewForSession(any(), any(), any(), any())).thenReturn(0);

            assertThat(NoteLockLease.renew(dao, mine, NOW)).isFalse();

            ArgumentCaptor<Date> at = ArgumentCaptor.forClass(Date.class);
            verify(dao).renewForSession(org.mockito.ArgumentMatchers.eq(5L), org.mockito.ArgumentMatchers.eq(ME),
                    org.mockito.ArgumentMatchers.eq(MY_SESSION), at.capture());
            assertThat(at.getValue()).isEqualTo(new Date(NOW));
            assertThat(mine.getLockAcquired()).isEqualTo(new Date(NOW - 120_000L));
        }
    }

    /**
     * Which answers say the request took the row for its editor (#6132): the classic editor's Cancel
     * gives back only such a row, never one the session or this provider already held.
     */
    @Nested
    @DisplayName("taken by this request")
    class TakenByThisRequest {

        @Test
        @DisplayName("should mark a lock it creates as taken")
        void shouldMarkTheLockTaken_whenItCreatesTheRow() {
            assertThat(acquire(42).isTakenByThisRequest()).isTrue();
        }

        @Test
        @DisplayName("should mark an idle lock it is handed as taken")
        void shouldMarkTheLockTaken_whenItIsHandedAnIdleRow() {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, OTHER, "their-session", TIMEOUT));
            when(dao.claimIdle(5L, 42L, new Date(NOW - TIMEOUT), new Date(NOW + TIMEOUT), ME, IP, MY_SESSION, new Date(NOW))).thenReturn(1);

            assertThat(acquire(42).isTakenByThisRequest()).isTrue();
        }

        @Test
        @DisplayName("should not mark a lock this session already held, another window's, or another provider's")
        void shouldNotMarkTheLockTaken_whenTheRowWasAlreadyHeld() {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, ME, MY_SESSION, 1_000L));
            assertThat(acquire(42).isTakenByThisRequest()).isFalse();

            when(dao.findByNoteDemo(7, 43L)).thenReturn(lock(6, 43, ME, "another-window", 1_000L));
            assertThat(acquire(43).isTakenByThisRequest()).isFalse();

            when(dao.findByNoteDemo(7, 44L)).thenReturn(lock(7, 44, OTHER, "their-session", 1_000L));
            assertThat(acquire(44).isTakenByThisRequest()).isFalse();
        }

        @Test
        @DisplayName("should not mark an idle lock taken when its holder renewed it first")
        void shouldNotMarkTheLockTaken_whenTheIdleHandOverLosesTheRace() {
            CasemgmtNoteLock idle = lock(5, 42, OTHER, "their-session", TIMEOUT);
            CasemgmtNoteLock renewed = lock(5, 42, OTHER, "their-session", 0L);
            when(dao.findByNoteDemo(7, 42L)).thenReturn(idle, renewed);
            when(dao.claimIdle(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

            CasemgmtNoteLock answer = acquire(42);

            assertThat(answer.isLocked()).isTrue();
            assertThat(answer.isTakenByThisRequest()).isFalse();
        }
    }

    @Nested
    @DisplayName("held by another (read only)")
    class HeldByAnother {

        @ParameterizedTest(name = "renewed {0} ms ago: held {1}")
        @CsvSource(value = {"0,true", "299999,true", "300000,false", "NULL,false", "-300001,false"}, nullValues = "NULL")
        @DisplayName("should count another provider's lock only while its lease is live")
        void shouldCountAnotherProvidersLock_onlyWhileItsLeaseIsLive(Long renewedMillisAgo, boolean held) {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, OTHER, "their-session", renewedMillisAgo));

            assertThat(NoteLockLease.heldByAnother(dao, 42L, 7, ME, NOW, TIMEOUT)).isEqualTo(held);

            verify(dao, never()).claimIdle(any(), any(), any(), any(), any(), any(), any(), any());
            verify(dao, never()).renewForSession(any(), any(), any(), any());
            verify(dao, never()).persist(any());
        }

        @Test
        @DisplayName("should not count this provider's own lock, a free note or a new note")
        void shouldNotCountTheLock_forOwnFreeOrNewNotes() {
            when(dao.findByNoteDemo(7, 42L)).thenReturn(lock(5, 42, ME, "another-window", 0L));

            assertThat(NoteLockLease.heldByAnother(dao, 42L, 7, ME, NOW, TIMEOUT)).isFalse();
            assertThat(NoteLockLease.heldByAnother(dao, 43L, 7, ME, NOW, TIMEOUT)).isFalse();
            assertThat(NoteLockLease.heldByAnother(dao, 0L, 7, ME, NOW, TIMEOUT)).isFalse();
            assertThat(NoteLockLease.heldByAnother(dao, null, 7, ME, NOW, TIMEOUT)).isFalse();
            verify(dao, never()).findByNoteDemo(7, 0L);
        }
    }
}
