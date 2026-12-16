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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Only free time inside the clinic's bookable codes on the doctor's real template is offered (#3850). */
@Tag("unit")
@Tag("patient-portal")
class PortalOfferedSlotLoaderUnitTest {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 19);
    private static final ZonedDateTime NOW = MONDAY.minusDays(3).atTime(12, 0).atZone(ZONE);
    private static final PortalBookingSettings SETTINGS = new PortalBookingSettings(
            Set.of('B'), 24, "in_person", null, false, 60);

    private final ScheduleManager schedules = mock(ScheduleManager.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final ScheduleTemplateCodeDao codes = mock(ScheduleTemplateCodeDao.class);
    private final PortalOfferedSlotLoader loader = new PortalOfferedSlotLoader(schedules, appointments, codes);

    @BeforeEach
    void fifteenMinuteCodes() {
        ScheduleTemplateCode code = new ScheduleTemplateCode();
        code.setDuration("15");
        when(codes.getByCode(anyChar())).thenReturn(code);
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101"))).thenReturn(List.of());
    }

    /** A day template from "HH:mm" to code, in 15-minute template slots. */
    private DayWorkSchedule template(LocalDate day, Map<String, Character> slots) {
        TreeMap<Calendar, Character> timeSlots = new TreeMap<>();
        slots.forEach((time, code) -> timeSlots.put(
                GregorianCalendar.from(day.atTime(LocalTime.parse(time)).atZone(ZONE)), code));
        DayWorkSchedule schedule = new DayWorkSchedule();
        schedule.setTimeSlotDurationMin(15);
        schedule.setTimeSlots(timeSlots);
        when(schedules.getDayWorkSchedule(eq("101"), eq(GregorianCalendar.from(day.atStartOfDay(ZONE)))))
                .thenReturn(schedule);
        return schedule;
    }

    /** As Hibernate loads them: TIME columns arrive as java.sql.Time, whose toInstant() throws. */
    private static Appointment booked(LocalDate day, String start, String end) {
        Appointment appointment = new Appointment();
        appointment.setStartTime(java.sql.Time.valueOf(LocalTime.parse(start)));
        appointment.setEndTime(java.sql.Time.valueOf(LocalTime.parse(end)));
        return appointment;
    }

    @Test
    void shouldReadTimeColumns_asLoadedByHibernate() {
        assertThat(PortalOfferedSlotLoader.timeOf(java.sql.Time.valueOf("09:15:00"), ZONE)).isEqualTo(LocalTime.of(9, 15));
        assertThat(PortalOfferedSlotLoader.timeOf(Date.from(MONDAY.atTime(14, 30).atZone(ZONE).toInstant()), ZONE))
                .isEqualTo(LocalTime.of(14, 30));
    }

    private List<String> starts(List<PortalOfferedSlotLoader.OpenTime> times) {
        return times.stream().map(time -> time.start().toLocalTime().toString()).toList();
    }

    @Test
    void shouldOfferOnlyBookableCodes_whenTemplateMixesCodes() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'A', "09:30", 'B', "09:45", '_'));
        var times = loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, NOW);
        assertThat(starts(times)).containsExactly("09:00", "09:30");
        assertThat(times).allSatisfy(time -> assertThat(time.durationMinutes()).isEqualTo(15));
    }

    @Test
    void shouldSkipTimes_whenAnAppointmentOverlaps() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'B', "09:30", 'B'));
        // CARLOS ends a 15-minute 09:15 visit at 09:29.
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(booked(MONDAY, "09:15", "09:29")));
        assertThat(starts(loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, NOW)))
                .containsExactly("09:00", "09:30");
    }

    @Test
    void shouldSkipTimes_whenAnOverlappingAppointmentHasNoStatus() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'B', "09:30", 'B'));
        // appointment.status is nullable: a NULL-status visit still occupies 09:15, a cancelled one frees 09:30.
        Appointment cancelled = booked(MONDAY, "09:30", "09:44");
        cancelled.setStatus("C");
        Appointment noStatus = booked(MONDAY, "09:15", "09:29");
        noStatus.setStatus(null);
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(noStatus, cancelled));
        assertThat(starts(loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, NOW)))
                .containsExactly("09:00", "09:30");
    }

    @Test
    void shouldNeverOfferOffTemplate_whenAVisitRunsPastBookableCodes() {
        ScheduleTemplateCode half = new ScheduleTemplateCode();
        half.setDuration("30");
        when(codes.getByCode('B')).thenReturn(half);
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'A', "09:30", 'B', "09:45", 'B'));
        // 09:00 would run into the 'A' slot; 09:45 would run off the end of the template.
        assertThat(starts(loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, NOW)))
                .containsExactly("09:30");
    }

    @Test
    void shouldNeverOfferTimesFromTheNextDay_whenADstTemplateSpillsPastMidnight() {
        LocalDate springForward = LocalDate.of(2026, 3, 8);
        TreeMap<Calendar, Character> slots = new TreeMap<>();
        slots.put(GregorianCalendar.from(springForward.atTime(23, 45).atZone(ZONE)), 'B');
        slots.put(GregorianCalendar.from(springForward.plusDays(1).atStartOfDay(ZONE)), 'B');
        DayWorkSchedule schedule = new DayWorkSchedule();
        schedule.setTimeSlotDurationMin(15);
        schedule.setTimeSlots(slots);
        when(schedules.getDayWorkSchedule("101", GregorianCalendar.from(springForward.atStartOfDay(ZONE))))
                .thenReturn(schedule);

        var times = loader.load("101", springForward, springForward, 8, Set.of(), SETTINGS,
                springForward.minusDays(2).atStartOfDay(ZONE));
        assertThat(starts(times)).containsExactly("23:45");
    }

    @Test
    void shouldBlockBothOffsets_whenAnAppointmentOccupiesARepeatedClockTime() {
        LocalDate fallBack = LocalDate.of(2026, 11, 1);
        DayWorkSchedule day = template(fallBack, Map.of("01:00", 'B', "01:15", 'B', "01:30", 'B'));
        ZonedDateTime early = fallBack.atTime(1, 15).atZone(ZONE);
        ZonedDateTime late = early.withLaterOffsetAtOverlap();
        day.getTimeSlots().put(GregorianCalendar.from(late), 'B');
        day.getTimeSlots().put(GregorianCalendar.from(late.plusMinutes(15)), 'B');
        assertThat(loader.load("101", fallBack, fallBack, 8, Set.of(), SETTINGS, NOW))
                .extracting(PortalOfferedSlotLoader.OpenTime::start).contains(early, late);

        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(booked(fallBack, "01:15", "01:29")));

        assertThat(loader.load("101", fallBack, fallBack, 8, Set.of(), SETTINGS, NOW))
                .extracting(PortalOfferedSlotLoader.OpenTime::start)
                .containsExactly(early.minusMinutes(15), late.plusMinutes(15));
        assertThat(loader.isOpen("101", late, 15, SETTINGS, NOW)).isFalse();
    }

    @Test
    void shouldBlockOnlyThePossibleInterval_whenBookingClocksAreReversedByFallBack() {
        LocalDate fallBack = LocalDate.of(2026, 11, 1);
        DayWorkSchedule day = template(fallBack, Map.of("01:30", 'B', "01:45", 'B'));
        ZonedDateTime early = fallBack.atTime(1, 30).atZone(ZONE);
        ZonedDateTime late = fallBack.atTime(1, 0).atZone(ZONE).withLaterOffsetAtOverlap();
        day.getTimeSlots().put(GregorianCalendar.from(late), 'B');
        day.getTimeSlots().put(GregorianCalendar.from(late.plusMinutes(15)), 'B');
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(booked(fallBack, "01:45", "01:14")));

        assertThat(loader.load("101", fallBack, fallBack, 8, Set.of(), SETTINGS, NOW))
                .extracting(PortalOfferedSlotLoader.OpenTime::start)
                .containsExactly(early, late.plusMinutes(15));
        assertThat(loader.isOpen("101", early.plusMinutes(15), 15, SETTINGS, NOW)).isFalse();
        assertThat(loader.isOpen("101", late, 15, SETTINGS, NOW)).isFalse();
    }

    @Test
    void shouldOfferNothing_whenTheClinicChoseNoCodes() {
        template(MONDAY, Map.of("09:00", 'B'));
        var none = new PortalBookingSettings(Set.of(), 24, "in_person", null, false, 60);
        assertThat(loader.load("101", MONDAY, MONDAY, 8, Set.of(), none, NOW)).isEmpty();
    }

    @Test
    void shouldRespectLeadTime_andSkipHolidaysAndExcludedTimes() {
        template(MONDAY, Map.of("09:00", 'B', "10:00", 'B'));
        ZonedDateTime lateSunday = MONDAY.minusDays(1).atTime(9, 30).atZone(ZONE);
        // 24 hours of lead time from Sunday 09:30 leaves only 10:00.
        assertThat(starts(loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, lateSunday)))
                .containsExactly("10:00");
        Set<ZonedDateTime> taken = Set.of(MONDAY.atTime(9, 0).atZone(ZONE));
        assertThat(starts(loader.load("101", MONDAY, MONDAY, 8, taken, SETTINGS, NOW))).containsExactly("10:00");
        DayWorkSchedule holiday = new DayWorkSchedule();
        holiday.setHoliday(true);
        when(schedules.getDayWorkSchedule(eq("101"), any())).thenReturn(holiday);
        assertThat(loader.load("101", MONDAY, MONDAY, 8, Set.of(), SETTINGS, NOW)).isEmpty();
    }

    @Test
    void shouldSpreadOffers_acrossDaysAndHalves() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'B', "09:30", 'B', "14:00", 'B'));
        template(MONDAY.plusDays(1), Map.of("09:00", 'B', "15:00", 'B'));
        var times = loader.load("101", MONDAY, MONDAY.plusDays(1), 4, Set.of(), SETTINGS, NOW);
        // Monday morning, Tuesday morning, Monday afternoon, Tuesday afternoon; listed in time order.
        assertThat(times).extracting(time -> time.start().toLocalDateTime().toString()).containsExactly(
                "2026-10-19T09:00", "2026-10-19T14:00", "2026-10-20T09:00", "2026-10-20T15:00");
    }

    @Test
    void shouldHaveAnOpenTime_whenABookableTimeIsInTheWindow() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'A'));
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY, SETTINGS, NOW)).isTrue();
    }

    @Test
    void shouldHaveNoOpenTime_whenNothingBookableIsLeftInTheWindow() {
        // Only another code, so nothing is bookable.
        template(MONDAY, Map.of("09:00", 'A', "09:15", 'A'));
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY, SETTINGS, NOW)).isFalse();
        // The one bookable time is taken.
        template(MONDAY, Map.of("09:00", 'B'));
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(booked(MONDAY, "09:00", "09:14")));
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY, SETTINGS, NOW)).isFalse();
        // A bookable time inside the lead time (24 hours) is not offerable, so it does not count.
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101"))).thenReturn(List.of());
        ZonedDateTime tooLate = MONDAY.atTime(8, 0).atZone(ZONE);
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY, SETTINGS, tooLate)).isFalse();
        // And a window that ends before it starts has none.
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY.minusDays(1), SETTINGS, NOW)).isFalse();
    }

    @Test
    void shouldHaveNoOpenTime_andReadNoSchedule_whenTheClinicChoseNoCodes() {
        PortalBookingSettings none = new PortalBookingSettings(Set.of(), 24, "in_person", null, false, 60);
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY.plusDays(14), none, NOW)).isFalse();
        verify(schedules, never()).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldStopAtTheFirstDayWithATime_whenLookingForOne() {
        template(MONDAY, Map.of("09:00", 'B'));
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY.plusDays(60), SETTINGS, NOW)).isTrue();
        // One day read, not sixty-one: the dialog asks this of every provider.
        verify(schedules, times(1)).getDayWorkSchedule(any(), any());
    }

    // ---- Daylight saving changes and the window's ends (booking scenario matrix of #6427) ----

    @Test
    void shouldCountTheLeadTimeInElapsedHours_acrossTheFallBackChange() {
        // Clocks go back at 02:00 on 1 Nov 2026: 24 hours after Saturday 12:00 is Sunday 11:00, not 12:00.
        LocalDate sunday = LocalDate.of(2026, 11, 1);
        template(sunday, Map.of("10:45", 'B', "11:00", 'B'));
        ZonedDateTime saturdayNoon = LocalDate.of(2026, 10, 31).atTime(12, 0).atZone(ZONE);
        assertThat(starts(loader.load("101", sunday, sunday, 8, Set.of(), SETTINGS, saturdayNoon)))
                .containsExactly("11:00");
    }

    @Test
    void shouldCountTheLeadTimeInElapsedHours_acrossTheSpringForwardChange() {
        // Clocks go forward at 02:00 on 8 Mar 2026: 24 hours after Saturday 12:00 is Sunday 13:00.
        LocalDate sunday = LocalDate.of(2026, 3, 8);
        template(sunday, Map.of("12:45", 'B', "13:00", 'B'));
        ZonedDateTime saturdayNoon = LocalDate.of(2026, 3, 7).atTime(12, 0).atZone(ZONE);
        assertThat(starts(loader.load("101", sunday, sunday, 8, Set.of(), SETTINGS, saturdayNoon)))
                .containsExactly("13:00");
    }

    @Test
    void shouldOfferTheLastDayOfTheWindow_andNotTheDayAfter() {
        LocalDate friday = MONDAY.plusDays(4);
        template(friday, Map.of("09:00", 'B'));
        template(friday.plusDays(1), Map.of("09:00", 'B'));
        assertThat(loader.load("101", MONDAY, friday, 8, Set.of(), SETTINGS, NOW))
                .extracting(time -> time.start().toLocalDate()).containsExactly(friday);
    }

    // ---- Schedule reads on sparse and dense calendars (review of #6427) ----

    /** The days the provider has a schedule row for, as the schedule date table says. */
    private void scheduledOn(LocalDate... days) {
        when(schedules.getScheduledDays(any(), any(), any())).thenReturn(days.length == 0
                ? Optional.of(Map.<String, Set<LocalDate>>of()) : Optional.of(Map.of("101", Set.of(days))));
    }

    @Test
    void shouldMakeOneScheduleQueryAndReadNoDay_forFiftyProvidersWithNoScheduleInTheWindow() {
        // 50 active providers and 92 days used to be 4,600 day reads, each two lookups (review of #6427).
        List<String> fifty = java.util.stream.IntStream.range(100, 150).mapToObj(String::valueOf).toList();
        when(schedules.getScheduledDays(any(), any(), any())).thenReturn(Optional.of(Map.<String, Set<LocalDate>>of()));
        assertThat(loader.providersWithOpenTime(fifty, MONDAY, MONDAY.plusDays(91), SETTINGS, NOW)).isEmpty();
        verify(schedules, times(1)).getScheduledDays(any(), any(), any());
        verify(schedules, never()).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldReadOnlyTheOneScheduledDay_forFiftyProvidersOfWhomOneWorks() {
        List<String> fifty = java.util.stream.IntStream.range(100, 150).mapToObj(String::valueOf).toList();
        template(MONDAY, Map.of("09:00", 'B'));
        // Provider 101 is among the fifty (the template helper stubs 101), once: a list that named 101 twice would
        // read its one day twice.
        assertThat(fifty).containsOnlyOnce("101");
        scheduledOn(MONDAY);
        assertThat(loader.providersWithOpenTime(fifty, MONDAY, MONDAY.plusDays(91), SETTINGS, NOW))
                .containsExactly("101");
        verify(schedules, times(1)).getScheduledDays(any(), any(), any());
        verify(schedules, times(1)).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldReadEveryDayOfEveryProvider_onlyWhenTheScheduledDaysCannotBeListed() {
        // Unknown (the default of a mock) is not "no schedule": nothing is skipped on a guess.
        List<String> three = List.of("101", "102", "103");
        assertThat(loader.providersWithOpenTime(three, MONDAY, MONDAY.plusDays(4), SETTINGS, NOW)).isEmpty();
        verify(schedules, times(15)).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldReadOnlyTheScheduledDays_whenLookingForAProviderOnASparseCalendar() {
        // A provider who works two days in a 92-day window: those two days are read, not ninety-two.
        template(MONDAY, Map.of("09:00", 'B'));
        scheduledOn(MONDAY.plusDays(40), MONDAY.plusDays(70));
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY.plusDays(91), SETTINGS, NOW)).isFalse();
        verify(schedules, times(2)).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldReadNoDay_whenTheProviderHasNoScheduleInTheWindow() {
        scheduledOn();
        assertThat(loader.hasOpenTime("101", MONDAY, MONDAY.plusDays(91), SETTINGS, NOW)).isFalse();
        assertThat(loader.load("101", MONDAY, MONDAY.plusDays(91), 4, Set.of(), SETTINGS, NOW)).isEmpty();
        verify(schedules, never()).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldOfferTheSameTimes_whetherOrNotTheScheduledDaysAreKnown() {
        template(MONDAY, Map.of("09:00", 'B', "13:00", 'B'));
        template(MONDAY.plusDays(2), Map.of("09:30", 'B'));
        var unknown = loader.load("101", MONDAY, MONDAY.plusDays(14), 8, Set.of(), SETTINGS, NOW);
        scheduledOn(MONDAY, MONDAY.plusDays(2));
        var known = loader.load("101", MONDAY, MONDAY.plusDays(14), 8, Set.of(), SETTINGS, NOW);
        assertThat(known).isEqualTo(unknown).hasSize(3);
    }

    @Test
    void shouldStopReadingDays_onceEnoughDaysHaveATimeForTheRequest() {
        // Ten working days, three times wanted: the spread takes one time from each of the first three
        // days that have one, so no more than those days need to be read.
        for (int day = 0; day < 10; day++) {
            template(MONDAY.plusDays(day), Map.of("09:00", 'B', "09:15", 'B'));
        }
        var times = loader.load("101", MONDAY, MONDAY.plusDays(9), 3, Set.of(), SETTINGS, NOW);
        assertThat(times).extracting(time -> time.start().toLocalDate())
                .containsExactly(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(2));
        verify(schedules, times(3)).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldStillReadEveryDay_whenTheDaysAreSparseAndFewerThanWanted() {
        template(MONDAY, Map.of("09:00", 'B'));
        template(MONDAY.plusDays(5), Map.of("09:00", 'B'));
        var times = loader.load("101", MONDAY, MONDAY.plusDays(9), 4, Set.of(), SETTINGS, NOW);
        assertThat(times).hasSize(2);
        verify(schedules, times(10)).getDayWorkSchedule(any(), any());
    }

    @Test
    void shouldReportStillOpen_onlyForTheSameTimeAndLength() {
        template(MONDAY, Map.of("09:00", 'B', "09:15", 'B'));
        ZonedDateTime nine = MONDAY.atTime(9, 0).atZone(ZONE);
        assertThat(loader.isOpen("101", nine, 15, SETTINGS, NOW)).isTrue();
        assertThat(loader.isOpen("101", nine, 30, SETTINGS, NOW)).isFalse();
        assertThat(loader.isOpen("101", nine, 15, SETTINGS, nine)).isFalse();
        when(appointments.findByDateRangeAndProvider(any(), any(), eq("101")))
                .thenReturn(List.of(booked(MONDAY, "09:00", "09:14")));
        assertThat(loader.isOpen("101", nine, 15, SETTINGS, NOW)).isFalse();
    }
}
