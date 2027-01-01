/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteSaveResult;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.DxDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.DxAssociation;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Uses the real save orchestration and snapshots the appointment at archive time. */
@Tag("unit")
@Tag("casemgmt")
class CaseManagementAppointmentArchiveUnitTest extends CarlosUnitTestBase {
    private CaseManagementManagerImpl manager;
    private OscarAppointmentDao appointments;
    private AppointmentArchiveDao archives;
    private Appointment appointment;
    private CaseManagementNote note;

    @BeforeEach
    void prepare() {
        registerMock(ProgramManager.class, mock(ProgramManager.class));
        registerMock(AdmissionManager.class, mock(AdmissionManager.class));
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        archives = mock(AppointmentArchiveDao.class);
        manager = spy(new CaseManagementManagerImpl());
        manager.setOscarAppointmentDao(appointments);
        ReflectionTestUtils.setField(manager, "appointmentArchiveDao", archives);
        doNothing().when(manager).saveAndUpdateCaseIssues(anyList());
        manager.setCaseManagementTmpSaveDao(mock(CaseManagementTmpSaveDao.class));
        doReturn("doctor").when(manager).getRoleName(any(), any());
        doReturn("signature").when(manager).getSignature(any(), any(), any(), any(), anyInt());
        appointment = new Appointment();
        appointment.setId(42);
        appointment.setDemographicNo(101);
        appointment.setStatus("t");
        appointment.setLastUpdateUser("original-provider");
        when(appointments.findForUpdate(42)).thenReturn(appointment);
        note = new CaseManagementNote();
        note.setDemographic_no("101");
        note.setProviderNo("999998");
        note.setProgram_no("0");
        note.setAppointmentNo(42);
        note.setNote("Assessment");
        note.setSigned(true);
        doAnswer(call -> {
            assertOriginalAppointment();
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(502L);
            return new CaseManagementNoteSaveResult(saved, "saved");
        }).when(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
    }

    private void assertOriginalAppointment() {
        assertThat(appointment.getStatus()).isEqualTo("t");
        assertThat(appointment.getLastUpdateUser()).isEqualTo("original-provider");
    }

    private void save(boolean verify) throws Exception {
        manager.saveCaseManagementNote(mock(LoggedInInfo.class), note, List.of(), null, null,
                verify, Locale.ENGLISH, new Date(), "Doctor", "999998", "192.0.2.1", "");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldArchiveTheOriginalStatusAfterSaving_beforeSignOrVerifyMutatesTheAppointment(boolean verify) throws Exception {
        doAnswer(call -> { assertOriginalAppointment(); return null; }).when(archives).archiveAppointment(appointment);
        save(verify);
        assertThat(appointment.getStatus()).isEqualTo(verify ? "tV" : "tS");
        assertThat(appointment.getLastUpdateUser()).isEqualTo("999998");
        var order = inOrder(manager, archives, appointments);
        order.verify(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
        order.verify(archives).archiveAppointment(appointment);
        order.verify(appointments).merge(appointment);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,false", "NULL,true", "'',false", "'',true"}, nullValues = "NULL")
    void shouldSaveTheSignedNoteAndLeaveTheStatus_whenTheVisitHasNone(String status, boolean verify) throws Exception {
        // There is no status to mark signed. A blank one used to fail the save and lose the note's
        // revision; a missing one was stored as blank, and so failed the next signature.
        appointment.setStatus(status);
        doAnswer(call -> {
            CaseManagementNote saved = ((CaseManagementNote) call.getArgument(1)).copyForRevision();
            saved.setId(502L);
            return new CaseManagementNoteSaveResult(saved, "saved");
        }).when(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());

        save(verify);

        verify(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
        assertThat(appointment.getStatus()).isEqualTo(status);
        assertThat(appointment.getLastUpdateUser()).isEqualTo("999998");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLeaveTheManagedAppointmentUntouched_whenTheRevisionIsRejected(boolean verify) {
        doThrow(new StaleNoteRevisionException()).when(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
        assertThatThrownBy(() -> save(verify)).isInstanceOf(StaleNoteRevisionException.class);
        assertOriginalAppointment();
        verifyNoInteractions(archives);
        verify(appointments, never()).merge(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLeaveTheManagedAppointmentUntouched_whenArchivingFails(boolean verify) {
        doThrow(new IllegalStateException("archive failed")).when(archives).archiveAppointment(appointment);
        assertThatThrownBy(() -> save(verify)).isInstanceOf(IllegalStateException.class);
        assertOriginalAppointment();
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldSaveGeneratedDiagnosisBeforeRevision_whenSigningWithACertainIssue() throws Exception {
        DxDao associations = mock(DxDao.class);
        DxresearchDAO registry = mock(DxresearchDAO.class);
        manager.setDxDao(associations);
        manager.setDxresearchDAO(registry);
        Issue issue = new Issue();
        issue.setType("icd9");
        issue.setCode("250");
        CaseManagementIssue certain = new CaseManagementIssue();
        certain.setCertain(true);
        certain.setIssue(issue);
        note.getIssues().add(certain);
        DxAssociation mapping = new DxAssociation();
        mapping.setDxCode("E11");
        mapping.setDxCodeType("icd10");
        when(associations.findAssociation("icd9", "250")).thenReturn(mapping);

        save(false);

        var order = inOrder(registry, manager);
        order.verify(registry).reuseEntry(any());
        order.verify(registry).save(argThat(dx -> dx.getAssociation() == 1 && dx.getDemographicNo() == 101
                && "icd10".equals(dx.getCodingSystem()) && "E11".equals(dx.getDxresearchCode())));
        order.verify(manager).saveNoteRevision(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldAuditTheSavedRevisionWithoutItsText_whenANoteIsSaved() throws Exception {
        save(false);

        // The saved revision, its patient and the client address; the note text stays in the chart.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                org.mockito.ArgumentMatchers.eq("999998"), org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.ADD),
                org.mockito.ArgumentMatchers.eq(io.github.carlos_emr.carlos.log.LogConst.CON_CME_NOTE),
                org.mockito.ArgumentMatchers.eq("502"), org.mockito.ArgumentMatchers.eq("192.0.2.1"),
                org.mockito.ArgumentMatchers.eq("101"),
                org.mockito.ArgumentMatchers.argThat((String data) -> data != null && data.contains("signed=true")
                        && !data.contains("Assessment") && !data.contains("signature"))));
    }

    @Test
    void shouldRefuseAnotherPatientsAppointment_beforeSavingTheRevision() {
        appointment.setDemographicNo(202);
        assertThatThrownBy(() -> save(false)).isInstanceOf(SecurityException.class);
        assertOriginalAppointment();
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(archives);
    }

    @Test
    void shouldSaveWithoutAppointmentWrites_whenTheChartHasNoAppointment() throws Exception {
        note.setAppointmentNo(0);
        save(false);
        verifyNoInteractions(archives);
        verify(appointments, never()).merge(any());
        verify(appointments, never()).findForUpdate(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPropagateLookupAndLockFailures_beforeSavingAnyClinicalState(boolean lockFailure) {
        RuntimeException failure = lockFailure ? new jakarta.persistence.PessimisticLockException("locked")
                : new IllegalStateException("lookup failed");
        when(appointments.findForUpdate(42)).thenThrow(failure);
        assertThatThrownBy(() -> save(false)).isSameAs(failure);
        assertOriginalAppointment();
        verify(manager, never()).saveAndUpdateCaseIssues(anyList());
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(archives);
    }

    @Test
    void shouldPropagateLockedRefreshFailure_beforeSavingAnyClinicalState() {
        var failure = new jakarta.persistence.EntityNotFoundException("locked refresh failed");
        when(appointments.findForUpdate(42)).thenThrow(failure);
        assertThatThrownBy(() -> save(false)).isSameAs(failure);
        assertOriginalAppointment();
        verify(manager, never()).saveAndUpdateCaseIssues(anyList());
        verify(manager, never()).saveNoteRevision(any(), any(), any(), any(), any(), any());
        verifyNoInteractions(archives);
    }
}
