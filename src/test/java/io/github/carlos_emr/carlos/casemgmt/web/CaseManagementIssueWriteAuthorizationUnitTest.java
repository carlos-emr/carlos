/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.util.ArrayList;
import java.util.List;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Checks the real dispatch path before the clinical issue write is reached. */
@Tag("unit")
@Tag("release-review")
class CaseManagementIssueWriteAuthorizationUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @Test
    void shouldRefuseIssueChangeBeforePersistence_whenCallerHasOnlyDemographicRead() throws Exception {
        var request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        request.setParameter("demographicNo", "101");
        request.setParameter("issueResolved", "true");
        request.getSession().setAttribute("userrole", "read-only");
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        var permissions = mock(SecurityInfoManager.class);
        when(permissions.hasPrivilege(user, "_demographic", "r", null)).thenReturn(true);
        var manager = mock(CaseManagementManager.class);
        var action = newController(CaseManagementIssueController.class, manager, permissions);
        var form = new CaseManagementEntryFormBean();
        form.setIssueCheckList(new ArrayList<>(List.of(new CheckBoxBean())));
        request.getSession().setAttribute("caseManagementEntryForm101", form);
        request.setParameter("caseIssueId", "91");
        // Stop at the first attempted write so unrelated rendering cannot hide a missing gate.
        doThrow(new SecurityException("Synthetic unauthorized storage access"))
                .when(manager).saveIssueStatus(any());

        assertThatThrownBy(() -> action.issueChange(request, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        verify(manager, never()).saveIssueStatus(any());
        verify(manager, never()).saveAndUpdateCaseIssues(any());
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"makeIssue","issueAdd","issueDelete","issueChange","submitChangeDiagnosis","ajaxChangeDiagnosis"})
    void shouldRefuseEveryIssueMutationBeforeRestoringSession_whenCallerHasNoIssueWrite(String method) throws Exception {
        var request=new MockHttpServletRequest("POST","/CaseManagementEntry");
        request.setParameter("demographicNo","101");
        var user=mock(LoggedInInfo.class);LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),user);
        var permissions=mock(SecurityInfoManager.class);
        when(permissions.hasPrivilege(user,"_demographic","r",null)).thenReturn(true);
        when(permissions.hasPrivilege(user,"_demographic","r","101")).thenReturn(true);
        var manager=mock(CaseManagementManager.class);
        var action = newController(CaseManagementIssueController.class, manager, permissions);
        assertThatThrownBy(() -> PageRequests.call(action, method, request, new MockHttpServletResponse(), PageRequests.messages()))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(manager);
        org.assertj.core.api.Assertions.assertThat(request.getSession().getAttribute("issueStatusChanged")).isNull();
    }

    @Test
    void shouldRefuseLockedPatientBeforeSessionMutation_whenCallerHasIssueWrite() throws Exception {
        var fixture=issueFixture(false);
        assertThatThrownBy(() -> fixture.action.issueChange(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_casemgmt.issues)");
        verifyNoInteractions(fixture.manager);
        org.assertj.core.api.Assertions.assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    /**
     * Each refusal names the object that was missing. A user without demographic read was told they lacked
     * {@code _casemgmt.issues}, which their administrator could grant without unblocking them.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"_demographic,r", "_casemgmt.issues,w"})
    void shouldNameTheMissingObject_whenAnIssueChangeIsRefused(String object, String privilege) throws Exception {
        var fixture = issueFixture(true);
        var user = LoggedInInfo.getLoggedInInfoFromSession(request);
        var permissions = mock(SecurityInfoManager.class);
        when(permissions.hasPrivilege(user, "_demographic", "r", "101")).thenReturn(true);
        when(permissions.hasPrivilege(user, "_casemgmt.issues", "w", "101")).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        when(permissions.hasPrivilege(user, object, privilege, "101")).thenReturn(false);
        var action = newController(CaseManagementIssueController.class, fixture.manager, permissions);

        assertThatThrownBy(() -> action.issueChange(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + object + ")");
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    @Test
    void shouldPersistIssueChange_whenCallerHasWriteAndPatientAccess() throws Exception {
        var fixture=issueFixture(true);
        assertThat(fixture.action.issueChange(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        verify(fixture.manager).saveIssueStatus(any());
        org.assertj.core.api.Assertions.assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"issueChange", "issueDelete"})
    void shouldWriteTheClickedIssue_afterTheChecklistWasReordered(String operation) throws Exception {
        var fixture = diagnosisFixture();
        fixture.form.getCaseNote().setDemographic_no("101");
        var target = fixture.form.getIssueCheckList().getFirst();
        var other = new CheckBoxBean();
        other.getIssue().setId(92L);
        other.getIssue().setDemographic_no(101);
        // Initially the clicked issue had index 0. A refresh inserted this row first.
        fixture.form.getIssueCheckList().addFirst(other);
        request.setParameter("lineId", "0");
        request.setParameter("deleteId", "0");
        request.setParameter("issueCheckList[0].issue.acute", "true");
        target.getIssue().setMajor(true);

        if ("issueChange".equals(operation)) {
            assertThat(fixture.action.issueChange(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
            verify(fixture.manager).saveIssueStatus(target.getIssue());
            assertThat(fixture.form.getIssueCheckList()).containsExactly(other, target);
            assertThat(target.getIssue().isResolved()).isTrue();
            assertThat(target.getIssue().isMajor()).isTrue();
            assertThat(target.getIssue().isAcute()).isFalse();
            assertThat(other.getIssue().isResolved()).isFalse();
        } else {
            assertThat(fixture.action.issueDelete(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
            verify(fixture.manager).deleteUnusedIssue(target.getIssue());
            assertThat(fixture.form.getIssueCheckList()).containsExactly(other);
        }
    }

    @Test
    void shouldRefuseCrossPatientSessionIssue_evenWithWriteAccess() throws Exception {
        var fixture=issueFixture(true);fixture.form.getIssueCheckList().get(0).getIssue().setDemographic_no(102);
        assertThatThrownBy(() -> fixture.action.issueChange(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(fixture.manager);
    }

    @Test
    void shouldRefuseCrossPatientSessionNote_evenWithWriteAccess() throws Exception {
        var fixture = issueFixture(true);
        var note = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote();
        note.setDemographic_no("102");
        fixture.form.setCaseNote(note);
        assertThatThrownBy(() -> fixture.action.issueChange(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(fixture.manager);
    }

    @Test
    void shouldRefuseMalformedPatientScope_beforeSessionOrClinicalWrite() throws Exception {
        var fixture = issueFixture(true);
        request.setParameter("demographicNo", "101<script>");
        assertThatThrownBy(() -> fixture.action.issueChange(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(fixture.manager);
        org.assertj.core.api.Assertions.assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"GET","HEAD","PUT"})
    void shouldRefuseNonPostIssueChanges_beforeAnyWrite(String method) throws Exception {
        var fixture=issueFixture(true);request.setMethod(method);
        assertThat(fixture.action.issueChange(request, response)).isNull();
        org.assertj.core.api.Assertions.assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(fixture.manager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldRefuseIssueDeletionBeforeAnyMutation_whenAnExistingNoteCannotBeSaved(String deniedObject) throws Exception {
        var fixture = issueFixture(true);
        var permissions = fixture.permissions;
        var user = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(permissions.hasPrivilege(user, "_eChart", "w", "101")).thenReturn(true);
        when(permissions.hasPrivilege(user, "_casemgmt.notes", "w", "101")).thenReturn(true);
        when(permissions.hasPrivilege(user, deniedObject, "w", "101")).thenReturn(false);
        CaseManagementNote note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no("101");
        note.setNote("Existing clinical text");
        fixture.form.setCaseNote(note);
        var existingIssues = fixture.form.getIssueCheckList();

        assertThat(fixture.action.issueDelete(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList()).isSameAs(existingIssues).hasSize(1);
        assertThat(note.getNote()).isEqualTo("Existing clinical text");
        assertThat(request.getAttribute("change_flag")).isNull();
    }

    @Test
    void shouldKeepIssueOnlyDeletionAvailable_whenTheEditorHasNoPersistedNote() throws Exception {
        var fixture = issueFixture(true);
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no("101");
        note.setNote("Unsaved editor text");
        fixture.form.setCaseNote(note);
        when(fixture.manager.getDemoName(anyString())).thenReturn("");
        when(fixture.manager.getDemoAge(anyString())).thenReturn("");
        when(fixture.manager.getDemoDOB(anyString())).thenReturn("");
        var issue = fixture.form.getIssueCheckList().getFirst().getIssue();
        var properties = mock(io.github.carlos_emr.CarlosProperties.class);
        try (var config = mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            config.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);

            assertThat(fixture.action.issueDelete(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        }

        assertThat(response.getStatus()).isEqualTo(200);
        verify(fixture.manager).deleteUnusedIssue(issue);
        assertThat(fixture.form.getIssueCheckList()).isEmpty();
        assertThat(note.getNote()).isEqualTo("Unsaved editor text");
        verify(fixture.manager, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"missingSession", "missingDatabase", "takenOver", "rotatedSession"})
    void shouldRefuseIssueDeletionBeforeAnyMutation_whenTheExistingNoteLockIsInvalid(String scenario) throws Exception {
        var fixture = issueFixture(true);
        var permissions = fixture.permissions;
        var user = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(permissions.hasPrivilege(user, "_eChart", "w", "101")).thenReturn(true);
        when(permissions.hasPrivilege(user, "_casemgmt.notes", "w", "101")).thenReturn(true);
        CaseManagementNote note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no("101");
        note.setNote("Existing clinical text");
        note.setHourOfEncounterTime(1);
        fixture.form.setCaseNote(note);
        request.setParameter("hourOfEncounterTime", "3");
        var existingIssues = fixture.form.getIssueCheckList();
        var locks = mock(CasemgmtNoteLockDao.class);
        registerMock(CasemgmtNoteLockDao.class, locks);
        var captured = new CasemgmtNoteLock();
        captured.setId(75L);
        captured.setNoteId(501L);
        captured.setSessionId("rotatedSession".equals(scenario) ? "previous-session" : request.getSession().getId());
        if (!"missingSession".equals(scenario)) {
            request.getSession().setAttribute("casemgmtNoteLock101", captured);
        }
        if (!"missingDatabase".equals(scenario)) {
            var stored = new CasemgmtNoteLock();
            stored.setSessionId("takenOver".equals(scenario) ? "another-session" : captured.getSessionId());
            when(locks.find(75L)).thenReturn(stored);
        }

        assertThat(fixture.action.issueDelete(request, response)).isEqualTo("casemgmt/closeWithError");

        assertThat(response.getStatus()).isEqualTo(409);
        verify(fixture.manager).isClientInProgramDomain("999998", "101");
        verify(fixture.manager).hasAccessRight("note-read-only", "access", "999998", "101", "0");
        verifyNoMoreInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList()).isSameAs(existingIssues).hasSize(1);
        assertThat(note.getNote()).isEqualTo("Existing clinical text");
        assertThat(note.getHourOfEncounterTime()).isEqualTo(1);
        assertThat(request.getAttribute("change_flag")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "\t\r\n"})
    void shouldRefuseIssueDeletionBeforeAnyMutation_whenTheRequiredNoteTextIsBlank(String text) throws Exception {
        var fixture = issueFixture(true);
        var permissions = fixture.permissions;
        var user = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(permissions.hasPrivilege(user, "_eChart", "w", "101")).thenReturn(true);
        when(permissions.hasPrivilege(user, "_casemgmt.notes", "w", "101")).thenReturn(true);
        CaseManagementNote note = new CaseManagementNote();
        note.setId(501L);
        note.setDemographic_no("101");
        note.setNote("Existing clinical text");
        fixture.form.setCaseNote(note);
        if (text == null) {
            request.removeParameter("caseNote_note");
        } else {
            request.setParameter("caseNote_note", text);
        }
        var captured = new CasemgmtNoteLock();
        captured.setId(75L);
        captured.setNoteId(501L);
        captured.setSessionId(request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock101", captured);
        var locks = mock(CasemgmtNoteLockDao.class);
        when(locks.find(75L)).thenReturn(captured);
        registerMock(CasemgmtNoteLockDao.class, locks);
        var existingIssues = fixture.form.getIssueCheckList();

        assertThat(fixture.action.issueDelete(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        verify(fixture.manager).isClientInProgramDomain("999998", "101");
        verify(fixture.manager).hasAccessRight("note-read-only", "access", "999998", "101", "0");
        verifyNoMoreInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList()).isSameAs(existingIssues).hasSize(1);
        assertThat(fixture.form.getCaseNote()).isSameAs(note);
        assertThat(note.getNote()).isEqualTo("Existing clinical text");
        assertThat(request.getAttribute("change_flag")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"issueChange", "issueDelete", "ajaxChangeDiagnosis", "submitChangeDiagnosis"})
    void shouldRefuseIssueMutationWithoutModelMutation_whenFreshIssuePermissionIsDenied(String operation) {
        var fixture = issueFixture(true);
        request.getSession().setAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".101", "23");
        var rendered = fixture.form.getIssueCheckList().get(0).getIssue();
        var fresh = spy(new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue());
        fresh.setId(91L);
        fresh.setDemographic_no(101);
        var issues = fixture.issues;
        when(issues.findById(91L)).thenReturn(fresh);

        var note = new CaseManagementNote();
        note.setDemographic_no("101");
        fixture.form.setCaseNote(note);
        request.setParameter("changeDiagnosisIssueId", "91:0");
        request.setParameter("newIssueId", "52");
        when(fixture.manager.getDemoName(anyString())).thenReturn("");
        when(fixture.manager.getDemoAge(anyString())).thenReturn("");
        when(fixture.manager.getDemoDOB(anyString())).thenReturn("");
        ThrowingCallable mutation = switch (operation) {
            case "issueChange" -> () -> fixture.action.issueChange(request, response);
            case "issueDelete" -> () -> fixture.action.issueDelete(request, response);
            case "ajaxChangeDiagnosis" -> () -> fixture.action.ajaxChangeDiagnosis(request, response);
            default -> () -> fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages());
        };
        assertThatThrownBy(mutation).isInstanceOf(SecurityException.class);

        verify(fixture.manager).canWriteIssue(any(), same(fresh), eq(23));
        verifyNoMoreInteractions(fixture.manager);
        assertThat(fresh.isResolved()).isFalse();
        assertThat(rendered.isResolved()).isFalse();
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue()).isSameAs(rendered);
    }

    record Fixture(CaseManagementIssueController action,
                   CaseManagementEntryController entryAction,
                   CaseManagementManager manager,
                   CaseManagementEntryFormBean form,
                   SecurityInfoManager permissions,
                   io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO issues) {}

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" "})
    void shouldUseClinicProgram_whenLegacyEditorHasNoCapturedProgram(String capturedProgram) {
        var fixture = diagnosisFixture();
        request.getSession().removeAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".101");
        if (capturedProgram != null) request.getSession().setAttribute(
                io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".101", capturedProgram);
        var programs = mock(io.github.carlos_emr.carlos.encounter.data.EctProgramManager.class);
        when(programs.getProgramBeans("999998", null)).thenReturn(List.of(new io.github.carlos_emr.carlos.util.LabelValueBean("Default", "23")));
        when(programs.getDefaultProgramId("999998")).thenReturn(23);
        var context = mock(org.springframework.web.context.WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        request.getServletContext().setAttribute(org.springframework.web.context.WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        var issue = fixture.form.getIssueCheckList().get(0).getIssue();
        fixture.form.setNewIssueCheckList(null);
        assertThat(fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages()))
                .isEqualTo("casemgmt/IssueSearch");
        verify(fixture.manager).canWriteIssue(any(), same(issue), eq(0));
        verify(fixture.manager, never()).canWriteIssue(any(), same(issue), eq(23));
        verifyNoInteractions(programs);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPersistDiagnosisReplacement_whenCurrentIssueWriteIsAllowed(boolean ajax) {
        var fixture = diagnosisFixture();
        var replacement = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        replacement.setId(52L);
        replacement.setRole("nurse");
        replacement.setDescription("Replacement diagnosis");
        replacement.setCode("R52");
        when(fixture.manager.getIssue("52")).thenReturn(replacement);
        var issue = fixture.form.getIssueCheckList().get(0).getIssue();
        var stored = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue();
        when(fixture.manager.changeDiagnosis(same(issue), eq(52L))).thenReturn(stored);

        assertThat(ajax ? fixture.action.ajaxChangeDiagnosis(request, response) : fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages()))
                .isEqualTo(ajax ? "casemgmt/noteIssueList" : "casemgmt/CaseManagementEntry");

        verify(fixture.manager).canWriteIssue(any(), same(issue), eq(0));
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue()).isSameAs(stored);
        if (ajax) assertThat(fixture.form.getCaseNote().getIssues()).containsExactly(stored);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldReplaceTheClickedDiagnosis_whenTheChecklistReordersBeforeSubmission(boolean ajax) {
        var fixture = diagnosisFixture();
        var clicked = fixture.form.getIssueCheckList().getFirst();
        var other = new CheckBoxBean();
        var otherIssue = spy(other.getIssue());
        otherIssue.setId(92L);
        otherIssue.setDemographic_no(101);
        otherIssue.setIssue(clicked.getIssue().getIssue());
        when(fixture.manager.canWriteIssue(any(), same(otherIssue), anyInt())).thenReturn(true);
        other.setIssue(otherIssue);
        var issues = fixture.issues;
        when(issues.findById(92L)).thenReturn(otherIssue);
        fixture.form.getIssueCheckList().addFirst(other);
        var replacement = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        replacement.setId(52L);
        replacement.setRole("nurse");
        replacement.setDescription("Replacement diagnosis");
        when(fixture.manager.getIssue("52")).thenReturn(replacement);
        var stored = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue();
        when(fixture.manager.changeDiagnosis(same(clicked.getIssue()), eq(52L))).thenReturn(stored);

        assertThat(ajax ? fixture.action.ajaxChangeDiagnosis(request, response) : fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages()))
                .isEqualTo(ajax ? "casemgmt/noteIssueList" : "casemgmt/CaseManagementEntry");
        assertThat(clicked.getIssue()).isSameAs(stored);
        assertThat(other.getIssue()).isSameAs(otherIssue);
    }

    @Test
    void shouldKeepTheClickedIssueIdAcrossLegacyDiagnosisSearch() {
        var fixture = diagnosisFixture();
        request.setParameter("searString", "");
        when(fixture.manager.searchIssues("999998", "0", "")).thenReturn(List.of());

        assertThat(fixture.action.changeDiagnosis(request, response)).isEqualTo("casemgmt/IssueSearch");
        assertThat(request.getAttribute("changeDiagnosisIssueId")).isEqualTo("91:0");
        request.removeAttribute("changeDiagnosisIssueId");
        request.setParameter("change_diagnosis", "true");

        assertThat(fixture.action.issueSearch(request, response, PageRequests.messages()))
                .isEqualTo("casemgmt/IssueSearch");
        assertThat(request.getAttribute("changeDiagnosisIssueId")).isEqualTo("91:0");
        verify(fixture.manager, never()).changeDiagnosis(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,missing", "false,missing", "true,duplicate", "false,duplicate"})
    void shouldRefuseAnAmbiguousOrObsoleteDiagnosisSelection(boolean ajax, String scenario) {
        var fixture = diagnosisFixture();
        if ("duplicate".equals(scenario)) {
            request.setParameter("changeDiagnosisIssueId", "91:0", "92:0");
        } else {
            request.removeParameter("changeDiagnosisIssueId");
            request.setParameter("change_diagnosis_id", "0");
        }

        assertThat(ajax ? fixture.action.ajaxChangeDiagnosis(request, response) : fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages()))
                .isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRetainDiagnosisWithoutWriting_whenReplacementDoesNotExist(boolean ajax) {
        var fixture = diagnosisFixture();
        var issue = fixture.form.getIssueCheckList().get(0).getIssue();
        var original = issue.getIssue();

        assertThat(ajax ? fixture.action.ajaxChangeDiagnosis(request, response) : fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages())).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(issue.getIssue()).isSameAs(original);
        verify(fixture.manager, never()).changeDiagnosis(any(), any());
    }

    private Fixture diagnosisFixture() {
        var fixture = issueFixture(true);
        when(fixture.manager.canWriteIssue(any(), argThat(issue -> issue != null
                && issue.getIssue() != null && "nurse".equals(issue.getIssue().getRole())), anyInt())).thenReturn(true);
        fixture.form.setCaseNote(new CaseManagementNote());
        fixture.form.getIssueCheckList().get(0).setChecked("on");
        var original = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        original.setDescription("Original diagnosis");
        original.setRole("nurse");
        fixture.form.getIssueCheckList().get(0).getIssue().setIssue(original);
        var found = new CheckIssueBoxBean();
        found.getIssue().setId(52L);
        fixture.form.setNewIssueCheckList(new CheckIssueBoxBean[]{found});
        request.setParameter("issueId", "52");
        request.setParameter("changeDiagnosisIssueId", "91:0");
        request.setParameter("newIssueId", "52");
        when(fixture.manager.getDemoName(anyString())).thenReturn("");
        when(fixture.manager.getDemoAge(anyString())).thenReturn("");
        when(fixture.manager.getDemoDOB(anyString())).thenReturn("");
        return fixture;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"cancel", "issueSearch"})
    void shouldRefuseWithoutTouchingTheChart_whenTheSessionHasNoLogin(String method) {
        var fixture = issueFixture(true);
        request.getSession().removeAttribute(new LoggedInInfo().LOGGED_IN_INFO_KEY);
        ThrowingCallable call = "cancel".equals(method) ? () -> fixture.entryAction.cancel(request, response) : () -> fixture.action.issueSearch(request, response, PageRequests.messages());

        assertThatThrownBy(call).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(fixture.manager);
        assertThat(request.getSession().getAttribute("caseManagementEntryForm101")).isSameAs(fixture.form);
    }

    Fixture issueFixture(boolean accessible) {
        request=new MockHttpServletRequest("POST","/CaseManagementEntry");
        request.setParameter("demographicNo","101");
        request.setParameter("issueResolved","true");request.getSession().setAttribute("userrole","doctor");
        var user=mock(LoggedInInfo.class);when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),user);
        var permissions=mock(SecurityInfoManager.class);
        when(permissions.hasPrivilege(user,"_demographic","r","101")).thenReturn(true);
        when(permissions.hasPrivilege(user,"_casemgmt.issues","w","101")).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(user,101)).thenReturn(accessible);
        var manager=mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", "101")).thenReturn(true);
        var form=new CaseManagementEntryFormBean();var box=new CheckBoxBean();
        var issue = spy(box.getIssue());
        issue.setId(91L);
        issue.setDemographic_no(101);
        when(manager.canWriteIssue(eq(user), same(issue), anyInt())).thenReturn(true);
        box.setIssue(issue);
        var issues = mock(io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO.class);
        when(issues.findById(91L)).thenReturn(issue);
        form.setIssueCheckList(new ArrayList<>(List.of(box)));
        request.getSession().setAttribute("caseManagementEntryForm101",form);
        request.setParameter("caseIssueId", "91:0");
        request.getSession().setAttribute(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.class.getName() + ".101", "0");
        response = new MockHttpServletResponse();
        // The page's issue list has tests of its own.
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramDao.class);
        if (accessible) {
            var doctorRole = new Secuserrole();
            doctorRole.setRoleName("doctor");
            when(permissions.getRoles(user)).thenReturn(List.of(doctorRole));
            var issueWrite = new SecObjPrivilege();
            issueWrite.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.issues"));
            issueWrite.setPrivilege("w");
            when(privileges.findByObjectNames(List.of("_casemgmt.issues"))).thenReturn(List.of(issueWrite));
        }
        var issueListLoader = mock(CaseManagementIssueListLoader.class);
        var action = newController(CaseManagementIssueController.class, manager, permissions, issues, issueListLoader);
        var entryAction = newController(CaseManagementEntryController.class, manager, permissions, issues, issueListLoader);
        return new Fixture(action, entryAction, manager, form, permissions, issues);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRefuseUnwritableReplacementBeforeMutation_whenOnlyTheCurrentRoleIsAllowed(boolean ajax) {
        var fixture = diagnosisFixture();
        var original = fixture.form.getIssueCheckList().get(0).getIssue();
        var diagnosis = original.getIssue();
        var replacement = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        replacement.setId(52L);
        replacement.setRole("doctor");
        when(fixture.manager.getIssue("52")).thenReturn(replacement);
        org.assertj.core.api.ThrowableAssert.ThrowingCallable change = ajax
                ? () -> fixture.action.ajaxChangeDiagnosis(request, response) : () -> fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages());
        assertThatThrownBy(change)
                .isInstanceOf(SecurityException.class);
        assertThat(original.getIssue()).isSameAs(diagnosis);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue()).isSameAs(original);
        verify(fixture.manager, never()).changeDiagnosis(any(), any());
    }

    @Test
    void shouldRejectMissingSessionNoteBeforeMutation_whenChangingDiagnosisViaAjax() {
        var fixture = diagnosisFixture();
        fixture.form.setCaseNote(null);
        assertThat(fixture.action.ajaxChangeDiagnosis(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verify(fixture.manager, never()).changeDiagnosis(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"missing-selection", "missing-id", "deleted", "other-patient"})
    void shouldRefuseStaleDiagnosisSelectionWithoutWrites_whenStoredIdentityIsUnavailable(String scenario) {
        var fixture = diagnosisFixture();
        var original = fixture.form.getIssueCheckList().get(0).getIssue();
        var dao = fixture.issues;
        switch (scenario) {
            case "missing-selection" -> request.setParameter("changeDiagnosisIssueId", "93:0");
            case "missing-id" -> original.setId(null);
            case "deleted" -> when(dao.findById(91L)).thenReturn(null);
            default -> {
                var otherPatient = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue();
                otherPatient.setDemographic_no(202);
                when(dao.findById(91L)).thenReturn(otherPatient);
            }
        }

        if ("missing-selection".equals(scenario) || "missing-id".equals(scenario)) {
            assertThat(fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages())).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
        } else {
            assertThatThrownBy(() -> fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages())).isInstanceOf(SecurityException.class);
        }

        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue()).isSameAs(original);
        assertThat(original.isResolved()).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"submit,not-an-id", "submit,-1", "submit,99",
            "ajax,not-an-id", "ajax,-1", "ajax,99", "status,not-an-id", "status,-1", "status,999",
            "delete,not-an-id", "delete,-1", "delete,999"})
    void shouldRejectInvalidIssueReferenceWithoutWrites_whenChangingDiagnosisOrStatus(String operation, String id) throws Exception {
        var fixture = diagnosisFixture();
        request.setParameter("changeDiagnosisIssueId", id);
        request.setParameter("caseIssueId", id);

        String result = switch (operation) {
            case "submit" -> fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages());
            case "ajax" -> fixture.action.ajaxChangeDiagnosis(request, response);
            case "delete" -> fixture.action.issueDelete(request, response);
            default -> fixture.action.issueChange(request, response);
        };

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"issueChange", "issueDelete"})
    void shouldRefuseIndexOnlyRequests_whenNoPatientIssueIdentityWasSubmitted(String operation) throws Exception {
        var fixture = diagnosisFixture();
        request.removeParameter("caseIssueId");
        request.setParameter("lineId", "0");
        request.setParameter("deleteId", "0");

        assertThat("issueChange".equals(operation) ? fixture.action.issueChange(request, response) : fixture.action.issueDelete(request, response))
                .isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
    }

    @Test
    void shouldRefuseInvalidIssueStatus_beforeChangingAnyFlag() throws Exception {
        var fixture = diagnosisFixture();
        request.setParameter("issueMajor", "unknown");

        assertThat(fixture.action.issueChange(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().getFirst().getIssue().isResolved()).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"submit,missing-list", "ajax,missing-form", "ajax,missing-list",
            "status,missing-form", "status,missing-list"})
    void shouldRejectMissingIssueEditorWithoutWrites_whenTheSessionOrBoundListIsStale(String operation, String scenario) throws Exception {
        var fixture = diagnosisFixture();
        if (scenario.equals("missing-form")) request.getSession().removeAttribute("caseManagementEntryForm101");
        else fixture.form.setIssueCheckList(null);

        String result = switch (operation) {
            case "submit" -> fixture.action.submitChangeDiagnosis(request, response, PageRequests.messages());
            case "ajax" -> fixture.action.ajaxChangeDiagnosis(request, response);
            default -> fixture.action.issueChange(request, response);
        };

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
    }

    @Test
    void shouldLeaveDiagnosisUnchanged_whenAjaxHasNoReplacement() {
        var fixture = diagnosisFixture();
        request.removeParameter("newIssueId");
        assertThat(fixture.action.ajaxChangeDiagnosis(request, response)).isEqualTo("casemgmt/noteIssueList");
        verify(fixture.manager, never()).changeDiagnosis(any(), any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "   ", "abc", "-1", "0", "00", "+5", "12.3", "99999999999999999999"})
    void shouldRejectMalformedNewIssueIdWithoutLookup_whenChangingDiagnosisViaAjax(String newIssueId) {
        var fixture = diagnosisFixture();
        request.setParameter("newIssueId", newIssueId);

        assertThat(fixture.action.ajaxChangeDiagnosis(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
    }

    @Test
    void shouldRejectInvalidDurationBeforeChangingIssueStatus() throws Exception {
        var fixture = diagnosisFixture();
        request.setParameter("hourOfEncounterTime", "invalid");
        assertThat(fixture.action.issueChange(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    @Test
    void shouldReturnForbiddenWithoutWriting_whenTheIssueEditorSessionRoleHasExpired() throws Exception {
        var fixture = issueFixture(true);
        request.getSession().removeAttribute("userrole");

        assertThat(fixture.action.issueChange(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(fixture.manager);
        assertThat(fixture.form.getIssueCheckList().get(0).getIssue().isResolved()).isFalse();
    }

    @Test
    void shouldPersistAllIssueFlagsWithoutANote_whenIssueOnlyEditingIsAuthorized() throws Exception {
        var fixture = diagnosisFixture();
        fixture.form.setCaseNote(null);
        request.setParameter("issueAcute", "true");
        request.setParameter("issueMajor", "true");

        assertThat(fixture.action.issueChange(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

        var box = fixture.form.getIssueCheckList().get(0);
        assertThat(box.getIssue().isAcute()).isTrue();
        assertThat(box.getIssue().isMajor()).isTrue();
        assertThat(box.getIssueDisplay().getAcute()).isEqualTo("acute");
        assertThat(box.getIssueDisplay().getMajor()).isEqualTo("major");
        verify(fixture.manager).saveIssueStatus(box.getIssue());
    }
}
