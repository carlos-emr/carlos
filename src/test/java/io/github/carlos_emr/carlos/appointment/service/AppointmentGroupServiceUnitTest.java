/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.appointment.web.AppointmentGroupRow;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

@Tag("unit")
@Tag("appointment")
@DisplayName("Appointments of a group of providers")
class AppointmentGroupServiceUnitTest extends CarlosUnitTestBase {
    private static final long SHOWN = 5000;

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final AppointmentArchiveDao archives = mock(AppointmentArchiveDao.class);
    private final ScheduleDateDao schedules = mock(ScheduleDateDao.class);
    private final OtherIdDAO otherIds = mock(OtherIdDAO.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final Runnable storageStarted = mock(Runnable.class);
    private final AppointmentGroupService service =
            new AppointmentGroupService(appointments, archives, schedules, otherIds, rights, transactions);
    private final Map<String, String> values = new HashMap<>();

    @BeforeEach
    void signIn() {
        // OtherIdManager, which names the kinds of numbers, looks its DAO up when the class is loaded.
        registerMock(OtherIdDAO.class, otherIds);
        Provider provider = new Provider("999998");
        provider.setLastName("FAKE-Provider");
        provider.setFirstName("Dana");
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(user.getLoggedInProvider()).thenReturn(provider);
        when(rights.hasPrivilege(eq(user), eq("_appointment"), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(eq(user), anyInt())).thenReturn(true);
        when(schedules.lockProviderForScheduleChange(anyString())).thenReturn(true);
        values.putAll(Map.of("provider_no", "101", "demographic_no", "42", "appointment_date", "2031-05-14",
                "start_time", "09:00", "end_time", "09:14", "keyword", "FAKE-Patient,Pat", "status", "t",
                "reasonCode", "3"));
    }

    private AppointmentForm form() {
        return AppointmentForms.of(values);
    }

    private static AppointmentGroupRow row(String provider, Integer appointment, Long version) {
        return new AppointmentGroupRow(true, provider, appointment, version == null ? null : version.toString());
    }

    private Appointment stored(int number, long version) {
        Appointment appointment = new Appointment();
        appointment.setId(number);
        appointment.setDemographicNo(42);
        appointment.setStatus("t");
        appointment.setUpdateDateTime(new Date(version));
        when(appointments.findForUpdate(number)).thenReturn(appointment);
        return appointment;
    }

    private List<Appointment> booked(int count) {
        ArgumentCaptor<Appointment> bookings = ArgumentCaptor.forClass(Appointment.class);
        verify(appointments, times(count)).persist(bookings.capture());
        return bookings.getAllValues();
    }

    private void refuse(String right) {
        when(rights.hasPrivilege(user, "_appointment", right, null)).thenReturn(false);
    }

    private void verifyNothingStored() {
        verify(appointments, never()).persist(any());
        verify(appointments, never()).merge(any());
        verify(appointments, never()).remove(any(Integer.class));
        verifyNoInteractions(archives, otherIds, storageStarted);
    }

    @Test
    void shouldBookEachProvider_andThePatientOnlyWhereTheFirstBoxIsTicked() {
        List<AppointmentGroupRow> rows = List.of(row("101", null, null), new AppointmentGroupRow(false, "102", null, null));

        assertThat(service.add(user, form(), rows, 10016, storageStarted)).isTrue();

        List<Appointment> bookings = booked(2);
        assertThat(bookings).extracting(Appointment::getProviderNo).containsExactly("101", "102");
        assertThat(bookings).extracting(Appointment::getDemographicNo).containsExactly(42, 0);
        assertThat(bookings).allSatisfy(booking -> {
            assertThat(booking.getName()).isEqualTo("FAKE-Patient,Pat");
            assertThat(booking.getProgramId()).isEqualTo(10016);
            assertThat(booking.getReasonCode()).isEqualTo(3);
            assertThat(booking.getCreator()).isEqualTo("FAKE-Provider, Dana");
            assertThat(booking.getStartTime()).hasToString("09:00:00");
        });
        verifyNoInteractions(otherIds);
    }

    /** One booking is stored after the other, so a failure leaves the earlier ones: the token must know before each. */
    @Test
    void shouldReportTheStart_beforeEachBooking() {
        doThrow(new IllegalStateException("second booking")).when(appointments).persist(any());

        assertThatIllegalStateException().isThrownBy(() ->
                service.add(user, form(), List.of(row("101", null, null)), 0, storageStarted));

        verify(storageStarted).run();
    }

    @Test
    void shouldStoreTheMcNumber_ofEachBooking() {
        values.put("appt_mc_number", "FAKE-7");

        service.add(user, form(), List.of(row("101", null, null)), 0, storageStarted);

        ArgumentCaptor<OtherId> number = ArgumentCaptor.forClass(OtherId.class);
        verify(otherIds).save(number.capture());
        assertThat(number.getValue().getTableName()).isEqualTo(OtherIdManager.APPOINTMENT);
        assertThat(number.getValue().getOtherKey()).isEqualTo("appt_mc_number");
        assertThat(number.getValue().getOtherId()).isEqualTo("FAKE-7");
    }

    @Test
    void shouldRollBackTheRowTransaction_whenOtherIdSaveFailsDuringGroupAdd() {
        values.put("appt_mc_number", "FAKE-7");
        doThrow(new IllegalStateException("otherId failed")).when(otherIds).save(any());

        assertThatIllegalStateException().isThrownBy(() ->
                service.add(user, form(), List.of(row("101", null, null)), 0, storageStarted));

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldKeepSubmissionBlockedForRetry_whenSecondRowRollsBackAfterFirstCommits() {
        values.put("appt_mc_number", "FAKE-7");
        org.mockito.Mockito.doNothing()
                .doThrow(new IllegalStateException("second row failed"))
                .when(otherIds).save(any());
        var session = new org.springframework.mock.web.MockHttpSession();
        String token = io.github.carlos_emr.carlos.utility.FormSubmissionGuard.issue(
                session, io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope.APPOINTMENT_GROUP, "42");
        var attempt = io.github.carlos_emr.carlos.utility.FormSubmissionGuard.attempt(
                session, token, io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope.APPOINTMENT_GROUP,
                "42", 0);
        try (var claim = attempt.claim()) {
            assertThatIllegalStateException().isThrownBy(() ->
                    service.add(user, form(), List.of(row("101", null, null), row("102", null, null)),
                            0, claim::storageStarted));
            assertThat(claim.canRetry()).isFalse();
        }
        assertThat(transactions.begun).isEqualTo(2);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldLockProvidersBeforeAppointments_eachInTheOrderOfTheirNumbers() {
        stored(11, SHOWN);
        stored(10, SHOWN);

        service.update(user, form(), List.of(row("202", 11, SHOWN), row("101", 10, SHOWN), row("202", null, null)), 0,
                storageStarted);

        var order = inOrder(schedules, appointments);
        order.verify(schedules).lockProviderForScheduleChange("101");
        order.verify(schedules).lockProviderForScheduleChange("202");
        order.verify(appointments).findForUpdate(10);
        order.verify(appointments).findForUpdate(11);
        verifyNoMoreInteractions(schedules);
    }

    @Test
    void shouldReplaceEachAppointment_andBookTheProviderWithoutOne() {
        Appointment first = stored(10, SHOWN);

        assertThat(service.update(user, form(), List.of(row("101", 10, SHOWN), row("102", null, null)), 0, storageStarted))
                .isTrue();

        verify(archives).archiveAppointment(first);
        verify(appointments).remove(10);
        assertThat(booked(2)).extracting(Appointment::getProviderNo).containsExactly("101", "102");
        verify(storageStarted).run();
        logActionMock.verify(() -> LogAction.addLog(user, LogConst.DELETE, LogConst.CON_APPT, "10", "42", null));
    }

    @Test
    void shouldCancelEachAppointment_andArchiveWhatItWas() {
        Appointment first = stored(10, SHOWN);
        Appointment second = stored(11, SHOWN);

        assertThat(service.cancel(user, form(), List.of(row("101", 10, SHOWN), row("102", 11, null)), storageStarted)).isTrue();

        assertThat(List.of(first, second)).allSatisfy(appointment -> {
            assertThat(appointment.getStatus()).isEqualTo("C");
            assertThat(appointment.getLastUpdateUser()).isEqualTo("999998");
            verify(archives).archiveAppointment(appointment);
            verify(appointments).merge(appointment);
        });
        logActionMock.verify(() -> LogAction.addLog(user, LogConst.UPDATE, LogConst.CON_APPT, "10", "42", "status=C"));
    }

    @Test
    void shouldRemoveEachAppointment_andArchiveIt() {
        Appointment first = stored(10, SHOWN);

        assertThat(service.delete(user, form(), List.of(row("101", 10, SHOWN), row("102", null, null)), storageStarted)).isTrue();

        verify(archives).archiveAppointment(first);
        verify(appointments).remove(10);
        verify(storageStarted).run();
    }

    /** Which of the ticked providers stands first says nothing about the others. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void shouldCancelTheStoredAppointments_whenAnotherProviderHasNone(int withoutAppointment) {
        Appointment first = stored(10, SHOWN);
        Appointment last = stored(12, SHOWN);
        List<AppointmentGroupRow> rows = new ArrayList<>(List.of(row("101", 10, SHOWN), row("103", 12, SHOWN)));
        rows.add(withoutAppointment, row("102", null, null));

        assertThat(service.cancel(user, form(), rows, storageStarted)).isTrue();

        assertThat(List.of(first, last)).extracting(Appointment::getStatus).containsOnly("C");
        verify(archives).archiveAppointment(first);
        verify(archives).archiveAppointment(last);
        verify(appointments, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void shouldRemoveTheStoredAppointment_whenAnotherProviderHasNone(int withoutAppointment) {
        Appointment stored = stored(10, SHOWN);
        List<AppointmentGroupRow> rows = new ArrayList<>(List.of(row("101", 10, SHOWN)));
        rows.add(withoutAppointment, row("102", null, null));

        assertThat(service.delete(user, form(), rows, storageStarted)).isTrue();

        verify(archives).archiveAppointment(stored);
        verify(appointments).remove(10);
        verify(appointments, never()).persist(any());
    }

    @Test
    void shouldStoreNothing_whenNoTickedProviderHasAnAppointmentToCancelOrDelete() {
        List<AppointmentGroupRow> rows = List.of(row("101", null, null), row("102", null, null));

        assertThat(service.cancel(user, form(), rows, storageStarted)).isFalse();
        assertThat(service.delete(user, form(), rows, storageStarted)).isFalse();
        verifyNothingStored();
    }

    @Test
    void shouldStoreNoReasonCode_whenTheFormHasNone() {
        values.remove("reasonCode");

        assertThat(service.add(user, form(), List.of(row("101", null, null)), 0, storageStarted)).isTrue();
        assertThat(service.update(user, form(), List.of(row("102", null, null)), 0, storageStarted)).isTrue();

        assertThat(booked(2)).extracting(Appointment::getReasonCode).containsOnlyNulls();
    }

    @Test
    void shouldStoreNothing_whenNobodyIsTicked() {
        assertThat(service.add(user, form(), List.of(), 0, storageStarted)).isFalse();
        assertThat(service.update(user, form(), List.of(), 0, storageStarted)).isFalse();
        assertThat(service.cancel(user, form(), List.of(), storageStarted)).isFalse();
        assertThat(service.delete(user, form(), List.of(), storageStarted)).isFalse();
        verifyNothingStored();
    }

    private void verifyRefusedAsStale(List<AppointmentGroupRow> rows) {
        List<Runnable> operations = List.of(
                () -> service.update(user, form(), rows, 0, storageStarted),
                () -> service.cancel(user, form(), rows, storageStarted),
                () -> service.delete(user, form(), rows, storageStarted));
        assertThat(operations).allSatisfy(operation -> assertThatThrownBy(operation::run)
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION)));
        verifyNothingStored();
    }

    @Test
    void shouldRefuseTheWholeAction_whenOneAppointmentChangedSinceThePageShowedIt() {
        stored(10, SHOWN);
        stored(11, SHOWN + 1000);

        verifyRefusedAsStale(List.of(row("101", 10, SHOWN), row("102", 11, SHOWN)));
    }

    @Test
    void shouldRefuseTheWholeAction_whenOneAppointmentWasRemovedSince() {
        stored(10, SHOWN);

        verifyRefusedAsStale(List.of(row("101", 10, SHOWN), row("102", 11, SHOWN)));
    }

    /** The page is opened from the form of one appointment and sends the fields of this form. */
    @Test
    void shouldRefuseTheWholeAction_whenTheAppointmentOfTheFormChanged() {
        stored(10, SHOWN);
        stored(61, SHOWN + 1000);
        values.put("appointment_no", "61");
        values.put("appointmentVersion", String.valueOf(SHOWN));

        verifyRefusedAsStale(List.of(row("101", 10, SHOWN)));
    }

    @Test
    void shouldRefuseAnAppointmentThatDoesNotExist_whenThePageNamesNoVersion() {
        assertThatThrownBy(() -> service.delete(user, form(), List.of(row("101", 11, null)), storageStarted))
                .isInstanceOf(SecurityException.class);
        verifyNothingStored();
    }

    @Test
    void shouldLockNothing_withoutTheRightForTheAction() {
        List<AppointmentGroupRow> rows = List.of(row("101", 10, SHOWN));
        refuse("u");
        assertThatThrownBy(() -> service.update(user, form(), rows, 0, storageStarted)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.cancel(user, form(), rows, storageStarted)).isInstanceOf(SecurityException.class);
        refuse("d");
        assertThatThrownBy(() -> service.delete(user, form(), rows, storageStarted)).isInstanceOf(SecurityException.class);
        refuse("w");
        assertThatThrownBy(() -> service.add(user, form(), rows, 0, storageStarted)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(appointments, schedules);
    }

    @Test
    void shouldAskForThePatientOfEachStoredAppointment_beforeAnythingIsRemoved() {
        stored(7, SHOWN);
        stored(8, SHOWN).setDemographicNo(43);
        when(rights.isAllowedAccessToPatientRecord(user, 43)).thenReturn(false);
        List<AppointmentGroupRow> rows = List.of(row("101", 8, SHOWN), row("102", 7, SHOWN));

        assertThatThrownBy(() -> service.delete(user, form(), rows, storageStarted)).isInstanceOf(RestForbiddenException.class);

        verify(rights).hasPrivilege(user, "_appointment", "d", "42");
        verifyNothingStored();
    }

    @Test
    void shouldBookNothing_forAPatientTheUserMayNotOpen() {
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);
        List<AppointmentGroupRow> rows = List.of(row("101", null, null));

        assertThatThrownBy(() -> service.add(user, form(), rows, 0, storageStarted)).isInstanceOf(RestForbiddenException.class);
        assertThatThrownBy(() -> service.update(user, form(), rows, 0, storageStarted)).isInstanceOf(RestForbiddenException.class);
        verifyNothingStored();
    }

    @Test
    void shouldRefuseAnUnknownProvider_onUpdate() {
        when(schedules.lockProviderForScheduleChange("nobody")).thenReturn(false);

        for (String provider : new String[] {"nobody", "", null}) {
            assertThatThrownBy(() -> service.update(user, form(), List.of(row(provider, null, null)), 0, storageStarted))
                    .as("provider %s", provider).isInstanceOf(SecurityException.class);
        }
        verifyNothingStored();
    }
}
