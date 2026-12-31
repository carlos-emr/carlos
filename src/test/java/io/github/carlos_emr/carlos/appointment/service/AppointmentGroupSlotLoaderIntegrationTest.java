/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot.Booking;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@Tag("integration")
@Tag("dao")
@Tag("appointment")
@DisplayName("Which stored appointments a provider has at the time of a group booking")
@Transactional
class AppointmentGroupSlotLoaderIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "990101";

    @Autowired
    private OscarAppointmentDao appointments;
    private final MyGroupDao groups = mock(MyGroupDao.class);
    private final Map<String, String> form = new HashMap<>(Map.of("appointment_date", "2031-05-14", "start_time", "09:00",
            "end_time", "09:14", "keyword", "FAKE-Patient,Pat"));

    @BeforeEach
    void formGroup() {
        when(groups.search_groupprovider("FAKE-group")).thenReturn(List.of(new Provider(PROVIDER)));
    }

    private Appointment store(String day, String start, String end, String status) {
        Appointment booking = new Appointment();
        booking.setProviderNo(PROVIDER);
        booking.setAppointmentDate(Date.valueOf(day));
        booking.setStartTime(Time.valueOf(start + ":00"));
        booking.setEndTime(Time.valueOf(end + ":00"));
        booking.setName("FAKE-Other");
        booking.setStatus(status);
        booking.setNotes("");
        booking.setReason("");
        booking.setCreator("FAKE");
        booking.setCreateDateTime(new java.util.Date());
        booking.setDemographicNo(1);
        appointments.persist(booking);
        appointments.flush();
        return booking;
    }

    private List<Booking> listed() {
        return new AppointmentGroupSlotLoader(appointments, groups, mock(ScheduleDateDao.class))
                .load(AppointmentForms.of(form), "FAKE-group").lines().getFirst().bookings();
    }

    /** The last minute of an appointment is stored: one of a quarter of an hour at nine ends at 09:14. */
    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource({"08:50,09:05", "08:45,09:00", "09:05,09:20", "09:14,09:28", "09:02,09:10", "09:00,09:14", "08:30,10:00",
            "09:00,09:29", "08:45,09:14"})
    void shouldListAnAppointment_thatTakesAMinuteOfTheNewOne(String start, String end) {
        store("2031-05-14", start, end, "t");

        assertThat(listed()).extracting(Booking::start, Booking::end)
                .containsExactly(tuple(start, end));
    }

    @ParameterizedTest(name = "{0}, {1} to {2}")
    @CsvSource({"2031-05-14,08:45,08:59", "2031-05-14,09:15,09:29", "2031-05-14,07:00,07:14", "2031-05-15,09:00,09:14"})
    void shouldNotListAnAppointment_beforeOrAfterTheNewOne(String day, String start, String end) {
        store(day, start, end, "t");

        assertThat(listed()).isEmpty();
    }

    /** The page shows what is stored at this time, whatever its status is. */
    @ParameterizedTest
    @CsvSource({"C", "N"})
    void shouldListAnAppointment_thatWasCancelledOrMissed(String status) {
        store("2031-05-14", "09:00", "09:14", status);

        assertThat(listed()).hasSize(1);
    }

    @Test
    void shouldFindTheAppointmentOfTheForm_whenItEndsAfterMidnight() {
        Appointment late = store("2031-05-14", "23:50", "00:09", "t");
        store("2031-05-14", "09:00", "09:14", "t");
        form.put("appointment_no", late.getId().toString());

        assertThat(listed()).extracting(Booking::appointmentNo, Booking::own)
                .containsExactly(tuple(late.getId(), true));
    }
}
