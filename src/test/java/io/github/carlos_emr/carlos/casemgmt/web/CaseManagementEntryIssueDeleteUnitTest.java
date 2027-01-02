/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Deleting an unused issue also saves the note that is open in the editor. The answer has to name
 * the revision it stored, as a note save's answer does: an editor that keeps the old note's id has
 * every later draft, save and signature refused.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementEntryIssueDeleteUnitTest extends CarlosUnitTestBase {
    private static final String PATIENT = "101";
    private static final String TYPED = "FAKE note text\nand an addendum ";

    private CaseManagementIssueController action;
    private MockHttpServletRequest request;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CaseManagementEntryFormBean form;
    private CaseManagementNote note;
    private CaseManagementIssue issue;
    private MockHttpServletResponse response;

    @BeforeEach
    void openASavedNoteWithAnUnusedIssue() {
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        request.setParameter("demographicNo", PATIENT);
        request.setParameter("ajax", "true");
        request.setParameter("noteId", "501");
        request.setParameter("caseNote_note", TYPED);
        request.setParameter("sign", "off");
        request.setParameter("caseIssueId", "71:81");
        request.setParameter("renderedIssueIdentity", "", "71:81");
        request.getSession().setAttribute("userrole", "doctor");
        ChartProgramContext.remember(request, "7");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_demographic", "r", PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_casemgmt.issues", "w", PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_eChart", "w", PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_casemgmt.notes", "w", PATIENT)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);

        issue = new CaseManagementIssue();
        issue.setId(71L);
        issue.setIssue_id(81L);
        issue.setDemographic_no(101);
        CaseManagementIssueDAO issues = mock(CaseManagementIssueDAO.class);
        when(issues.findById(71L)).thenReturn(issue);

        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("999998", PATIENT)).thenReturn(true);
        when(manager.canWriteIssue(eq(user), same(issue), anyInt())).thenReturn(true);
        when(manager.filterNotes(any(), any(), anyCollection(), any())).thenAnswer(call ->
                new ArrayList<>(call.<Collection<CaseManagementNote>>getArgument(2)));
        locks = mock(CasemgmtNoteLockDao.class);
        OwnedNoteLockSaves.runWhileHeld(manager, locks);
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(501L);
        lock.setDemographicNo(101);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        lock.setLockAcquired(new Date());
        request.getSession().setAttribute("casemgmtNoteLock" + PATIENT, lock);
        when(locks.find(10L)).thenReturn(lock);

        note = new CaseManagementNote();
        note.setId(501L);
        note.setUuid(UUID.randomUUID().toString());
        note.setDemographic_no(PATIENT);
        note.setProgram_no("7");
        note.setAppointmentNo(42);
        note.setSigned(true);
        note.setNote("FAKE note text");
        note.setHistory("FAKE note text");
        CheckBoxBean unused = new CheckBoxBean();
        unused.setIssue(issue);
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(note);
        form.setIssueCheckList(new ArrayList<>(List.of(unused)));
        request.getSession().setAttribute(ChartProgramContext.formKey(request, PATIENT), form);

        response = new MockHttpServletResponse();
        when(manager.getDemoName(any())).thenReturn("");
        when(manager.getDemoAge(any())).thenReturn("");
        when(manager.getDemoDOB(any())).thenReturn("");
        createAndRegisterMock(SecObjPrivilegeDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramDao.class);
        action = newController(CaseManagementIssueController.class, manager, security, locks, issues);
    }

    @Test
    @DisplayName("the answer names the revision the deletion stored and the one the editor was opened on")
    void shouldNameTheSavedRevision_whenTheDeletionSavedTheOpenNote() throws Exception {
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), eq("7"), same(issue))).thenAnswer(call -> {
            CaseManagementNote saved = call.<CaseManagementNote>getArgument(1).copyForRevision();
            saved.setId(600L);
            return saved;
        });

        assertThat(action.issueDelete(request, response)).isEqualTo("casemgmt/noteIssueList");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("ajaxsave")).isEqualTo(600L);
        assertThat(request.getAttribute("origNoteId")).hasToString("501");
        assertThat(request.getAttribute("noteTxt")).isEqualTo(TYPED);
        assertThat(request.getAttribute("newNote")).isEqualTo("false");
        // The server continues on the revision it named: a save from the old id would be refused.
        CaseManagementEntryFormBean open = (CaseManagementEntryFormBean) request.getSession()
                .getAttribute(ChartProgramContext.formKey(request, PATIENT));
        assertThat(open.getCaseNote().getId()).isEqualTo(600L);
        assertThat(open.getIssueCheckList()).isEmpty();
        assertThat(request.getAttribute("caseManagementEntryForm")).isSameAs(open);
        verify(locks).pointAtRevision(10L, "999998", request.getSession().getId(), 600L);
    }

    @Test
    void shouldNameNoRevision_whenTheOpenNoteWasNeverSaved() throws Exception {
        note.setId(null);
        request.setParameter("noteId", "0");

        assertThat(action.issueDelete(request, response)).isEqualTo("casemgmt/noteIssueList");

        verify(manager).deleteUnusedIssue(issue);
        verify(manager, never()).saveWithOwnedNoteLock(any(), any(), any());
        assertThat(request.getAttribute("ajaxsave")).isNull();
        assertThat(request.getAttribute("origNoteId")).isNull();
        assertThat(form.getIssueCheckList()).isEmpty();
    }

    @Test
    void shouldNameNoRevision_whenTheNoteCouldNotBeSaved() throws Exception {
        when(manager.saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), eq("7"), same(issue)))
                .thenThrow(new StaleNoteRevisionException());

        assertThat(action.issueDelete(request, response)).isNull();

        verify(manager).saveWithOwnedNoteLock(any(), any(), any());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("ajaxsave")).isNull();
        assertThat(request.getAttribute("origNoteId")).isNull();
        assertThat(form.getCaseNote().getId()).isEqualTo(501L);
        assertThat(form.getIssueCheckList()).hasSize(1);
        verify(locks, never()).pointAtRevision(anyLong(), any(), any(), anyLong());
    }
}
