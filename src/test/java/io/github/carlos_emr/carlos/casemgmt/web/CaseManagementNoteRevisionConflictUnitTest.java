/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.hibernate.exception.SnapshotIsolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.web.context.WebApplicationContext;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Set;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Regression coverage for rejected note saves and draft recovery.
 *
 * @since 2026-10-14
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementNoteRevisionConflictUnitTest extends CarlosUnitTestBase {
    private CaseManagementEntryController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CasemgmtNoteLock lock;
    private CaseManagementEntryFormBean form;
    private CaseManagementNote note;
    private SecurityInfoManager security;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
        request.setParameter("demographicNo", "101");
        request.setParameter("nId", "501");
        request.setParameter("noteId", "501");
        request.setParameter("noteTxt", "Unsaved draft");
        request.setParameter("numIssues", "0");
        request.getSession().setAttribute("userrole", "doctor");
        io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.remember(request, "7");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_eChart", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(user, "_casemgmt.notes", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        when(manager.filterNotes(any(), any(), anyCollection(), any())).thenAnswer(call ->
                new ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        locks = mock(CasemgmtNoteLockDao.class);
        OwnedNoteLockSaves.runWhileHeld(manager, locks);
        lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        lock.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", lock);
        when(locks.find(10L)).thenReturn(lock);
        note = new CaseManagementNote();
        note.setId(501L);
        note.setUuid(UUID.randomUUID().toString());
        note.setDemographic_no("101");
        note.setProgram_no("7");
        note.setAppointmentNo(42);
        note.setNote("Original");
        note.setHistory("Original");
        when(manager.getNote("501")).thenReturn(note);
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setIssueCheckList(new ArrayList<>());
        request.getSession().setAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, "101"), form);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(AdmissionManager.class);
        action = spy(newController(CaseManagementEntryController.class, manager, security, locks));
        doReturn("Unsaved draft").when(action).getCaseNote_note();
    }

    private RuntimeException snapshotConflict() {
        return new JpaSystemException(new SnapshotIsolationException("snapshot conflict",
                new SQLException("record changed", "HY000", 1020), "select 1"));
    }

    private void assertDraftRetained() {
        assertDraftRetained("Unsaved draft");
    }

    private void assertDraftRetained(String expectedSessionText) {
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(form.getCaseNote().getId()).isEqualTo(501L);
        assertThat(form.getCaseNote().getNote()).isEqualTo(expectedSessionText);
        assertThat(request.getSession().getAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.formKey(request, "101"))).isSameAs(form);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(lock);
        assertThat(lock.getNoteId()).isEqualTo(501L);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(manager, never()).deleteTmpSave(any(), any(), any());
        verify(manager, never()).getEditors(any(CaseManagementNote.class));
    }

    @ParameterizedTest
    @CsvSource({"full,41,41", "compact,41,41", "full,'',0", "compact,'',0"})
    void shouldPassTheOpenedDraftToTheRevisionSave_whenTheEditorPostsItsSelection(
            String editor, String selection, int expected) throws Exception {
        request.setParameter("encounterDraftId", selection);
        var revision = note.copyForRevision();
        revision.setId(600L);
        if ("full".equals(editor)) {
            when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                    any(), any(), any(), any(), any(), any(), eq("7"), isNull(), eq(expected))).thenReturn(revision);
            assertThat(action.save(request, response)).isEqualTo("view");
        } else {
            when(manager.saveCompactNoteRevision(any(), any(), anyList(), eq("7"), eq(expected)))
                    .thenReturn(new CaseManagementManager.CompactSaveResult(revision, List.of()));
            assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");
        }
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseToStageTheSave_whenTheEditorNoteIsMissingOrForAnotherPatient(boolean missing) throws Exception {
        note.setDemographic_no("202");
        if (missing) form.setCaseNote(null);

        action.save(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(note.getNote()).isEqualTo("Original");
        verify(manager, never()).saveWithOwnedNoteLock(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldIsolateTheFullSave_whenAnRxPasteAdvancesTheEditorDuringPersistence(boolean conflict) throws Exception {
        var pasted = note.copyForRevision();
        pasted.setId(601L);
        pasted.setNote("Prescription pasted");
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote submitted = call.getArgument(1);
            assertThat(Thread.holdsLock(form)).isFalse();
            assertThat(submitted).isNotSameAs(note);
            assertThat(submitted.getId()).isEqualTo(501L);
            assertThat(submitted.getNote()).contains("Unsaved draft");
            assertThat(form.getCaseNote_note()).isEqualTo("Original");
            form.advanceIfSelected(note, null, pasted);
            if (conflict) throw snapshotConflict();
            submitted.setId(600L);
            return submitted;
        });

        assertThat(action.save(request, response)).isEqualTo(conflict ? "windowCloseError" : "view");

        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(form.getCaseNote()).isSameAs(pasted);
        assertThat(form.getCaseNote_note()).isEqualTo("Prescription pasted");
    }

    @Test
    void shouldPreserveUnknownEncounterDate_whenExistingImportedNoteIsSavedWithBlankDate() throws Exception {
        note.setObservation_date(null);
        action.setObservation_date("");
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote draft = call.getArgument(1);
            assertThat(draft.getObservation_date()).isNull();
            CaseManagementNote saved = draft.copyForRevision();
            saved.setId(600L);
            return saved;
        });

        assertThat(action.save(request, response)).isEqualTo("view");
        assertThat(form.getCaseNote().getObservation_date()).isNull();
        assertThat(NoteObservationDate.format(form.getCaseNote().getObservation_date())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSaveAnUnsignedDraft_whenSwitchingAwayFromASignedNote(boolean includeIssues) throws Exception {
        note.setSigned(true);
        note.setSigning_provider_no("999997");
        note.setIncludeissue(includeIssues);
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote draft = call.getArgument(1);
            assertThat(draft.isSigned()).isFalse();
            assertThat(draft.getSigning_provider_no()).isEmpty();
            assertThat(draft.isIncludeissue()).isEqualTo(includeIssues);
            draft.setId(600L);
            return new CaseManagementManager.CompactSaveResult(draft, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");
        assertThat(note.isSigned()).isTrue();
        assertThat(note.getSigning_provider_no()).isEqualTo("999997");
    }

    @Test
    void shouldPreserveUnknownEncounterDate_whenCompactImportedNoteIsSavedWithBlankDate() throws Exception {
        note.setObservation_date(null);
        request.setParameter("obsDate", "");
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote draft = call.getArgument(1);
            assertThat(draft.getObservation_date()).isNull();
            CaseManagementNote saved = draft.copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");
        assertThat(form.getCaseNote().getObservation_date()).isNull();
    }

    @Test
    void shouldPreserveUnknownEncounterDate_whenExistingImportedCppNoteIsRevised() throws Exception {
        prepareCppSave();
        note.setObservation_date(null);
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenThrow(snapshotConflict());

        assertThat(action.issueNoteSave(request, response)).isNull();

        ArgumentCaptor<CaseManagementNote> submitted = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveCppNoteRevision(submitted.capture(), any(), any(), any(), any());
        assertThat(submitted.getValue().getObservation_date()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "501, 99, 101, 42",
            "501,  0, 101, 42",
            "0,   99, 101, 99",
            "0,   99, 102,  0"
    })
    void shouldUseTheChartVisitOnlyForNewNotesOfTheSamePatient_whenSavingCppNotes(
            String noteId, String chartVisit, int appointmentPatient, int expectedVisit) throws Exception {
        prepareCppSave();
        request.setParameter("noteId", noteId);
        request.setParameter("appointmentNo", chartVisit);
        request.setParameter("forward", "none");
        OscarAppointmentDao appointments = createAndRegisterMock(OscarAppointmentDao.class);
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(appointmentPatient);
        when(appointments.find(99)).thenReturn(appointment);
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote draft = call.getArgument(0);
            CaseManagementNote saved = draft.copyForRevision();
            saved.setId(600L);
            return new CaseManagementNoteSaveResult(saved, "Committed chart text");
        });

        assertThat(action.issueNoteSave(request, response)).isNull();

        ArgumentCaptor<CaseManagementNote> submitted = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveCppNoteRevision(submitted.capture(), any(), any(), any(), any());
        assertThat(submitted.getValue().getAppointmentNo()).isEqualTo(expectedVisit);
        assertThat(note.getAppointmentNo()).isEqualTo(42);
    }

    @Test
    void shouldAuditTheCompactSaveWithoutTheNoteText_whenAjaxSaveSucceeds() throws Exception {
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, LogConst.CON_CME_NOTE, "600",
                request.getRemoteAddr(), "101", "uuid=" + note.getUuid() + "; signed=false; issues=0"));
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString(),
                anyString(), org.mockito.ArgumentMatchers.argThat((String data) -> data.contains("Unsaved draft")
                        || data.contains("Original"))), never());
    }

    /**
     * A "continue in this window" move and the edit that opens the note run as separate requests, so the
     * cached copy can still name the window the lock was moved from. The row is this session's: the CPP
     * save and the compact save both go ahead, and the copy is replaced by the row.
     */
    @ParameterizedTest
    @ValueSource(strings = {"compact", "cpp"})
    void shouldSave_whenTheCachedLockStillNamesTheWindowItWasMovedFrom(String save) throws Exception {
        CasemgmtNoteLock stale = new CasemgmtNoteLock();
        stale.setId(10L);
        stale.setNoteId(501L);
        stale.setDemographicNo(101);
        stale.setProviderNo("999998");
        stale.setSessionId("another-window");
        stale.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", stale);
        if ("cpp".equals(save)) {
            prepareCppSave();
            request.setParameter("forward", "none");
            CaseManagementNote saved = note.copyForRevision();
            saved.setId(600L);
            when(manager.saveCppNoteRevision(any(), any(), any(), any(), any()))
                    .thenReturn(new CaseManagementNoteSaveResult(saved, "Committed chart text"));

            assertThat(action.issueNoteSave(request, response)).isNull();

            verify(manager).saveCppNoteRevision(any(), any(), any(), any(), any());
        } else {
            when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
                CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
                saved.setId(600L);
                return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
            });

            assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");

            assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(lock);
    }

    /**
     * The stale copy is replaced only while it is still the cached one. When a newer editor in this session
     * stores its own copy while the save reads the row, that copy is kept: the save goes ahead under the row,
     * but does not put the row back in place of the newer editor's lock.
     */
    @Test
    void shouldKeepNewerEditorsCachedLock_whenItReplacesTheStaleCopyDuringTheSave() throws Exception {
        CasemgmtNoteLock stale = new CasemgmtNoteLock();
        stale.setId(10L);
        stale.setNoteId(501L);
        stale.setDemographicNo(101);
        stale.setProviderNo("999998");
        stale.setSessionId("another-window");
        stale.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", stale);
        CasemgmtNoteLock newer = new CasemgmtNoteLock();
        newer.setId(11L);
        newer.setNoteId(502L);
        newer.setDemographicNo(101);
        newer.setProviderNo("999998");
        newer.setSessionId(request.getSession().getId());
        newer.setLockAcquired(new java.util.Date());
        when(locks.find(10L)).thenAnswer(call -> {
            request.getSession().setAttribute("casemgmtNoteLock101", newer);
            return lock;
        });
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
        verify(manager).saveCompactNoteRevision(any(), any(), anyList(), any());
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(newer);
    }

    @Test
    void shouldKeepDraftAndLock_whenAjaxSaveHasWrappedSnapshotConflict() throws Exception {
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenThrow(snapshotConflict());
        assertThat(action.ajaxsave(request, response)).isNull();
        assertDraftRetained("Original");
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
    }

    @Test
    void shouldReportALostLockAndKeepTheEditor_whenTheCompactSaveLosesItsLockInsideTheSaveTransaction() throws Exception {
        // doThrow: re-stubbing with when() would first run the pass-through answer from prepare().
        doThrow(new io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException())
                .when(manager).saveWithOwnedNoteLock(any(), any(), any());

        assertThat(action.ajaxsave(request, response)).isNull();

        assertDraftRetained("Original");
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit"})
    void shouldReportALostLockAndKeepTheTypedText_whenTheFullSaveLosesItsLockInsideTheSaveTransaction(String operation) throws Exception {
        String rawDraft = "  Typed while the lock was handed to another editor\n";
        request.setParameter("caseNote_note", rawDraft);
        // doThrow: re-stubbing with when() would first run the pass-through answer from prepare().
        doThrow(new io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException())
                .when(manager).saveWithOwnedNoteLock(any(), any(), any());

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("windowCloseError");

        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(request.getAttribute("noteRevisionConflict")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertDraftRetained();
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).removeForSession(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "sign", "verify", "toBill"})
    void shouldReturnRecoveryViewWithRawDraft_whenFullFormSaveHasWrappedSnapshotConflict(String operation) throws Exception {
        String rawDraft = "  </textarea><script>window.draftExecuted=true</script>&literal\r\nSecond line\n  ";
        String processedDraft = "Unsaved draft\n[[Added signature before conflict]]";
        request.setParameter("caseNote_note", rawDraft);
        if (!"save".equals(operation)) request.setParameter(operation, "toBill".equals(operation) ? "true" : "on");
        doAnswer(call -> {
            CaseManagementNote submitted = call.getArgument(1);
            submitted.setNote(processedDraft);
            throw snapshotConflict();
        }).when(manager).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("windowCloseError");
        assertThat(request.getAttribute("noteRevisionConflict")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertDraftRetained(processedDraft);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCaptureGetterDraftBeforeSaving_whenRawRequestParameterIsAbsent(boolean exit) throws Exception {
        String rawDraft = "  Original untrimmed draft\n  ";
        doReturn(rawDraft, "Unsaved draft").when(action).getCaseNote_note();
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenThrow(snapshotConflict());
        assertThat(exit ? action.saveAndExit(request, response) : action.save(request, response)).isEqualTo("windowCloseError");
        assertThat(request.getAttribute("noteRevisionConflict")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertDraftRetained();
    }

    @Test
    void shouldKeepTheEditor_whenFullFormSaveHasNoText() throws Exception {
        doReturn("   ").when(action).getCaseNote_note();

        assertThat(action.save(request, response)).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("noteRevisionConflict")).isNull();
        assertThat(request.getAttribute("unsavedNoteText")).isNull();
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(lock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "issueList_ajax"})
    void shouldKeepSuccessResult_whenFullFormSaveSucceeds(String chain) throws Exception {
        request.setParameter("chain", chain);
        CaseManagementNote saved = note.copyForRevision();
        saved.setId(600L);
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenReturn(saved);

        assertThat(action.save(request, response)).isEqualTo(chain.isEmpty() ? "view" : chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote()).isSameAs(saved);
        assertThat(lock.getNoteId()).isEqualTo(600L);
        assertThat(request.getAttribute("noteRevisionConflict")).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldClearOnlyOriginatingChartDraft_whenSavingAnExplicitCrossProgramNote(boolean legacy) throws Exception {
        // This chart's context is program7. It explicitly edits a visible note belonging
        // to program8, while another window still holds program8's independent draft.
        prepareOriginatingChart(legacy);
        note.setProgram_no("8");
        CaseManagementNote saved = note.copyForRevision();
        saved.setId(600L);
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenReturn(saved);

        assertThat(action.save(request, response)).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(saved.getProgram_no()).isEqualTo("8");
        verify(manager).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), eq("7"));
        // The manager owns revision persistence and draft cleanup in one transaction.
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"compact,false", "compact,true", "cancel,false", "cancel,true"})
    void shouldKeepTheOtherWindowDraft_whenUsingCompactSaveOrCancel(String route, boolean legacy) throws Exception {
        prepareOriginatingChart(legacy);
        note.setProgram_no("8");
        Map<String, String> drafts = new java.util.HashMap<>(Map.of(
                "7", "Originating draft", "8", "Independent other program draft"));
        doAnswer(call -> drafts.remove((String) call.getArgument(2))).when(manager)
                .deleteTmpSave(eq("999998"), eq("101"), anyString());
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            drafts.remove((String) call.getArgument(3));
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        if ("compact".equals(route)) {
            assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");
            assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        } else {
            action.setDemographicNo("101");
            assertThat(action.cancel(request, response)).isEqualTo("windowClose");
            verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(drafts).containsExactlyEntriesOf(Map.of("8", "Independent other program draft"));
        if ("cancel".equals(route)) verify(manager).deleteTmpSave("999998", "101", "7");
        else {
            assertThat(form.getCaseNote().getProgram_no()).isEqualTo("8");
            verify(manager).saveCompactNoteRevision(any(), any(), anyList(), eq("7"));
            verify(manager, never()).deleteTmpSave(any(), any(), any());
        }
        verify(manager, never()).deleteTmpSave("999998", "101", "8");
    }

    private void prepareOriginatingChart(boolean legacy) {
        if (legacy) {
            request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
            request.getSession().setAttribute(ChartProgramContext.formKey(request, "101"), form);
        } else {
            request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
            MockHttpServletRequest otherWindow = new MockHttpServletRequest();
            otherWindow.setSession(request.getSession());
            otherWindow.setParameter("demographicNo", "101");
            ChartProgramContext.remember(otherWindow, "8");
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "invalid", "-1", "0bad", "9223372036854775808"})
    void shouldRefuseMalformedCompactReference_beforeLoadingOrMutatingTheSelectedNote(String raw) throws Exception {
        if (raw == null) request.removeParameter("nId");
        else request.setParameter("nId", raw);
        assertThat(action.ajaxsave(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).getNote(anyString());
        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(form.getCaseNote()).isSameAs(note);
    }

    @ParameterizedTest
    @ValueSource(strings = {"502", "01"})
    void shouldRefuseCompactSave_whenTheRequestDoesNotNameTheSelectedEditor(String raw) throws Exception {
        request.setParameter("nId", raw);
        assertThat(action.ajaxsave(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        verify(manager, never()).getNote(anyString());
        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        assertThat(note.getNote()).isEqualTo("Original");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "foreign", "hidden", "program-changed"})
    void shouldRefuseCompactSave_beforeMutatingAnUnavailableSelectedRevision(String boundary) throws Exception {
        CaseManagementNote stored = note.copyForRevision();
        stored.setId(note.getId());
        if ("foreign".equals(boundary)) stored.setDemographic_no("202");
        if ("program-changed".equals(boundary)) stored.setProgram_no("8");
        when(manager.getNote("501")).thenReturn("missing".equals(boundary) ? null : stored);
        if ("hidden".equals(boundary)) when(manager.filterNotes(any(), any(), anyCollection(), any())).thenReturn(List.of());

        assertThat(action.ajaxsave(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(switch (boundary) {
            case "missing", "foreign" -> 404;
            case "hidden" -> 403;
            default -> 409;
        });
        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(stored.getNote()).isEqualTo("Original");
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "01", "0.1"})
    void shouldAcceptCanonicalNewEditorIds_withoutTreatingThemAsExistingNotes(String raw) throws Exception {
        note.setId(null);
        lock.setNoteId(0L);
        request.setParameter("nId", raw);
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");

        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        assertThat(form.getCaseNote().getProgram_no()).isEqualTo("7");
        assertThat(form.getCaseNote().getNote()).isEqualTo("Unsaved draft");
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(form.getCaseNote().getObservation_date()).isNotNull();
        verify(manager, never()).getNote(anyString());
        verify(manager).saveCompactNoteRevision(any(), any(), anyList(), eq("7"));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldUseTheAuthorizedProgramForNewCompactNotes_whenTheEditorIsLegacyOrCaptured(
            boolean captured, boolean readOnly) throws Exception {
        if (!captured) {
            request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
            request.getSession().removeAttribute(ChartProgramContext.class.getName() + ".101");
        }
        String formKey = ChartProgramContext.formKey(request, "101");
        CaseManagementNote editor = new CaseManagementNote();
        editor.setDemographic_no("101");
        editor.setNote("Unsaved compact text");
        lock.setNoteId(0L);
        form.setCaseNote(editor);
        request.getSession().setAttribute(formKey, form);
        request.setParameter("nId", "0");
        request.setParameter("programId", "22");
        request.setParameter("providerNo", "another-provider");
        EctProgramManager programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans("999998", null)).thenReturn(List.of(
                new LabelValueBean("Authenticated default", "11"), new LabelValueBean("Other program", "22")));
        when(programs.getDefaultProgramId("999998")).thenReturn(11);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        String expectedProgram = captured ? "7" : "0";
        when(manager.hasAccessRight("note-read-only", "access", "999998", "101", expectedProgram)).thenReturn(readOnly);
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call -> {
            CaseManagementNote submitted = call.getArgument(1);
            assertThat(submitted.getId()).isNull();
            assertThat(submitted.getProgram_no()).isEqualTo(expectedProgram);
            assertThat(call.<String>getArgument(3)).isEqualTo(expectedProgram);
            CaseManagementNote saved = submitted.copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, call.getArgument(2));
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo(readOnly ? "none" : "issueList_ajax");

        assertThat(response.getStatus()).isEqualTo(readOnly ? 403 : 200);
        assertThat(ChartProgramContext.formKey(request, "101")).isEqualTo(formKey);
        assertThat(request.getSession().getAttribute(formKey)).isSameAs(form);
        if (!captured) assertThat(ChartProgramContext.resolve(request)).isNull();
        else verifyNoInteractions(programs);
        if (readOnly) {
            assertThat(form.getCaseNote()).isSameAs(editor);
            assertThat(editor.getNote()).isEqualTo("Unsaved compact text");
            verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
            verifyNoInteractions(locks);
        } else {
            assertThat(form.getCaseNote().getId()).isEqualTo(600L);
            assertThat(form.getCaseNote().getProgram_no()).isEqualTo(expectedProgram);
            verify(manager).saveCompactNoteRevision(any(), any(), anyList(), eq(expectedProgram));
        }
    }

    @Test
    void shouldReturnWindowCloseError_whenSaveAndExitHasLostItsSessionLock() throws Exception {
        when(locks.find(10L)).thenReturn(null);
        assertThat(action.saveAndExit(request, response)).isEqualTo("windowCloseError");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("noteRevisionConflict")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo("Unsaved draft");
        verify(manager, times(2)).hasAccessRight("note-read-only", "access", "999998", "101", "7");
        verify(manager, atLeastOnce()).isClientInProgramDomain("999998", "101");
        verifyNoMoreInteractions(manager);
    }

    @Test
    void shouldPropagateOtherDatabaseFailures_insteadOfReportingARevisionConflict() {
        RuntimeException failure = new DataIntegrityViolationException("invalid row");
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenThrow(failure);
        assertThatThrownBy(() -> action.ajaxsave(request, response)).isSameAs(failure);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"true, 101", "false, 101", "false, 102"})
    void shouldSignOnlyMatchingAppointmentAfterRevisionSucceeds_whenJsonSignAndExitIsRequested(
            boolean conflict, int appointmentDemographic) throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("noteId", "501");
        request.setParameter("value", "Signed draft");
        request.setParameter("appointment_no", "42");
        request.setParameter("sign", "true");
        request.setParameter("signAndExit", "true");
        note.setRevision("1");
        createAndRegisterMock(ProgramProviderDAO.class);
        createAndRegisterMock(ProviderDefaultProgramDao.class);
        createAndRegisterMock(ProgramAccessDAO.class);
        createAndRegisterMock(SecroleDao.class);
        createAndRegisterMock(RoleProgramAccessDAO.class);
        createAndRegisterMock(AdmissionDao.class);
        OscarAppointmentDao appointments = createAndRegisterMock(OscarAppointmentDao.class);
        AppointmentArchiveDao archives = createAndRegisterMock(AppointmentArchiveDao.class);
        Appointment appointment = new Appointment();
        appointment.setStatus("t");
        appointment.setDemographicNo(appointmentDemographic);
        when(appointments.find(42)).thenReturn(appointment);
        doAnswer(call -> {
            Appointment archived = call.getArgument(0);
            assertThat(archived.getStatus()).isEqualTo("t");
            return null;
        }).when(archives).archiveAppointment(appointment);
        if (conflict) {
            when(manager.saveNoteRevision(any(), any(), any(), any(), any(), any())).thenThrow(snapshotConflict());
        } else {
            when(manager.saveNoteRevision(any(), any(), any(), any(), any(), any()))
                    .thenReturn(new CaseManagementNoteSaveResult(note, ""));
        }

        assertThat(action.issueNoteSaveJson(request, response)).isNull();
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(note.isSigned()).isFalse();
        if (conflict) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(appointment.getStatus()).isEqualTo("t");
            verifyNoInteractions(appointments, archives);
        } else if (appointmentDemographic == 101) {
            assertThat(response.getStatus()).isEqualTo(200);
            var order = inOrder(manager, appointments, archives);
            order.verify(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
            order.verify(appointments).find(42);
            order.verify(archives).archiveAppointment(appointment);
            order.verify(appointments).merge(appointment);
            assertThat(appointment.getStatus()).isEqualTo("tS");
        } else {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(appointment.getStatus()).isEqualTo("t");
            verify(appointments).find(42);
            verify(appointments, never()).merge(any());
            verifyNoInteractions(archives);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveNewJsonIssuesUnpersisted_whenRevisionSaveFails(boolean conflict) throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("noteId", "0");
        request.setParameter("value", "New JSON note");
        request.setParameter("issue_id", "73");
        request.setParameter("appointment_no", "42");
        request.setParameter("sign", "true");
        request.setParameter("signAndExit", "true");
        createAndRegisterMock(ProgramProviderDAO.class);
        createAndRegisterMock(ProviderDefaultProgramDao.class);
        createAndRegisterMock(ProgramAccessDAO.class);
        createAndRegisterMock(SecroleDao.class);
        createAndRegisterMock(RoleProgramAccessDAO.class);
        createAndRegisterMock(AdmissionDao.class);
        OscarAppointmentDao appointments = createAndRegisterMock(OscarAppointmentDao.class);
        AppointmentArchiveDao archives = createAndRegisterMock(AppointmentArchiveDao.class);
        Issue issue = new Issue();
        issue.setId(73L);
        issue.setCode("SocHistory");
        issue.setRole("doctor");
        when(manager.getIssue("73")).thenReturn(issue);
        RuntimeException failure = conflict ? snapshotConflict() : new DataIntegrityViolationException("late write failure");
        when(manager.saveNoteRevision(any(), any(), any(), any(), any(), any())).thenThrow(failure);

        if (conflict) {
            assertThat(action.issueNoteSaveJson(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(409);
        } else {
            assertThatThrownBy(() -> action.issueNoteSaveJson(request, response)).isSameAs(failure);
        }

        ArgumentCaptor<CaseManagementNote> submitted = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveNoteRevision(any(), submitted.capture(), any(), any(), any(), any());
        assertThat(submitted.getValue().getId()).isNull();
        assertThat(submitted.getValue().getIssues()).singleElement().satisfies(assigned -> {
            assertThat(assigned.getId()).isNull();
            assertThat(assigned.getIssue_id()).isEqualTo(73L);
            assertThat(assigned.getProgram_id()).isEqualTo(10016);
        });
        verify(manager, never()).saveAndUpdateCaseIssues(any());
        verifyNoInteractions(appointments, archives);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDeferAllCppWritesAndSessionChanges_whenAtomicSaveFails(boolean conflict) throws Exception {
        CaseManagementNote sibling = prepareCppSave();
        var oldIssueList = form.getIssueCheckList();
        RuntimeException failure = conflict ? snapshotConflict() : new DataIntegrityViolationException("late extension failure");
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenThrow(failure);

        if (conflict) {
            assertThat(action.issueNoteSave(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(409);
        } else {
            assertThatThrownBy(() -> action.issueNoteSave(request, response)).isSameAs(failure);
        }

        ArgumentCaptor<CaseManagementNote> draft = ArgumentCaptor.forClass(CaseManagementNote.class);
        ArgumentCaptor<Map<Long, Integer>> positions = ArgumentCaptor.captor();
        ArgumentCaptor<List<CaseManagementNoteExt>> submitted = ArgumentCaptor.captor();
        verify(manager).saveCppNoteRevision(draft.capture(), any(), eq("Previous chart text"),
                positions.capture(), submitted.capture());
        assertThat(draft.getValue()).isNotSameAs(note);
        assertThat(draft.getValue().getId()).isEqualTo(501L);
        assertThat(draft.getValue().getNote()).isEqualTo("CPP draft");
        assertThat(draft.getValue().getIssues()).singleElement().satisfies(assigned -> {
            assertThat(assigned.getId()).isNull();
            assertThat(assigned.getIssue_id()).isEqualTo(73L);
        });
        assertThat(positions.getValue()).containsExactlyEntriesOf(Map.of(502L, 0));
        assertThat(submitted.getValue()).extracting(CaseManagementNoteExt::getKeyVal)
                .containsExactly(CaseManagementNoteExt.STARTDATE, CaseManagementNoteExt.AGEATONSET);
        assertThat(submitted.getValue().getFirst().getDateValueStr()).isEqualTo("2022-01-01");
        assertThat(submitted.getValue().getLast().getValue()).isEqualTo("44");
        assertCppStateUnchanged(sibling, oldIssueList);
    }

    private void assertCppStateUnchanged(CaseManagementNote sibling, List<CheckBoxBean> oldIssueList) {
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(note.isSigned()).isFalse();
        assertThat(note.getPosition()).isZero();
        assertThat(sibling.getPosition()).isEqualTo(1);
        assertThat(form.getIssueCheckList()).isSameAs(oldIssueList).isEmpty();
        assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Previous chart text");
        verify(manager, never()).saveAndUpdateCaseIssues(any());
        verify(manager, never()).updateNote(any());
        verify(manager, never()).saveCPP(any(), any());
        verify(manager, never()).saveNoteExt(any());
        verify(manager, never()).updateNoteExt(any());
        verify(manager, never()).getEditors(any(CaseManagementNote.class));
    }

    @Test
    void shouldPublishPersistedIssueIdsAndChartText_whenAtomicCppSaveSucceeds() throws Exception {
        prepareCppSave();
        request.setParameter("forward", "none");
        var oldIssueList = form.getIssueCheckList();
        CaseManagementIssue persistedIssue = new CaseManagementIssue();
        persistedIssue.setId(74L);
        persistedIssue.setIssue_id(73L);
        persistedIssue.setIssue(manager.getIssue("73"));
        CaseManagementNote saved = note.copyForRevision();
        saved.setId(600L);
        saved.setNote("CPP draft");
        saved.setIssues(Set.of(persistedIssue));
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call -> {
            assertThat(form.getIssueCheckList()).isSameAs(oldIssueList).isEmpty();
            assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Previous chart text");
            return new CaseManagementNoteSaveResult(saved, "Committed chart text");
        });

        assertThat(action.issueNoteSave(request, response)).isNull();
        logActionMock.verify(() -> LogAction.addLog(eq("999998"), anyString(), anyString(), eq("600"),
                anyString(), eq("101"), anyString()));
        // The audit row describes the saved revision; the CPP text and the issue stay in the chart.
        logActionMock.verify(() -> LogAction.addLog(eq("999998"), anyString(), anyString(), eq("600"),
                anyString(), eq("101"), eq("uuid=" + note.getUuid() + "; signed=false; issues=1")));

        assertThat(response.getContentAsString().trim()).isEqualTo("600");
        assertThat(form.getIssueCheckList()).singleElement()
                .satisfies(checkbox -> assertThat(checkbox.getIssue()).isSameAs(persistedIssue));
        assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Committed chart text");
        assertThat(note.getNote()).isEqualTo("Original");
        // The CPP save ran inside the lock's transaction, and the lock stays on the note it names:
        // the CPP item is a note of its own, not the encounter note the lock is on.
        verify(manager).saveWithOwnedNoteLock(same(lock), any(), any());
        verify(locks).pointAtRevision(lock.getId(), lock.getProviderNo(), lock.getSessionId(), 501L);
        verify(locks, never()).pointAtRevision(any(), any(), any(), eq(600L));
    }

    @Test
    void shouldStoreNothing_whenTheCppSaveLosesItsLockInsideTheSaveTransaction() throws Exception {
        prepareCppSave();
        // doThrow: re-stubbing with when() would first run the pass-through answer from prepare().
        doThrow(new io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException())
                .when(manager).saveWithOwnedNoteLock(any(), any(), any());

        assertThat(action.issueNoteSave(request, response)).isEqualTo("windowCloseError");

        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
        verify(manager, never()).getEditors(any(CaseManagementNote.class));
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        logActionMock.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString(),
                anyString(), anyString()), never());
        assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Previous chart text");
    }

    @Test
    void shouldStoreNothing_whenTheJsonCppSaveLosesItsLockInsideTheSaveTransaction() throws Exception {
        request.setParameter("demographic_no", "101");
        request.setParameter("noteId", "501");
        request.setParameter("value", "JSON draft");
        note.setRevision("1");
        createAndRegisterMock(ProgramProviderDAO.class);
        createAndRegisterMock(ProviderDefaultProgramDao.class);
        createAndRegisterMock(ProgramAccessDAO.class);
        createAndRegisterMock(SecroleDao.class);
        createAndRegisterMock(RoleProgramAccessDAO.class);
        createAndRegisterMock(AdmissionDao.class);
        doThrow(new io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException())
                .when(manager).saveWithOwnedNoteLock(any(), any(), any());

        assertThat(action.issueNoteSaveJson(request, response)).isNull();

        verify(manager).saveWithOwnedNoteLock(same(lock), any(), any());
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        assertThat(note.getNote()).isEqualTo("Original");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldUseTheAuthorizedDefaultForNewCppIssues_whenLegacyProgramContextIsAbsent(boolean readOnly) throws Exception {
        prepareCppSave();
        request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
        request.getSession().removeAttribute(ChartProgramContext.class.getName() + ".101");
        String legacyFormKey = ChartProgramContext.formKey(request, "101");
        request.getSession().setAttribute(legacyFormKey, form);
        request.setParameter("noteId", "0");
        request.setParameter("programId", "22");
        request.setParameter("providerNo", "another-provider");
        request.setParameter("forward", "none");
        EctProgramManager programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans("999998", null)).thenReturn(List.of(
                new LabelValueBean("Authenticated default", "11"), new LabelValueBean("Other program", "22")));
        when(programs.getDefaultProgramId("999998")).thenReturn(11);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        when(manager.hasAccessRight("note-read-only", "access", "999998", "101", "0")).thenReturn(readOnly);
        CaseManagementIssue persistedIssue = new CaseManagementIssue();
        persistedIssue.setId(74L);
        persistedIssue.setIssue_id(73L);
        persistedIssue.setIssue(manager.getIssue("73"));
        persistedIssue.setProgram_id(0);
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote submitted = call.getArgument(0);
            assertThat(submitted.getId()).isNull();
            assertThat(submitted.getProgram_no()).isEqualTo("0");
            assertThat(submitted.getIssues()).singleElement().satisfies(issue -> {
                assertThat(issue.getId()).isNull();
                assertThat(issue.getIssue_id()).isEqualTo(73L);
                assertThat(issue.getProgram_id()).isEqualTo(0);
            });
            CaseManagementNote saved = submitted.copyForRevision();
            saved.setId(600L);
            saved.setIssues(Set.of(persistedIssue));
            return new CaseManagementNoteSaveResult(saved, "Committed chart text");
        });
        clearInvocations(manager, locks);

        assertThat(action.issueNoteSave(request, response)).isEqualTo(readOnly ? "none" : null);

        assertThat(response.getStatus()).isEqualTo(readOnly ? 403 : 200);
        verify(manager).hasAccessRight("note-read-only", "access", "999998", "101", "0");
        assertThat(ChartProgramContext.resolve(request)).isNull();
        assertThat(ChartProgramContext.formKey(request, "101")).isEqualTo(legacyFormKey);
        assertThat(request.getSession().getAttribute(legacyFormKey)).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original");
        if (readOnly) {
            verify(manager, atLeastOnce()).isClientInProgramDomain("999998", "101");
            verifyNoMoreInteractions(manager);
            verifyNoInteractions(locks);
            assertThat(form.getIssueCheckList()).isEmpty();
            assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Previous chart text");
        } else {
            verify(manager).saveCppNoteRevision(any(), any(), eq("Previous chart text"), any(), any());
            assertThat(response.getContentAsString().trim()).isEqualTo("600");
            assertThat(form.getIssueCheckList()).singleElement()
                    .satisfies(checkbox -> assertThat(checkbox.getIssue()).isSameAs(persistedIssue));
            assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Committed chart text");
        }
    }

    @Test
    void shouldRemoveOnlyThisPatientsLastEChartText_whenAnotherChartSavedLast() throws Exception {
        prepareCppSave();
        request.setParameter("forward", "none");
        // Another chart window saved after this one: its text must not be looked for, and removed,
        // in this patient's eChart record (issue #4673).
        request.getSession().setAttribute(ChartSessionKeys.lastSavedNoteText("202"), "Other patient's chart text");
        request.getSession().setAttribute("lastSavedNoteString", "Login-wide chart text");
        CaseManagementIssue persistedIssue = new CaseManagementIssue();
        persistedIssue.setId(74L);
        persistedIssue.setIssue_id(73L);
        persistedIssue.setIssue(manager.getIssue("73"));
        CaseManagementNote saved = note.copyForRevision();
        saved.setId(600L);
        saved.setNote("CPP draft");
        saved.setIssues(Set.of(persistedIssue));
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any()))
                .thenReturn(new CaseManagementNoteSaveResult(saved, "Committed chart text"));

        assertThat(action.issueNoteSave(request, response)).isNull();

        verify(manager).saveCppNoteRevision(any(), any(), eq("Previous chart text"), any(), any());
        assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("101"))).isEqualTo("Committed chart text");
        assertThat(request.getSession().getAttribute(ChartSessionKeys.lastSavedNoteText("202"))).isEqualTo("Other patient's chart text");
        assertThat(request.getSession().getAttribute("lastSavedNoteString")).isEqualTo("Login-wide chart text");
    }

    @Test
    void shouldSubmitClearedFieldsButNotAbsentOnes_whenCppFieldsAreCleared() {
        prepareCppSave();
        request.setParameter("startdate", "");
        request.setParameter("ageatonset", "");
        request.setParameter("treatment", "");

        assertThat(submittedCppExtensions()).allSatisfy(extension -> {
            assertThat(extension.getValue()).isEmpty();
            assertThat(extension.getDateValue()).isNull();
        }).extracting(CaseManagementNoteExt::getKeyVal).containsExactly(
                CaseManagementNoteExt.STARTDATE, CaseManagementNoteExt.AGEATONSET, CaseManagementNoteExt.TREATMENT);
    }

    /** What the action hands to the transactional save, which is stopped there. */
    private List<CaseManagementNoteExt> submittedCppExtensions() {
        RuntimeException failure = new DataIntegrityViolationException("stop after capture");
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenThrow(failure);
        assertThatThrownBy(() -> action.issueNoteSave(request, response)).isSameAs(failure);
        ArgumentCaptor<List<CaseManagementNoteExt>> submitted = ArgumentCaptor.captor();
        verify(manager).saveCppNoteRevision(any(), any(), any(), any(), submitted.capture());
        return submitted.getValue();
    }

    @ParameterizedTest
    @CsvSource({
            "startdate,2019-06-31", "startdate,2021-13-45", "startdate,2023-02-29", "startdate,2020-02-00",
            "resolutiondate,2020-13", "resolutiondate,2020-00", "resolutiondate,20-01-2020",
            "proceduredate,June 2020", "proceduredate,202", "proceduredate,0000", "proceduredate,2020-01-01x",
            "proceduredate,2020-01-", "proceduredate,2020-01-01-01"})
    void shouldRefuseTheCppItem_whenADateCannotBeRead(String field, String typed) throws Exception {
        CaseManagementNote sibling = prepareCppSave();
        var oldIssueList = form.getIssueCheckList();
        request.setParameter(field, typed);

        assertThat(action.issueNoteSave(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("X-Carlos-Cpp-Date-Field")).isEqualTo(field);
        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
        assertCppStateUnchanged(sibling, oldIssueList);
    }

    /** The answer to the save names this list, so nothing is stored when no address can hold it. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"issue_code=SocHistory&title=Social\tHistory", "issue_code=SocHistory&title=Social History",
            "issue_code=SocHistory#notes", "issue_code=SocHistory&title=Ant\u00e9c\u00e9dents",
            "issue_code=SocHistory\r\nFAKE: 1"})
    void shouldRefuseTheCppItem_whenItsListIsNoQuery(String list) throws Exception {
        CaseManagementNote sibling = prepareCppSave();
        var oldIssueList = form.getIssueCheckList();
        request.removeParameter("reloadUrl");
        if (list != null) request.setParameter("reloadUrl", list);

        assertThat(action.issueNoteSave(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
        assertCppStateUnchanged(sibling, oldIssueList);
    }

    @ParameterizedTest
    @CsvSource({
            "2020,YYYY,2020-01-01", "2020-02,YYYY-MM,2020-02-01", "2024-02-29,'',2024-02-29",
            "' 2019-06-30 ','',2019-06-30", "2021/3/5,'',2021-03-05", "2021-3,YYYY-MM,2021-03-01"})
    void shouldKeepTheTypedDateAndItsPrecision_whenACppDateCanBeRead(String typed, String precision, String stored) {
        prepareCppSave();
        request.removeParameter("ageatonset");
        request.setParameter("proceduredate", typed);
        request.removeParameter("startdate");

        assertThat(submittedCppExtensions()).singleElement().satisfies(extension -> {
            assertThat(extension.getKeyVal()).isEqualTo(CaseManagementNoteExt.PROCEDUREDATE);
            assertThat(extension.getValue()).isEqualTo(precision);
            assertThat(extension.getDateValueStr()).isEqualTo(stored);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldRemoveAStoredCppDate_whenItsBoxIsBlankAndNothingElseChanged(String blank) {
        prepareCppSaveOfUnchangedText();
        when(((CaseManagementNoteExtDAO) org.springframework.test.util.ReflectionTestUtils
                .getField(action, "caseManagementNoteExtDao")).getExtByNote(501L))
                .thenReturn(List.of(storedCppDate(CaseManagementNoteExt.STARTDATE, "2022-01-01")));
        request.setParameter("startdate", blank);

        assertThat(submittedCppExtensions()).singleElement().satisfies(extension -> {
            assertThat(extension.getKeyVal()).isEqualTo(CaseManagementNoteExt.STARTDATE);
            assertThat(extension.getValue()).isEmpty();
            assertThat(extension.getDateValue()).isNull();
        });
    }

    @Test
    void shouldSkipRevision_whenACppDateIsPostedAsStoredOrWasAlreadyRemoved() throws Exception {
        prepareCppSaveOfUnchangedText();
        CaseManagementNoteExt removed = storedCppDate(CaseManagementNoteExt.RESOLUTIONDATE, null);
        when(((CaseManagementNoteExtDAO) org.springframework.test.util.ReflectionTestUtils
                .getField(action, "caseManagementNoteExtDao")).getExtByNote(501L))
                .thenReturn(List.of(storedCppDate(CaseManagementNoteExt.STARTDATE, "2022-01-01"), removed));
        request.setParameter("startdate", "2022-01-01");
        request.setParameter("resolutiondate", "");
        request.setParameter("proceduredate", "");

        assertThat(action.issueNoteSave(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
    }

    private void prepareCppSaveOfUnchangedText() {
        prepareCppSave();
        request.setParameter("value", note.getNote());
        request.setParameter("issueChange", "false");
        request.setParameter("position", "0");
        request.removeParameter("startdate");
        request.removeParameter("ageatonset");
    }

    private static CaseManagementNoteExt storedCppDate(String key, String date) {
        CaseManagementNoteExt stored = new CaseManagementNoteExt();
        stored.setKeyVal(key);
        stored.setValue("");
        if (date != null) stored.setDateValue(date);
        return stored;
    }

    @ParameterizedTest
    @CsvSource({"2,0,1,2", "2,1,0,2", "0,2,0,1"})
    void shouldSubmitReorderedPositions_whenOnlyCppPositionChanges(
            int oldPosition, int newPosition, int firstSiblingPosition, int secondSiblingPosition) throws Exception {
        CaseManagementNote firstSibling = prepareCppSave();
        CaseManagementNote secondSibling = new CaseManagementNote();
        secondSibling.setId(503L);
        secondSibling.setDemographic_no("101");
        secondSibling.setProgram_no("7");
        note.setPosition(oldPosition);
        firstSibling.setPosition(oldPosition == 0 ? 1 : 0);
        secondSibling.setPosition(oldPosition == 0 ? 2 : 1);
        when(manager.getActiveNotes(eq("101"), any(String[].class)))
                .thenReturn(oldPosition == 0 ? List.of(note, firstSibling, secondSibling)
                        : List.of(firstSibling, secondSibling, note));
        request.setParameter("value", note.getNote());
        request.setParameter("issueChange", "false");
        request.setParameter("startdate", "");
        request.setParameter("ageatonset", "");
        request.setParameter("position", String.valueOf(newPosition));
        request.setParameter("forward", "none");
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call ->
                new CaseManagementNoteSaveResult(call.getArgument(0), "Committed chart text"));

        assertThat(action.issueNoteSave(request, response)).isNull();

        ArgumentCaptor<CaseManagementNote> draft = ArgumentCaptor.forClass(CaseManagementNote.class);
        ArgumentCaptor<Map<Long, Integer>> positions = ArgumentCaptor.captor();
        verify(manager).saveCppNoteRevision(draft.capture(), any(), any(), positions.capture(), any());
        assertThat(draft.getValue().getPosition()).isEqualTo(newPosition);
        assertThat(positions.getValue().getOrDefault(502L, firstSibling.getPosition())).isEqualTo(firstSiblingPosition);
        assertThat(positions.getValue().getOrDefault(503L, secondSibling.getPosition())).isEqualTo(secondSiblingPosition);
        assertThat(note.getPosition()).isEqualTo(oldPosition);
    }

    @Test
    void shouldSkipRevision_whenCppContentAndPositionAreUnchanged() throws Exception {
        prepareCppSave();
        request.setParameter("value", note.getNote());
        request.setParameter("issueChange", "false");
        request.setParameter("startdate", "");
        request.setParameter("ageatonset", "");
        request.setParameter("position", "0");

        assertThat(action.issueNoteSave(request, response)).isNull();

        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
    }

    /** The bare note number leads to no list, so it does not matter whether an address could hold this one. */
    @Test
    void shouldAnswerWithTheNoteNumber_whenTheListIsNoQuery() throws Exception {
        prepareCppSave();
        request.setParameter("reloadUrl", "issue_code=SocHistory&title=Social\tHistory");
        request.setParameter("forward", "none");
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote saved = call.<CaseManagementNote>getArgument(0).copyForRevision();
            saved.setId(600L);
            return new CaseManagementNoteSaveResult(saved, "Committed chart text");
        });

        assertThat(action.issueNoteSave(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString().strip()).isEqualTo("600");
    }

    /** A caller that does not ask for the bare note number (forward=none) sees the list it came from again. */
    @Test
    void shouldReopenTheList_afterACppSaveWithoutForwardNone() throws Exception {
        prepareCppSave();
        String list = "demographicNo=101&issue_code=SocHistory&title=Social+History%2C+FAKE";
        request.setParameter("reloadUrl", list);
        when(manager.saveCppNoteRevision(any(), any(), any(), any(), any())).thenAnswer(call ->
                new CaseManagementNoteSaveResult(call.getArgument(0), "Committed chart text"));

        assertThat(action.issueNoteSave(request, response)).isEqualTo("redirect:/CaseManagementViewListNotes?" + list);

        verify(manager).saveCppNoteRevision(any(), any(), any(), any(), any());
        assertThat(response.getContentAsString()).isEmpty();
    }

    /** The code says which box the item belongs to; without it the item could only be stored in none of them. */
    @ParameterizedTest
    @ValueSource(strings = {"issue_code=", "issue_code", "issue_code=&title=Social+History", "demographicNo=101&issue_code="})
    void shouldRefuseTheCppItem_whenItsListNamesNoIssue(String list) throws Exception {
        prepareCppSave();
        request.setParameter("reloadUrl", list);

        assertThat(action.issueNoteSave(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).saveCppNoteRevision(any(), any(), any(), any(), any());
    }

    private CaseManagementNote prepareCppSave() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Test");
        provider.setLastName("Clinician");
        when(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProvider()).thenReturn(provider);
        request.setParameter("noteId", "501");
        request.setParameter("value", "CPP draft");
        request.setParameter("issueChange", "true");
        request.setParameter("issue_id", "73");
        request.setParameter("reloadUrl", "issue_code=SocHistory");
        request.setParameter("position", "1");
        request.setParameter("startdate", "2022-01-01");
        request.setParameter("ageatonset", "44");
        request.getSession().setAttribute(ChartSessionKeys.lastSavedNoteText("101"), "Previous chart text");
        CaseManagementNoteExtDAO extensions = mock(CaseManagementNoteExtDAO.class);
        registerMock(CaseManagementNoteExtDAO.class, extensions);
        Issue issue = new Issue();
        issue.setId(73L);
        issue.setCode("SocHistory");
        issue.setDescription("Social History");
        issue.setRole("doctor");
        when(manager.getIssue("73")).thenReturn(issue);
        when(manager.getIssueInfoByCode("999998", "SocHistory")).thenReturn(List.of(issue));
        CaseManagementNote sibling = new CaseManagementNote();
        sibling.setId(502L);
        sibling.setDemographic_no("101");
        sibling.setProgram_no("7");
        sibling.setPosition(1);
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(List.of(note, sibling));
        return sibling;
    }

    @ParameterizedTest
    @ValueSource(strings = {"new", "duplicate", "existing"})
    void shouldDeferCheckedIssuePersistenceToRevisionTransaction_whenFullFormSaveConflicts(String kind) throws Exception {
        request.getSession().setAttribute("newCaseManagement", "true");
        request.setParameter("includeIssue", "on");
        Issue issue = new Issue();
        issue.setId(73L);
        issue.setCode("TEST73");
        issue.setDescription("Newly checked test issue");
        issue.setRole("doctor");
        CaseManagementIssueDAO patientIssues = mock(CaseManagementIssueDAO.class);
        IssueDAO issues = mock(IssueDAO.class);
        registerMock(CaseManagementIssueDAO.class, patientIssues);
        registerMock(IssueDAO.class, issues);
        when(issues.findIssueByCode("TEST73")).thenReturn(issue);
        CaseManagementIssue existing = new CaseManagementIssue();
        existing.setId(74L);
        existing.setDemographic_no(101);
        existing.setIssue_id(73L);
        existing.setIssue(issue);
        existing.setProgram_id(8);
        if ("existing".equals(kind)) when(patientIssues.getIssuebyId("101", "73")).thenReturn(existing);
        int count = "duplicate".equals(kind) ? 2 : 1;
        for (int i = 0; i < count; i++) {
            CheckBoxBean checkbox = new CheckBoxBean();
            checkbox.getIssueDisplay().code = "TEST73";
            checkbox.getIssueDisplay().acute = "acute";
            checkbox.getIssueDisplay().certain = "certain";
            checkbox.getIssueDisplay().major = "major";
            checkbox.getIssueDisplay().resolved = "resolved";
            form.getIssueCheckList().add(checkbox);
            request.setParameter("issueCheckList[" + i + "].checked", "on");
        }
        doAnswer(call -> {
            List<CaseManagementIssue> pending = call.getArgument(2);
            assertThat(pending).hasSize(1);
            CaseManagementIssue selected = pending.getFirst();
            assertThat(selected.getIssue()).isSameAs(issue);
            assertThat(selected.getIssue_id()).isEqualTo(73L);
            assertThat(selected.getDemographic_no()).isEqualTo(101);
            assertThat(selected.isAcute()).isTrue();
            assertThat(selected.isCertain()).isTrue();
            assertThat(selected.isMajor()).isTrue();
            assertThat(selected.isResolved()).isTrue();
            if ("existing".equals(kind)) {
                assertThat(selected).isNotSameAs(existing);
                assertThat(selected.getId()).isEqualTo(existing.getId());
                assertThat(selected.getProgram_id()).isEqualTo(existing.getProgram_id());
            } else assertThat(selected.getId()).isNull();
            CaseManagementNote submitted = call.getArgument(1);
            assertThat(submitted.getIssues()).hasSize(1);
            assertThat(submitted.getIssues().iterator().next()).isSameAs(selected);
            assertThat(submitted.getNote()).contains(issue.getDescription());
            throw snapshotConflict();
        }).when(manager).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());

        assertThat(action.saveAndExit(request, response)).isEqualTo("windowCloseError");
        assertThat(response.getStatus()).isEqualTo(409);
        if ("existing".equals(kind)) {
            assertThat(existing.getId()).isEqualTo(74L);
            assertThat(existing.getProgram_id()).isEqualTo(8);
            assertThat(existing.getIssue()).isSameAs(issue);
            assertThat(existing.isAcute()).isFalse();
            assertThat(existing.isCertain()).isFalse();
            assertThat(existing.isMajor()).isFalse();
            assertThat(existing.isResolved()).isFalse();
        }
        verify(patientIssues, never()).saveIssue(any());
        verify(patientIssues, never()).saveAndUpdateCaseIssues(any());
        verify(manager, never()).deleteTmpSave(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "different patient"})
    void shouldRejectJsonSaveBeforeMutatingNote_whenNoteDoesNotBelongToLockedChart(String kind) {
        request.setParameter("demographic_no", "101");
        request.setParameter("noteId", "501");
        request.setParameter("value", "Attempted edit");
        request.setParameter("sign", "true");
        if ("missing".equals(kind)) when(manager.getNote("501")).thenReturn(null);
        else note.setDemographic_no("102");
        assertThatThrownBy(() -> action.issueNoteSaveJson(request, response)).isInstanceOf(SecurityException.class);
        assertThat(note.getNote()).isEqualTo("Original");
        assertThat(note.isSigned()).isFalse();
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit"})
    void shouldRefuseStaleFullForm_beforeChangingAnotherWindowsSelectedNote(String operation) throws Exception {
        String draft = "Window A clinical draft\n  Preserve exact spacing ";
        request.setParameter("caseNote_note", draft);
        doReturn(draft).when(action).getCaseNote_note();
        note.setId(502L);
        note.setUuid(UUID.randomUUID().toString());
        note.setNote("Window B existing note");
        lock.setNoteId(502L);

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(draft);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getId()).isEqualTo(502L);
        assertThat(note.getNote()).isEqualTo("Window B existing note");
        assertThat(lock.getNoteId()).isEqualTo(502L);
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"staleSelection", "expiredLock", "ajaxStaleSelection"})
    void shouldRetainIssueDeletionDraft_beforeAnyMutationOfAnotherWindowsEditor(String scenario) throws Exception {
        var permissions = (io.github.carlos_emr.carlos.managers.SecurityInfoManager)
                org.springframework.test.util.ReflectionTestUtils.getField(action, "securityInfoManager");
        var login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(permissions.hasPrivilege(login, "_demographic", "r", "101")).thenReturn(true);
        when(permissions.hasPrivilege(login, "_casemgmt.issues", "w", "101")).thenReturn(true);
        String draft = "Window A issue-deletion draft\n  Exact spacing ";
        request.setParameter("caseNote_note", draft);
        doReturn(draft).when(action).getCaseNote_note();
        note.setId(502L);
        note.setNote("Window B existing note");
        lock.setNoteId(502L);
        if ("expiredLock".equals(scenario)) when(locks.find(10L)).thenReturn(null);
        if ("ajaxStaleSelection".equals(scenario)) request.setParameter("ajax", "true");
        var issue = spy(new CaseManagementIssue());
        issue.setId(71L);
        issue.setDemographic_no(101);
        when(manager.canWriteIssue(eq(login), same(issue), eq(7))).thenReturn(true);
        var issues = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class);
        when(issues.findById(71L)).thenReturn(issue);
        registerMock(CaseManagementIssueDAO.class, issues);
        var checkbox = new CheckBoxBean();
        checkbox.setIssue(issue);
        form.getIssueCheckList().add(checkbox);
        var originalIssues = form.getIssueCheckList();
        request.setParameter("caseIssueId", "71:0");

        assertThat(action.issueDelete(request, response)).isEqualTo("ajaxStaleSelection".equals(scenario) ? "none" : "windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        if (!"ajaxStaleSelection".equals(scenario)) assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(draft);
        assertThat(note.getNote()).isEqualTo("Window B existing note");
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(form.getIssueCheckList()).isSameAs(originalIssues).containsExactly(checkbox);
        verify(issues, times("expiredLock".equals(scenario) ? 0 : 1)).findById(71L);
        verify(manager, times("expiredLock".equals(scenario) ? 0 : 1)).canWriteIssue(eq(login), same(issue), eq(7));
        verify(manager, never()).deleteIssueById(any());
        verify(manager, never()).deleteUnusedIssue(any());
        verify(manager, never()).removeIssueFromCPP(any(), any());
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "invalid", "0", "01", "9223372036854775808"})
    void shouldRefuseFullForm_beforeChangingAPersistedNoteWithMissingOrInvalidIdentity(String identity) throws Exception {
        if (identity == null) request.removeParameter("noteId");
        else request.setParameter("noteId", identity);

        assertThat(action.save(request, response)).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo("Unsaved draft");
        assertThat(note.getNote()).isEqualTo("Original");
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"note", "patient", "provider", "session"})
    void shouldRefuseFullForm_whenTheDatabaseLockDoesNotOwnTheSelectedNote(String mismatch) throws Exception {
        CasemgmtNoteLock stored = new CasemgmtNoteLock();
        stored.setId(10L);
        stored.setNoteId("note".equals(mismatch) ? 502L : 501L);
        stored.setDemographicNo("patient".equals(mismatch) ? 202 : 101);
        stored.setProviderNo("provider".equals(mismatch) ? "999997" : "999998");
        stored.setSessionId("session".equals(mismatch) ? "another-session" : request.getSession().getId());
        stored.setLockAcquired(new java.util.Date());
        when(locks.find(10L)).thenReturn(stored);

        assertThat(action.save(request, response)).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo("Unsaved draft");
        assertThat(note.getNote()).isEqualTo("Original");
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    /** The page asks for this only when no window opened from the chart can still use its editor. */
    @ParameterizedTest
    @CsvSource({"true,stored,false", "false,stored,true", ",stored,true", "true,other page,true", "true,refused,true"})
    void shouldReleaseTheEditor_whenTheNoteIsSavedAndTheChartIsLeft(String asked, String outcome, boolean kept) throws Exception {
        String page = "6f0c7e1a-1111-4222-8333-00000000000a";
        form.setPageId(page);
        if (asked != null) request.setParameter("releaseEditor", asked);
        request.setParameter("encounterDraftEditor", "other page".equals(outcome) ? UUID.randomUUID().toString() : page + ".2");
        var save = when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any()));
        if ("refused".equals(outcome)) save.thenThrow(snapshotConflict());
        else save.thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return saved;
        });

        assertThat(action.saveAndExit(request, response)).isEqualTo("refused".equals(outcome) ? "windowCloseError" : "windowClose");

        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "101"))).isSameAs(kept ? form : null);
    }

    private static final String EDITOR = "6f0c7e1a-1111-4222-8333-00000000000a";
    private static final String TYPED = "FAKE visit text typed by the provider";

    /** The chart as Sign & Save posts it, with the token of its page; saving stores note 600 and lets the lock go. */
    private String signAndSaveForm(boolean releaseEditor) throws Exception {
        String token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.CHART_NOTE_EXIT, "101");
        form.setPageId(EDITOR);
        request.setParameter("method", "saveAndExit");
        request.setParameter("caseNote_note", TYPED);
        doAnswer(call -> request.getParameter("caseNote_note")).when(action).getCaseNote_note();
        request.setParameter("sign", "on");
        request.setParameter("renderedIssueIdentity", "");
        request.setParameter("encounterDraftEditor", EDITOR + ".1");
        request.setParameter("releaseEditor", String.valueOf(releaseEditor));
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        request.setParameter(FormSubmissionGuard.PARAMETER, token);
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(this::storeAsNote600);
        when(locks.removeForSession("999998", 101, 600L, request.getSession().getId())).thenAnswer(call -> {
            when(locks.find(10L)).thenReturn(null);
            return 1;
        });
        return token;
    }

    private CaseManagementNote storeAsNote600(org.mockito.invocation.InvocationOnMock call) {
        CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
        saved.setId(600L);
        when(manager.getNote("600")).thenReturn(saved);
        return saved;
    }

    /** The same page sends its form once more, except for what the caller changes. */
    private String sendAgain(Map<String, String> changes) throws Exception {
        var next = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        next.setSession(request.getSession());
        request.getParameterMap().forEach(next::setParameter);
        changes.forEach(next::setParameter);
        request = next;
        response = new MockHttpServletResponse();
        action.setCaseNote(new CaseManagementNote());
        return action.saveAndExit(request, response);
    }

    private void verifyFencedSaves(int count) throws Exception {
        verify(manager, times(count)).saveWithOwnedNoteLock(any(), any(), any());
    }

    private void assertTypedTextShown(String text) {
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("noteRevisionConflict")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(text);
    }

    /** The browser shows the answer to the last click, so that one must also say that the note is saved. */
    @ParameterizedTest
    @CsvSource({"true,window", "false,window", "true,billing", "false,billing", "true,list"})
    void shouldAnswerASecondClickLikeTheFirst_whenTheNoteIsAlreadySaved(boolean releaseEditor, String leaveTo) throws Exception {
        signAndSaveForm(releaseEditor);
        if ("billing".equals(leaveTo)) {
            request.setParameter("toBill", "true");
            Issue diagnosis = new Issue();
            diagnosis.setCode("25000");
            CaseManagementIssue issue = new CaseManagementIssue();
            issue.setIssue(diagnosis);
            when(manager.getNote("600")).thenReturn(note);
            doAnswer(call -> {
                CaseManagementNote saved = storeAsNote600(call);
                saved.setIssues(Set.of(issue));
                return saved;
            }).when(manager).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                    any(), any(), any(), any(), any(), any(), any());
        }
        if ("list".equals(leaveTo)) request.setParameter("chain", "list");
        String first = action.saveAndExit(request, response);
        String firstRedirect = response.getRedirectedUrl();
        assertThat(first).isEqualTo("window".equals(leaveTo) ? "windowClose" : "none");

        // An autosave can answer, and another window close, between the two clicks.
        String second = sendAgain(Map.of("encounterDraftId", "41", "CSRF-TOKEN", "FAKE-rotated"));

        assertThat(second).isEqualTo(first);
        assertThat(response.getStatus()).isEqualTo("window".equals(leaveTo) ? 200 : 302);
        assertThat(response.getRedirectedUrl()).isEqualTo(firstRedirect);
        if ("billing".equals(leaveTo)) assertThat(firstRedirect).contains("appointment_no=42", "&dxCode=250");
        verifyFencedSaves(1);
    }

    /** What was typed or chosen after the first click is in no stored note; it must not be reported as saved. */
    @ParameterizedTest
    @CsvSource({"caseNote_note,FAKE visit text with one more finding", "verify,on", "sign,persist",
            "observation_date,01-Dec-2026 10:00", "issueCheckList[0].checked,on"})
    void shouldShowTheTypedTextWithoutSaving_whenASecondClickCarriesSomethingElse(String field, String value) throws Exception {
        signAndSaveForm(true);
        assertThat(action.saveAndExit(request, response)).isEqualTo("windowClose");

        assertThat(sendAgain(Map.of(field, value))).isEqualTo("windowCloseError");

        assertTypedTextShown("caseNote_note".equals(field) ? value : TYPED);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
        verifyFencedSaves(1);
    }

    /** Bill signs and saves the same note. Only where the window goes is different, and that is the last click's choice. */
    @Test
    void shouldOpenBillingForTheStoredNote_whenBillFollowsSignAndSave() throws Exception {
        signAndSaveForm(true);
        assertThat(action.saveAndExit(request, response)).isEqualTo("windowClose");

        assertThat(sendAgain(Map.of("toBill", "true"))).isEqualTo("none");

        assertThat(response.getRedirectedUrl()).startsWith("/billing?").contains("appointment_no=42");
        verifyFencedSaves(1);
    }

    @ParameterizedTest
    @CsvSource({"true,windowClose", "false,windowCloseError"})
    void shouldWaitForTheFirstSaveAndStoreOneNote_whenTheSecondClickArrivesDuringIt(boolean sameText, String answer) throws Exception {
        signAndSaveForm(true);
        CaseManagementEntryController first = action;
        var second = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CompletableFuture<String>>();
        doAnswer(call -> {
            // The second request has an action of its own, as in the application.
            action = spy(newController(CaseManagementEntryController.class, manager, security, locks));
            second.set(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return sendAgain(sameText ? Map.of() : Map.of("caseNote_note", "FAKE other text"));
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            }));
            assertThatThrownBy(() -> second.get().get(400, java.util.concurrent.TimeUnit.MILLISECONDS))
                    .as("the second click has no answer yet").isInstanceOf(java.util.concurrent.TimeoutException.class);
            return storeAsNote600(call);
        }).when(manager).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());

        assertThat(first.saveAndExit(request, response)).isEqualTo("windowClose");

        assertThat(second.get().get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(answer);
        if (sameText) assertThat(response.getStatus()).isEqualTo(200);
        else assertTypedTextShown("FAKE other text");
        verifyFencedSaves(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"inProgress", "unconfirmed"})
    void shouldAskToCheckTheChartWithoutSaving_whenTheFirstSaveHasNoKnownEnd(String reason) throws Exception {
        String token = signAndSaveForm(true);
        var earlier = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.CHART_NOTE_EXIT, "101", 0).claim();
        if ("unconfirmed".equals(reason)) {
            earlier.storageStarted();
            earlier.close();
        } else {
            Thread.currentThread().interrupt(); // ends the wait at once
        }

        String answer = action.saveAndExit(request, response);

        assertThat(Thread.interrupted()).isEqualTo("inProgress".equals(reason));
        assertThat(answer).isEqualTo("windowCloseError");
        assertTypedTextShown(TYPED);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission." + reason);
        verifyFencedSaves(0);
    }

    /** A chart that stays open, or that the browser shows again, can go on to another of the patient's notes. */
    @Test
    void shouldSaveTheNextEditorsNote_whenThePageHasAlreadySavedOne() throws Exception {
        signAndSaveForm(false);
        assertThat(action.saveAndExit(request, response)).isEqualTo("windowClose");
        note = note.copyForRevision();
        note.setId(502L);
        form.setCaseNote(note);
        lock.setNoteId(502L);
        when(locks.find(10L)).thenReturn(lock);
        request.getSession().setAttribute("casemgmtNoteLock101", lock);

        assertThat(sendAgain(Map.of("noteId", "502", "encounterDraftEditor", EDITOR + ".2",
                "caseNote_note", "FAKE text of the next note"))).isEqualTo("windowClose");

        assertThat(response.getStatus()).isEqualTo(200);
        verifyFencedSaves(2);
    }

    /** The session keeps this until sign-out, so it must hold nothing of the note. */
    @Test
    void shouldRememberOnlyADigestOfTheNote_afterSignAndSave() throws Exception {
        signAndSaveForm(true);
        assertThat(action.saveAndExit(request, response)).isEqualTo("windowClose");

        String kept = String.valueOf(request.getSession().getAttribute(FormSubmissionGuard.class.getName()));

        assertThat(kept).contains("CHART_NOTE_EXIT", "600:").doesNotContain("FAKE", "visit text");
    }

    /** An older page sends no token, and a session keeps a limited number of them. */
    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit"})
    void shouldKeepTheTypedText_whenTheSessionNoLongerHasTheEditor(String operation) throws Exception {
        request.setParameter("caseNote_note", TYPED);
        request.getSession().removeAttribute(ChartProgramContext.formKey(request, "101"));

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteInputRejected")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(TYPED);
        verifyFencedSaves(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit"})
    void shouldKeepAnotherProgramsCachedLock_whenSavingTheOwnedSelectedNote(String operation) throws Exception {
        CasemgmtNoteLock other = new CasemgmtNoteLock();
        other.setId(11L);
        other.setNoteId(502L);
        other.setDemographicNo(101);
        other.setProviderNo("999998");
        other.setSessionId(request.getSession().getId());
        other.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", other);
        when(locks.findBySession(request.getSession().getId())).thenReturn(List.of(other, lock));
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return saved;
        });

        if ("save".equals(operation)) action.save(request, response); else action.saveAndExit(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        assertThat(lock.getNoteId()).isEqualTo(600L);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(other);
        assertThat(other.getNoteId()).isEqualTo(502L);
        verify(locks).pointAtRevision(lock.getId(), lock.getProviderNo(), lock.getSessionId(), 600L);
        verify(locks, never()).pointAtRevision(eq(other.getId()), any(), any(), any());
        if ("saveAndExit".equals(operation)) verify(locks).removeForSession("999998", 101, 600L, request.getSession().getId());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"0", "01", "0.1"})
    void shouldSaveANewFullForm_withCanonicalNewNoteReferences(String identity) throws Exception {
        note.setId(null);
        note.setUuid(null);
        lock.setNoteId(0L);
        if (identity == null) request.removeParameter("noteId");
        else request.setParameter("noteId", identity);
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return saved;
        });

        assertThat(action.save(request, response)).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        assertThat(form.getCaseNote().getNote()).isEqualTo("Unsaved draft");
        assertThat(form.getCaseNote().getObservation_date()).isNotNull();
    }

    @Test
    void shouldAcquirePendingLock_whenAjaxSaveRunsOnPlainLinkEditor() throws Exception {
        form.setLockPending(true);
        request.getSession().removeAttribute("casemgmtNoteLock101");
        when(manager.getMostRecentNote(note.getUuid())).thenReturn(note);
        doAnswer(call -> {
            CasemgmtNoteLock created = call.getArgument(0);
            created.setId(22L);
            when(locks.find(22L)).thenReturn(created);
            return null;
        }).when(locks).persist(any(CasemgmtNoteLock.class));
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), eq("7"))).thenAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(600L);
            return new CaseManagementManager.CompactSaveResult(saved, List.of());
        });

        assertThat(action.ajaxsave(request, response)).isEqualTo("issueList_ajax");
        assertThat(form.isLockPending()).isFalse();
        assertThat(form.getCaseNote().getId()).isEqualTo(600L);
        verify(locks).persist(any(CasemgmtNoteLock.class));
    }
}
