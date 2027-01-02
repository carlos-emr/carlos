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

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * The encounter date a note save reads back from the eChart editor (issue #4711).
 *
 * <p>Editing a stored note posted its observation date as {@code java.sql.Timestamp.toString()}
 * ({@code 2026-10-15 19:14:08.0}) when the browser's language had no date format, and Sign &amp;
 * Save answered HTTP 500 from an unhandled {@code ParseException}. A date the server cannot read is
 * now refused before anything is changed: nothing is saved, the chart window shows why and keeps the
 * draft to copy, and the note lock and session note are left as they were. A date the editor
 * legitimately writes — the English canonical form, or the interface language's months from the
 * localized calendar — is saved by both the full-form save and the note-switch save.</p>
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("CaseManagementEntryController encounter date")
class CaseManagementObservationDateUnitTest extends CarlosUnitTestBase {
    private static final Date STORED_DATE = Timestamp.valueOf("2026-10-15 19:14:08.0");

    private CaseManagementEntryController action;
    private CaseManagementIssueController issueAction;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CasemgmtNoteLock lock;
    private CaseManagementEntryFormBean form;
    private CaseManagementNote note;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
        request.setParameter("demographicNo", "101");
        request.setParameter("nId", "501");
        request.setParameter("noteId", "501");
        request.setParameter("noteTxt", "Edited FAKE note");
        request.setParameter("caseNote_note", "Edited FAKE note");
        request.setParameter("numIssues", "0");
        request.setParameter("sign", "on");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("case_program_id", "7");
        // The legacy form has no window token, but chart entry captured its own
        // patient program rather than relying on the login-wide compatibility key.
        MockHttpServletRequest entry = new MockHttpServletRequest();
        entry.setSession(request.getSession());
        entry.setParameter("demographicNo", "101");
        ChartProgramContext.remember(entry, "7");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        var permissions = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(permissions.hasPrivilege(eq(user), anyString(), anyString(), any())).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        locks = mock(CasemgmtNoteLockDao.class);
        OwnedNoteLockSaves.runWhileHeld(manager, locks);
        lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        // A lock its editor has just renewed, as an open editor's is (NoteLockLease).
        lock.setLockAcquired(new java.util.Date());
        request.getSession().setAttribute("casemgmtNoteLock101", lock);
        when(locks.find(10L)).thenReturn(lock);
        note = new CaseManagementNote();
        note.setId(501L);
        note.setUuid(UUID.randomUUID().toString());
        note.setDemographic_no("101");
        note.setProgram_no("7");
        note.setNote("Original FAKE note");
        note.setHistory("Original FAKE note");
        note.setObservation_date(STORED_DATE);
        when(manager.getNote("501")).thenReturn(note);
        when(manager.filterNotes(any(), anyString(), anyCollection(), org.mockito.ArgumentMatchers.nullable(String.class))).thenAnswer(call ->
                new ArrayList<>(call.<java.util.Collection<CaseManagementNote>>getArgument(2)));
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setIssueCheckList(new ArrayList<>());
        request.getSession().setAttribute("caseManagementEntryForm101", form);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(AdmissionManager.class);
        Secuserrole doctorRole = new Secuserrole();
        doctorRole.setRoleName("doctor");
        when(permissions.getRoles(user)).thenReturn(List.of(doctorRole));
        SecObjPrivilegeDao privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        SecObjPrivilege issueWrite = new SecObjPrivilege();
        issueWrite.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.issues"));
        issueWrite.setPrivilege("w");
        when(privileges.findByObjectNames(List.of("_casemgmt.issues"))).thenReturn(List.of(issueWrite));
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramDao.class);
        action = newController(CaseManagementEntryController.class, manager, permissions, locks);
        issueAction = newController(CaseManagementIssueController.class, manager, permissions, locks);
    }

    private static Date at(int year, int month, int day, int hour, int minute) {
        return Date.from(LocalDateTime.of(year, month, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant());
    }

    private CaseManagementNote savedFullFormNote() throws Exception {
        ArgumentCaptor<CaseManagementNote> saved = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveCaseManagementNote(any(), saved.capture(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        return saved.getValue();
    }

    private void stubFullFormSave() throws Exception {
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            CaseManagementNote revision = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            revision.setId(600L);
            return revision;
        });
    }

    private void assertRefusedWithoutChange(String rawDraft) throws Exception {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("observationDateRejected")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(manager, never()).deleteTmpSave(any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(locks, never()).removeForSession(any(), any(), any(), any());
        // The session note is the stored revision the chart still shows: nothing on it may change.
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        assertThat(note.isSigned()).isFalse();
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(lock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"hourOfEncounterTime", "minuteOfEncounterTime"})
    void shouldClearTheSubmittedDuration_whenEveryRepeatedValueIsBlank(String field) throws Exception {
        note.setHourOfEncounterTime(5);
        note.setMinuteOfEncounterTime(6);
        request.setParameter(field, new String[]{"", ""});
        request.setParameter("observation_date", "14-Oct-2026 10:00");
        stubFullFormSave();

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote submitted = savedFullFormNote();
        assertThat(org.springframework.beans.PropertyAccessorFactory.forBeanPropertyAccess(submitted)
                .getPropertyValue(field)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"hourOfEncounterTime", "minuteOfEncounterTime"})
    void shouldPreserveTheNoteAndRawDraft_whenALaterDurationValueCannotBeParsed(String field) throws Exception {
        String rawDraft = "\nExact FAKE recovery text café  ";
        request.setParameter("caseNote_note", rawDraft);
        request.setParameter(field, new String[]{"1", "malformed"});
        request.setParameter("observation_date", "14-Oct-2026 10:00");

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteInputRejected")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        assertThat(lock.getNoteId()).isEqualTo(501L);
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-10-15 19:14:08.0", "15-Okt.-2026 19:14", "31-Feb-2026 10:00"})
    void shouldRefuseSignAndSaveWithDraft_whenEncounterDateIsUnreadable(String posted) throws Exception {
        String rawDraft = "Edited FAKE note\r\nwith an addendum  ";
        request.setParameter("caseNote_note", rawDraft);
        request.setParameter("observation_date", posted);

        assertThat(action.saveAndExit(request, response)).isEqualTo("casemgmt/closeWithError");

        assertRefusedWithoutChange(rawDraft);
    }

    @Test
    void shouldRefuseSaveWithDraft_whenEncounterDateIsUnreadable() throws Exception {
        request.setParameter("caseNote_note", "Edited FAKE note");
        request.setParameter("observation_date", "2026-10-15 19:14:08.0");

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

        assertRefusedWithoutChange("Edited FAKE note");
    }

    @Test
    @Tag("release-review")
    void shouldRefuseFutureDateBeforeWriting_whenSavingWithoutExit() throws Exception {
        stubFullFormSave();
        request.setParameter("caseNote_note", "Edited FAKE note");
        request.setParameter("observation_date", "01-Jan-2099 10:00");

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");
        verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
    }

    @Test
    void shouldSignAndSaveWithPostedDate_whenEncounterDateIsCanonical() throws Exception {
        stubFullFormSave();
        request.setParameter("observation_date", "15-Oct-2026 19:14");

        assertThat(action.saveAndExit(request, response)).isEqualTo("casemgmt/close");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("observationDateRejected")).isNull();
        CaseManagementNote saved = savedFullFormNote();
        assertThat(saved.getObservation_date()).isEqualTo(at(2026, 10, 15, 19, 14));
        assertThat(saved.isSigned()).isTrue();
    }

    @Test
    void shouldSaveCalendarDate_whenInterfaceIsFrench() throws Exception {
        stubFullFormSave();
        request.addHeader("Accept-Language", "fr-CA,fr;q=0.9");
        request.setParameter("observation_date", "03-févr.-2026 08:30");

        assertThat(action.saveAndExit(request, response)).isEqualTo("casemgmt/close");

        assertThat(savedFullFormNote().getObservation_date()).isEqualTo(at(2026, 2, 3, 8, 30));
    }

    @Test
    void shouldKeepStoredDate_whenEditorPostsNoDate() throws Exception {
        stubFullFormSave();
        request.setParameter("observation_date", "");

        assertThat(action.saveAndExit(request, response)).isEqualTo("casemgmt/close");

        assertThat(savedFullFormNote().getObservation_date()).isEqualTo(STORED_DATE);
    }

    @Test
    void shouldKeepTheEditedTextOnTheSessionForm_whenOpeningIssueSearch() {
        stubPatientDisplay();

        assertThat(issueAction.addNewIssue(request, response)).isEqualTo("casemgmt/IssueSearch");

        assertThat(form.getCaseNote_note()).isEqualTo("Edited FAKE note");
        assertThat(form.getCaseNote().getObservation_date()).isEqualTo(STORED_DATE);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepThePostedEncounterTypeOnTheSelectedNoteOnly_whenRefreshingIssues(boolean hasNote) throws Exception {
        request.setParameter("caseNote.encounter_type", "office");
        if (!hasNote) form.setCaseNote(null);

        assertThat(addIssue()).isEqualTo("casemgmt/CaseManagementEntry");

        if (hasNote) assertThat(form.getCaseNote().getEncounter_type()).isEqualTo("office");
        else assertThat(form.getCaseNote()).isNull();
    }

    /** Ticks a result of the issue search, and adds it. */
    private String addIssue() throws Exception {
        stubPatientDisplay();
        var found = new CheckIssueBoxBean();
        found.getIssue().setId(52L);
        form.setNewIssueCheckList(new CheckIssueBoxBean[]{found});
        request.setParameter("issueId", "52");
        return issueAction.issueAdd(request, response, PageRequests.messages());
    }

    @ParameterizedTest
    @ValueSource(strings = {"blank", "absent", "numeric"})
    void shouldRetainDurationEditingIntent_whenInlineIssueRefreshOrStandaloneIssueSearchRebuildsTheForm(String mode) throws Exception {
        seedDurationFields();
        String[] names = {"hourOfEncounterTime", "minuteOfEncounterTime"};
        String[] values = {"2", "17"};
        for (int i = 0; i < names.length; i++) {
            if ("absent".equals(mode)) request.removeParameter(names[i]);
            else request.setParameter(names[i], "blank".equals(mode) ? "" : values[i]);
        }
        if (!"absent".equals(mode)) request.setParameter("ajax", "true");
        request.removeParameter("observation_date");

        assertThat(addIssue()).isEqualTo("absent".equals(mode) ? "casemgmt/CaseManagementEntry" : "casemgmt/noteIssueList");

        assertThat(response.getStatus()).isEqualTo(200);
        Integer[] expected = switch (mode) {
            case "blank" -> new Integer[2];
            case "numeric" -> new Integer[]{2, 17};
            default -> new Integer[]{5, 6};
        };
        assertThat(java.util.Arrays.asList(note.getHourOfEncounterTime(), note.getMinuteOfEncounterTime()))
                .containsExactly(expected);
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        if (!"absent".equals(mode)) assertThat(request.getAttribute("caseManagementEntryForm")).isSameAs(form);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"issueAdd,hourOfEncounterTime,not-a-duration", "makeIssue,minuteOfEncounterTime,not-a-duration",
            "issueAdd,hourOfEncounterTime,' '", "makeIssue,minuteOfEncounterTime,' 2'"})
    void shouldRefuseBadInlineDurations_beforeDateTypeOrPendingIssuesChange(String operation, String field, String value) throws Exception {
        seedDurationFields();
        note.setEncounter_type("office");
        request.setParameter("observation_date", "14-Oct-2026 10:05");
        request.setParameter("newIssueId", "73");
        request.setParameter(field, value);
        var pending = new CheckIssueBoxBean[0];
        form.setNewIssueCheckList(pending);

        assertThat("makeIssue".equals(operation) ? issueAction.makeIssue(request, response)
                : issueAction.issueAdd(request, response, PageRequests.messages())).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(form.getNewIssueCheckList()).isSameAs(pending);
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        assertThat(note.getEncounter_type()).isEqualTo("office");
        assertThat(note.getHourOfEncounterTime()).isEqualTo(5);
        assertThat(note.getMinuteOfEncounterTime()).isEqualTo(6);
        verifyNoInteractions(manager);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    private void seedDurationFields() {
        note.setHourOfEncounterTime(5);
        note.setMinuteOfEncounterTime(6);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"issueChange,blank", "issueChange,numeric", "issueChange,absent",
            "issueDelete,blank", "issueDelete,numeric", "issueDelete,absent"})
    void shouldKeepDurationIntent_whenIssueStatusOrDeletionRebuildsTheEditor(String operation, String mode) throws Exception {
        seedDurationFields();
        var entry = editableIssueEntry();
        form.getIssueCheckList().add(entry);
        // Deleting an issue from an unsaved note does not call noteSave, so the fragment
        // itself must carry the submitted duration edits into the editor's session model.
        if ("issueDelete".equals(operation)) note.setId(null);
        postDurationMode(mode);
        request.setParameter("observation_date", "15-Oct-2026 19:14");
        request.setParameter("caseIssueId", "71:0");
        request.setParameter("ajax", "true");
        request.setParameter("issueCertain", "true");
        stubPatientDisplay();
        var properties = mock(io.github.carlos_emr.CarlosProperties.class);
        try (var config = mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            config.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);

            assertThat("issueChange".equals(operation) ? issueAction.issueChange(request, response)
                    : issueAction.issueDelete(request, response)).isEqualTo("casemgmt/noteIssueList");

            assertThat(response.getStatus()).isEqualTo(200);
            assertDurationMode(mode);
            assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
            assertThat(form.getCaseNote()).isSameAs(note);
            assertThat(request.getAttribute("caseManagementEntryForm")).isSameAs(form);
            if ("issueChange".equals(operation)) {
                assertThat(form.getIssueCheckList()).containsExactly(entry);
                assertThat(entry.getIssue().isCertain()).isTrue();
                assertThat(entry.getIssueDisplay().getCertain()).isEqualTo("certain");
                verify(manager).saveIssueStatus(argThat(saved -> saved.getId() == 71L && saved.isCertain()));
                verify(manager, never()).deleteUnusedIssue(any());
            } else {
                verify(manager).deleteUnusedIssue(entry.getIssue());
                assertThat(form.getIssueCheckList()).isEmpty();
                verify(manager, never()).saveIssueStatus(any());
            }
            verify(manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                    any(), any(), any(), any(), any(), any(), any());
            verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "issueChange,hourOfEncounterTime,not-a-duration", "issueChange,minuteOfEncounterTime,not-a-duration",
            "issueChange,hourOfEncounterTime,' '", "issueChange,minuteOfEncounterTime,' 2'",
            "issueDelete,hourOfEncounterTime,not-a-duration", "issueDelete,minuteOfEncounterTime,not-a-duration",
            "issueDelete,hourOfEncounterTime,' '", "issueDelete,minuteOfEncounterTime,' 2'"})
    void shouldRefuseBadDurations_beforeIssueStatusDeletionCppOrEditorMutation(String operation, String field, String value) throws Exception {
        seedDurationFields();
        var entry = editableIssueEntry();
        form.getIssueCheckList().add(entry);
        Date originalIssueDate = entry.getIssue().getUpdate_date();
        String rawDraft = "Retained FAKE duration draft\r\nwith trailing spaces  ";
        request.setParameter("caseNote_note", rawDraft);
        request.setParameter(field, value);
        request.setParameter("issueAcute", "true");
        request.setParameter("issueCertain", "true");
        request.setParameter("issueMajor", "true");
        request.setParameter("issueResolved", "true");
        request.setParameter("observation_date", "15-Oct-2026 19:14");
        request.setParameter("caseIssueId", "71:0");

        assertThat("issueChange".equals(operation) ? issueAction.issueChange(request, response)
                : issueAction.issueDelete(request, response))
                .isEqualTo("issueChange".equals(operation) ? null : "casemgmt/closeWithError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("noteInputRejected")).isEqualTo(Boolean.TRUE);
        if ("issueDelete".equals(operation)) assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertThat(form.getIssueCheckList()).containsExactly(entry);
        assertThat(entry.getIssue().isAcute()).isFalse();
        assertThat(entry.getIssue().isCertain()).isFalse();
        assertThat(entry.getIssue().isMajor()).isFalse();
        assertThat(entry.getIssue().isResolved()).isFalse();
        assertThat(entry.getIssue().getUpdate_date()).isEqualTo(originalIssueDate);
        assertThat(entry.getIssueDisplay().getAcute()).isEqualTo("chronic");
        assertThat(entry.getIssueDisplay().getCertain()).isEqualTo("uncertain");
        assertThat(entry.getIssueDisplay().getMajor()).isEqualTo("not major");
        assertThat(entry.getIssueDisplay().getResolved()).isEqualTo("unresolved");
        assertDurationMode("absent");
        assertThat(form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Original FAKE note");
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        assertThat(note.isSigned()).isFalse();
        assertThat(request.getSession().getAttribute("casemgmtNoteLock101")).isSameAs(lock);
        verifyNoInteractions(manager);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(locks, never()).removeForSession(any(), any(), any(), any());
    }

    private CheckBoxBean editableIssueEntry() {
        var issue = spy(new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue());
        issue.setId(71L);
        issue.setDemographic_no(101);
        issue.setUpdate_date(STORED_DATE);
        when(manager.canWriteIssue(any(), same(issue), eq(7))).thenReturn(true);
        var issues = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class);
        when(issues.findById(71L)).thenReturn(issue);
        registerMock(CaseManagementIssueDAO.class, issues);
        var display = new IssueDisplay();
        display.setAcute("chronic");
        display.setCertain("uncertain");
        display.setMajor("not major");
        display.setResolved("unresolved");
        var entry = new CheckBoxBean();
        entry.setIssue(issue);
        entry.setIssueDisplay(display);
        return entry;
    }

    private void postDurationMode(String mode) {
        String[] names = {"hourOfEncounterTime", "minuteOfEncounterTime"};
        String[] values = {"2", "17"};
        for (int i = 0; i < names.length; i++) {
            if ("absent".equals(mode)) request.removeParameter(names[i]);
            else request.setParameter(names[i], "blank".equals(mode) ? "" : values[i]);
        }
    }

    private void assertDurationMode(String mode) {
        Integer[] expected = switch (mode) {
            case "blank" -> new Integer[2];
            case "numeric" -> new Integer[]{2, 17};
            default -> new Integer[]{5, 6};
        };
        assertThat(java.util.Arrays.asList(note.getHourOfEncounterTime(), note.getMinuteOfEncounterTime()))
                .containsExactly(expected);
    }

    private void stubPatientDisplay() {
        when(manager.getDemoName(anyString())).thenReturn("");
        when(manager.getDemoAge(anyString())).thenReturn("");
        when(manager.getDemoDOB(anyString())).thenReturn("");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "2026-10-15 19:14:08.0"})
    void shouldKeepStoredDate_whenIssueAddPostsNoReadableDate(String posted) throws Exception {
        // IssueSearch.jsp, the only page that adds an issue this way, posts no date at all. Nulling
        // the note's date here made the next save stamp "now" over the stored encounter date.
        if (posted == null) request.removeParameter("observation_date");
        else request.setParameter("observation_date", posted);

        assertThat(addIssue()).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
    }

    @Test
    void shouldTakePostedDate_whenIssueAddPostsReadableDate() throws Exception {
        request.setParameter("observation_date", "14-Oct-2026 10:05");

        assertThat(addIssue()).isEqualTo("casemgmt/CaseManagementEntry");

        assertThat(note.getObservation_date()).isEqualTo(at(2026, 10, 14, 10, 5));
    }

    @Test
    void shouldRefuseNoteSwitchSaveBeforeLoadingNote_whenEncounterDateIsUnreadable() throws Exception {
        request.setParameter("obsDate", "2026-10-15 19:14:08.0");

        assertThat(action.ajaxsave(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).getNote(any());
        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        verify(manager, never()).saveAndUpdateCaseIssues(any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
    }

    @Test
    void shouldPreserveIndentationAndSignatureNewline_whenSwitchingNotes() throws Exception {
        String text = "  Follow up\n    Findings\n[Signed by FAKE provider]\n";
        request.setParameter("noteTxt", text);
        request.setParameter("obsDate", "15-Oct-2026 19:14");
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call ->
                new CaseManagementManager.CompactSaveResult(call.getArgument(1), call.getArgument(2)));

        action.ajaxsave(request, response);

        ArgumentCaptor<CaseManagementNote> saved = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveCompactNoteRevision(any(), saved.capture(), anyList(), any());
        assertThat(saved.getValue().getNote()).isEqualTo(text);
        assertThat(request.getAttribute("noteTxt")).isEqualTo(text);
    }

    @Test
    void shouldRefuseBlankText_whenSwitchingNotes() throws Exception {
        request.setParameter("noteTxt", "  \n\t");

        assertThat(action.ajaxsave(request, response)).isNull();

        verify(manager, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
    }

    @Test
    void shouldSaveCanonicalDateOnNoteSwitch_whenInterfaceIsFrench() throws Exception {
        // The editor now renders English months; the switch save used to read them in the
        // browser's language, where "Oct" is not a month.
        request.addHeader("Accept-Language", "fr-CA,fr;q=0.9");
        request.setParameter("obsDate", "15-Oct-2026 19:14");
        when(manager.saveCompactNoteRevision(any(), any(), anyList(), any())).thenAnswer(call ->
                new CaseManagementManager.CompactSaveResult(call.getArgument(1), call.getArgument(2)));

        action.ajaxsave(request, response);

        ArgumentCaptor<CaseManagementNote> saved = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(manager).saveCompactNoteRevision(any(), saved.capture(), anyList(), any());
        assertThat(saved.getValue().getObservation_date()).isEqualTo(at(2026, 10, 15, 19, 14));
        assertThat(response.getStatus()).isEqualTo(200);
    }
    @ParameterizedTest
    @ValueSource(strings={"save","sign","verify"})
    void shouldRefuseFutureDateWithDraftBeforePersistence(String operation) throws Exception {
        String draft="FAKE future visit draft\r\nretained";request.setParameter("caseNote_note",draft);
        request.setParameter("observation_date", "01-Jan-2099 10:00");
        if ("verify".equals(operation)) request.setParameter("verify","on");
        String result="save".equals(operation)?action.save(request, response):action.saveAndExit(request, response);
        assertThat(result).isEqualTo("casemgmt/closeWithError");assertRefusedWithoutChange(draft);
        assertThat(request.getAttribute("DateError")).isNotNull();
    }

    @Test
    void shouldRefuseFutureNoteSwitchDate_beforeLoadingOrChangingNote() throws Exception {
        request.setParameter("obsDate","01-Jan-2099 10:00");
        assertThat(action.ajaxsave(request, response)).isNull();assertThat(response.getStatus()).isEqualTo(400);
        verify(manager,never()).getNote(any());verify(manager,never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);assertThat(note.isSigned()).isFalse();
    }

    @Test
    void shouldKeepDraftDate_whenIssueAddPostsFutureDate() throws Exception {
        request.setParameter("observation_date", "01-Jan-2099 10:00");
        assertThat(addIssue()).isEqualTo("casemgmt/closeWithError");assertThat(response.getStatus()).isEqualTo(400);
        assertThat(note.getObservation_date()).isEqualTo(STORED_DATE);
        verify(manager,never()).addCaseIssues(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"01-Jan-2099 10:00", "2026-10-15 19:14:08.0"})
    void shouldRefuseInvalidDateBeforeDeletingIssueOrChangingSession(String posted) throws Exception {
        var issue = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue();
        issue.setId(71L);
        issue.setDemographic_no(101);
        var entry = new CheckBoxBean();
        entry.setIssue(issue);
        form.getIssueCheckList().add(entry);
        request.setParameter("caseIssueId", "71:0");
        request.setParameter("observation_date", posted);

        assertThat(issueAction.issueDelete(request, response)).isEqualTo("casemgmt/closeWithError");

        assertRefusedWithoutChange("Edited FAKE note");
        assertThat(form.getIssueCheckList()).containsExactly(entry);
        verify(manager, never()).deleteUnusedIssue(any());
        verify(manager, never()).deleteIssueById(any());
        verify(manager, never()).removeIssueFromCPP(any(), any());
        verify(manager, never()).saveAndUpdateCaseIssues(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "14-Oct-2026 10:05"})
    void shouldKeepIssueDeletionAvailableWithValidOrOmittedDate(String posted) throws Exception {
        var entry = editableIssueEntry();
        var issue = entry.getIssue();
        form.getIssueCheckList().add(entry);
        // Issues can be removed while the editor holds a new, as-yet-unsaved note.
        note.setId(null);
        request.setParameter("caseIssueId", "71:0");
        if (posted == null) request.removeParameter("observation_date");
        else request.setParameter("observation_date", posted);
        stubPatientDisplay();
        var properties = mock(io.github.carlos_emr.CarlosProperties.class);
        try (var config = mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            config.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);

            assertThat(issueAction.issueDelete(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

            assertThat(response.getStatus()).isEqualTo(200);
            verify(manager).deleteUnusedIssue(issue);
            assertThat(form.getIssueCheckList()).isEmpty();
        }
    }

}
