/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.test.support.ServiceTransactions;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * An appointment and its number in the clinic's other system are stored together or not at all.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("appointment")
class AppointmentRecordServiceUnitTest extends CarlosUnitTestBase {

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final ScheduleManager schedule = mock(ScheduleManager.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final Runnable storageStarted = mock(Runnable.class);
    private final Appointment appointment = new Appointment();
    private AppointmentRecordService records;
    private MockedStatic<OtherIdManager> numbers;

    @BeforeEach
    void setUpService() {
        registerMock(OtherIdDAO.class, mock(OtherIdDAO.class));
        numbers = mockStatic(OtherIdManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        records = ServiceTransactions.withTransactions(new AppointmentRecordService(appointments, schedule), transactions);
        doAnswer(call -> {
            appointment.setId(61);
            return null;
        }).when(appointments).persist(appointment);
    }

    @AfterEach
    void closeNumbers() {
        numbers.close();
    }

    private void refuseTheNumber() {
        numbers.when(() -> OtherIdManager.saveIdAppointment(61, "appt_mc_number", "FAKE-7"))
                .thenThrow(new IllegalStateException("database unavailable"));
    }

    @Test
    void shouldTellTheTokenFirst_whenAnAppointmentIsBooked() {
        assertThat(records.book(appointment, "FAKE-7", storageStarted)).isEqualTo(61);

        InOrder order = inOrder(transactions, storageStarted, appointments);
        order.verify(transactions).getTransaction(any());
        order.verify(storageStarted).run();
        order.verify(appointments).persist(appointment);
        order.verify(transactions).commit(any());
        numbers.verify(() -> OtherIdManager.saveIdAppointment(61, "appt_mc_number", "FAKE-7"));
    }

    @Test
    void shouldTakeTheBookingBack_whenTheNumberCannotBeStored() {
        refuseTheNumber();

        assertThatThrownBy(() -> records.book(appointment, "FAKE-7", storageStarted)).isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldTakeTheChangeBack_whenTheNumberCannotBeStored() {
        LoggedInInfo user = new LoggedInInfo();
        when(schedule.updateAppointment(eq(user), eq(61), eq("1700000000000"), any())).thenReturn(appointment);
        refuseTheNumber();

        assertThatThrownBy(() -> records.change(user, 61, "1700000000000", "FAKE-7", stored -> { }))
                .isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }
}
