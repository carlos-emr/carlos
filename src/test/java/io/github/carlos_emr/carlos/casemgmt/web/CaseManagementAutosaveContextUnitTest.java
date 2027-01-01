/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.security.NoteLockSessionHandoff;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Exercises the real autosave action's program binding and persistence-failure response.
 *
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementAutosaveContextUnitTest extends CarlosUnitTestBase {
    private CaseManagementEntryController action;
    private CaseManagementNoteLockController lockAction;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private CasemgmtNoteLockDao locks;
    private CasemgmtNoteLock submittedLock;
    private CaseManagementNote note;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        request.setParameter("programId", "22");
        request.setParameter("note_id", "501");
        request.setParameter("note", "Current unsaved text");
        ChartProgramContext.remember(request, "11");
        response = new MockHttpServletResponse();
        registerMock(PlatformTransactionManager.class, new RecordingTransactionManager());
        manager = mock(CaseManagementManager.class);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        locks = mock(CasemgmtNoteLockDao.class);
        submittedLock = new CasemgmtNoteLock();
        CasemgmtNoteLock lock = submittedLock;
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        lock.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", lock);
        when(locks.find(10L)).thenReturn(lock);
        when(manager.replaceTmpSaveWithOwnedLock(any(CasemgmtNoteLock.class), anyString(), any(), anyString()))
                .thenReturn(81);
        note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no("101");
        note.setProgram_no("11");
        note.setNote("Previous persisted text");
        action = newController(CaseManagementEntryController.class, manager, security, locks);
        lockAction = newController(CaseManagementNoteLockController.class, manager, security, locks);
        when(manager.getNote("501")).thenReturn(note);
        when(manager.filterNotes(user, "999998", java.util.List.of(note), "11")).thenReturn(java.util.List.of(note));
    }

    @Test
    void shouldReplaceOnlyCapturedProgramDraft_whenAnotherWindowAndRawParameterSelectAnotherProgram() {
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setSession(request.getSession());
        other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "22");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
        verify(manager).getNote("501");
        verify(manager).filterNotes(user, "999998", java.util.List.of(note), "11");
        verify(manager).hasAccessRight("note-read-only", "access", "999998", "101", "11");
        verifyNoMoreInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({"'41',41", "'',0", "invalid,0"})
    void shouldPassTheOpenedDraftAndReturnItsReplacement_whenAutosaving(String selection, int expected) {
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        request.setParameter("encounterDraftId", selection);
        when(manager.replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text", expected))
                .thenReturn(42);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isEqualTo("42");
        assertThat(form.selectedDraftId()).isEqualTo(42);
        form.setCaseNote(new CaseManagementNote());
        assertThat(form.selectedDraftId()).isNull();
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text", expected);
    }

    /** An editor opened by a plain link holds no lock until its note is changed. */
    @ParameterizedTest
    @CsvSource({"free,", "free,Earlier history", "taken,", "replaced,"})
    void shouldLockTheNoteAndStoreItsFirstHistory_whenEditingStartsInAnEditorOpenedByLink(String state, String history) {
        note.setUuid("note-uuid");
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setLockPending(true);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        request.getSession().removeAttribute("casemgmtNoteLock101");
        var stored = new CaseManagementNote();
        stored.setId(501L);
        stored.setNote("Previous persisted text");
        stored.setHistory(history);
        when(manager.getNote("501")).thenReturn(note, stored);
        var newest = new CaseManagementNote();
        newest.setId("replaced".equals(state) ? 502L : 501L);
        when(manager.getMostRecentNote("note-uuid")).thenReturn(newest);
        if ("taken".equals(state)) {
            var other = new CasemgmtNoteLock();
            other.setId(11L);
            other.setNoteId(501L);
            other.setDemographicNo(101);
            other.setProviderNo("888888");
            other.setSessionId("another-session");
            other.setLockAcquired(new java.util.Date());
            when(locks.findByNoteDemo(101, 501L)).thenReturn(other);
        }
        doAnswer(call -> {
            CasemgmtNoteLock taken = call.getArgument(0);
            taken.setId(12L);
            when(locks.find(12L)).thenReturn(taken);
            return null;
        }).when(locks).persist(any());

        action.autosave(request, response);

        boolean started = "free".equals(state);
        assertThat(response.getStatus()).isEqualTo(started ? 200 : 409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo(started ? null : "true");
        assertThat(form.isLockPending()).isEqualTo(!started);
        verify(locks, times(started ? 1 : 0)).persist(any());
        verify(manager, times(started ? 1 : 0)).replaceTmpSaveWithOwnedLock(any(), eq("11"), eq("501"), eq("Current unsaved text"));
        // The history is the stored text, never the text being typed.
        verify(manager, times(started && history == null ? 1 : 0)).saveNoteSimple(stored);
        verify(manager, times(started && history == null ? 1 : 0)).addNewNoteLink(501L);
        assertThat(stored.getHistory()).isEqualTo(started && history == null ? "Previous persisted text" : history);
        if (started) {
            assertThat(((CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock101")).getId()).isEqualTo(12L);
        }
    }

    /** The lock report of an open editor renews a lock; it never takes one. */
    @Test
    void shouldTakeNoLock_whenAnEditorOpenedByLinkOnlyReportsThatItIsOpen() {
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setLockPending(true);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        request.getSession().removeAttribute("casemgmtNoteLock101");
        request.setParameter("noteId", "501");

        lockAction.renewNoteLock(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(locks, never()).persist(any());
        assertThat(form.isLockPending()).isTrue();
    }

    /** The page names the newest draft it heard of; the server knows which one its editor stored last. */
    @Test
    void shouldReplaceTheDraftThePageNeverHeardOf_whenAnAutosaveAnswerWasLost() {
        when(manager.replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), anyInt()))
                .thenReturn(41, 42, 43, 51);

        autosave("", EDITOR);
        autosave("", EDITOR);
        autosave("41", EDITOR);
        autosave("", EDITOR + ".1");

        var replaced = org.mockito.ArgumentCaptor.forClass(Integer.class);
        verify(manager, times(4)).replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), replaced.capture());
        assertThat(replaced.getAllValues()).as("another editor of the window has its own draft").containsExactly(0, 41, 42, 0);
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isEqualTo("51");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "editor/1", "two"})
    void shouldRememberNoDraft_whenTheEditorIsNotNamedExactlyOnce(String editor) {
        when(manager.replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), anyInt())).thenReturn(41);
        for (int i = 0; i < 2; i++) {
            if ("two".equals(editor)) autosave("", EDITOR, EDITOR);
            else autosave("", editor);
        }

        verify(manager, times(2)).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text", 0);
    }

    /** A measurement group stores the draft inside its own transaction. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldFollowTheDraftOnlyOnceItIsCommitted_whenItIsStoredWithAMeasurementGroup(boolean committed) {
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        when(manager.replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), anyInt())).thenReturn(41, 42);
        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            autosave("", EDITOR);
            assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isNull();
            assertThat(form.selectedDraftId()).isNull();
            if (committed) org.springframework.transaction.support.TransactionSynchronizationUtils.triggerAfterCommit();
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isEqualTo(committed ? "41" : null);
        assertThat(form.selectedDraftId()).isEqualTo(committed ? 41 : null);

        autosave("", EDITOR);

        // The first autosave replaced no draft; the second replaces the first one's only if that draft exists.
        verify(manager, times(committed ? 1 : 0)).replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), eq(41));
        verify(manager, times(committed ? 1 : 2)).replaceTmpSaveWithOwnedLock(eq(submittedLock), eq("11"), eq("501"), anyString(), eq(0));
    }

    private static final String EDITOR = "6f0c7e1a-1111-4222-8333-000000000001";

    private void autosave(String draft, String... editors) {
        request.setParameter("encounterDraftId", draft);
        request.setParameter("encounterDraftEditor", editors);
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    /** An open editor reports about once a minute; only a window that is gone falls silent. */
    @Test
    void shouldCountTheEditorAsInUse_whenItReportsThatItIsStillOpen() {
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        org.springframework.test.util.ReflectionTestUtils.setField(form, "lastUsed", 1L);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        request.setParameter("noteId", "501");

        lockAction.renewNoteLock(request, response);

        assertThat((long) org.springframework.test.util.ReflectionTestUtils.getField(form, "lastUsed"))
                .isGreaterThan(System.currentTimeMillis() - 60_000);
    }

    @Test
    void shouldKeepAutosaveRetryable_whenTheLockLookupTemporarilyFails() {
        var cached = (CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock101");
        when(locks.find(10L)).thenThrow(new IllegalStateException("Synthetic lookup failure")).thenReturn(cached);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        assertThat(note.getNote()).isEqualTo("Previous persisted text");

        response.reset();
        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
    }

    @Test
    void shouldRetryThePendingLockHandoff_beforeDecidingTheLockIsLost() {
        String rotatedFrom = request.getSession().getId();
        request.changeSessionId();
        String current = request.getSession().getId();
        request.getSession().setAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE,
                new java.util.ArrayList<>(java.util.List.of(rotatedFrom)));
        when(locks.transferSessionOwnership(rotatedFrom, current))
                .thenThrow(new IllegalStateException("Synthetic transfer failure"))
                .thenReturn(java.util.List.of(10L));

        action.autosave(request, response);

        // Still pending: the lease is not known to be lost, so the editor keeps retrying.
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), any(), any(), any());

        response.reset();
        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(submittedLock.getSessionId()).isEqualTo(current);
        assertThat(request.getSession().getAttribute(NoteLockSessionHandoff.PENDING_ATTRIBUTE)).isNull();
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
    }

    @Test
    void shouldReportConfirmedLoss_whenTakeoverCommitsBeforeLockedDraftSave() {
        when(manager.replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text"))
                .thenReturn(null);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnAnUnmarkedConflict_whenToolbarRetargetsTheEditor(boolean duringLockedSave) {
        var form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        var replacement = new CaseManagementNote();
        replacement.setId(600L);
        replacement.setProgram_no("11");
        replacement.setNote("New editor text");

        if (duringLockedSave) {
            when(manager.replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text"))
                    .thenAnswer(invocation -> {
                        form.setCaseNote(replacement);
                        return null;
                    });
        } else {
            when(locks.find(10L)).thenAnswer(invocation -> {
                form.setCaseNote(replacement);
                return null;
            });
        }

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
        assertThat(replacement.getNote()).isEqualTo("New editor text");
    }

    /** A draft save proves the editor is open, so it keeps the lock from going idle (#3423). */
    @Test
    void shouldRenewTheLease_whenTheHolderSavesADraftAfterAQuietSpell() {
        java.util.Date quiet = new java.util.Date(System.currentTimeMillis() - 120_000L);
        submittedLock.setLockAcquired(quiet);
        String session = request.getSession().getId();
        when(locks.renewForSession(eq(10L), eq("999998"), eq(session), any(java.util.Date.class))).thenReturn(1);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(locks).renewForSession(eq(10L), eq("999998"), eq(session), any(java.util.Date.class));
        assertThat(submittedLock.getLockAcquired()).isAfter(quiet);
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
    }

    @Test
    void shouldNotWriteTheLeaseAgain_whenItWasRenewedMomentsAgo() {
        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(locks, never()).renewForSession(any(), any(), any(), any());
    }

    /** Another editor took the idle lock between this request's read of it and its renewal. */
    @Test
    void shouldReportTheLockLost_whenTheRenewalFindsItTakenOver() {
        submittedLock.setLockAcquired(new java.util.Date(System.currentTimeMillis() - 120_000L));
        when(locks.renewForSession(any(), any(), any(), any())).thenReturn(0);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), any(), any(), any());
    }

    /**
     * The classic chart sends no note id and has its patient's cached lock moved to this window.
     * A cached lock that was never stored has no row to move, and none is looked up by a null id.
     */
    @Test
    void shouldMoveNothing_whenTheClassicChartsCachedLockWasNeverStored() {
        when(security.hasPrivilege(user, "_demographic", "w", null)).thenReturn(true);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        submittedLock.setId(null);

        lockAction.updateNoteLock(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(submittedLock.getSessionId()).isEqualTo(request.getSession().getId());
        verifyNoInteractions(locks);
    }

    /**
     * The row was this provider's when it was read. Another provider, asking for the note after
     * its lease ran out, was handed it before the move was written: the move leaves it with them.
     */
    @Test
    void shouldRefuseTheMove_whenTheLockChangedHandsAfterItWasRead() {
        when(security.hasPrivilege(user, "_demographic", "w", null)).thenReturn(true);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        submittedLock.setSessionId("another-window");
        submittedLock.setIpAddress("192.0.2.9");
        java.util.Date acquired = submittedLock.getLockAcquired();
        when(locks.moveToSession(any(), any(), any(), any(), any(), any())).thenReturn(0);

        lockAction.updateNoteLock(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(locks).moveToSession(eq(10L), eq("999998"), eq("another-window"), eq(request.getRemoteAddr()),
                eq(request.getSession().getId()), any(java.util.Date.class));
        verify(locks, never()).merge(any());
        assertThat(submittedLock.getSessionId()).isEqualTo("another-window");
        assertThat(submittedLock.getIpAddress()).isEqualTo("192.0.2.9");
        assertThat(submittedLock.getLockAcquired()).isSameAs(acquired);
    }

    @Test
    void shouldMoveTheLockToThisWindow_whenItIsStillTheRowThatWasRead() {
        when(security.hasPrivilege(user, "_demographic", "w", null)).thenReturn(true);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        submittedLock.setSessionId("another-window");
        java.util.Date quiet = new java.util.Date(System.currentTimeMillis() - 120_000L);
        submittedLock.setLockAcquired(quiet);
        String session = request.getSession().getId();
        when(locks.moveToSession(eq(10L), eq("999998"), eq("another-window"), eq(request.getRemoteAddr()),
                eq(session), any(java.util.Date.class))).thenReturn(1);

        lockAction.updateNoteLock(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        // The row is written by the one conditional statement and never as a whole.
        verify(locks, never()).merge(any());
        assertThat(submittedLock.getSessionId()).isEqualTo(session);
        assertThat(submittedLock.getIpAddress()).isEqualTo(request.getRemoteAddr());
        assertThat(submittedLock.getLockAcquired()).isAfter(quiet);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(submittedLock);
    }

    /**
     * "Continue in this window" moves the lock (updateNoteLock) while the chart opens the note (edit) in a
     * second request. An edit that read the row just before the move can store its copy, still naming the
     * window the lock came from, just after the move stored its own. Whichever request stored its copy last,
     * the row is this window's: the draft is saved under it and a stale copy is replaced by the row.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSaveUnderTheMovedLock_whicheverRequestStoredItsCopyLast(boolean editStoredLast) {
        String session = request.getSession().getId();
        CasemgmtNoteLock row = lockCopy(session);
        CasemgmtNoteLock cachedCopy = lockCopy(editStoredLast ? "another-window" : session);
        request.getSession().setAttribute("casemgmtNoteLock101", cachedCopy);
        when(locks.find(10L)).thenReturn(row);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        verify(manager).replaceTmpSaveWithOwnedLock(row, "11", "501", "Current unsaved text");
        Object nowCached = request.getSession().getAttribute("casemgmtNoteLock101");
        if (editStoredLast) {
            assertThat(nowCached).isSameAs(row);
        } else {
            assertThat(nowCached).isSameAs(cachedCopy);
        }
        assertThat(((CasemgmtNoteLock) nowCached).getSessionId()).isEqualTo(session);
    }

    /** Until the move is written the row still names the other window: nothing is saved here and the copy stays. */
    @Test
    void shouldRefuseTheDraft_whenTheLockHasNotYetBeenMovedToThisWindow() {
        CasemgmtNoteLock row = lockCopy("another-window");
        CasemgmtNoteLock cachedCopy = lockCopy("another-window");
        request.getSession().setAttribute("casemgmtNoteLock101", cachedCopy);
        when(locks.find(10L)).thenReturn(row);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), any(), any(), any());
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(cachedCopy);
    }

    private CasemgmtNoteLock lockCopy(String sessionId) {
        CasemgmtNoteLock copy = new CasemgmtNoteLock();
        copy.setId(10L);
        copy.setNoteId(501L);
        copy.setDemographicNo(101);
        copy.setProviderNo("999998");
        copy.setSessionId(sessionId);
        copy.setLockAcquired(new java.util.Date());
        return copy;
    }

    @Test
    void shouldMarkConfirmedLockLoss_whenTheSelectedEditorsCachedLockNoLongerExists() {
        when(locks.find(10L)).thenReturn(null);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "true,true"})
    void shouldUseTheSelectedNoteLock_whenAnotherProgramOwnsThePatientCache(boolean selectedStillOwned,
                                                                            boolean takenOverAtRenewal) {
        var session = request.getSession();
        var selected = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock101");
        if (takenOverAtRenewal) {
            // The row still names this session when it is read, and is gone when its renewal runs.
            selected.setLockAcquired(new java.util.Date(System.currentTimeMillis() - 120_000L));
            when(locks.renewForSession(any(), any(), any(), any())).thenReturn(0);
        }
        var selectedForm = new CaseManagementEntryFormBean();
        selectedForm.setCaseNote(note);
        session.setAttribute(ChartProgramContext.formKey(request, "101"), selectedForm);
        var other = new MockHttpServletRequest();
        other.setSession(session);
        other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "22");
        CaseManagementNote otherNote = new CaseManagementNote();
        otherNote.setId(502L);
        otherNote.setDemographic_no("101");
        otherNote.setProgram_no("22");
        var otherForm = new CaseManagementEntryFormBean();
        otherForm.setCaseNote(otherNote);
        session.setAttribute(ChartProgramContext.formKey(other, "101"), otherForm);
        var otherLock = new CasemgmtNoteLock();
        otherLock.setId(11L);
        otherLock.setNoteId(502L);
        otherLock.setDemographicNo(101);
        otherLock.setProviderNo("999998");
        otherLock.setSessionId(session.getId());
        otherLock.setLockAcquired(new java.util.Date());
        session.setAttribute("casemgmtNoteLock101", otherLock);
        when(locks.find(11L)).thenReturn(selectedStillOwned ? null : otherLock);
        when(locks.findBySession(session.getId())).thenReturn(java.util.List.of(selectedStillOwned ? selected : otherLock));

        action.autosave(request, response);

        if (selectedStillOwned && !takenOverAtRenewal) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
            verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
        } else {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
            assertThat(note.getNote()).isEqualTo("Previous persisted text");
            verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), any(), any(), any());
        }
        verify(locks).findBySession(session.getId());
        verify(locks, never()).find(11L);
        assertThat(session.getAttribute("casemgmtNoteLock101")).isSameAs(otherLock);
    }

    @Test
    void shouldReportFailureWithoutChangingEditorModel_whenDraftReplacementFails() {
        doThrow(new IllegalStateException("database unavailable")).when(manager)
                .replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
    }

    @Test
    void shouldReplaceDraftWithEmptyText_whenClinicianClearsTheEditor() {
        request.setParameter("note", "");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "");
    }

    @Test
    void shouldRefuseMissingTextWithoutReadingLocks_whenAutosaveBodyIsIncomplete() {
        request.removeParameter("note");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(locks);
        verifyOnlyProgramAuthorization("11");
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
    }

    @Test
    void shouldRefuseAutosaveBeforeNoteOrLockAccess_whenTheCapturedProgramIsReadOnly() {
        when(manager.hasAccessRight("note-read-only", "access", "999998", "101", "11")).thenReturn(true);
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setSession(request.getSession());
        other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "22");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
        verifyNoInteractions(locks);
        verifyOnlyProgramAuthorization("11");
    }

    @Test
    void shouldKeepTheOtherProgramWritable_whenOneChartForTheSamePatientIsReadOnly() {
        when(manager.hasAccessRight("note-read-only", "access", "999998", "101", "11")).thenReturn(true);
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(note.getNote()).isEqualTo("Previous persisted text");

        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setSession(request.getSession());
        other.setParameter("demographicNo", "101");
        ChartProgramContext.remember(other, "22");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(other));
        request.setParameter("programId", "11");
        when(manager.filterNotes(user, "999998", java.util.List.of(note), "22")).thenReturn(java.util.List.of(note));
        response = new MockHttpServletResponse();

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(note.getProgram_no()).isEqualTo("11");
        verify(manager).hasAccessRight("note-read-only", "access", "999998", "101", "22");
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "22", "501", "Current unsaved text");
        verify(manager, never()).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
    }

    @Test
    void shouldRefuseDraftReplacement_whenReferencedNoteBelongsToAnotherPatient() {
        note.setDemographic_no("202");

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), anyString(), anyString(), anyString());
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
    }

    @Test
    void shouldRefuseDraftReplacement_whenCapturedProgramCannotReadReferencedNote() {
        when(manager.filterNotes(user, "999998", java.util.List.of(note), "11")).thenReturn(java.util.List.of());

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRefuseStaleEditorDraft_whenSelectedFormHasAdvancedToAnotherNote() {
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        CaseManagementNote current = new CaseManagementNote();
        current.setId(502L);
        current.setProgram_no("11");
        form.setCaseNote(current);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(manager, never()).replaceTmpSaveWithOwnedLock(any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRetainAuthorizedCrossProgramEditing_whenSelectedNoteIsVisibleInOriginatingChart() {
        note.setProgram_no("22");
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager).replaceTmpSaveWithOwnedLock(submittedLock, "11", "501", "Current unsaved text");
        assertThat(note.getProgram_no()).isEqualTo("22");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-note", "2147483648", "9999999999999999999999999"})
    void shouldRefuseMalformedReferenceWithoutReplacingDraft_whenNoteIdentifierIsInvalid(String reference) {
        request.setParameter("note_id", reference);

        action.autosave(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyOnlyProgramAuthorization("11");
        assertThat(note.getNote()).isEqualTo("Previous persisted text");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseAutosaveWithoutReadingLocks_whenRequestIsNotPost(String method) {
        request.setMethod(method);
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(locks, manager);
    }

    @Test
    void shouldRefuseAutosaveWithoutReadingLocks_whenPatientWriteAccessIsDenied() {
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(locks, manager);
    }

    @Test
    void shouldRefuseAutosaveWithoutReadingLocks_whenPatientAliasesConflict() {
        request.setParameter("demographic_no", "202");
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(locks, manager);
    }

    @Test
    void shouldRefuseAutosave_whenNoCapturedProgramExists() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        request.setParameter("programId", "22");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        action.autosave(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(locks, manager);
    }

    private void verifyOnlyProgramAuthorization(String program) {
        verify(manager).hasAccessRight("note-read-only", "access", "999998", "101", program);
        verifyNoMoreInteractions(manager);
    }
}
