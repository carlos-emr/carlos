/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies canonical ascending row-lock order when an editor revision removes an unused issue
 * while also saving other issues.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementIssueLockOrderUnitTest extends CarlosUnitTestBase {

    private CaseManagementManagerImpl manager;
    private CaseManagementIssueDAO issueDao;
    private CaseManagementNote note;

    @BeforeEach
    void setUp() {
        registerMock(ProgramManager.class, mock(ProgramManager.class));
        registerMock(AdmissionManager.class, mock(AdmissionManager.class));
        createAndRegisterMock(OscarAppointmentDao.class);
        issueDao = mock(CaseManagementIssueDAO.class);
        manager = spy(new CaseManagementManagerImpl());
        manager.setCaseManagementIssueDAO(issueDao);
        manager.setCaseManagementTmpSaveDao(mock(CaseManagementTmpSaveDao.class));
        doReturn("doctor").when(manager).getRoleName(any(), any());
        doAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(502L);
            return new CaseManagementNoteSaveResult(saved, "saved");
        }).when(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());

        note = new CaseManagementNote();
        note.setDemographic_no("101");
        note.setProviderNo("999998");
        note.setProgram_no("7");
        note.setAppointmentNo(0);
        note.setNote("FAKE note text");
    }

    private static CaseManagementIssue issue(Long id, long catalogueId) {
        CaseManagementIssue issue = new CaseManagementIssue();
        issue.setId(id);
        issue.setDemographic_no(101);
        issue.setIssue_id(catalogueId);
        return issue;
    }

    @Test
    void shouldLockRemovedAndListedIssuesInAscendingOrder_whenRemovedIdIsLargerThanListedId() throws Exception {
        CaseManagementIssue removed = issue(20L, 200L);
        CaseManagementIssue storedRemoved = issue(20L, 200L);
        CaseManagementIssue lower = issue(10L, 100L);
        CaseManagementIssue duplicateLower = issue(10L, 100L);
        CaseManagementIssue higher = issue(30L, 300L);
        CaseManagementIssue unsaved = issue(null, 400L);
        List<CaseManagementIssue> issuelist = List.of(higher, lower, duplicateLower, unsaved);

        when(issueDao.findForUpdate(10L)).thenReturn(lower);
        when(issueDao.findForUpdate(20L)).thenReturn(storedRemoved);
        when(issueDao.findForUpdate(30L)).thenReturn(higher);

        manager.saveCaseManagementNote(mock(LoggedInInfo.class), note, issuelist, null, null,
                false, Locale.ENGLISH, new Date(), "FAKE Doctor", "999998", "192.0.2.1", "", "7", removed);

        InOrder order = inOrder(issueDao);
        order.verify(issueDao).findForUpdate(10L);
        order.verify(issueDao).findForUpdate(20L);
        order.verify(issueDao).findForUpdate(30L);
        order.verify(issueDao).deleteIssueById(storedRemoved);
        order.verify(issueDao).saveAndUpdateCaseIssues(issuelist);

        verify(issueDao, times(1)).findForUpdate(10L);
        verify(issueDao, times(1)).findForUpdate(20L);
        verify(issueDao, times(1)).findForUpdate(30L);
    }

    @Test
    void shouldThrowPatientIssuesChangedBeforeDeletion_whenRemovedIssueWasDeletedConcurrently() {
        CaseManagementIssue removed = issue(20L, 200L);
        CaseManagementIssue lower = issue(10L, 100L);
        CaseManagementIssue higher = issue(30L, 300L);
        List<CaseManagementIssue> issuelist = List.of(higher, lower);

        when(issueDao.findForUpdate(10L)).thenReturn(lower);
        when(issueDao.findForUpdate(20L)).thenReturn(null);

        assertThatThrownBy(() -> manager.saveCaseManagementNote(mock(LoggedInInfo.class), note, issuelist, null, null,
                false, Locale.ENGLISH, new Date(), "FAKE Doctor", "999998", "192.0.2.1", "", "7", removed))
                .isInstanceOf(PatientIssuesChangedException.class);

        InOrder order = inOrder(issueDao);
        order.verify(issueDao).findForUpdate(10L);
        order.verify(issueDao).findForUpdate(20L);
        verify(issueDao, never()).findForUpdate(30L);
        verify(issueDao, never()).deleteIssueById(any());
        verify(issueDao, never()).saveAndUpdateCaseIssues(any());
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
    }
}
