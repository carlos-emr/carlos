/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("AppointmentStatusTransitionService")
@Tag("unit")
@Tag("appointment")
class AppointmentStatusTransitionServiceUnitTest {

    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao appointmentArchiveDao;
    private EventService eventService;
    private AppointmentStatusTransitionService service;
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final io.github.carlos_emr.carlos.managers.SecurityInfoManager security =
            mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
    private MockedStatic<AppointmentStatusMgrImpl> statusMgr;
    private MockedStatic<LogAction> logAction;

    @BeforeEach
    void setUp() {
        logAction = mockStatic(LogAction.class);
        // Appointment status editing is on by default, so ApptStatusData derives the next
        // status from the appointment_status rows rather than its hard-coded table. Serve the
        // head of the stock seed (V1.0.2 on_data, same order) so T -> H stays the valid step.
        statusMgr = mockStatic(AppointmentStatusMgrImpl.class);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(List.of(
                status("t"), status("T"), status("H"), status("P"), status("E")));
        appointmentDao = mock(OscarAppointmentDao.class);
        appointmentArchiveDao = mock(AppointmentArchiveDao.class);
        eventService = mock(EventService.class);
        service = new AppointmentStatusTransitionService(
                appointmentDao, appointmentArchiveDao, eventService, security);
        when(actor.getLoggedInProviderNo()).thenReturn("9");
        when(security.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_appointment", "w", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 101)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        logAction.close();
        statusMgr.close();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldLockArchiveAndUpdateInOrder_whenTransitionIsValid() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        AppointmentStatusTransitionService.TransitionResult result =
                service.transition(42, "7", "T", "H", "9", actor);

        assertThat(result.providerNo()).isEqualTo("7");
        assertThat(result.appointmentStatus()).isEqualTo("H");
        assertThat(appointment.getStatus()).isEqualTo("H");
        assertThat(appointment.getLastUpdateUser()).isEqualTo("9");

        InOrder mutationOrder = inOrder(appointmentDao, appointmentArchiveDao);
        mutationOrder.verify(appointmentDao).findForUpdate(42);
        mutationOrder.verify(appointmentArchiveDao).archiveAppointment(appointment);
        mutationOrder.verify(appointmentDao).merge(appointment);
    }

    @Test
    void shouldRejectSecondConcurrentTransition_whenLockedStatusIsAlreadyChanged() {
        Appointment appointment = appointment("H", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);

        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.STALE_STATUS);

        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
        verify(eventService, never()).appointmentStatusChanged(
                service, "42", "7", "H");
    }

    @Test
    void shouldRejectTransitionBeforeMutation_whenRequestedStatusIsNotNext() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);

        assertThatThrownBy(() -> service.transition(42, "7", "T", "C", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.INVALID_TRANSITION);

        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
    }

    @Test
    void shouldRejectTransitionBeforeMutation_whenProviderDoesNotMatchLockedAppointment() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);

        assertThatThrownBy(() -> service.transition(42, "8", "T", "H", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.PROVIDER_MISMATCH);

        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
    }

    @Test
    void shouldPublishEventOnlyAfterCommit_whenTransitionSucceeds() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        service.transition(42, "7", "T", "H", "9", actor);

        verify(eventService, never()).appointmentStatusChanged(
                service, "42", "7", "H");
        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);

        synchronizations.get(0).afterCommit();

        verify(eventService).appointmentStatusChanged(service, "42", "7", "H");
    }

    @Test
    void shouldAuditStatusChangeAgainstPatientOnlyAfterCommit_whenTransitionSucceeds() {
        Appointment appointment = appointment("T", "7");
        appointment.setDemographicNo(101);
        appointment.setReason("FAKE-REASON chest pain");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        service.transition(42, "7", "T", "H", "9", actor);

        logAction.verifyNoInteractions();

        TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit();

        // The appointment, its patient and the new status; the actor supplies provider and address.
        logAction.verify(() -> LogAction.addLog(actor, LogConst.UPDATE, LogConst.CON_APPT, "42", "101", "status=H"));
        logAction.verifyNoMoreInteractions();
    }

    @Test
    void shouldNotAuditAStatusChange_whenTransactionRollsBack() {
        Appointment appointment = appointment("T", "7");
        appointment.setDemographicNo(101);
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        service.transition(42, "7", "T", "H", "9", actor);
        TransactionSynchronizationManager.getSynchronizations().get(0)
                .afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        logAction.verifyNoInteractions();
    }

    @Test
    void shouldNotAuditAStatusChange_whenTheTransitionIsRefused() {
        Appointment appointment = appointment("H", "7");
        appointment.setDemographicNo(101);
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);

        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class);

        logAction.verifyNoInteractions();
    }

    @Test
    void shouldRequireTheActingProviderAndStoredPatientBeforeChangingStatus() {
        Appointment appointment = appointment("T", "7");
        appointment.setDemographicNo(101);
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        when(security.isAllowedAccessToPatientRecord(actor, 101)).thenReturn(false);
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", null))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class);
        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
        logAction.verifyNoInteractions();
    }

    @Test
    void shouldStillPublishTheEvent_whenTheAuditCannotBeQueued() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        logAction.when(() -> LogAction.addLog(actor, LogConst.UPDATE, LogConst.CON_APPT, "42", null, "status=H"))
                .thenThrow(new IllegalStateException("audit store unavailable"));

        AppointmentStatusTransitionService.TransitionResult result = service.transition(42, "7", "T", "H", "9", actor);

        assertThat(result.appointmentStatus()).isEqualTo("H");
        verify(eventService).appointmentStatusChanged(service, "42", "7", "H");
    }

    @Test
    void shouldNotPublishEvent_whenTransactionRollsBack() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        service.transition(42, "7", "T", "H", "9", actor);
        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();

        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(eventService, never()).appointmentStatusChanged(
                service, "42", "7", "H");
    }

    @Test
    void shouldAbortBeforeChangingAppointment_whenArchiveFails() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        doThrow(new IllegalStateException("archive failed"))
                .when(appointmentArchiveDao).archiveAppointment(appointment);

        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("archive failed");

        assertThat(appointment.getStatus()).isEqualTo("T");
        verify(appointmentDao, never()).merge(appointment);
        verify(eventService, never()).appointmentStatusChanged(
                service, "42", "7", "H");
    }

    @Test
    void shouldRefuseBeforeAnyChange_whenLockedAppointmentIsOutsideTheCallersSchedule() {
        Appointment appointment = appointment("T", "7");
        appointment.setLocation("FAKE South");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        // The page drew the appointment at FAKE North; it has been moved to FAKE South since.
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor, null,
                locked -> "FAKE North".equals(locked.getLocation())))
                .isInstanceOf(SecurityException.class);

        assertThat(appointment.getStatus()).isEqualTo("T");
        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    @Test
    void shouldAskTheScopeAboutTheLockedRow_whenTransitionIsScoped() {
        Appointment appointment = appointment("T", "7");
        appointment.setLocation("FAKE North");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();
        List<Appointment> asked = new java.util.ArrayList<>();

        AppointmentStatusTransitionService.TransitionResult result = service.transition(42, "7", "T", "H", "9", actor, null,
                locked -> asked.add(locked) && "FAKE North".equals(locked.getLocation()));

        assertThat(asked).containsExactly(appointment);
        assertThat(result.appointmentStatus()).isEqualTo("H");
        verify(appointmentDao).merge(appointment);
    }

    @Test
    void shouldRefuseBeforeAnyChange_whenTheVisitChangedSinceThePageDrewIt() {
        // Moved from 9:00 to 14:00 in the same column: the provider and the status are still what the page drew.
        Appointment appointment = appointment("T", "7");
        String drawn = appointment.getEditVersion();
        appointment.setUpdateDateTime(new java.util.Date(1_766_300_060_000L));
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();
        assertThat(drawn).isNotEqualTo(appointment.getEditVersion());

        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor, drawn, locked -> true))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.STALE_VERSION);

        assertThat(appointment.getStatus()).isEqualTo("T");
        verify(appointmentArchiveDao, never()).archiveAppointment(appointment);
        verify(appointmentDao, never()).merge(appointment);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    @Test
    void shouldAdvanceStatus_whenTheVisitIsStillTheVersionThePageDrew() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        TransactionSynchronizationManager.initSynchronization();

        assertThat(service.transition(42, "7", "T", "H", "9", actor, appointment.getEditVersion(), locked -> true)
                .appointmentStatus()).isEqualTo("H");
        verify(appointmentDao).merge(appointment);
    }

    @Test
    void shouldRefuseBeforeLockingTheRow_whenTheUpdateIsNotTheActorsOwn() {
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", null, actor)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "8", actor)).isInstanceOf(SecurityException.class);
        when(security.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(false);
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor)).isInstanceOf(SecurityException.class);

        verify(appointmentDao, never()).findForUpdate(42);
    }

    @Test
    void shouldSayTheAppointmentIsGone_whenNoRowIsLocked() {
        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.APPOINTMENT_NOT_FOUND);
    }

    @Test
    void shouldRefuseBeforeAnyChange_whenTheStoredAppointmentHasNoProvider() {
        Appointment appointment = appointment("T", null);
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);

        assertThatThrownBy(() -> service.transition(42, "7", "T", "H", "9", actor))
                .isInstanceOf(AppointmentStatusTransitionException.class)
                .extracting("reason")
                .isEqualTo(AppointmentStatusTransitionException.Reason.PROVIDER_MISMATCH);

        verify(appointmentDao, never()).merge(appointment);
    }

    @Test
    void shouldAnswerTheStoredStatus_whenTheCommittedEventCannotBePublished() {
        Appointment appointment = appointment("T", "7");
        when(appointmentDao.findForUpdate(42)).thenReturn(appointment);
        doThrow(new IllegalStateException("FAKE listener failed"))
                .when(eventService).appointmentStatusChanged(service, "42", "7", "H");

        TransactionSynchronizationManager.initSynchronization();

        assertThat(service.transition(42, "7", "T", "H", "9", actor).appointmentStatus()).isEqualTo("H");
        TransactionSynchronization committed = TransactionSynchronizationManager.getSynchronizations().get(0);

        assertThatCode(committed::afterCommit).doesNotThrowAnyException();
        verify(eventService).appointmentStatusChanged(service, "42", "7", "H");
        verify(appointmentDao).merge(appointment);
    }

    @Test
    void shouldDeclareTransactionBoundary_onTheScopedStatusTransition() throws Exception {
        // The workspace status route calls this overload through the Spring proxy.
        Method transition = AppointmentStatusTransitionService.class.getMethod(
                "transition", int.class, String.class, String.class, String.class, String.class,
                LoggedInInfo.class, String.class, java.util.function.Predicate.class);

        assertThat(transition.getAnnotation(Transactional.class)).isNotNull();
    }

    @Test
    void shouldDeclareTransactionBoundary_onTheAuditedStatusTransition() throws Exception {
        // The day sheet calls this overload: the lock, the archive and the update must share one
        // transaction, and the audit row and the event wait for its commit.
        Method transition = AppointmentStatusTransitionService.class.getMethod(
                "transition",
                int.class,
                String.class,
                String.class,
                String.class,
                String.class,
                LoggedInInfo.class);

        assertThat(transition.getAnnotation(Transactional.class)).isNotNull();
    }

    private static Appointment appointment(String status, String providerNo) {
        Appointment appointment = new Appointment();
        appointment.setId(42);
        appointment.setStatus(status);
        appointment.setProviderNo(providerNo);
        return appointment;
    }

    private static AppointmentStatus status(String code) {
        AppointmentStatus status = new AppointmentStatus();
        status.setStatus(code);
        status.setActive(1);
        return status;
    }
}
