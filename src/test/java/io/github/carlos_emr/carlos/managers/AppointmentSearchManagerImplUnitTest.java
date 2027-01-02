/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.managers;

import java.util.BitSet;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.appointment.search.Provider;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AppointmentSearchManagerImpl}.
 *
 * <p>Verifies that malformed appointment-search filter keys fail fast instead of
 * being silently ignored at search time.</p>
 *
 * @since 2026-04-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AppointmentSearchManagerImpl unit tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("appointment")
class AppointmentSearchManagerImplUnitTest extends CarlosUnitTestBase {

    @Mock
    private ScheduleManager scheduleManager;

    @Mock
    private DemographicManager demographicManager;

    @Mock
    private SearchConfig searchConfig;

    @Mock
    private Provider provider;

    @Mock
    private Demographic demographic;

    @Mock
    private LoggedInInfo loggedInInfo;

    private AppointmentSearchManagerImpl appointmentSearchManager;

    @BeforeEach
    void setUp() {
        appointmentSearchManager = new AppointmentSearchManagerImpl();
        injectDependency(appointmentSearchManager, "scheduleManager", scheduleManager);
        injectDependency(appointmentSearchManager, "demographicManager", demographicManager);
    }

    @Test
    void shouldExcludePartialConflictsAndDisallowedMinutes_evenWithoutOptionalFilters() {
        registerMock(ScheduleManager.class, scheduleManager);
        Calendar day = new GregorianCalendar(2026, Calendar.AUGUST, 12);
        var schedule = new DayWorkSchedule();
        schedule.setTimeSlotDurationMin(15);
        // The template has a different appointment type at 09:45 and a break at 10:15.
        for (int minute : List.of(0, 15, 30, 45, 60, 90, 105)) {
            var start = new GregorianCalendar(2026, Calendar.AUGUST, 12, 9, minute);
            schedule.getTimeSlots().put(start, minute == 45 ? 'B' : 'A');
        }
        var occupied = new BitSet();
        occupied.set(9 * 60 + 7, 9 * 60 + 11);
        occupied.set(11 * 60); // An appointment ending at 11:00 still fits.
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(demographic.getProviderNo()).thenReturn("111");
        when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                .thenReturn(Map.of(provider, new Character[]{'A'}));
        when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
        when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(30);
        when(provider.getProviderNo()).thenReturn("200");
        when(scheduleManager.getDayWorkSchedule("200", day)).thenReturn(schedule);
        when(scheduleManager.getOccupiedMinutes("200", day.getTime())).thenReturn(occupied);
        var existing = new FilterDefinition();
        existing.setFilterClassName("ExistingAppointment");
        var contiguous = new FilterDefinition();
        contiguous.setFilterClassName("SufficientContiguousTime");
        var multi = new FilterDefinition();
        multi.setFilterClassName("MultiUnit");
        when(provider.getFilter()).thenReturn(List.of()).thenReturn(List.of(existing, existing, contiguous))
                .thenReturn(List.of(existing, multi));
        for (int attempt = 0; attempt < 3; attempt++) {
            var offered = appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, day);
            assertThat(offered).extracting(slot -> slot.getAvailableApptTime())
                    .containsExactly(new GregorianCalendar(2026, Calendar.AUGUST, 12, 9, 15),
                            new GregorianCalendar(2026, Calendar.AUGUST, 12, 10, 30));
        }
        org.mockito.Mockito.verify(scheduleManager, org.mockito.Mockito.times(3))
                .getOccupiedMinutes("200", day.getTime());
        // The first filter can eliminate every start on a fully occupied day.
        occupied.set(9 * 60, 11 * 60);
        assertThat(appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, day)).isEmpty();
        org.mockito.Mockito.verify(scheduleManager, org.mockito.Mockito.times(4))
                .getOccupiedMinutes("200", day.getTime());
        when(scheduleManager.getOccupiedMinutes("200", day.getTime())).thenThrow(new IllegalStateException("Unavailable"));
        assertThatThrownBy(() -> appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, day))
                .isInstanceOf(AppointmentSearchManager.AppointmentSearchException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldUseLastStoredMinute_whenElapsedTimeIncludesTheRepeatedHour() {
        var original = java.util.TimeZone.getDefault();
        var zone = java.time.ZoneId.of("America/Toronto");
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone));
            when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
            when(demographic.getProviderNo()).thenReturn("111");
            when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                    .thenReturn(Map.of(provider, new Character[]{'A'}));
            when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
            when(provider.getProviderNo()).thenReturn("200");
            when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(120);

            for (var day : List.of(java.time.LocalDate.of(2026, 10, 31), java.time.LocalDate.of(2026, 11, 1))) {
                var midnight = GregorianCalendar.from(day.atStartOfDay(zone));
                var schedule = new DayWorkSchedule();
                schedule.setTimeSlotDurationMin(15);
                for (int minute = 30; minute < 150; minute += 15) {
                    var wall = day.atStartOfDay().plusMinutes(minute);
                    schedule.getTimeSlots().put(GregorianCalendar.from(wall.atZone(zone).withLaterOffsetAtOverlap()), 'A');
                }
                var occupied = new BitSet();
                occupied.set(120, 150);
                when(scheduleManager.getDayWorkSchedule("200", midnight)).thenReturn(schedule);
                when(scheduleManager.getOccupiedMinutes("200", midnight.getTime())).thenReturn(occupied);
                var first = schedule.getTimeSlots().firstKey();
                for (var name : List.of("", "SufficientContiguousTime", "MultiUnit")) {
                    var filter = new FilterDefinition();
                    filter.setFilterClassName(name);
                    when(provider.getFilter()).thenReturn(name.isEmpty() ? List.of() : List.of(filter));
                    var offered = appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, midnight);
                    assertThat(offered.stream().anyMatch(slot -> slot.getAvailableApptTime().equals(first)))
                            .as("%s with filter %s", day, name).isEqualTo(day.getMonthValue() == 11);
                }
                // On the change day 00:30 + 120 elapsed minutes stores 01:29 as the final minute.
                occupied.set(89);
                when(provider.getFilter()).thenReturn(List.of());
                assertThat(appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, midnight))
                        .noneMatch(slot -> slot.getAvailableApptTime().equals(first));
            }
        } finally {
            java.util.TimeZone.setDefault(original);
        }
    }

    @Test
    void shouldExcludeOnlyIntervalsCrossingTheGap_whenOfferingSpringAppointments() {
        var original = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
            when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
            when(demographic.getProviderNo()).thenReturn("111");
            when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                    .thenReturn(Map.of(provider, new Character[]{'A'}));
            when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
            when(provider.getProviderNo()).thenReturn("200");
            when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(30);
            for (int day : List.of(7, 8)) {
                var midnight = new java.util.GregorianCalendar(2026, Calendar.MARCH, day);
                DayWorkSchedule schedule = new DayWorkSchedule();
                var slots = new TreeMap<Calendar, Character>();
                for (int minutes : List.of(90, 105, 120, 135)) {
                    Calendar slot = (Calendar) midnight.clone();
                    slot.add(Calendar.MINUTE, minutes);
                    slots.put(slot, 'A');
                }
                schedule.setTimeSlotDurationMin(15);
                schedule.setTimeSlots(slots);
                when(scheduleManager.getOccupiedMinutes("200", midnight.getTime())).thenReturn(new BitSet());
                when(scheduleManager.getDayWorkSchedule("200", midnight)).thenReturn(schedule);
                var offered = appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, midnight);
                org.assertj.core.api.Assertions.assertThat(offered)
                        .extracting(slot -> slot.getAvailableApptTime().get(Calendar.MINUTE))
                        .containsExactlyElementsOf(day == 7 ? List.of(30, 45, 0) : List.of(30, 0));
            }

            // One long grid slot can span the entire missing hour without a gap between starts.
            var spring = new GregorianCalendar(2026, Calendar.MARCH, 8);
            var longSlot = new DayWorkSchedule();
            longSlot.setTimeSlotDurationMin(240);
            longSlot.getTimeSlots().put(spring, 'A');
            when(scheduleManager.getDayWorkSchedule("200", spring)).thenReturn(longSlot);
            when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(120, 121);
            assertThat(appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, spring)).hasSize(1);
            assertThat(appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, spring)).isEmpty();
        } finally {
            java.util.TimeZone.setDefault(original);
        }
    }

    @Test
    void shouldReportBadDurationsAndOmitCrossDayOffers_whenPreparingLateAppointments() {
        var start = new java.util.GregorianCalendar(2026, Calendar.MARCH, 7, 23, 45);
        var schedule = new DayWorkSchedule();
        schedule.setTimeSlots(new TreeMap<>(Map.of(start, 'A')));
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(demographic.getProviderNo()).thenReturn("111");
        when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                .thenReturn(Map.of(provider, new Character[]{'A'}));
        when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
        when(provider.getProviderNo()).thenReturn("200");
        when(scheduleManager.getDayWorkSchedule("200", start)).thenReturn(schedule);
        when(scheduleManager.getOccupiedMinutes("200", start.getTime())).thenReturn(new BitSet());
        for (Integer grid : java.util.Arrays.asList(null, 0, 1441)) {
            schedule.setTimeSlotDurationMin(grid);
            assertThatThrownBy(() -> appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, start))
                    .isInstanceOf(AppointmentSearchManager.AppointmentSearchException.class)
                    .hasMessage("Invalid schedule grid");
        }
        schedule.setTimeSlotDurationMin(15);
        for (Integer duration : java.util.Arrays.asList(null, 0, 1441)) {
            when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(duration);
            assertThatThrownBy(() -> appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, start))
                    .isInstanceOf(AppointmentSearchManager.AppointmentSearchException.class)
                    .hasMessage("Invalid appointment duration");
        }
        when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(30, 15);
        org.assertj.core.api.Assertions.assertThat(appointmentSearchManager.findAppointment(
                loggedInInfo, searchConfig, 123, 456L, start)).isEmpty();
        org.assertj.core.api.Assertions.assertThat(appointmentSearchManager.findAppointment(
                loggedInInfo, searchConfig, 123, 456L, start)).hasSize(1);
    }

    @Test
    void shouldSkipEmptySchedules_whenPreparingToInvokeFilters() {
        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(demographic.getProviderNo()).thenReturn("111");
        when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                .thenReturn(Map.of(provider, new Character[]{'A'}));
        when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(3);
        when(provider.getProviderNo()).thenReturn("200");
        var holiday = new DayWorkSchedule();
        holiday.setHoliday(true);
        when(scheduleManager.getDayWorkSchedule(eq("200"), any(Calendar.class)))
                .thenReturn(null, holiday, new DayWorkSchedule());

        assertThat(appointmentSearchManager.findAppointment(
                loggedInInfo, searchConfig, 123, 456L, Calendar.getInstance())).isEmpty();
        org.mockito.Mockito.verify(provider, org.mockito.Mockito.never()).getFilter();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAuditTheCallerAndOfferTheFreeHalfHour_whenSearchingATeamMembersSchedule() {
        registerMock(ScheduleManager.class, scheduleManager);
        Calendar day = new GregorianCalendar(2026, Calendar.AUGUST, 12);
        Calendar start = new GregorianCalendar(2026, Calendar.AUGUST, 12, 9, 0);
        DayWorkSchedule work = new DayWorkSchedule();
        work.setTimeSlotDurationMin(15);
        work.getTimeSlots().put(start, 'A');
        work.getTimeSlots().put(new GregorianCalendar(2026, Calendar.AUGUST, 12, 9, 15), 'B');
        var existing = new FilterDefinition();
        existing.setFilterClassName("ExistingAppointment");
        var contiguous = new FilterDefinition();
        contiguous.setFilterClassName("SufficientContiguousTime");

        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(demographic.getProviderNo()).thenReturn("111");
        when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                .thenReturn(Map.of(provider, new Character[]{'A', 'B'}));
        when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
        when(searchConfig.getAppointmentDuration("111", "200", 456L, 'A')).thenReturn(30);
        when(searchConfig.getAppointmentDuration("111", "200", 456L, 'B')).thenReturn(30);
        when(provider.getProviderNo()).thenReturn("200");
        when(provider.getFilter()).thenReturn(List.of(existing, contiguous));
        when(scheduleManager.getDayWorkSchedule("200", day)).thenReturn(work);
        when(scheduleManager.getOccupiedMinutes("200", day.getTime())).thenReturn(new BitSet());

        var offers = appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, day);

        assertThat(offers).singleElement().satisfies(slot -> {
            assertThat(slot.getAvailableApptTime()).isEqualTo(start);
            assertThat(slot.getProviderNo()).isEqualTo("200");
            assertThat(slot.getDurationMinutes()).isEqualTo(30);
        });
        logActionMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo,
                "AppointmentSearchManager.findAppointment", "providerNo=200, date=" + day.getTime()));
    }

    @Test
    @DisplayName("should throw AppointmentSearchException when provider filter key is unknown")
    void shouldThrowAppointmentSearchException_whenFilterKeyIsUnknown() {
        Calendar startDate = Calendar.getInstance();

        DayWorkSchedule dayWorkSchedule = new DayWorkSchedule();
        TreeMap<Calendar, Character> timeSlots = new TreeMap<>();
        timeSlots.put((Calendar) startDate.clone(), 'A');
        dayWorkSchedule.setTimeSlots(timeSlots);

        FilterDefinition filterDefinition = new FilterDefinition();
        filterDefinition.setFilterClassName("UnknownFilterClass");

        when(demographicManager.getDemographic(loggedInInfo, 123)).thenReturn(demographic);
        when(demographic.getProviderNo()).thenReturn("111");
        when(searchConfig.getProvidersForAppointmentType(123, 456L, "111"))
                .thenReturn(Map.of(provider, new Character[]{'A'}));
        when(searchConfig.getDaysToSearchAheadLimit()).thenReturn(1);
        when(provider.getProviderNo()).thenReturn("200");
        when(provider.getFilter()).thenReturn(List.of(filterDefinition));
        when(scheduleManager.getDayWorkSchedule(eq("200"), any(Calendar.class))).thenReturn(dayWorkSchedule);

        assertThatThrownBy(() -> appointmentSearchManager.findAppointment(loggedInInfo, searchConfig, 123, 456L, startDate))
                .isInstanceOf(AppointmentSearchManager.AppointmentSearchException.class)
                .hasMessage("Unknown AvailableTimeSlotFilter key: UnknownFilterClass");
    }

    @Test
    @DisplayName("should return null without NPE when no appointment search config exists for provider")
    void shouldReturnNull_whenAppointmentSearchIsNotFoundForProvider() {
        io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao appointmentSearchDao =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao.class);
        injectDependency(appointmentSearchManager, "appointmentSearchDao", appointmentSearchDao);
        when(appointmentSearchDao.findForProvider("999998")).thenReturn(null);

        SearchConfig result = appointmentSearchManager.getProviderSearchConfig("999998");

        org.assertj.core.api.Assertions.assertThat(result).isNull();
    }

    @Test
    void shouldReloadStoredXml_andRefuseStaleKeysAfterRotation() throws Exception {
        var store = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao.class);
        injectDependency(appointmentSearchManager, "appointmentSearchDao", store);
        var record = new io.github.carlos_emr.carlos.commn.model.AppointmentSearch();
        try (var stream = getClass().getResourceAsStream("/bookingconfig.xml")) {
            record.setFileContents(java.util.Objects.requireNonNull(stream).readAllBytes());
        }
        when(store.findForProvider("1000")).thenReturn(record);
        when(store.lockForBooking("1000")).thenReturn(record);
        var settings = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
        String firstKey = io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey();
        String nextKey = io.github.carlos_emr.carlos.utility.EncryptionUtils.generateSecretKey();
        try (var props = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            props.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(settings);
            when(settings.getProperty(io.github.carlos_emr.carlos.utility.EncryptionUtils.SECRET_KEY_ENV_VAR))
                    .thenReturn(firstKey, firstKey, firstKey, nextKey, null);
            var config = appointmentSearchManager.getProviderSearchConfig("1000");
            assertThat(config).isNotNull();
            String token = config.encrypt("8:1000");
            var other = appointmentSearchManager.getProviderSearchConfig("1000");
            assertThat(other).isNotSameAs(config);
            assertThat(other.getAppointmentTypeId(token)).isEqualTo(8L);
            assertThat(other.getProvidersForAppointmentType(123, 8L, "1000").values())
                    .singleElement().satisfies(codes -> assertThat(codes).containsExactly('Q'));
            assertThat(other.getAppointmentDuration("1000", 8L, 'Q')).isEqualTo(20);
            Long confirmed = appointmentSearchManager.withBookingConfig("1000", locked -> locked.getAppointmentTypeId(token));
            assertThat(confirmed).isEqualTo(8L);
            org.mockito.Mockito.verify(store).lockForBooking("1000");
            assertThatThrownBy(() -> appointmentSearchManager.withBookingConfig("unknown", locked -> "ignored"))
                    .isInstanceOf(AppointmentSearchManager.AppointmentSearchException.class);
            assertThat(appointmentSearchManager.getProviderSearchConfig("1000").getAppointmentTypeId(token)).isNull();
            assertThat(appointmentSearchManager.getProviderSearchConfig("1000")).isNull();
            assertThat(appointmentSearchManager.getProviderSearchConfig(" ")).isNull();
            assertThat(appointmentSearchManager.getProviderSearchConfig("unknown")).isNull();
        }
    }
}
