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
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Checks real note entry points before their locks, session drafts or clinical writes are touched.
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("release-review")
class CaseManagementNoteWriteAuthorizationUnitTest extends CarlosUnitTestBase {
    private static final String[] METHODS = {
        "issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote"
    };
    private CaseManagementEntryController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo login;
    private SecurityInfoManager security;
    private CaseManagementNoteDAO notes;
    private IssueDAO issues;
    private TicklerManager ticklers;

    @BeforeEach
    void prepareNoteWriter() {
        action = mock(CaseManagementEntryController.class, CALLS_REAL_METHODS);
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
        action.request = request;
        action.response = response;
        request.setParameter("demographicNo", "101");
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        ChartProgramContext.remember(request, "11");
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_tickler", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_tickler", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(login, "_tickler", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(true);
        injectDependency(action, "securityInfoManager", security);
        notes = mock(CaseManagementNoteDAO.class);
        issues = mock(IssueDAO.class);
        ticklers = mock(TicklerManager.class);
        injectDependency(action, "caseManagementNoteDao", notes);
        injectDependency(action, "issueDao", issues);
        injectDependency(action, "ticklerManager", ticklers);
        action.caseManagementMgr = mock(CaseManagementManager.class);
        when(action.caseManagementMgr.isClientInProgramDomain("4249", "101")).thenReturn(true);
    }

    static Stream<Arguments> unsafeMethods() {
        return Stream.of(METHODS).flatMap(operation -> Stream.of("GET", "HEAD", "PUT")
                .map(verb -> Arguments.of(operation, verb)));
    }

    @ParameterizedTest
    @MethodSource("unsafeMethods")
    void shouldRequirePostBeforeAnyNoteAccess_whenCalledDirectly(String operation, String verb) throws Exception {
        request.setMethod(verb);
        assertThat(invoke(operation)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(action.caseManagementMgr, notes, ticklers, issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote"})
    void shouldRefuseBeforeRestoringSession_whenThePatientIsLocked(String operation) throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        request.setParameter("method", operation);
        Object retained = new Object();
        request.getSession().setAttribute("caseManagementEntryForm101", retained);
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getSession().getAttribute("caseManagementEntryForm101")).isSameAs(retained);
        assertThat(request.getAttribute("casemgmt_DemoNo")).isNull();
        verifyNoInteractions(action.caseManagementMgr, notes, ticklers, issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote"})
    void shouldRefuseNoteWrite_whenTheCallerHasOnlyChartRead(String operation) throws Exception {
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "101")).thenReturn(false);
        assertThat(invoke(operation)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(action.caseManagementMgr, notes, ticklers, issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote"})
    void shouldRefuseNoteWrite_whenPatientAliasesConflict(String operation) throws Exception {
        request.setParameter("demographic_no", "202");
        assertThat(invoke(operation)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(action.caseManagementMgr, notes, ticklers, issues);
    }

    static Stream<Arguments> programReadOnlyWrites() {
        return Stream.of(METHODS).flatMap(operation -> Stream.of(false, true)
                .map(dispatch -> Arguments.of(operation, dispatch)));
    }

    @ParameterizedTest
    @MethodSource("programReadOnlyWrites")
    void shouldRefuseBeforeRestoringOrWriting_whenTheCapturedProgramIsReadOnly(String operation, boolean dispatch) throws Exception {
        when(action.caseManagementMgr.hasAccessRight("note-read-only", "access", "4249", "101", "11")).thenReturn(true);
        request.setParameter("programId", "22");
        request.setParameter("method", operation);
        String formKey = ChartProgramContext.formKey(request, "101");
        Object retained = new Object();
        request.getSession().setAttribute(formKey, retained);

        assertThat(dispatch ? action.execute() : invoke(operation)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getSession().getAttribute(formKey)).isSameAs(retained);
        assertThat(request.getAttribute("casemgmt_DemoNo")).isNull();
        verifyOnlyProgramAuthorization("11");
        verifyNoInteractions(notes, ticklers, issues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"issueNoteSave", "issueNoteSaveJson", "ajaxsave", "save", "saveAndExit", "ticklerSaveNote"})
    void shouldApplyClinicAuthorization_whenTheLegacyRequestHasNoCapturedProgram(String operation) throws Exception {
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        request.setParameter("demographicNo", "101");
        request.setParameter("programId", "22");
        request.setParameter("providerNo", "another-provider");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        action.request = request;
        EctProgramManager programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans("4249", null)).thenReturn(List.of(
                new LabelValueBean("Read-only default", "11"), new LabelValueBean("Other program", "22")));
        when(programs.getDefaultProgramId("4249")).thenReturn(11);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        when(action.caseManagementMgr.hasAccessRight("note-read-only", "access", "4249", "101", "0")).thenReturn(true);

        assertThat(invoke(operation)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(ChartProgramContext.resolve(request)).isNull();
        verifyOnlyProgramAuthorization("0");
        verifyNoInteractions(programs);
        verifyNoInteractions(notes, ticklers, issues);
    }

    @Test
    void shouldRefuseTicklerSave_whenTheTicklerBelongsToAnotherPatient() {
        tickler(202);
        assertThat(action.ticklerSaveNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyOnlyProgramAuthorization("11");
        verifyNoInteractions(notes, issues);
    }

    @Test
    void shouldRefuseTicklerRevisionBeforeCopyingHistory_whenTheNoteBelongsToAnotherPatient() {
        tickler(101);
        request.setParameter("noteId", "77");
        var foreign = new CaseManagementNote();
        foreign.setDemographic_no("202");
        foreign.setHistory("Foreign private history");
        when(notes.getNote(77L)).thenReturn(foreign);
        assertThat(action.ticklerSaveNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyOnlyProgramAuthorization("11");
        verifyNoInteractions(issues);
        assertThat(foreign.getHistory()).isEqualTo("Foreign private history");
    }

    @Test
    void shouldRefuseTicklerRevision_whenTheSubmittedNoteIsNotLinkedToThisTickler() {
        tickler(101);
        request.setParameter("noteId", "77");
        var own = new CaseManagementNote();
        own.setDemographic_no("101");
        when(notes.getNote(77L)).thenReturn(own);
        createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        assertThat(action.ticklerSaveNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyOnlyProgramAuthorization("11");
        verifyNoInteractions(issues);
    }

    @Test
    void shouldSaveFirstTicklerNoteWithClinicRole_whenProgramsAreOff() {
        ChartProgramContext.remember(request, "0");
        tickler(101);
        stubTicklerNoteSave();

        assertThat(action.ticklerSaveNote()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        var saved = org.mockito.ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(action.caseManagementMgr).saveTicklerNote(saved.capture(), eq(17L));
        assertThat(saved.getValue().getProgram_no()).isEqualTo("0");
        assertThat(saved.getValue().getReporter_caisi_role()).isEqualTo("0");
        assertThat(saved.getValue().getRevision()).isEqualTo("1");
    }

    @Test
    void shouldSaveAndLinkTheNextRevision_whenTheStoredTicklerNoteIsVisible() {
        tickler(101);
        request.setParameter("noteId", "77");
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var active = new CaseManagementNoteLink();
        active.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(active);
        var previous = new CaseManagementNote();
        previous.setId(77L);
        previous.setDemographic_no("101");
        previous.setProgram_no("22");
        previous.setReporter_caisi_role("9");
        previous.setUuid("linked-note");
        previous.setRevision("3");
        previous.setHistory("Previous tickler note");
        when(notes.getNote(77L)).thenReturn(previous);
        when(action.caseManagementMgr.filterNotes(login, "4249", List.of(previous), "11")).thenReturn(List.of(previous));
        stubTicklerNoteSave();

        assertThat(action.ticklerSaveNote()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        verify(action.caseManagementMgr).saveTicklerNote(any(CaseManagementNote.class), eq(17L));
        var saved = org.mockito.ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(notes).updateNote(saved.capture());
        assertThat(saved.getValue().getRevision()).isEqualTo("4");
        assertThat(saved.getValue().getProgram_no()).isEqualTo("22");
        assertThat(saved.getValue().getReporter_caisi_role()).isEqualTo("9");
        assertThat(saved.getValue().getUuid()).isEqualTo("linked-note");
        assertThat(saved.getValue().getHistory()).isEqualTo("Owned tickler note\nPrevious tickler note");
    }

    @Test
    void shouldReportAConflict_whenTheVisibleTicklerNoteHasANewerLinkedRevision() {
        tickler(101);
        request.setParameter("noteId", "77");
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var active = new CaseManagementNoteLink();
        active.setNoteId(78L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(active);
        var historical = new CaseManagementNoteLink();
        historical.setNoteId(77L);
        historical.setTableId(17L);
        historical.setTableName(CaseManagementNoteLink.TICKLER);
        when(links.getLinkByNote(77L)).thenReturn(List.of(historical));
        var previous = new CaseManagementNote();
        previous.setDemographic_no("101");
        when(notes.getNote(77L)).thenReturn(previous);
        when(action.caseManagementMgr.filterNotes(login, "4249", List.of(previous), "11")).thenReturn(List.of(previous));

        assertThat(action.ticklerSaveNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(409);
        verify(action.caseManagementMgr, never()).saveNoteSimple(any());
        verifyNoInteractions(issues);
    }

    @Test
    void shouldAbortBeforeCreatingPartialClinicalRows_whenTheRequiredTicklerIssueIsMissing() {
        tickler(101);
        assertThat(action.ticklerSaveNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(500);
        verifyOnlyProgramAuthorization("11");
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRefuseTicklerReadBeforeLoadingLinks_whenPatientRecordAccessIsDenied() throws Exception {
        tickler(101);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
        verifyNoInteractions(links, notes);
    }

    @Test
    void shouldRefuseTicklerRead_whenItsStoredLinkPointsToAnotherPatientsNote() throws Exception {
        tickler(101);
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var foreign = new CaseManagementNote();
        foreign.setDemographic_no("202");
        foreign.setNote("Foreign private note");
        when(notes.getNote(77L)).thenReturn(foreign);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).doesNotContain("Foreign private note");
    }

    @Test
    void shouldRefuseTicklerRead_whenItsLinkedNoteIsHiddenByTheChartProgram() throws Exception {
        tickler(101);
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var hidden = new CaseManagementNote();
        hidden.setDemographic_no("101");
        hidden.setNote("Hidden clinical note");
        when(notes.getNote(77L)).thenReturn(hidden);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    void shouldReadTheTicklerNoteInTheCapturedProgram_whenTheRequestOnlyNamesTheTickler() throws Exception {
        tickler(101);
        request.removeParameter("demographicNo");
        request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        var note = new CaseManagementNote();
        note.setId(77L);
        note.setDemographic_no("101");
        note.setProgram_no("11");
        note.setNote("Visible tickler note");
        when(notes.getNote(77L)).thenReturn(note);
        when(action.caseManagementMgr.filterNotes(login, "4249", List.of(note), "11")).thenReturn(List.of(note));

        assertThat(action.ticklerGetNote()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("Visible tickler note");
    }

    @Test
    void shouldRejectTheTicklerRead_whenTheSuppliedProgramTokenNamesAnotherPatient() throws Exception {
        tickler(101);
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        var link = new CaseManagementNoteLink();
        link.setNoteId(77L);
        when(links.getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L)).thenReturn(link);
        request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
        request.setParameter("demographicNo", "202");
        ChartProgramContext.remember(request, "22");
        request.removeParameter("demographicNo");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.ticklerGetNote())
                .isInstanceOf(SecurityException.class);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "bad", "2147483648"})
    void shouldRefuseTicklerReadBeforeLookup_whenTicklerIdentityIsMalformed(String raw) throws Exception {
        request.setParameter("ticklerNo", raw);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(ticklers, notes);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldKeepMissingTicklerStatus_whenNoPatientIsStored(Integer patient) throws Exception {
        request.setParameter("ticklerNo", "17");
        when(ticklers.getTicklerDemographicNo(login, 17)).thenReturn(patient);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        verify(ticklers).getTicklerDemographicNo(login, 17);
        verifyNoMoreInteractions(ticklers);
        verifyNoInteractions(notes);
    }

    @Test
    void shouldRefuseScalarTicklerLookupBeforeDisclosure_whenTicklerReadIsDenied() throws Exception {
        request.setParameter("ticklerNo", "17");
        when(security.hasPrivilege(login, "_tickler", "r", null)).thenReturn(false);
        assertThat(action.ticklerGetNote()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(ticklers, notes);
    }

    @Test
    void shouldDeriveReadScopeFromStoredTickler_whenNoPatientParameterIsPresent() throws Exception {
        tickler(101);
        request.removeParameter("demographicNo");
        var links = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        assertThat(action.ticklerGetNote()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{}");
        verify(security).isAllowedAccessToPatientRecord(login, 101);
        verify(ticklers).getTicklerDemographicNo(login, 17);
        verifyNoMoreInteractions(ticklers);
        verify(links).getLastLinkByTableId(CaseManagementNoteLink.TICKLER, 17L);
        verifyNoInteractions(notes);
    }

    private void stubTicklerNoteSave() {
        var issue = new Issue();
        issue.setId(8L);
        when(issues.findIssueByTypeAndCode("system", "TicklerNote")).thenReturn(issue);
        var assignment = new CaseManagementIssue();
        assignment.setId(9L);
        when(action.caseManagementMgr.getIssueById("101", "8")).thenReturn(assignment);
        doAnswer(call -> {
            call.<CaseManagementNote>getArgument(0).setId(78L);
            return null;
        }).when(action.caseManagementMgr).saveTicklerNote(any(), eq(17L));
    }

    private void tickler(int patient) {
        request.setParameter("ticklerNo", "17");
        request.setParameter("value", "Owned tickler note");
        when(ticklers.getTicklerDemographicNo(login, 17)).thenReturn(patient);
        var stored = new io.github.carlos_emr.carlos.commn.model.Tickler();
        stored.setDemographicNo(patient);
        var ticklerDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.TicklerDao.class);
        when(ticklerDao.findForUpdate(17)).thenReturn(stored);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class,
                new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        createAndRegisterMock(CaseManagementNoteLinkDAO.class);
    }

    @Test
    void shouldRejectAnOutOfDomainWrite_beforeRestoringTheEditor() throws Exception {
        when(action.caseManagementMgr.isClientInProgramDomain("4249", "101")).thenReturn(false);
        action.ajaxsave();
        assertThat(action.response.getStatus()).isEqualTo(403);
        verify(action.caseManagementMgr).isClientInProgramDomain("4249", "101");
        verifyNoInteractions(notes, ticklers, issues);
    }

    private void verifyOnlyProgramAuthorization(String program) {
        verify(action.caseManagementMgr).hasAccessRight("note-read-only", "access", "4249", "101", program);
        verify(action.caseManagementMgr).isClientInProgramDomain("4249", "101");
        verifyNoMoreInteractions(action.caseManagementMgr);
    }

    private String invoke(String operation) throws Exception {
        return switch (operation) {
            case "issueNoteSave" -> action.issueNoteSave();
            case "issueNoteSaveJson" -> action.issueNoteSaveJson();
            case "ajaxsave" -> action.ajaxsave();
            case "save" -> action.save();
            case "saveAndExit" -> action.saveAndExit();
            case "ticklerSaveNote" -> action.ticklerSaveNote();
            default -> throw new IllegalArgumentException(operation);
        };
    }
}
