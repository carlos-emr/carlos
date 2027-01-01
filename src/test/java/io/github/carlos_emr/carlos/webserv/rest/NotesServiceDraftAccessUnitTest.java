/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import jakarta.servlet.http.HttpServletRequest;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Draft REST requests authorize their patient and never dereference another chart's note.
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("security")
class NotesServiceDraftAccessUnitTest extends CarlosUnitTestBase {
    private io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO noteRows;
    private static final ObjectMapper JSON = new ObjectMapper();
    private NotesService service;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private CaseManagementNote original;

    @BeforeEach
    void prepare() {
        registerMock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("userrole", "doctor");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        login.setSession(request.getSession());
        service = new NotesService() {
            @Override protected LoggedInInfo getLoggedInInfo() { return login; }
            @Override protected java.util.Locale getLocale() { return java.util.Locale.CANADA; }
            @Override protected HttpServletRequest getHttpServletRequest() { return request; }
        };
        manager = mock(CaseManagementManager.class);
        var patients = mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        when(patients.lockForMerge(101)).thenReturn(true);
        injectDependency(service, "demographicDao", patients);
        noteRows = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.class);
        injectDependency(service, "caseManagementNoteDao", noteRows);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), eq("101"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        injectDependency(service, "caseManagementMgr", manager);
        injectDependency(service, "securityInfoManager", security);
        injectDependency(service, "programMgr", mock(ProgramManager.class));
        original = new CaseManagementNote();
        original.setId(501L);
        original.setDemographic_no("101");
        original.setProgram_no("22");
        original.setUuid("revision-501");
        original.setRevision("3");
        original.setNote("Previously saved text");
        when(manager.getNote("501")).thenReturn(original);
        when(noteRows.getMostRecentNoteForUpdate("revision-501")).thenReturn(original);
        when(security.hasPrivilege(login, "_eChart", "r", (String) null)).thenReturn(true);
        when(manager.filterNotes(login, "999998", java.util.List.of(original), "0"))
                .thenReturn(java.util.List.of(original));
    }

    private NoteTo1 draft(Integer reference, String text) {
        NoteTo1 note = new NoteTo1();
        note.setNoteId(reference);
        note.setNote(text);
        return note;
    }

    private void refused(Runnable request, int status) {
        RestHttpException error = catchThrowableOfType(request::run, RestHttpException.class);
        assertThat(error).isNotNull();
        assertThat(error.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Updated text"})
    void shouldPersistExactDraftIncludingEmptyText_whenPatientWriteAndReferenceAccessAllowIt(String text) {
        if (text == null) {
            refused(() -> service.tmpSaveNote(101, draft(null, null)), 400);
            verifyNoInteractions(manager);
            return;
        }
        NoteTo1 submitted = draft(null, text);
        assertThat(service.tmpSaveNote(101, submitted)).isSameAs(submitted);
        verify(manager).replaceTmpSave("999998", "101", "0", "0", text);
    }

    @Test
    void shouldRetainSelectedCrossProgramNote_whenItIsVisibleInTheCurrentProgram() {
        service.tmpSaveNote(101, draft(501, "Cross-program edit"));
        verify(manager).replaceTmpSave("999998", "101", "0", "501", "Cross-program edit");
        assertThat(original.getProgram_no()).isEqualTo("22");
        assertThat(original.getNote()).isEqualTo("Previously saved text");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes", "record"})
    void shouldRefuseDraftReadAndWriteBeforeLoadingClinicalRows_whenPatientAccessIsDenied(String boundary) {
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        else when(security.hasPrivilege(eq(login), eq(boundary), anyString(), eq("101"))).thenReturn(false);
        refused(() -> service.tmpSaveNote(101, draft(501, "Rejected text")), 403);
        refused(() -> service.getCurrentNote(101, JSON.createObjectNode()), 403);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "hidden", "missing"})
    void shouldPreserveExistingDraft_whenReferenceCannotBeUsedByThePatient(String boundary) {
        if ("foreign".equals(boundary)) original.setDemographic_no("202");
        if ("hidden".equals(boundary)) when(manager.filterNotes(login, "999998", java.util.List.of(original), "0"))
                .thenReturn(java.util.List.of());
        if ("missing".equals(boundary)) when(manager.getNote("501")).thenReturn(null);
        refused(() -> service.tmpSaveNote(101, draft(501, "Rejected text")), "missing".equals(boundary) ? 409 : 403);
        verify(manager, never()).replaceTmpSave(anyString(), anyString(), anyString(), anyString(), anyString());
        assertThat(original.getNote()).isEqualTo("Previously saved text");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes", "record"})
    void shouldRefuseClinicalListAndBothSaves_beforeReadingOrWritingClinicalRows(String boundary) {
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        else when(security.hasPrivilege(eq(login), eq(boundary), anyString(), eq("101"))).thenReturn(false);

        refused(() -> service.getNotesWithFilter(101, 20, 0, JSON.createObjectNode()), 403);
        assertThatThrownBy(() -> service.saveNote(101, JSON.createObjectNode().put("note", "Test note")))
                .isInstanceOfSatisfying(RestHttpException.class, error -> assertThat(error.getStatus()).isEqualTo(403));
        assertThatThrownBy(() -> service.saveIssueNote(101, issueNote(501)))
                .isInstanceOfSatisfying(RestHttpException.class, error -> assertThat(error.getStatus()).isEqualTo(403));
        verifyNoInteractions(manager, noteRows);
    }

    @Test
    void shouldRefuseHiddenIssueAndExtensionLookups_beforeAccessingTheirContents() {
        when(manager.filterNotes(login, "999998", java.util.List.of(original), "0")).thenReturn(java.util.List.of());
        refused(() -> service.getIssueNote(501), 403);
        refused(() -> service.getGroupNoteExt(501L), 403);
        verify(manager, never()).getExtByNote(anyLong());
    }

    @Test
    void shouldRefuseHiddenMostRecentUnsignedNote_whenOpeningTheCurrentNote() {
        when(manager.getLastSaved("0", "101", "999998")).thenReturn(original);
        when(manager.filterNotes(login, "999998", java.util.List.of(original), "0")).thenReturn(java.util.List.of());
        refused(() -> service.getCurrentNote(101, JSON.createObjectNode()), 403);
        verify(manager, never()).getEditors(any(CaseManagementNote.class));
    }

    @Test
    void shouldRefuseBothSaves_whenTheSelectedRevisionIsHidden() {
        when(manager.filterNotes(login, "999998", java.util.List.of(original), "0")).thenReturn(java.util.List.of());
        var request = JSON.createObjectNode().put("noteId", 501).put("note", "Rejected text");

        assertThatThrownBy(() -> service.saveNote(101, request))
                .isInstanceOfSatisfying(RestHttpException.class, error -> assertThat(error.getStatus()).isEqualTo(403));
        assertThatThrownBy(() -> service.saveIssueNote(101, issueNote(501)))
                .isInstanceOfSatisfying(RestHttpException.class, error -> assertThat(error.getStatus()).isEqualTo(403));
        verify(manager, never()).getCPP(anyString());
        verify(manager, never()).saveCaseIssue(any());
        verifyNoInteractions(noteRows);
    }

    @Test
    void shouldRefuseUuidOnlyRevision_whenTheStoredOwnerIsDifferent() {
        original.setDemographic_no("202");
        var request = JSON.createObjectNode().put("uuid", "revision-501").put("note", "Rejected text");
        assertThatThrownBy(() -> service.saveNote(101, request))
                .isInstanceOfSatisfying(RestHttpException.class, error -> assertThat(error.getStatus()).isEqualTo(403));
        verifyNoInteractions(manager);
    }

    @Test
    void shouldPassTheAuthorizedRevisionToTheSaver_whenTheClientSendsOnlyItsUuid() throws Exception {
        when(manager.saveCaseManagementNote(eq(login), any(), anyList(), any(), anyString(), anyBoolean(),
                any(), any(), anyString(), anyString(), anyString(), isNull(), eq("0"))).thenAnswer(call -> {
            CaseManagementNote saved = call.getArgument(1);
            assertThat(saved.getId()).isEqualTo(501L);
            assertThat(saved.getProgram_no()).isEqualTo("22");
            assertThat(saved.getUuid()).isEqualTo("revision-501");
            assertThat(saved.getDemographic_no()).isEqualTo("101");
            saved.setId(502L);
            return saved;
        });
        var request = JSON.createObjectNode().put("uuid", "revision-501").put("note", "Authorized update");

        assertThat(service.saveNote(101, request).getNoteId()).isEqualTo(502);
    }

    @Test
    void shouldReturnConflictBeforeWriting_whenTheClientRevisionIsStale() {
        var request = JSON.createObjectNode().put("uuid", "revision-501").put("revision", "2").put("note", "Stale update");
        assertThatThrownBy(() -> service.saveNote(101, request)).isInstanceOfSatisfying(RestHttpException.class,
                error -> assertThat(error.getStatus()).isEqualTo(409));
        verify(manager, never()).getCPP(anyString());
    }

    @Test
    void shouldReturnConflictBeforeWriting_whenMariaDbReportsAStaleSnapshot() {
        var concurrentUpdate = new java.sql.SQLException("Record changed since last read", "HY000", 1020);
        when(noteRows.getMostRecentNoteForUpdate("revision-501"))
                .thenThrow(new org.hibernate.exception.GenericJDBCException("Locking read failed", concurrentUpdate));
        var request = JSON.createObjectNode().put("noteId", 501).put("note", "Stale update");

        assertThatThrownBy(() -> service.saveNote(101, request)).isInstanceOfSatisfying(RestHttpException.class,
                error -> assertThat(error.getStatus()).isEqualTo(409));
        verify(manager, never()).getCPP(anyString());
    }

    @Test
    void shouldRefuseAllNoteSaves_whenTheChartProgramGrantsReadOnlyAccess() {
        when(manager.hasAccessRight("note-read-only", "access", "999998", "101", "0")).thenReturn(true);
        refused(() -> service.tmpSaveNote(101, draft(501, "Unsaved note text")), 403);
        var request = JSON.createObjectNode().put("noteId", 501).put("note", "Unsaved note text");
        assertThatThrownBy(() -> service.saveNote(101, request)).isInstanceOfSatisfying(RestHttpException.class,
                error -> assertThat(error.getStatus()).isEqualTo(403));
        assertThatThrownBy(() -> service.saveIssueNote(101, issueNote(501))).isInstanceOfSatisfying(RestHttpException.class,
                error -> assertThat(error.getStatus()).isEqualTo(403));
        verify(manager, never()).getCPP(anyString());
        verify(manager, never()).replaceTmpSave(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldSaveAnAuthorizedIssueRevisionAndEachSubmittedExtension() throws Exception {
        var summary = summaryIssue();
        when(manager.getIssueByIssueCode("101", "MedHistory")).thenReturn(summary);
        var programService = mock(ProgramManager.class);
        registerMock(ProgramManager.class, programService);
        registerMock(io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager.class,
                mock(io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager.class));
        var issueNotes = mock(io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao.class, issueNotes);
        injectDependency(service, "caseManagementIssueNotesDao", issueNotes);

        var envelope = issueNote(501);
        envelope.getGroupNoteExt().setTreatment("Follow-up");
        envelope.getGroupNoteExt().setProblemStatus("Stable");
        when(manager.saveNote(any(), any(), eq("999998"), anyString(), isNull(), isNull())).thenAnswer(call -> {
            CaseManagementNote revision = call.getArgument(1);
            assertThat(revision.getUuid()).isEqualTo("revision-501");
            assertThat(revision.getProgram_no()).isEqualTo("22");
            assertThat(revision.getRevision()).isEqualTo("4");
            assertThat(revision.getId()).isNull();
            revision.setId(502L);
            return "";
        });

        assertThat(service.saveIssueNote(101, envelope).getStatusCode().value()).isEqualTo(200);
        var fields = ArgumentCaptor.forClass(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt.class);
        verify(manager, times(2)).saveNoteExt(fields.capture());
        assertThat(fields.getAllValues())
                .extracting(io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt::getValue)
                .containsExactly("Follow-up", "Stable");
        assertThat(fields.getAllValues()).allSatisfy(field -> assertThat(field.getNoteId()).isEqualTo(502L));
    }

    /** The chart editor stores the first day of a typed year or month, and the precision beside it. */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "2020-03-15, '', 2020-03-15",
            "2022-07-08, null, 2022-07-08",
            "2021-06-01, YYYY-MM, 2021-06",
            "2020-01-01, YYYY, 2020",
            "null, '', ''"})
    void shouldReturnEachDateAsItWasEntered_byBothExtensionLookups(String stored, String precision, String expected) {
        var rows = new java.util.ArrayList<CaseManagementNoteExt>();
        for (String key : java.util.List.of("Start Date", "Resolution Date", "Procedure Date")) {
            var row = new CaseManagementNoteExt();
            row.setKeyVal(key);
            row.setValue(precision);
            if (stored != null) row.setDateValue(stored);
            rows.add(row);
        }
        when(manager.getExtByNote(501L)).thenReturn(rows);
        var noteLinks = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO.class);
        registerMock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO.class, noteLinks);
        injectDependency(service, "caseManagementNoteLinkDao", noteLinks);

        NoteExtTo1 extensions = service.getGroupNoteExt(501L);
        NoteExtTo1 item = service.getIssueNote(501).getGroupNoteExt();

        assertThat(new String[] {extensions.getStartDate(), extensions.getResolutionDate(),
                extensions.getProcedureDate()}).as("getGroupNoteExt").containsOnly(expected);
        assertThat(new String[] {item.getStartDate(), item.getResolutionDate(), item.getProcedureDate()})
                .as("getIssueNote").containsOnly(expected);
    }

    /** A client that reads an item and saves it again must not turn a month into its first day. */
    @Test
    void shouldReturnTheSamePartialDates_afterSavingThem() throws Exception {
        var summary = summaryIssue();
        when(manager.getIssueByIssueCode("101", "MedHistory")).thenReturn(summary);
        registerMock(ProgramManager.class, mock(ProgramManager.class));
        registerMock(io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager.class,
                mock(io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager.class));
        var issueNotes = mock(io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao.class, issueNotes);
        injectDependency(service, "caseManagementIssueNotesDao", issueNotes);
        when(manager.saveNote(any(), any(), eq("999998"), anyString(), isNull(), isNull())).thenAnswer(call -> {
            call.getArgument(1, CaseManagementNote.class).setId(502L);
            return "";
        });
        var envelope = issueNote(501);
        envelope.getGroupNoteExt().setStartDate("2021-06");
        envelope.getGroupNoteExt().setResolutionDate("2022");
        envelope.getGroupNoteExt().setProcedureDate("2022-07-08");

        assertThat(service.saveIssueNote(101, envelope).getStatusCode().value()).isEqualTo(200);

        var rows = ArgumentCaptor.forClass(CaseManagementNoteExt.class);
        verify(manager, times(3)).saveNoteExt(rows.capture());
        assertThat(rows.getAllValues()).extracting(CaseManagementNoteExt::getDateValueStr)
                .containsExactly("2021-06-01", "2022-01-01", "2022-07-08");
        when(manager.getExtByNote(501L)).thenReturn(rows.getAllValues());
        NoteExtTo1 answer = service.getGroupNoteExt(501L);
        assertThat(answer.getStartDate()).isEqualTo("2021-06");
        assertThat(answer.getResolutionDate()).isEqualTo("2022");
        assertThat(answer.getProcedureDate()).isEqualTo("2022-07-08");
    }

    @Test
    void shouldRefuseIssueSave_whenItWouldRepositionAnInvisibleNote() {
        summaryIssue();
        var visible = new CaseManagementNote();
        visible.setId(502L);
        visible.setDemographic_no("101");
        visible.setPosition(1);
        var hidden = new CaseManagementNote();
        hidden.setId(503L);
        hidden.setDemographic_no("101");
        hidden.setProgram_no("33");
        hidden.setPosition(2);
        var peers = java.util.List.of(visible, hidden);
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(peers);
        when(manager.filterNotes(login, "999998", peers, "0")).thenReturn(java.util.List.of(visible));

        var submitted = issueNote(501);
        assertThatThrownBy(() -> service.saveIssueNote(101, submitted))
                .isInstanceOfSatisfying(RestHttpException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(403));
        verify(manager).filterNotes(login, "999998", peers, "0");
        assertThat(visible.getPosition()).isEqualTo(1);
        assertThat(hidden.getPosition()).isEqualTo(2);
        verify(manager, never()).getCPP(anyString());
        verify(manager, never()).updateNote(any());
        verify(manager, never()).saveCaseIssue(any());
    }

    @Test
    void shouldRefuseIssueSave_whenAShiftedPeerBelongsToAnotherPatient() {
        summaryIssue();
        var peer = new CaseManagementNote();
        peer.setId(504L);
        peer.setDemographic_no("202");
        peer.setPosition(1);
        var peers = java.util.List.of(peer);
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(peers);
        var submitted = issueNote(501);
        assertThatThrownBy(() -> service.saveIssueNote(101, submitted))
                .isInstanceOfSatisfying(RestHttpException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(403));
        verify(manager, never()).filterNotes(login, "999998", peers, "0");
        verify(manager, never()).updateNote(any());
    }

    private io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue summaryIssue() {
        var issue = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        issue.setId(17L);
        issue.setCode("MedHistory");
        when(manager.getIssueInfoByCode("MedHistory")).thenReturn(issue);
        var summary = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue();
        summary.setId(18L);
        summary.setIssue(issue);
        return summary;
    }

    private static io.github.carlos_emr.carlos.webserv.rest.to.model.NoteIssueTo1 issueNote(int id) {
        var envelope = new io.github.carlos_emr.carlos.webserv.rest.to.model.NoteIssueTo1();
        envelope.getEncounterNote().setNoteId(id);
        envelope.getEncounterNote().setNote("Test issue note");
        envelope.getEncounterNote().setSummaryCode("medhx");
        envelope.getEncounterNote().setPosition(1);
        return envelope;
    }

    @Test
    void shouldRefuseForeignDraftRestoration_beforeChangingTheReferencedNote() {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setNoteId(501);
        draft.setNote("Foreign replacement");
        original.setDemographic_no("202");
        when(manager.restoreTmpSave("999998", "101", "0")).thenReturn(draft);

        refused(() -> service.getCurrentNote(101, JSON.createObjectNode()), 403);

        assertThat(original.getNote()).isEqualTo("Previously saved text");
        verify(manager, never()).getEditors(any(CaseManagementNote.class));
        verify(manager, never()).saveNoteSimple(any());
    }

    @Test
    void shouldRecoverOrphanedDraftAsANewPatientNote_withoutReusingItsMissingReference() {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setNoteId(999);
        draft.setNote("Preserved orphan draft");
        when(manager.restoreTmpSave("999998", "101", "0")).thenReturn(draft);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            service.getCurrentNote(101, JSON.createObjectNode());
            assertThat(displays.constructed()).hasSize(1);
        }
        ArgumentCaptor<CaseManagementNote> recovered = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).getEditors(recovered.capture());
        assertThat(recovered.getValue().getId()).isNull();
        assertThat(recovered.getValue().getDemographic_no()).isEqualTo("101");
        assertThat(recovered.getValue().getNote()).isEqualTo("Preserved orphan draft");
    }

    @Test
    void shouldRestoreAuthorizedCrossProgramDraftIntoACopy_withoutChangingTheStoredNote() {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setNoteId(501);
        draft.setNote("Authorized draft text");
        when(manager.restoreTmpSave("999998", "101", "0")).thenReturn(draft);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            service.getCurrentNote(101, JSON.createObjectNode());
            assertThat(displays.constructed()).hasSize(1);
        }
        ArgumentCaptor<CaseManagementNote> restored = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).getEditors(restored.capture());
        assertThat(restored.getValue()).isNotSameAs(original);
        assertThat(restored.getValue().getId()).isEqualTo(501L);
        assertThat(restored.getValue().getProgram_no()).isEqualTo("22");
        assertThat(restored.getValue().getNote()).isEqualTo("Authorized draft text");
        assertThat(original.getNote()).isEqualTo("Previously saved text");
        verify(manager, never()).saveNoteSimple(any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0,false", "501,false", "502,false", "501,true"})
    void shouldRestoreOnlyMatchingDraftText_whenTheReaderSelectsAnExplicitClinicNote(int reference, boolean force) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setNoteId(reference);
        draft.setNote("Unsaved text");
        when(manager.restoreTmpSave("999998", "101", "0")).thenReturn(draft);
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            service.getCurrentNote(101, JSON.createObjectNode().put("noteId", 501).put("forceNote", force));
            assertThat(displays.constructed()).hasSize(1);
        }
        ArgumentCaptor<CaseManagementNote> displayed = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).getEditors(displayed.capture());
        assertThat(displayed.getValue().getId()).isEqualTo(501L);
        assertThat(displayed.getValue().getNote()).isEqualTo(!force && reference == 501 ? "Unsaved text" : "Previously saved text");
        assertThat(original.getNote()).isEqualTo("Previously saved text");
        verify(manager, never()).getNote("502");
        verify(manager, never()).saveNoteSimple(any());
    }

    @Test
    void shouldInitializeOnlyTheEditorCopy_whenAnAuthorizedReadFindsEmptyStoredHistory() {
        try (var displays = mockConstruction(NoteDisplayLocal.class)) {
            service.getCurrentNote(101, JSON.createObjectNode().put("noteId", 501));
            assertThat(displays.constructed()).hasSize(1);
        }
        ArgumentCaptor<CaseManagementNote> displayed = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).getEditors(displayed.capture());
        assertThat(displayed.getValue()).isNotSameAs(original);
        assertThat(displayed.getValue().getHistory()).isEqualTo("Previously saved text");
        assertThat(original.getHistory()).isNull();
        verify(manager, never()).saveNoteSimple(any());
    }

    @Test
    void shouldRefuseExplicitForeignNote_beforeInitializingItsHistory() {
        CaseManagementTmpSave sibling = new CaseManagementTmpSave();
        sibling.setNoteId(0);
        sibling.setNote("Other window");
        when(manager.restoreTmpSave("999998", "101", "0")).thenReturn(sibling);
        original.setDemographic_no("202");
        refused(() -> service.getCurrentNote(101, JSON.createObjectNode().put("noteId", 501)), 403);
        assertThat(original.getHistory()).isNull();
        verify(manager, never()).saveNoteSimple(any());
    }

    @Test
    void shouldRefuseIncompleteRequestsWithoutLoadingDrafts_whenBodyIsMissing() {
        refused(() -> service.tmpSaveNote(101, null), 400);
        refused(() -> service.getCurrentNote(101, null), 400);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldReturnFailureWithoutAcknowledgingDraft_whenReplacementFails() {
        doThrow(new IllegalStateException("database unavailable")).when(manager)
                .replaceTmpSave("999998", "101", "0", "0", "New draft");
        refused(() -> service.tmpSaveNote(101, draft(null, "New draft")), 500);
    }

    @Test
    void shouldKeepTheOriginalEditor_whenSecondProviderSubmitsTheOwnersId() {
        String key = original.getUuid();
        when(noteRows.getMostRecentNote(key)).thenReturn(original);
        var provider = login.getLoggedInProvider();
        when(manager.filterNotes(login, "999997", java.util.List.of(original), "0"))
                .thenReturn(java.util.List.of(original));
        try {
            assertThat(service.setEditingNoteFlag(key, "other").getError()).isNull();
            assertThat(service.setEditingNoteFlag(key, null).getError()).isNull();
            provider.setProviderNo("999997");
            assertThat(service.setEditingNoteFlag(key, "999998").getError()).isNotNull();
            service.removeEditingNoteFlag(key, "999998");
            assertThat(service.checkEditNoteNew(key, "999998").getError()).isNotNull();
            provider.setProviderNo("999998");
            assertThat(service.checkEditNoteNew(key, "other").getError()).isNull();
            service.removeEditingNoteFlag(key, "other");
            provider.setProviderNo("999997");
            assertThat(service.setEditingNoteFlag(key, null).getError()).isNull();
        } finally {
            service.removeEditingNoteFlag(key, null);
            provider.setProviderNo("999998");
            service.removeEditingNoteFlag(key, null);
        }
    }

    @Test
    void shouldRequireStoredChartAccess_beforeTouchingAnyEditingFlag() {
        String key = original.getUuid();
        when(noteRows.getMostRecentNote(key)).thenReturn(original);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        refused(() -> service.setEditingNoteFlag(key, "999998"), 403);
        refused(() -> service.removeEditingNoteFlag(key, null), 403);
        refused(() -> service.checkEditNoteNew(key, null), 403);
        refused(() -> service.setEditingNoteFlag("", "999998"), 400);
        refused(() -> service.setEditingNoteFlag("unknown", "999998"), 404);
    }

    @Test
    void shouldExpireAnAbandonedFlag_afterSixMinutes() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var editors = NotesService.editorCache(clock::get);
        editors.put("revision", "999998");
        clock.set(java.time.Duration.ofMinutes(5).toNanos());
        assertThat(editors.getIfPresent("revision")).isEqualTo("999998");
        clock.set(java.time.Duration.ofMinutes(6).toNanos());
        assertThat(editors.getIfPresent("revision")).isNull();
    }

    @Test
    void shouldPreserveEveryLiveFlag_whenAtCapacity() {
        var clock = new java.util.concurrent.atomic.AtomicLong();
        var editors = NotesService.editorCache(clock::get);
        for (int i = 0; i < 10_000; i++) {
            editors.put("note" + i, "999998");
        }
        assertThat(NotesService.acquireEditor(editors, "new", "999997")).isFalse();
        assertThat(NotesService.acquireEditor(editors, "note0", "999997")).isFalse();
        assertThat(NotesService.acquireEditor(editors, "note0", "999998")).isTrue();
        clock.set(java.time.Duration.ofMinutes(7).toNanos());
        assertThat(NotesService.acquireEditor(editors, "new", "999997")).isTrue();
    }
}
