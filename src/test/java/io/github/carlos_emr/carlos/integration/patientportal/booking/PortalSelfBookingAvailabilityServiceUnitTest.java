/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import java.sql.Time;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@Tag("patient-portal")
class PortalSelfBookingAvailabilityServiceUnitTest {
    private static final String PREFIX = "patient_portal.booking.self_booking.";
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 19);
    private static final Clock CLOCK = Clock.fixed(TODAY.atTime(10, 0).atZone(ZONE).toInstant(), ZONE);

    private final ProviderDao providers = mock(ProviderDao.class);
    private final ScheduleManager schedules = mock(ScheduleManager.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final ScheduleTemplateCodeDao definitions = mock(ScheduleTemplateCodeDao.class);
    private final PortalSelfBookingAvailabilityService service = new PortalSelfBookingAvailabilityService(
            new PortalOfferedSlotLoader(schedules, appointments, definitions), providers, CLOCK);

    @BeforeEach
    void setUp() {
        Provider active = new Provider();
        active.setStatus("1");
        when(providers.getProvider("101")).thenReturn(active);
        ScheduleTemplateCode definition = new ScheduleTemplateCode();
        definition.setDuration("15");
        when(definitions.getByCode(anyChar())).thenReturn(definition);
    }

    @ParameterizedTest
    @CsvSource({
        "patient_portal.enabled, false",
        "patient_portal.enabled, yes",
        "patient_portal.booking.self_booking.enabled, false",
        "patient_portal.booking.self_booking.enabled, on",
        "patient_portal.booking.self_booking.provider_types, ''",
        "patient_portal.booking.self_booking.provider_types, '101:follow_up:B,101:follow_up:C'",
        "patient_portal.booking.self_booking.provider_types, '101:follow_up:B,102:lab_review:_'",
        "patient_portal.booking.self_booking.provider_types, '-1:follow_up:B'",
        "patient_portal.booking.self_booking.provider_types, '1234567:follow_up:B'",
        "patient_portal.booking.self_booking.horizon_days, 93",
        "patient_portal.booking.self_booking.lead_hours, -1",
        "patient_portal.booking.self_booking.max_times, invalid"
    })
    void shouldFailClosed_whenClinicSettingsAreInvalid(String key, String value) {
        var properties = enabledSettings();
        properties.put(key, value);

        assertThat(service.preview("101", "follow_up", PortalSelfBookingSettings.fromProperties(properties::get)))
                .isEmpty();
        verifyNoInteractions(providers, schedules, appointments);
    }

    @Test
    void shouldRequireExplicitClinicOptIn_inTheProductionEntryPoint() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("patient_portal.enabled")).thenReturn("true");
        when(properties.getProperty(PREFIX + "provider_types")).thenReturn("101:follow_up:B");

        try (var singleton = mockStatic(CarlosProperties.class)) {
            singleton.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(service.preview("101", "follow_up")).isEmpty();

            when(properties.getProperty(PREFIX + "enabled")).thenReturn(" TrUe ");
            assertThat(service.preview("101", "follow_up")).hasValueSatisfying(times -> assertThat(times).isEmpty());
        }
    }

    @Test
    void shouldRequireAnAllowlistedPair_withAnActiveProvider() {
        var policy = PortalSelfBookingSettings.fromProperties(enabledSettings()::get);
        assertThat(service.preview("101", "lab_review", policy)).isEmpty();
        assertThat(service.preview("102", "follow_up", policy)).isEmpty();
        verifyNoInteractions(providers, schedules, appointments);

        assertThat(service.preview("102", "lab_review", policy)).isEmpty();
        Provider inactive = new Provider();
        inactive.setStatus("0");
        when(providers.getProvider("102")).thenReturn(inactive);
        assertThat(service.preview("102", "lab_review", policy)).isEmpty();
        verifyNoInteractions(schedules, appointments);
    }

    @Test
    void shouldUseRealOpenTimes_forTheConfiguredTypeAndExactWindow() {
        DayWorkSchedule today = template(TODAY, Map.of("11:45", 'B', "12:00", 'B', "12:15", 'B',
                "12:30", 'L', "12:45", 'F'));
        template(TODAY.plusDays(1), Map.of("09:45", 'B', "10:00", 'B', "10:15", 'B'));
        Appointment booked = new Appointment();
        booked.setStartTime(Time.valueOf("12:15:00"));
        booked.setEndTime(Time.valueOf("12:29:00"));
        Appointment cancelled = new Appointment();
        cancelled.setStartTime(Time.valueOf("12:00:00"));
        cancelled.setEndTime(Time.valueOf("12:14:00"));
        cancelled.setStatus("C");
        when(appointments.findByDateRangeAndProvider(
                eq(Date.from(TODAY.atStartOfDay(ZONE).toInstant())),
                eq(Date.from(TODAY.plusDays(1).atStartOfDay(ZONE).toInstant())), eq("101")))
                .thenReturn(List.of(booked, cancelled));

        var properties = enabledSettings();
        properties.put(PREFIX + "lead_hours", "2");
        properties.put(PREFIX + "horizon_days", "1");
        var policy = PortalSelfBookingSettings.fromProperties(properties::get);
        assertThat(service.preview("101", "follow_up", policy)).hasValueSatisfying(times ->
                assertThat(times).containsExactly(time(TODAY, 12, 0), time(TODAY, 12, 45),
                        time(TODAY.plusDays(1), 9, 45)));

        today.setHoliday(true);
        assertThat(service.preview("101", "follow_up", policy)).hasValueSatisfying(times ->
                assertThat(times).containsExactly(time(TODAY.plusDays(1), 9, 45)));
    }

    @Test
    void shouldCapTimesAndExcludeAnAlreadyStartingSlot_withZeroNotice() {
        template(TODAY, Map.of("10:00", 'B', "10:15", 'B', "10:30", 'B', "10:45", 'B'));
        var properties = enabledSettings();
        properties.put(PREFIX + "lead_hours", "0");
        properties.put(PREFIX + "max_times", "2");

        assertThat(service.preview("101", "follow_up", PortalSelfBookingSettings.fromProperties(properties::get)))
                .hasValueSatisfying(times -> assertThat(times).containsExactly(time(TODAY, 10, 15), time(TODAY, 10, 30)));
    }

    private static Map<String, String> enabledSettings() {
        return new HashMap<>(Map.of("patient_portal.enabled", "true", PREFIX + "enabled", "true",
                PREFIX + "provider_types", "101:follow_up:BF,102:lab_review:L"));
    }

    private DayWorkSchedule template(LocalDate day, Map<String, Character> entries) {
        TreeMap<Calendar, Character> slots = new TreeMap<>();
        entries.forEach((time, code) -> slots.put(GregorianCalendar.from(day.atTime(LocalTime.parse(time)).atZone(ZONE)),
                code));
        DayWorkSchedule schedule = new DayWorkSchedule();
        schedule.setTimeSlotDurationMin(15);
        schedule.setTimeSlots(slots);
        when(schedules.getDayWorkSchedule("101", GregorianCalendar.from(day.atStartOfDay(ZONE))))
                .thenReturn(schedule);
        return schedule;
    }

    private static PortalSelfBookingAvailabilityService.AvailableTime time(LocalDate day, int hour, int minute) {
        OffsetDateTime start = day.atTime(hour, minute).atZone(ZONE).toOffsetDateTime();
        return new PortalSelfBookingAvailabilityService.AvailableTime(start, 15);
    }
}
