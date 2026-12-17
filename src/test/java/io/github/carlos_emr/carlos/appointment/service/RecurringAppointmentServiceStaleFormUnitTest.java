/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.sql.Time;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderChoice;
import io.github.carlos_emr.carlos.appointment.reminder.AppointmentReminderService;
import io.github.carlos_emr.carlos.appointment.reminder.ReminderChannel;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The repeat page carries the Edit Appointment form's version; a stale form must not rewrite the series. */
@Tag("unit")
@Tag("appointment")
@DisplayName("RecurringAppointmentService: stale edit form")
class RecurringAppointmentServiceStaleFormUnitTest extends CarlosUnitTestBase {

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final AppointmentArchiveDao archives = mock(AppointmentArchiveDao.class);
    private final ScheduleDateDao scheduleDates = mock(ScheduleDateDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final AppointmentReminderService reminders = mock(AppointmentReminderService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final Appointment anchor = new Appointment();
    private RecurringAppointmentService service;
    private Map<String, String> values;

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(user), eq("_appointment"), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(user), eq("_appointment"), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(user), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        anchor.setId(61);
        anchor.setProviderNo("999998");
        anchor.setAppointmentDate(Date.valueOf("2027-01-31"));
        anchor.setStartTime(Time.valueOf("10:00:00"));
        anchor.setEndTime(Time.valueOf("10:14:00"));
        anchor.setStatus("C");
        anchor.setUpdateDateTime(new java.util.Date(6000));
        when(appointments.findForUpdate(61)).thenReturn(anchor);
        when(appointments.findRecurringSeries(eq(anchor), any())).thenReturn(List.of(anchor));
        service = new RecurringAppointmentService(appointments, archives, security, scheduleDates,
                new io.github.carlos_emr.carlos.appt.location.AppointmentLocationResolver(
                        mock(io.github.carlos_emr.carlos.commn.dao.LookupListDao.class)), reminders);
        values = new HashMap<>(Map.of("appointment_no", "61", "provider_no", "999998",
                "appointment_date", "2027-01-31", "start_time", "10:00", "end_time", "10:14",
                "keyword", "FAKE-PATIENT,Check", "status", "t", "groupappt", "Group Update",
                "everyNum", "1", "everyUnit", "week"));
        values.put("endDate", "14/02/2027");
    }

    @Test
    void shouldLockTheProviderBeforeTheAnchorAndSeries_whenAddingRepeats() {
        values.put("groupappt", "Add Group Appointment");
        anchor.setName(values.get("keyword"));
        anchor.setStatus("t");
        when(scheduleDates.lockProviderForScheduleChange("999998")).thenReturn(true);

        assertThat(service.apply(user, values, 0)).isEqualTo(2);

        var order = inOrder(scheduleDates, appointments);
        order.verify(scheduleDates).lockProviderForScheduleChange("999998");
        order.verify(appointments).findForUpdate(61);
        order.verify(appointments).findRecurringSeries(anchor, Date.valueOf("2027-02-14"));
        order.verify(appointments, times(2)).persist(any(Appointment.class));
    }

    @Test
    void shouldUseTheEditFormsVersionField_forTypeContract() {
        assertThat(RecurringAppointmentService.APPOINTMENT_VERSION).isEqualTo(AppointmentEditConflict.PARAMETER);
    }

    @Test
    void shouldRefuseGroupUpdate_whenTheFormWasRenderedBeforeAnotherUsersChange() {
        // The form was rendered at version 5000 (status "t"); the appointment has since been cancelled.
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        assertThatThrownBy(() -> service.apply(user, values, 0))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));

        assertThat(anchor.getStatus()).isEqualTo("C");
        verifyNoInteractions(archives, reminders);
        verify(appointments, never()).merge(any());
        verify(appointments, never()).remove(any(Integer.class));
    }

    @Test
    void shouldApplyGroupUpdateAgain_whenTheSameSaveIsRepeated() {
        // The user's first click stored the form's fields and moved the version from 5000 to 6000;
        // the second click of the same page still names 5000.
        anchor.setStatus("t");
        anchor.setName("FAKE-PATIENT,Check");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        int updated = service.apply(user, values, 0);

        assertThat(updated).isEqualTo(1);
        assertThat(anchor.getStatus()).isEqualTo("t");
        verify(appointments).merge(anchor);
        verifyNoInteractions(scheduleDates);
    }

    @Test
    void shouldRefuseGroupUpdate_whenAnyStoredFieldDiffersFromTheStaleForm() {
        // Same status as the form, but another user has since changed the reason.
        anchor.setStatus("t");
        anchor.setName("FAKE-PATIENT,Check");
        anchor.setReason("Changed by a colleague");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        assertThatThrownBy(() -> service.apply(user, values, 0))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertThat(anchor.getReason()).isEqualTo("Changed by a colleague");
        verifyNoInteractions(archives, reminders);
        verify(appointments, never()).merge(any());
    }

    /** A colleague ticked one of the two boxes after this form was rendered with both unticked. */
    @ParameterizedTest
    @EnumSource(ReminderChannel.class)
    void shouldRefuseGroupUpdate_whenTheStaleFormsReminderChoiceDiffersFromTheSavedOne(ReminderChannel changed) {
        anchor.setStatus("t");
        anchor.setName("FAKE-PATIENT,Check");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");
        values.put(AppointmentReminderChoice.SHOWN_PARAMETER, "1");
        values.put(AppointmentReminderChoice.SMS_SHOWN_PARAMETER, "1");
        when(reminders.isRequested(61, changed)).thenReturn(true);

        assertThatThrownBy(() -> service.apply(user, values, 0))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        verify(reminders, never()).recordRequest(any(), anyInt(), anyInt(), any(), anyBoolean());
        verifyNoInteractions(archives);
        verify(appointments, never()).merge(any());
    }

    /** The same user's repeated save carries the choice it stored: still a repeat, applied again. */
    @Test
    void shouldApplyGroupUpdateAgain_whenTheRepeatedSaveCarriesTheSavedReminderChoice() {
        anchor.setStatus("t");
        anchor.setName("FAKE-PATIENT,Check");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");
        values.put(AppointmentReminderChoice.SHOWN_PARAMETER, "1");
        values.put(AppointmentReminderChoice.PARAMETER, "email reminder");
        when(reminders.isRequested(61, ReminderChannel.EMAIL)).thenReturn(true);

        int updated = service.apply(user, values, 0);

        assertThat(updated).isEqualTo(1);
        verify(appointments).merge(anchor);
        verify(reminders).recordRequest(user, 61, 0, ReminderChannel.EMAIL, true);
    }

    @Test
    void shouldReplayOnlyTheTextChoice_whenTheFormShowedOnlyTheTextBox() {
        anchor.setStatus("t");
        anchor.setName(values.get("keyword"));
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");
        values.put(AppointmentReminderChoice.SMS_SHOWN_PARAMETER, "1");
        values.put(AppointmentReminderChoice.SMS_PARAMETER, "on");
        when(reminders.isRequested(61, ReminderChannel.SMS)).thenReturn(true);

        assertThat(service.apply(user, values, 0)).isEqualTo(1);

        verify(reminders).isRequested(61, ReminderChannel.SMS);
        verify(reminders, never()).isRequested(61, ReminderChannel.EMAIL);
        verify(reminders).recordRequest(user, 61, 0, ReminderChannel.SMS, true);
        verify(reminders, never()).recordRequest(eq(user), eq(61), eq(0), eq(ReminderChannel.EMAIL), anyBoolean());
    }

    @Test
    void shouldApplyGroupCancelAgain_whenTheSeriesIsAlreadyCancelled() {
        // The first click cancelled the series (the anchor is stored as "C" in setUp).
        values.put("groupappt", "Group Cancel");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        int cancelled = service.apply(user, values, 0);

        assertThat(cancelled).isEqualTo(1);
        assertThat(anchor.getStatus()).isEqualTo("C");
    }

    @Test
    void shouldRefuseGroupCancel_whenAStaleFormMeetsAnAppointmentThatIsNotCancelled() {
        anchor.setStatus("B");
        values.put("groupappt", "Group Cancel");
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        assertThatThrownBy(() -> service.apply(user, values, 0))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));
        assertThat(anchor.getStatus()).isEqualTo("B");
        verifyNoInteractions(reminders);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldApplyGroupUpdate_whenTheFormVersionIsCurrent() {
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "6000");

        int updated = service.apply(user, values, 0);

        assertThat(updated).isEqualTo(1);
        assertThat(anchor.getStatus()).isEqualTo("t");
        verify(archives).archiveAppointment(anchor);
        verify(appointments).merge(anchor);
    }

    @Test
    void shouldKeepUnversionedBehaviour_whenThePageCarriesNoVersion() {
        int updated = service.apply(user, values, 0);

        assertThat(updated).isEqualTo(1);
        verify(appointments).merge(anchor);
    }

    @Test
    void shouldAuditEachAppointmentOfTheSeries_whenAGroupUpdateIsApplied() {
        anchor.setDemographicNo(42);
        // A Group Update writes the form's fields, the patient among them.
        values.put("demographic_no", "42");

        service.apply(user, values, 0);

        // Under the appointment and its patient, like the single-appointment popup; never its text.
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(user,
                io.github.carlos_emr.carlos.log.LogConst.UPDATE, io.github.carlos_emr.carlos.log.LogConst.CON_APPT,
                "61", "42", null));
    }

    @Test
    void shouldNameTheCancellation_whenAGroupCancelIsApplied() {
        anchor.setDemographicNo(42);
        values.put("groupappt", "Group Cancel");

        service.apply(user, values, 0);

        assertThat(anchor.getStatus()).isEqualTo("C");
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(user,
                io.github.carlos_emr.carlos.log.LogConst.UPDATE, io.github.carlos_emr.carlos.log.LogConst.CON_APPT,
                "61", "42", "status=C"));
    }

    @Test
    void shouldAuditTheRemoval_whenAGroupDeleteIsApplied() {
        anchor.setDemographicNo(42);
        values.put("groupappt", "Group Delete");

        service.apply(user, values, 0);

        verify(appointments).remove(61);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(user,
                io.github.carlos_emr.carlos.log.LogConst.DELETE, io.github.carlos_emr.carlos.log.LogConst.CON_APPT,
                "61", "42", null));
    }

    @Test
    void shouldNotAudit_whenAStaleFormIsRefused() {
        anchor.setDemographicNo(42);
        values.put(RecurringAppointmentService.APPOINTMENT_VERSION, "5000");

        assertThatThrownBy(() -> service.apply(user, values, 0));

        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(any(LoggedInInfo.class), anyString(),
                anyString(), anyString(), org.mockito.ArgumentMatchers.nullable(String.class),
                org.mockito.ArgumentMatchers.nullable(String.class)), never());
    }
}
