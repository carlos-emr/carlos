/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.TemplateCode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * A validated move is stored under the provider lock every booking path takes (#7452): both columns
 * are locked in one order before anything is read, the appointment and the target day are read again
 * with the booking path's locking reads, an appointment changed since the check (version, column or
 * site) is refused as stale and a deleted one as not found, the target slot's template rule is read
 * again, a rule or overlap that changed since the page asked is refused with the rule or the
 * confirmation list, and only then is the move stored through the versioned appointment edit.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleMovePersister")
class ScheduleMovePersisterUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private static final long VERSION = 1_766_300_000_000L;
    private static final ScheduleWallClock.Stored STORED =
            new ScheduleWallClock.Stored(DAY, LocalTime.of(10, 30), LocalTime.of(10, 59));

    private ScheduleDateDao scheduleDateDao;
    private OscarAppointmentDao appointmentDao;
    private ScheduleManager scheduleManager;
    private ScheduleTemplateComposer templateComposer;
    private ScheduleMovePersister persister;
    private LoggedInInfo info;
    private final List<Appointment> day = new ArrayList<>();
    private Appointment current;
    private Appointment saved;

    @BeforeEach
    void setUp() {
        scheduleDateDao = mock(ScheduleDateDao.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        scheduleManager = mock(ScheduleManager.class);
        templateComposer = mock(ScheduleTemplateComposer.class);
        persister = new ScheduleMovePersister(scheduleDateDao, appointmentDao, scheduleManager, templateComposer,
                ScheduleWorkspaceFixtures.clock());
        when(templateComposer.codesInForce(anyString(), any())).thenReturn(List.of());
        info = loggedIn(SELF);
        current = appointment(42, SELF, DAY, LocalTime.of(9, 0), LocalTime.of(9, 14), "t");
        current.setUpdateDateTime(new Date(VERSION));
        saved = mock(Appointment.class);
        when(appointmentDao.findForUpdate(42)).thenReturn(current);
        when(scheduleDateDao.lockProviderForScheduleChange(anyString())).thenReturn(true);
        when(appointmentDao.findDayForBooking(anyString(), any())).thenReturn(day);
        when(scheduleManager.updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any()))
                .thenReturn(saved);
    }

    private static ScheduleMoveValidator.Move move(Set<String> acknowledged) {
        return new ScheduleMoveValidator.Move(42, "1766300000000", SELF, null, OTHER, STORED, acknowledged, Set.of());
    }

    private void templateRule(String confirm) {
        when(templateComposer.codesInForce(anyString(), any())).thenReturn(List.of(
                new TemplateCode('X', "FAKE Rule", 15, "#ffffff", confirm)));
    }

    private static Appointment appointment(int id, String providerNo, LocalDate date, LocalTime start,
                                           LocalTime end, String status) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setProviderNo(providerNo);
        appointment.setAppointmentDate(ScheduleWallClock.date(date));
        appointment.setStartTime(ScheduleWallClock.time(start));
        appointment.setEndTime(ScheduleWallClock.time(end));
        appointment.setStatus(status);
        return appointment;
    }

    @Test
    @DisplayName("both columns are locked in provider-number order before anything is read and the move stored")
    @SuppressWarnings("unchecked")
    void shouldLockBothProviders_inOrderBeforeReadingAndStoring() {
        ScheduleMovePersister.Outcome outcome = persister.store(info, move(Set.of()));

        InOrder order = inOrder(appointmentDao, scheduleDateDao, templateComposer, scheduleManager);
        // OTHER (999997) sorts before SELF (999998), whichever is the target.
        order.verify(scheduleDateDao).lockProviderForScheduleChange(OTHER);
        order.verify(scheduleDateDao).lockProviderForScheduleChange(SELF);
        // The target day before the moved row: the multi-row paths lock appointments in id order.
        order.verify(appointmentDao).findDayForBooking(OTHER, ScheduleWallClock.date(DAY));
        order.verify(appointmentDao).findForUpdate(42);
        // The template, which no move changes, is read after the locking reads, and its code's rule
        // from the database rather than the shared cache.
        order.verify(templateComposer).codesInForce(OTHER, STORED);
        ArgumentCaptor<Consumer<Appointment>> edit = ArgumentCaptor.forClass(Consumer.class);
        order.verify(scheduleManager).updateAppointment(eq(info), eq(42), eq("1766300000000"),
                eq(AppointmentUpdateAction.UPDATE), edit.capture());
        assertThat(outcome).isEqualTo(new ScheduleMovePersister.Outcome(saved, null, false, null));
        // Only locking reads: a plain read would start MariaDB's snapshot before the lock wait.
        verifyNoMoreInteractions(appointmentDao);

        Appointment edited = appointment(42, SELF, DAY.minusDays(3), LocalTime.of(8, 0), LocalTime.of(8, 14), "t");
        edit.getValue().accept(edited);
        assertThat(edited.getProviderNo()).isEqualTo(OTHER);
        assertThat(ScheduleWallClock.localDate(edited.getAppointmentDate())).isEqualTo(DAY);
        assertThat(ScheduleWallClock.localTime(edited.getStartTime())).isEqualTo(LocalTime.of(10, 30));
        assertThat(ScheduleWallClock.localTime(edited.getEndTime())).isEqualTo(LocalTime.of(10, 59));
    }

    @Test
    @DisplayName("a move within one column locks that provider once")
    void shouldLockOnce_whenTargetIsSameColumn() {
        current.setProviderNo(OTHER);

        persister.store(info, new ScheduleMoveValidator.Move(42, "1766300000000", OTHER, null, OTHER, STORED,
                Set.of(), Set.of()));

        verify(scheduleDateDao).lockProviderForScheduleChange(OTHER);
        verify(scheduleDateDao, never()).lockProviderForScheduleChange(SELF);
    }

    @Test
    @DisplayName("a row with no provider locks only the target column")
    void shouldLockOnlyTarget_whenRowHasNoProvider() {
        current.setProviderNo(null);

        ScheduleMovePersister.Outcome outcome = persister.store(info,
                new ScheduleMoveValidator.Move(42, "1766300000000", null, null, OTHER, STORED, Set.of(), Set.of()));

        assertThat(outcome.moved()).isSameAs(saved);
        verify(scheduleDateDao).lockProviderForScheduleChange(OTHER);
        verify(scheduleDateDao, never()).lockProviderForScheduleChange(SELF);
    }

    @Test
    @DisplayName("an appointment removed since the check is NOT_FOUND after the locks, nothing stored")
    void shouldThrowNotFound_whenAppointmentMissing() {
        when(appointmentDao.findForUpdate(42)).thenReturn(null);

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.NOT_FOUND);
        verify(scheduleDateDao).lockProviderForScheduleChange(OTHER);
        verify(scheduleManager, never()).updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any());
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("an appointment moved to another column since the check is stale, nothing stored")
    void shouldThrowStale_whenSourceColumnChanged() {
        current.setProviderNo("999996");

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION);
        verify(scheduleDateDao, never()).lockProviderForScheduleChange("999996");
        verify(scheduleManager, never()).updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any());
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("an appointment edited since the check is stale before any overlap is asked about")
    void shouldThrowStale_whenVersionChanged() {
        current.setUpdateDateTime(new Date(VERSION + 1000));
        day.add(appointment(7, OTHER, DAY, LocalTime.of(10, 45), LocalTime.of(11, 14), "t"));

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION);
        verify(scheduleManager, never()).updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any());
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("a target column that is no longer a provider on file is forbidden and nothing is stored")
    void shouldRefuseForbidden_whenTargetProviderMissing() {
        when(scheduleDateDao.lockProviderForScheduleChange(OTHER)).thenReturn(false);

        ScheduleMovePersister.Outcome outcome = persister.store(info, move(Set.of()));

        assertThat(outcome.forbidden()).isTrue();
        assertThat(outcome.moved()).isNull();
        verifyNoInteractions(appointmentDao, scheduleManager);
    }

    @Test
    @DisplayName("a historical row whose own provider is no longer on file can still be moved")
    void shouldStore_whenSourceProviderMissing() {
        when(scheduleDateDao.lockProviderForScheduleChange(SELF)).thenReturn(false);

        assertThat(persister.store(info, move(Set.of())).moved()).isSameAs(saved);
    }

    @Test
    @DisplayName("an overlap that appeared since the page asked is refused with the full list, nothing stored")
    void shouldAskAgain_whenOverlapAppearedUnderLock() {
        day.add(appointment(7, OTHER, DAY, LocalTime.of(10, 45), LocalTime.of(11, 14), "t"));

        templateRule("Yes");

        ScheduleMovePersister.Outcome outcome = persister.store(info, move(Set.of("confirmBooking")));

        assertThat(outcome).isEqualTo(new ScheduleMovePersister.Outcome(null, List.of("confirmBooking", "overlap"),
                false, null));
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("an overlap the user confirmed is stored")
    void shouldStore_whenOverlapConfirmed() {
        day.add(appointment(7, OTHER, DAY, LocalTime.of(10, 45), LocalTime.of(11, 14), "t"));

        assertThat(persister.store(info, move(Set.of("overlap"))).moved()).isSameAs(saved);
    }

    @Test
    @DisplayName("the previous night's overnight visit found under the lock counts as an overlap")
    void shouldAskAgain_forPreviousNightsOvernightVisit() {
        ScheduleWallClock.Stored early = new ScheduleWallClock.Stored(DAY, LocalTime.of(0, 0), LocalTime.of(0, 14));
        day.add(appointment(7, OTHER, DAY.minusDays(1), LocalTime.of(23, 0), LocalTime.of(0, 29), "t"));

        ScheduleMovePersister.Outcome outcome = persister.store(info,
                new ScheduleMoveValidator.Move(42, "1766300000000", SELF, null, OTHER, early, Set.of(), Set.of()));

        assertThat(outcome.confirm()).containsExactly("overlap");
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("cancelled bookings and the moved appointment itself found under the lock are no overlap")
    void shouldStore_whenOnlyInactiveOrSelfMeet() {
        day.add(appointment(7, OTHER, DAY, LocalTime.of(10, 30), LocalTime.of(10, 59), "C"));
        day.add(appointment(8, OTHER, DAY, LocalTime.of(10, 30), LocalTime.of(10, 59), "NS"));
        day.add(appointment(42, OTHER, DAY, LocalTime.of(10, 30), LocalTime.of(10, 59), "t"));

        assertThat(persister.store(info, move(Set.of())).moved()).isSameAs(saved);
    }

    @Test
    @DisplayName("an appointment deleted since the check is NOT_FOUND under the lock, nothing stored")
    void shouldThrowNotFound_whenDeletedUnderLock() {
        current.setStatus("D");

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.NOT_FOUND);
        verify(scheduleManager, never()).updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any());
        verifyNoInteractions(scheduleManager, templateComposer);
    }

    @Test
    @DisplayName("an appointment moved to another site since the check is stale, nothing stored")
    void shouldThrowStale_whenSiteChanged() {
        current.setLocation("FAKE Annex");

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class)
                .extracting(failure -> ((AppointmentUpdateException) failure).getReason())
                .isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION);
        verifyNoInteractions(scheduleManager, templateComposer);
    }

    @Test
    @DisplayName("a template rule that now refuses the date refuses the move with that rule, nothing stored")
    void shouldRefuseRule_whenTemplateNowRefuses() {
        templateRule("Day");

        ScheduleMovePersister.Outcome outcome = persister.store(info, move(Set.of("overlap", "confirmBooking")));

        assertThat(outcome).isEqualTo(new ScheduleMovePersister.Outcome(null, null, false, "templateSameDay"));
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("a template rule that now needs a confirmation asks for it, and the confirmed move is stored")
    void shouldAskAgain_whenTemplateNowNeedsConfirming() {
        templateRule("Yes");

        ScheduleMovePersister.Outcome asked = persister.store(info, move(Set.of()));
        ScheduleMovePersister.Outcome stored = persister.store(info, move(Set.of("confirmBooking")));

        assertThat(asked).isEqualTo(new ScheduleMovePersister.Outcome(null, List.of("confirmBooking"), false, null));
        assertThat(stored.moved()).isSameAs(saved);
    }

    /** A move of the visit at FAKE Clinic, in a clinic of two sites. */
    private ScheduleMoveValidator.Move multisiteMove(String providerNo, LocalDate date, Set<String> acknowledged) {
        current.setLocation("FAKE Clinic");
        return new ScheduleMoveValidator.Move(42, "1766300000000", SELF, "FAKE Clinic", providerNo,
                new ScheduleWallClock.Stored(date, LocalTime.of(10, 30), LocalTime.of(10, 59)), acknowledged,
                Set.of("FAKE Clinic", "FAKE Annex"));
    }

    @Test
    @DisplayName("a day put at another site since the page asked is asked about before the overlap, nothing stored")
    void shouldAskAgain_whenTheDayIsNowAtAnotherSite() {
        when(templateComposer.siteInForce(OTHER, DAY)).thenReturn("FAKE Annex");
        day.add(appointment(7, OTHER, DAY, LocalTime.of(10, 45), LocalTime.of(11, 14), "t"));

        ScheduleMovePersister.Outcome asked = persister.store(info, multisiteMove(OTHER, DAY, Set.of("overlap")));

        assertThat(asked).isEqualTo(new ScheduleMovePersister.Outcome(null, List.of("otherSite", "overlap"), false,
                null));
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("a move to a day at another site is stored once confirmed, and one at the visit's site without asking")
    void shouldStore_whenTheOtherSiteIsConfirmed() {
        when(templateComposer.siteInForce(OTHER, DAY)).thenReturn("FAKE Annex");
        when(templateComposer.siteInForce(OTHER, DAY.plusDays(1))).thenReturn("FAKE Clinic");

        assertThat(persister.store(info, multisiteMove(OTHER, DAY, Set.of("otherSite"))).moved()).isSameAs(saved);
        assertThat(persister.store(info, multisiteMove(OTHER, DAY.plusDays(1), Set.of())).moved()).isSameAs(saved);
    }

    @Test
    @DisplayName("another time of the same provider's same day is no move between sites")
    void shouldNotAskAboutTheSite_whenOnlyTheTimeChanges() {
        when(templateComposer.siteInForce(SELF, DAY)).thenReturn("FAKE Annex");

        assertThat(persister.store(info, multisiteMove(SELF, DAY, Set.of())).moved()).isSameAs(saved);
    }

    @Test
    @DisplayName("the versioned edit's refusal comes back unchanged")
    void shouldPropagate_whenVersionedEditRefuses() {
        when(scheduleManager.updateAppointment(any(), any(), anyString(), any(AppointmentUpdateAction.class), any()))
                .thenThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION));

        assertThatThrownBy(() -> persister.store(info, move(Set.of())))
                .isInstanceOf(AppointmentUpdateException.class);
    }

    @Test
    @DisplayName("the lock, the second read and the edit run in one transaction")
    void shouldRunInOneTransaction_forStore() throws NoSuchMethodException {
        Transactional transactional = ScheduleMovePersister.class
                .getMethod("store", LoggedInInfo.class, ScheduleMoveValidator.Move.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNotNull();
        assertThat(transactional.readOnly()).isFalse();
    }
}
