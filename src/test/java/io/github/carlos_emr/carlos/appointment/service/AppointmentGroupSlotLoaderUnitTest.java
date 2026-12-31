/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot.Booking;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot.Line;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import java.sql.Date;
import java.sql.Time;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

@Tag("unit")
@Tag("appointment")
@DisplayName("What the providers of a group have at the time of an appointment")
class AppointmentGroupSlotLoaderUnitTest {
    private static final Date DAY = Date.valueOf("2031-05-14");

    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final MyGroupDao groups = mock(MyGroupDao.class);
    private final ScheduleDateDao schedules = mock(ScheduleDateDao.class);
    private final AppointmentGroupSlotLoader loader = new AppointmentGroupSlotLoader(appointments, groups, schedules);
    private final Map<String, String> form = new HashMap<>(Map.of("appointment_date", "2031-05-14", "start_time", "9:00am",
            "end_time", "09:14", "keyword", "FAKE-Patient,Pat"));
    private final List<Appointment> sameTime = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(groups.search_groupprovider("FAKE-group")).thenReturn(List.of(new Provider("101"), new Provider("102"),
                new Provider("103")));
        when(appointments.search_otherappt(any(), any(), any(), any(), any())).thenReturn(sameTime);
    }

    private AppointmentGroupSlot load() {
        return loader.load(AppointmentForms.of(form), "FAKE-group");
    }

    private Appointment booking(int number, String provider, int patient, String name) {
        Appointment booking = new Appointment();
        booking.setId(number);
        booking.setProviderNo(provider);
        booking.setDemographicNo(patient);
        booking.setName(name);
        booking.setStatus("t");
        booking.setAppointmentDate(DAY);
        booking.setStartTime(Time.valueOf("09:00:00"));
        booking.setEndTime(Time.valueOf("09:14:00"));
        booking.setUpdateDateTime(new java.util.Date(5000));
        sameTime.add(booking);
        return booking;
    }

    private void open(Appointment booking) {
        form.put("appointment_no", booking.getId().toString());
        when(appointments.find(booking.getId())).thenReturn(booking);
    }

    private static Line lineOf(String provider, AppointmentGroupSlot slot) {
        return slot.lines().stream().filter(line -> line.provider().getProviderNo().equals(provider)).findFirst().orElseThrow();
    }

    @Test
    void shouldTakeTheTimeAndTheNameOfTheForm_forANewAppointment() {
        booking(7, "101", 42, "FAKE-Patient,Pat");

        AppointmentGroupSlot slot = load();

        assertThat(slot.date()).isEqualTo("2031-05-14");
        assertThat(slot.start()).isEqualTo("09:00");
        assertThat(slot.end()).isEqualTo("09:14");
        assertThat(slot.name()).isEqualTo("FAKE-Patient,Pat");
        // An appointment that exists already is not the one that the page books.
        assertThat(lineOf("101", slot).bookings())
                .containsExactly(new Booking(7, "5000", "09:00", "09:14", true, "FAKE-Patient,Pat", false));
        assertThat(lineOf("101", slot).own()).isNull();
    }

    @Test
    void shouldTakeTheTimeAndTheNameOfTheStoredOne_forAnAppointmentThatIsChanged() {
        open(booking(7, "101", 42, "FAKE-Patient,Pat"));
        form.putAll(Map.of("start_time", "11:00", "end_time", "11:30", "keyword", "FAKE-Other"));

        AppointmentGroupSlot slot = load();

        assertThat(slot.start()).isEqualTo("09:00");
        assertThat(slot.end()).isEqualTo("09:14");
        assertThat(slot.name()).isEqualTo("FAKE-Patient,Pat");
    }

    @Test
    void shouldMarkTheAppointment_whereItIsBookedWithAnotherProviderToo() {
        open(booking(7, "101", 42, "FAKE-Patient,Pat"));
        booking(8, "102", 0, "FAKE-Patient,Pat");
        booking(9, "103", 42, "FAKE-Other");
        booking(10, "103", 42, "FAKE-Patient,Pat").setEndTime(Time.valueOf("09:29:00"));

        AppointmentGroupSlot slot = load();

        assertThat(lineOf("101", slot).own().appointmentNo()).isEqualTo(7);
        assertThat(lineOf("101", slot).bookedForThePatient()).isTrue();
        assertThat(lineOf("101", slot).bookedWithoutPatient()).isFalse();
        assertThat(lineOf("102", slot).own().appointmentNo()).isEqualTo(8);
        assertThat(lineOf("102", slot).bookedForThePatient()).isFalse();
        assertThat(lineOf("102", slot).bookedWithoutPatient()).isTrue();
        assertThat(lineOf("103", slot).bookings()).hasSize(2);
        assertThat(lineOf("103", slot).own()).isNull();
    }

    @Test
    void shouldListTheProvidersWhoWorkFirst_eachInTheOrderOfTheGroup() {
        when(schedules.findByProviderNoAndDate("102", DAY)).thenReturn(new ScheduleDate());
        when(schedules.findByProviderNoAndDate("103", DAY)).thenReturn(new ScheduleDate());

        List<Line> lines = load().lines();

        assertThat(lines).extracting(line -> line.provider().getProviderNo()).containsExactly("102", "103", "101");
        assertThat(lines).extracting(Line::available).containsExactly(true, true, false);
    }

    @ParameterizedTest
    @CsvSource({"appointment_date, ''", "appointment_date, tomorrow", "start_time, ''", "start_time, soon", "end_time, a:b"})
    void shouldAnswerBadRequest_whenTheFormNamesNoTime(String field, String text) {
        form.put(field, text);

        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(this::load)
                .satisfies(refused -> assertThat(refused.getStatusCode().value()).isEqualTo(400));
    }
}
