/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * A draft whose note was revised after the draft was stored can no longer be saved: the save of an
 * older revision is refused. The chart must open on a note that can be saved, and still show the
 * typed text.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Chart opening with a draft of an older note revision")
class CaseManagementStaleDraftUnitTest extends CarlosUnitTestBase {
    private static final String PROVIDER = "999998";
    private static final String PATIENT = "101";
    private static final String PROGRAM = "11";
    private static final String DRAFT_TEXT = "FAKE assessment\nFAKE unsaved addendum";

    private MockHttpSession session;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private CarlosProperties properties;
    private CaseManagementTmpSave draft;
    private CaseManagementNote older;
    private CaseManagementNote newest;

    @BeforeEach
    void openAChartWithADraftOfAnOlderRevision() {
        manager = createAndRegisterMock(CaseManagementManager.class);
        locks = createAndRegisterMock(CasemgmtNoteLockDao.class);
        createAndRegisterMock(OscarAppointmentDao.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramDao.class);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class,
                new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        security = createAndRegisterMock(SecurityInfoManager.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        when(manager.isClientInProgramDomain(PROVIDER, PATIENT)).thenReturn(true);
        when(manager.filterNotes(eq(login), eq(PROVIDER), any(), eq(PROGRAM))).thenAnswer(call -> call.getArgument(2));

        session = new MockHttpSession();
        session.setAttribute("user", PROVIDER);
        session.setAttribute("userrole", "doctor");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(properties.isPropertyActive("encounter.empty_new_note")).thenReturn(true);

        request = new MockHttpServletRequest("POST", "/carlos/CaseManagementEntry");
        request.setContextPath("/carlos");
        request.setSession(session);
        request.setParameter("demographicNo", PATIENT);
        ChartProgramContext.remember(request, PROGRAM);
        EctSessionBean entry = new EctSessionBean();
        entry.demographicNo = PATIENT;
        entry.patientFirstName = "FAKE-First";
        entry.patientLastName = "FAKE-Last";
        entry.providerNo = PROVIDER;
        entry.curProviderNo = PROVIDER;
        entry.appointmentNo = "0";
        EncounterPatientContext.rememberEncounter(request, entry);
        response = new MockHttpServletResponse();

        older = note(501L, PROVIDER, true, "FAKE assessment");
        newest = note(502L, "888888", true, "FAKE assessment\nFAKE colleague's addition");
        draft = draftOf(42, 501, DRAFT_TEXT);
        when(manager.getTmpSave(PROVIDER, PATIENT, PROGRAM)).thenReturn(draft);
        when(manager.getNewerRevision(draft)).thenReturn(newest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "501"})
    void shouldOpenTheNewestRevisionAndShowTheDraftText_whenTheNoteWasRevisedSince(String requestedNote) throws Exception {
        if (!requestedNote.isEmpty()) request.setParameter("noteId", requestedNote);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isEqualTo(502L);
        assertThat(editor.getCaseNote_note()).isEqualTo("FAKE assessment\nFAKE colleague's addition");
        assertThat(request.getAttribute("noteId")).isEqualTo("502");
        assertThat(request.getAttribute("newNote")).isEqualTo("false");
        assertNothingRestored(editor);
        assertDraftShown();
        // The provider may still discard it, or come back for it: opening the chart keeps it.
        verify(manager, never()).discardTmpSave(any(), any(), any(), anyInt());
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"not permitted,true", "not permitted,false", "a colleague's unsigned note,true",
            "a colleague's unsigned note,false"})
    void shouldOpenTheUsualNoteAndShowTheDraftText_whenTheNewestRevisionMayNotBeEdited(
            String reason, boolean ownUnsignedNote) throws Exception {
        if ("not permitted".equals(reason)) {
            when(manager.filterNotes(login, PROVIDER, List.of(newest), PROGRAM)).thenReturn(List.of());
        } else {
            newest.setSigned(false);
        }
        CaseManagementNote unsigned = note(777L, PROVIDER, false, "FAKE unsigned visit note");
        if (ownUnsignedNote) when(manager.getLastSaved(PROGRAM, PATIENT, PROVIDER)).thenReturn(unsigned);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(editor.getCaseNote().getId()).isEqualTo(ownUnsignedNote ? 777L : null);
        assertThat(request.getAttribute("noteId")).isEqualTo(ownUnsignedNote ? "777" : "0");
        assertNothingRestored(editor);
        assertDraftShown();
    }

    @Test
    void shouldOpenANewNoteAndShowTheDraftText_whenTheNewestRevisionIsBeingEditedElsewhere() throws Exception {
        CasemgmtNoteLock otherLock = new CasemgmtNoteLock();
        otherLock.setId(55L);
        otherLock.setNoteId(502L);
        otherLock.setProviderNo("888888");
        otherLock.setSessionId("another-session");
        otherLock.setLockAcquired(new Date());
        when(locks.findByNoteDemo(101, 502L)).thenReturn(otherLock);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isNull();
        assertThat(request.getAttribute("noteId")).isEqualTo("0");
        assertNothingRestored(editor);
        assertDraftShown();
    }

    /** A filter reload and New Note ask for a new note, which otherwise clears the provider's drafts. */
    @Test
    void shouldKeepAndShowTheDraftText_whenTheChartReloadsOnANewNote() throws Exception {
        request.setParameter("note_edit", "new");

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isNull();
        assertNothingRestored(editor);
        assertDraftShown();
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @Test
    void shouldKeepTheRequestedNoteAndShowTheDraftText_whenAnotherNoteIsOpened() throws Exception {
        request.setParameter("noteId", "777");
        CaseManagementNote otherVisit = note(777L, PROVIDER, true, "FAKE other visit");
        when(manager.getNote("777")).thenReturn(otherVisit);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isEqualTo(777L);
        assertNothingRestored(editor);
        assertDraftShown();
    }

    /** Such a draft is never announced, so nobody could discard it, and it would choose the note at every visit. */
    @ParameterizedTest
    @ValueSource(strings = {"FAKE assessment\r\nFAKE colleague's addition\r\n", "  \r\n"})
    void shouldRemoveTheDraftAndOpenTheUsualNote_whenNothingInItIsUnsaved(String text) throws Exception {
        draft.setNote(text);
        storedDrafts(draft);
        CaseManagementNote unsigned = note(777L, PROVIDER, false, "FAKE unsigned visit note");
        when(manager.getLastSaved(PROGRAM, PATIENT, PROVIDER)).thenReturn(unsigned);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isEqualTo(777L);
        assertThat(request.getAttribute("noteId")).isEqualTo("777");
        assertNothingRestored(editor);
        assertNoDraftShown();
        verify(manager).discardTmpSave(PROVIDER, PATIENT, PROGRAM, 42);
    }

    @Test
    void shouldRestoreTheNextDraft_whenDraftsWithNothingUnsavedAreRankedBeforeIt() throws Exception {
        draft.setNote("  ");
        CaseManagementTmpSave repeated = draftOf(41, 501, "FAKE assessment\nFAKE colleague's addition");
        CaseManagementTmpSave unsavedVisit = draftOf(40, 0, "FAKE unsaved visit");
        when(manager.getNewerRevision(repeated)).thenReturn(newest);
        storedDrafts(draft, repeated, unsavedVisit);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote_note()).isEqualTo("FAKE unsaved visit");
        assertThat(editor.isRestoredDraftPending()).isTrue();
        assertThat(request.getAttribute("encounterDraftId")).isEqualTo(40);
        assertNoDraftShown();
        verify(manager, never()).discardTmpSave(PROVIDER, PATIENT, PROGRAM, 40);
    }

    @Test
    void shouldKeepAndShowTheDraftText_whenTheNewestRevisionWithTheSameTextMayNotBeRead() throws Exception {
        when(manager.filterNotes(login, PROVIDER, List.of(newest), PROGRAM)).thenReturn(List.of());
        draft.setNote(newest.getNote());
        storedDrafts(draft);

        openChart();

        assertThat(request.getAttribute("outdatedDraftId")).isEqualTo(42);
        assertThat(request.getAttribute("outdatedDraftText")).isEqualTo(newest.getNote());
        verify(manager, never()).discardTmpSave(any(), any(), any(), anyInt());
    }

    @Test
    void shouldOpenTheUsualNote_whenTheDraftWithNothingUnsavedCannotBeRemoved() throws Exception {
        draft.setNote("");

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isNull();
        assertNothingRestored(editor);
        assertNoDraftShown();
        verify(manager, times(1)).discardTmpSave(PROVIDER, PATIENT, PROGRAM, 42);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes", "record", "domain"})
    void shouldNeitherShowTheTextNorOpenTheNote_whenTheChartMayNoLongerBeRead(String refused) throws Exception {
        switch (refused) {
            case "record" -> when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
            case "domain" -> when(manager.isClientInProgramDomain(PROVIDER, PATIENT)).thenReturn(false);
            default -> when(security.hasPrivilege(login, refused, "r", PATIENT)).thenReturn(false);
        }

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isNull();
        assertNothingRestored(editor);
        assertNoDraftShown();
    }

    @Test
    void shouldRestoreTheDraftInTheEditor_whenItsNoteIsStillTheNewestRevision() throws Exception {
        when(manager.getNewerRevision(draft)).thenReturn(null);

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isEqualTo(501L);
        assertThat(editor.getCaseNote_note()).isEqualTo(DRAFT_TEXT);
        assertThat(editor.isRestoredDraftPending()).isTrue();
        assertThat(request.getAttribute("encounterDraftId")).isEqualTo(42);
        assertNoDraftShown();
    }

    /** "New Note" of the classic chart: the page cannot show a draft beside the note, so the draft itself is opened. */
    @ParameterizedTest
    @ValueSource(ints = {0, 501})
    void shouldOpenTheWaitingDraft_whenTheClassicChartAsksForANewNote(int noteOfTheDraft) throws Exception {
        draft.setNoteId(noteOfTheDraft);
        when(manager.getNewerRevision(draft)).thenReturn(null);
        request.setParameter("note_edit", "new");
        request.setParameter("resumeDraft", "true");

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote_note()).isEqualTo(DRAFT_TEXT);
        assertThat(editor.getCaseNote().getId()).isEqualTo(noteOfTheDraft == 0 ? null : 501L);
        assertThat(editor.isRestoredDraftPending()).isTrue();
        assertThat(request.getAttribute("encounterDraftId")).isEqualTo(42);
        verify(manager, never()).deleteTmpSave(any(), any(), any());
        verify(manager, never()).discardTmpSave(any(), any(), any(), anyInt());
    }

    @Test
    void shouldOpenANewNote_whenNoDraftWaitsForTheClassicChart() throws Exception {
        when(manager.getTmpSave(PROVIDER, PATIENT, PROGRAM)).thenReturn(null);
        CaseManagementNote unsigned = note(777L, PROVIDER, false, "FAKE unsigned visit note");
        when(manager.getLastSaved(PROGRAM, PATIENT, PROVIDER)).thenReturn(unsigned);
        request.setParameter("note_edit", "new");
        request.setParameter("resumeDraft", "true");

        CaseManagementEntryFormBean editor = openChart();

        assertThat(editor.getCaseNote().getId()).isNull();
        assertThat(editor.getCaseNote_note()).isEmpty();
        assertThat(request.getAttribute("newNote")).isEqualTo("true");
        assertNothingRestored(editor);
    }

    private void assertNothingRestored(CaseManagementEntryFormBean editor) {
        assertThat(editor.isRestoredDraftPending()).isFalse();
        assertThat(editor.selectedDraftId()).isNull();
        assertThat(request.getAttribute("encounterDraftId")).isNull();
        assertThat(response.getHeader("X-Carlos-Encounter-Draft-Id")).isNull();
    }

    private void assertDraftShown() {
        assertThat(request.getAttribute("outdatedDraftId")).isEqualTo(42);
        assertThat(request.getAttribute("outdatedDraftText")).isEqualTo(DRAFT_TEXT);
    }

    private void assertNoDraftShown() {
        assertThat(request.getAttribute("outdatedDraftId")).isNull();
        assertThat(request.getAttribute("outdatedDraftText")).isNull();
    }

    private static CaseManagementTmpSave draftOf(int id, int noteId, String text) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setId(id);
        draft.setProviderNo(PROVIDER);
        draft.setDemographicNo(101);
        draft.setProgramId(11);
        draft.setNoteId(noteId);
        draft.setNote(text);
        return draft;
    }

    /** The provider's drafts in the order the chart ranks them; one that is discarded is gone. */
    private void storedDrafts(CaseManagementTmpSave... ranked) {
        List<CaseManagementTmpSave> stored = new ArrayList<>(List.of(ranked));
        when(manager.getTmpSave(PROVIDER, PATIENT, PROGRAM))
                .thenAnswer(call -> stored.isEmpty() ? null : stored.get(0));
        doAnswer(call -> stored.removeIf(row -> row.getId().equals(call.getArgument(3))))
                .when(manager).discardTmpSave(eq(PROVIDER), eq(PATIENT), eq(PROGRAM), anyInt());
    }

    private CaseManagementEntryFormBean openChart() throws Exception {
        // The issue list of the page has tests of its own; the note and its text are not built there.
        when(manager.getDemoName(anyString())).thenReturn("FAKE-Last, FAKE-First");
        when(manager.getDemoAge(anyString())).thenReturn("40");
        when(manager.getDemoDOB(anyString())).thenReturn("1986-01-01");
        CaseManagementEntryController action = newController(CaseManagementEntryController.class, manager, locks, security,
                mock(CaseManagementIssueListLoader.class));
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action.edit(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }
        return (CaseManagementEntryFormBean) session.getAttribute(ChartProgramContext.formKey(request, PATIENT));
    }

    private CaseManagementNote note(long id, String provider, boolean signed, String text) {
        CaseManagementNote note = new CaseManagementNote();
        note.setId(id);
        note.setUuid("0b4c6f6e-7f1d-4c58-9a0e-2f1f5f2a9d11");
        note.setDemographic_no(PATIENT);
        note.setProviderNo(provider);
        note.setProgram_no(PROGRAM);
        note.setSigned(signed);
        note.setNote(text);
        note.setHistory(text);
        when(manager.getNote(String.valueOf(id))).thenReturn(note);
        return note;
    }
}
