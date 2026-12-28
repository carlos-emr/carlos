/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader.ColumnRequest;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader.ColumnTemplate;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader.PreloadedSchedule;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link LegacyScheduleDayPreloader}.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("scheduling")
@DisplayName("LegacyScheduleDayPreloader unit tests")
class LegacyScheduleDayPreloaderUnitTest {

    private ScheduleDateDao scheduleDateDao;
    private OscarAppointmentDao appointmentDao;
    private DemographicDao demographicDao;
    private DemographicCustDao demographicCustDao;
    private TicklerDao ticklerDao;
    private UserPropertyDAO userPropertyDao;
    private SecurityInfoManager securityInfoManager;
    private PreventionManager preventionManager;
    private LegacyScheduleDayPreloader preloader;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        scheduleDateDao = mock(ScheduleDateDao.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        demographicDao = mock(DemographicDao.class);
        demographicCustDao = mock(DemographicCustDao.class);
        ticklerDao = mock(TicklerDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        preventionManager = mock(PreventionManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        preloader = new LegacyScheduleDayPreloader(
                scheduleDateDao, appointmentDao, demographicDao, demographicCustDao,
                ticklerDao, userPropertyDao, securityInfoManager, preventionManager);
    }

    @Test
    void shouldNotWarnAboutTicklers_whenThereAreNoScheduleColumns() {
        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(),
                0, true, 0, 8, 17, false, 15, false, null, Map.of(), false, false);

        assertThat(result.visibleColumns()).isEmpty();
        assertThat(result.ticklersUnavailable()).isFalse();
        assertThat(result.ticklersByDemo()).isEmpty();
        verifyNoMoreInteractions(securityInfoManager, ticklerDao);
    }

    @Test
    void shouldPreserveGroupOrderAndMissingSlots_whenLoadingProviderNames() {
        var providers = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class);
        var first = new io.github.carlos_emr.carlos.commn.model.Provider("AB12");
        first.setLastName("First");
        var second = new io.github.carlos_emr.carlos.commn.model.Provider("765");
        second.setLastName("Second");
        when(providers.getProviders(any(String[].class))).thenReturn(List.of(second, first));
        var ids = new String[]{"ab12 ", "123", "765", "ab12 ", null};
        assertThat(LegacyScheduleDayPreloader.providerNames(providers, ids))
                .containsExactly(first.getFullName(), null, second.getFullName(), first.getFullName(), null);
        verify(providers).getProviders(new String[]{"ab12 ", "123", "765"});
    }

    @ParameterizedTest
    @CsvSource({"15,18:00", "60,18:00", "7,17:55", "45,17:45", "90,17:00", "120,16:00"})
    void shouldEndAfterTheLastDrawnSlot_whenUsingPreferredMinutes(int everyMin, LocalTime expectedEnd) {
        ColumnTemplate column = ColumnTemplate.forSchedule(null, false, everyMin);

        assertThat(column.endDrawnMinute(8, 17)).isEqualTo(expectedEnd.toSecondOfDay() / 60);
    }

    @Test
    void shouldSkipClosedDatesAndUseOneMinute_whenTemplatesHaveSubMinuteSlices() {
        LocalDate monday = LocalDate.of(2026, 8, 3);
        ColumnRequest first = new ColumnRequest(0, "Ab12", monday);
        ColumnRequest closed = new ColumnRequest(0, "Ab12", monday.plusDays(1));
        ColumnRequest last = new ColumnRequest(0, "Ab12", monday.plusDays(2));
        var start = ScheduleWallClock.date(first.date());
        var end = ScheduleWallClock.date(last.date());
        var middle = ScheduleWallClock.date(closed.date());
        when(scheduleDateDao.findAvailableDays(start, end, List.of("Ab12"))).thenReturn(List.of(
                new ScheduleDateDao.AvailableDay("ab12 ", start),
                new ScheduleDateDao.AvailableDay("Ab12", end)));
        when(scheduleDateDao.findTemplateTimecodes(start, end, List.of("Ab12"))).thenReturn(List.of(
                new ScheduleDateDao.TemplateTimecode("AB12 ", start, "AB".repeat(1440)),
                new ScheduleDateDao.TemplateTimecode("Ab12", middle, "XY".repeat(1440)),
                new ScheduleDateDao.TemplateTimecode("Ab12", middle, "Z"),
                new ScheduleDateDao.TemplateTimecode("Ab12", end, "")));

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(first, closed, last),
                -1, true, 0, 0, 23, true, 30, false, null, Map.of(), true, false);

        assertThat(result.visibleColumns()).containsOnlyKeys(first.key(), last.key());
        ColumnTemplate template = result.visibleColumns().get(first.key());
        assertThat(template.depth()).isOne();
        assertThat(template.endDrawnMinute(0, 23)).isEqualTo(1440);
        assertThat(template.codeAt(0)).isEqualTo("B");
        assertThat(template.codeAt(1439)).isEqualTo("B");
        assertThat(result.visibleColumns().get(last.key()).depth()).isEqualTo(15);
        verify(scheduleDateDao).findTemplateTimecodes(start, end, List.of("Ab12"));
        verify(scheduleDateDao, never()).search_appttimecode(any(), any());
    }

    @Test
    void shouldReadOnlyContiguousVisibleDates_andKeepOvernightVisitsAfterAClosedDay() {
        LocalDate monday = LocalDate.of(2026, 8, 3);
        var columns = java.util.stream.IntStream.range(0, 5)
                .mapToObj(i -> new ColumnRequest(0, "E123", monday.plusDays(i))).toList();
        var providers = List.of("E123");
        var first = ScheduleWallClock.date(monday);
        var tuesday = ScheduleWallClock.date(monday.plusDays(1));
        var thursday = ScheduleWallClock.date(monday.plusDays(3));
        var last = ScheduleWallClock.date(monday.plusDays(4));
        // MariaDB can match the accented spelling to the one requested provider.
        when(scheduleDateDao.findAvailableDays(first, last, providers)).thenReturn(List.of(
                new ScheduleDateDao.AvailableDay("É123", first),
                new ScheduleDateDao.AvailableDay("É123", tuesday),
                new ScheduleDateDao.AvailableDay("É123", thursday),
                new ScheduleDateDao.AvailableDay("É123", last)));
        when(scheduleDateDao.findTemplateTimecodes(first, last, providers)).thenReturn(List.of(
                new ScheduleDateDao.TemplateTimecode("É123", thursday, "A".repeat(48))));
        Appointment early = appointment(1, "É123", monday, LocalTime.NOON, LocalTime.of(12, 14), 41, "");
        Appointment overnight = appointment(2, "É123", monday.plusDays(2), LocalTime.of(23, 50),
                LocalTime.of(0, 10), 42, "");
        when(appointmentDao.findByProvidersAndDateRange(providers, first, tuesday, 0, null)).thenReturn(List.of(early));
        when(appointmentDao.findByProvidersAndDateRange(providers, thursday, last, 0, null)).thenReturn(List.of(overnight));

        PreloadedSchedule result = preloader.preload(loggedInInfo, columns,
                -1, true, 0, 0, 23, true, 15, false, null, Map.of(), true, false);

        verify(appointmentDao).findByProvidersAndDateRange(providers, first, tuesday, 0, null);
        verify(appointmentDao).findByProvidersAndDateRange(providers, thursday, last, 0, null);
        verifyNoMoreInteractions(appointmentDao);
        assertThat(result.visibleColumns()).hasSize(4).doesNotContainKey(columns.get(2).key());
        assertThat(result.visibleColumns().get(columns.get(3).key()).depth()).isEqualTo(30);
        assertThat(result.appointments("E123", monday)).containsExactly(early);
        assertThat(result.appointments("E123", monday.plusDays(2))).isEmpty();
        assertThat(result.appointments("E123", monday.plusDays(3))).containsExactly(overnight);
        verify(securityInfoManager).getReadableDemographicIds(loggedInInfo, Set.of(41, 42));
    }

    @Test
    void shouldUseDatabaseMatchesOncePerProvider_whenAGroupVisitCannotBeAttributedInJava() {
        LocalDate day = LocalDate.of(2026, 8, 3);
        var date = ScheduleWallClock.date(day);
        var columns = List.of(new ColumnRequest(0, "B123", day), new ColumnRequest(1, "E123", day));
        var providers = List.of("B123", "E123");
        Appointment ordinary = appointment(1, "B123", day, LocalTime.NOON, LocalTime.of(12, 14), 41, "");
        Appointment variant = appointment(2, "É123", day, LocalTime.NOON, LocalTime.of(12, 14), 42, "");
        when(appointmentDao.findByProvidersAndDateRange(providers, date, date, 3, null))
                .thenReturn(List.of(ordinary, variant));
        when(appointmentDao.findByProvidersAndDateRange(List.of("B123"), date, date, 3, null))
                .thenReturn(List.of(ordinary));
        when(appointmentDao.findByProvidersAndDateRange(List.of("E123"), date, date, 3, null))
                .thenReturn(List.of(variant));

        PreloadedSchedule result = preloader.preload(loggedInInfo, columns,
                -1, false, 3, 8, 17, false, 15, false, null, Map.of(), true, false);

        assertThat(result.appointments("B123", day)).containsExactly(ordinary);
        assertThat(result.appointments("E123", day)).containsExactly(variant);
        assertThat(variant.getProviderNo()).isEqualTo("É123");
        verify(appointmentDao).findByProvidersAndDateRange(providers, date, date, 3, null);
        verify(appointmentDao).findByProvidersAndDateRange(List.of("B123"), date, date, 3, null);
        verify(appointmentDao).findByProvidersAndDateRange(List.of("E123"), date, date, 3, null);
        verifyNoMoreInteractions(appointmentDao);
    }

    @Test
    void shouldUseOneGroupQuery_whenProviderNumbersDifferOnlyByCaseAndPadding() {
        LocalDate day = LocalDate.of(2026, 8, 3);
        var date = ScheduleWallClock.date(day);
        var columns = List.of(new ColumnRequest(0, "B123", day), new ColumnRequest(1, "E123", day));
        var providers = List.of("B123", "E123");
        Appointment visit = appointment(1, "e123 ", day, LocalTime.NOON, LocalTime.of(12, 14), 41, "");
        when(appointmentDao.findByProvidersAndDateRange(providers, date, date, 0, null)).thenReturn(List.of(visit));

        PreloadedSchedule result = preloader.preload(loggedInInfo, columns,
                -1, false, 0, 8, 17, false, 15, false, null, Map.of(), true, false);

        assertThat(result.appointments("E123", day)).containsExactly(visit);
        assertThat(result.appointments("B123", day)).isEmpty();
        verify(appointmentDao).findByProvidersAndDateRange(providers, date, date, 0, null);
        verifyNoMoreInteractions(appointmentDao);
    }

    @Test
    void shouldKeepPreferredSlotLengthWithoutIndividualLookups_whenDaysHaveOneTemplateEach() {
        LocalDate day = LocalDate.of(2026, 8, 3);
        var date = ScheduleWallClock.date(day);
        var columns = java.util.stream.IntStream.rangeClosed(1, 501)
                .mapToObj(i -> new ColumnRequest(i, String.valueOf(i), day)).toList();
        var providers = columns.stream().map(ColumnRequest::providerNo).toList();
        when(scheduleDateDao.findTemplateTimecodes(date, date, providers.subList(0, 500))).thenReturn(List.of(
                new ScheduleDateDao.TemplateTimecode("1", date, "A".repeat(96)),
                new ScheduleDateDao.TemplateTimecode("1", date, "A".repeat(96))));
        when(scheduleDateDao.findTemplateTimecodes(date, date, List.of("501"))).thenReturn(List.of(
                new ScheduleDateDao.TemplateTimecode("501", date, "X".repeat(299) + "Y")));

        PreloadedSchedule result = preloader.preload(loggedInInfo, columns,
                -1, false, 0, 0, 23, false, 30, false, null, Map.of(), true, false);

        assertThat(result.visibleColumns()).hasSize(501);
        assertThat(result.visibleColumns().get(columns.getFirst().key()).depth()).isEqualTo(30);
        assertThat(result.visibleColumns().get(columns.getFirst().key()).codeAt(720)).isEqualTo("A");
        assertThat(result.visibleColumns().get(columns.getLast().key()).codeAt(1439)).isEqualTo("Y");
        verify(scheduleDateDao).findTemplateTimecodes(date, date, providers.subList(0, 500));
        verify(scheduleDateDao).findTemplateTimecodes(date, date, List.of("501"));
        verifyNoMoreInteractions(scheduleDateDao);
    }

    @Test
    void shouldCheckOnlyPatientsInDrawnSlots_whenTemplatesVaryByProviderAndDate() {
        LocalDate monday = LocalDate.of(2026, 8, 3);
        LocalDate tuesday = monday.plusDays(1);
        ScheduleTemplate regular = new ScheduleTemplate();
        regular.setTimecode("A".repeat(96));
        ScheduleTemplate longer = new ScheduleTemplate();
        longer.setTimecode("B".repeat(32));
        ScheduleDate firstDay = scheduleDate("100", monday, '1', 'b', 1);
        when(scheduleDateDao.findTemplateTimecodes(ScheduleWallClock.date(monday), ScheduleWallClock.date(tuesday),
                List.of("100", "200"))).thenReturn(List.of(
                new ScheduleDateDao.TemplateTimecode("100", firstDay.getDate(), longer.getTimecode()),
                new ScheduleDateDao.TemplateTimecode("100", firstDay.getDate(), regular.getTimecode()),
                new ScheduleDateDao.TemplateTimecode("200", firstDay.getDate(), regular.getTimecode())));
        // The old query may order two matching templates differently from the bulk query.
        when(scheduleDateDao.search_appttimecode(ScheduleWallClock.date(monday), "100"))
                .thenReturn(List.of(new Object[]{regular, firstDay}, new Object[]{longer, firstDay}));

        ColumnRequest longerSlots = new ColumnRequest(0, "100", monday);
        ColumnRequest nextDay = new ColumnRequest(0, "100", tuesday);
        ColumnRequest otherProvider = new ColumnRequest(1, "200", monday);

        Appointment last = appointment(1, "100", monday, LocalTime.of(17, 44), LocalTime.of(17, 46), 41, "");
        Appointment after = appointment(2, "100", monday, LocalTime.of(17, 45), LocalTime.of(17, 49), 42, "");
        Appointment walkIn = appointment(3, "100", monday, LocalTime.of(17, 50), LocalTime.of(17, 59), 0, "");
        Appointment laterDay = appointment(4, "100", tuesday, LocalTime.of(17, 50), LocalTime.of(17, 59), 43, "");
        Appointment other = appointment(5, "200", monday, LocalTime.of(17, 50), LocalTime.of(17, 59), 44, "");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(last, after, walkIn, laterDay, other));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(41, 43, 44))).thenReturn(Set.of(41, 43, 44));
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection()))
                .thenReturn(mock(SecurityInfoManager.PrivilegeSnapshot.class));

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(longerSlots, nextDay, otherProvider),
                0, false, 0, 8, 17, true, 30, false, null, Map.of(), false, false);

        assertThat(result.visibleColumns().get(longerSlots.key()).codeAt(17 * 60)).isEqualTo("B");
        assertThat(result.visibleColumns().get(nextDay.key()).codeAt(17 * 60)).isEmpty();
        assertThat(result.visibleColumns().get(nextDay.key()).depth()).isEqualTo(15);
        assertThat(result.visibleColumns().get(otherProvider.key()).codeAt(17 * 60)).isEqualTo("A");
        verify(scheduleDateDao).findTemplateTimecodes(ScheduleWallClock.date(monday), ScheduleWallClock.date(tuesday),
                List.of("100", "200"));
        verify(scheduleDateDao).search_appttimecode(ScheduleWallClock.date(monday), "100");
        verifyNoMoreInteractions(scheduleDateDao);
        // The heading counts all visits, but patient access stops at the column's exclusive end.
        assertThat(result.appointments("100", monday)).containsExactly(last, after, walkIn);
        verify(securityInfoManager).getReadableDemographicIds(loggedInInfo, Set.of(41, 43, 44));
        verify(demographicDao).getDemographics(org.mockito.ArgumentMatchers.argThat(
                ids -> ids.size() == 3 && ids.containsAll(Set.of(41, 43, 44))));
        verify(demographicCustDao, never()).find(0);
    }

    @Test
    void shouldExcludeHiddenColumnsAndBucketOvernightAppointments_whenPreloadingWeekView() {
        LocalDate monday = LocalDate.of(2026, 8, 3);
        LocalDate tuesday = LocalDate.of(2026, 8, 4);

        var availMon = new ScheduleDateDao.AvailableDay("100 ", ScheduleWallClock.date(monday));
        var availTue = new ScheduleDateDao.AvailableDay("100", ScheduleWallClock.date(tuesday));
        // Provider 200 has no ScheduleDate and is not "me" -> hidden under viewall=0
        when(scheduleDateDao.findAvailableDays(
                ScheduleWallClock.date(monday), ScheduleWallClock.date(tuesday), List.of("100", "200")))
                .thenReturn(List.of(availMon, availTue));

        // Overnight appointment starting Monday 23:00 ending Tuesday 01:00
        Appointment overnight = appointment(1, "100 ", monday, LocalTime.of(23, 0), LocalTime.of(1, 0), 42, "Main");
        // Regular daytime appointment Tuesday 09:00-09:14 for patient 43
        Appointment regular = appointment(2, "100", tuesday, LocalTime.of(9, 0), LocalTime.of(9, 14), 43, "Main");
        // Out-of-hours appointment at 06:00-06:14 (before startHour=8) for patient 99
        Appointment outOfHours = appointment(3, "100", tuesday, LocalTime.of(6, 0), LocalTime.of(6, 14), 99, "Main");
        when(appointmentDao.findByProvidersAndDateRange(
                anyCollection(), eq(ScheduleWallClock.date(monday)), eq(ScheduleWallClock.date(tuesday)), eq(0), isNull()))
                .thenReturn(List.of(overnight, outOfHours, regular));

        // Only patient 43 is within 08:00-17:59 (overnight 23:00-01:00 is outside 08:00-17:59 too)
        // Use startHour=0, endHour=23 to verify overnight bucketing + displayed patient loading
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(42, 43, 99))).thenReturn(Set.of(42, 43, 99));
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        Demographic demo42 = demographic(42, "ab12 ");
        Demographic demo43 = demographic(43, "ÁB12");
        Demographic demo99 = demographic(99, "100");
        when(demographicDao.getDemographics(any())).thenReturn(List.of(demo42, demo43, demo99));
        when(demographicCustDao.findByDemographicNos(anyCollection())).thenReturn(Map.of(42, new DemographicCust()));

        SecurityInfoManager.PrivilegeSnapshot ticklerSnapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection())).thenReturn(ticklerSnapshot);
        when(ticklerSnapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
        when(ticklerSnapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, "42")).thenReturn(true);
        when(ticklerSnapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, "43")).thenReturn(false);
        when(ticklerSnapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, "99")).thenReturn(false);

        Tickler monTickler = tickler(10, 42, monday, "Monday note");
        Tickler tueTickler = tickler(11, 42, tuesday, "Tuesday note");
        when(ticklerDao.findActiveByDemographicNosAndDate(eq(List.of(42)), eq(ScheduleWallClock.date(tuesday))))
                .thenReturn(Map.of(42, List.of(tueTickler, monTickler)));

        when(preventionManager.getWarningsForPatients(anyCollection())).thenReturn(Map.of(
                42, Optional.of("[Flu=Due]"), 43, Optional.empty(), 99, Optional.of("")));

        UserProperty olderColor = new UserProperty();
        olderColor.setId(1);
        olderColor.setProviderNo("AB12");
        olderColor.setValue("#112233");
        UserProperty newerColor = new UserProperty();
        newerColor.setId(5);
        newerColor.setProviderNo("ab12");
        newerColor.setValue("#445566");
        when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), any()))
                .thenReturn(List.of(newerColor, olderColor));

        PreloadedSchedule result = preloader.preload(
                loggedInInfo,
                List.of(
                        new ColumnRequest(0, "100", monday),
                        new ColumnRequest(0, "100", tuesday),
                        new ColumnRequest(1, "200", monday)),
                -1,
                true,
                0,
                0,
                23,
                false,
                15,
                false,
                null,
                Map.of(),
                false,
                true);

        // Overnight appointment is bucketed onto BOTH Monday and Tuesday
        assertThat(result.appointments("100", monday)).containsExactly(overnight);
        assertThat(result.appointments("100", tuesday)).containsExactly(overnight, outOfHours, regular);
        verify(appointmentDao).findByProvidersAndDateRange(List.of("100"), ScheduleWallClock.date(monday),
                ScheduleWallClock.date(tuesday), 0, null);
        verifyNoMoreInteractions(appointmentDao);
        // Provider 200 was hidden so no appointments bucketed
        assertThat(result.appointments("200", monday)).isEmpty();
        verify(scheduleDateDao).findTemplateTimecodes(
                ScheduleWallClock.date(monday), ScheduleWallClock.date(tuesday), List.of("100"));
        // Ticklers filtered per column date (Monday excludes Tuesday tickler)
        assertThat(result.ticklersFor(42, ScheduleWallClock.date(monday))).containsExactly(monTickler);
        assertThat(result.ticklersFor(42, ScheduleWallClock.date(tuesday))).containsExactly(tueTickler, monTickler);
        // Unauthorized _tickler for patient 43 silently skipped
        assertThat(result.ticklersFor(43, ScheduleWallClock.date(tuesday))).isEmpty();
        // Bad Drools rule for patient 43 caught cleanly without failing patient 42
        assertThat(result.preventionWarning(42)).isEqualTo("[Flu=Due]");
        assertThat(result.preventionWarning(43)).isEmpty();
        assertThat(result.preventionWarningUnavailable(43)).isTrue();
        assertThat(result.preventionWarningUnavailable(42)).isFalse();
        assertThat(result.preventionWarningUnavailable(99)).isFalse();
        assertThat(result.preventionWarningUnavailable(0)).isFalse();
        // Oldest UserProperty wins for doctor colour
        verify(userPropertyDao).getAllProperties(UserPropertyDAO.COLOR_PROPERTY, List.of("ÁB12"));
        assertThat(result.doctorColor("ÁB12")).isEqualTo("#112233");
        assertThat(result.doctorColor("ab12 ")).isEqualTo("#112233");
        assertThat(result.doctorColor("100")).isNull();
    }

    @Test
    void shouldSkipHiddenMultisiteAndOutOfHoursPatients_andKeepUnassignedTicklers() {
        LocalDate day = LocalDate.of(2026, 8, 5);
        when(scheduleDateDao.findAvailableDays(any(), any(), any()))
                .thenReturn(List.of(new ScheduleDateDao.AvailableDay("100", ScheduleWallClock.date(day))));

        Appointment hiddenSite = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 501, "ClinicB");
        Appointment outOfHours = appointment(2, "100", day, LocalTime.of(6, 0), LocalTime.of(6, 14), 502, "ClinicA");
        Appointment unassigned = appointment(3, "100", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 0, "ClinicA");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(outOfHours, hiddenSite, unassigned));

        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        DemographicCust cust0 = new DemographicCust();
        cust0.setAlert("Unassigned alert");
        when(demographicCustDao.find(0)).thenReturn(cust0);

        SecurityInfoManager.PrivilegeSnapshot ticklerSnapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), eq(List.of("_tickler")))).thenReturn(ticklerSnapshot);
        when(ticklerSnapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
        Tickler unassignedTickler = tickler(77, 0, day, "Walk-in follow-up");
        when(ticklerDao.search_tickler(0, ScheduleWallClock.date(day))).thenReturn(List.of(unassignedTickler));

        PreloadedSchedule result = preloader.preload(
                loggedInInfo,
                List.of(new ColumnRequest(0, "100", day)),
                0,
                true,
                0,
                8,
                17,
                false,
                15,
                true,
                "ClinicA",
                Map.of("ClinicA", "Y"),
                true,
                false);

        verify(securityInfoManager, never()).getReadableDemographicIds(any(), anyCollection());
        verify(demographicDao, never()).getDemographics(any());
        verify(preventionManager, never()).getWarningsForPatients(anyCollection());
        assertThat(result.demographicCust(0)).isSameAs(cust0);
        assertThat(result.ticklersFor(0, ScheduleWallClock.date(day))).containsExactly(unassignedTickler);
    }

    @Test
    void shouldMarkMissingChartAsUnavailable_whenAnotherPatientHasNoWarnings() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(
                        appointment(1, "ab12", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 42, ""),
                        appointment(2, "AB12", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 43, "")));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(42, 43))).thenReturn(Set.of(42, 43));
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection()))
                .thenReturn(mock(SecurityInfoManager.PrivilegeSnapshot.class));
        when(demographicDao.getDemographics(any())).thenReturn(List.of(demographic(42, "AB12")));
        when(preventionManager.getWarningsForPatients(anyCollection())).thenReturn(Map.of(42, Optional.of("")));

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(new ColumnRequest(0, "AB12", day)),
                0, false, 0, 8, 17, false, 15, false, null, Map.of(), false, false);

        assertThat(result.appointments("AB12", day)).hasSize(2);
        assertThat(result.preventionWarningUnavailable(42)).isFalse();
        assertThat(result.preventionWarningUnavailable(43)).isTrue();
        assertThat(result.preventionWarningUnavailable(0)).isFalse();
    }

    @Test
    void shouldKeepOccupiedTimeWithoutLoadingRestrictedPatients_whenOnlySomeAppointmentsAreReadable() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        Appointment closed = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 777, "");
        Appointment open = appointment(2, "100", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 888, "");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(closed, open));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(777, 888))).thenReturn(Set.of(888));
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        Demographic patient = demographic(888, "100");
        when(demographicDao.getDemographics(List.of(888))).thenReturn(List.of(patient, demographic(777, "100")));
        when(preventionManager.getWarningsForPatients(anyCollection())).thenThrow(new IllegalStateException("unavailable"));
        SecurityInfoManager.PrivilegeSnapshot ticklers = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(loggedInInfo, List.of("_tickler", "_tickler$888"))).thenReturn(ticklers);
        when(ticklers.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
        when(ticklers.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, "888")).thenReturn(true);

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(new ColumnRequest(0, "100", day)),
                0, true, 0, 8, 17, false, 15, false, null, Map.of(), false, false);

        assertThat(result.appointments("100", day)).containsExactly(closed, open);
        assertThat(result.readablePatients()).containsExactly(888);
        assertThat(result.demographic(777)).isNull();
        verify(demographicDao).getDemographics(List.of(888));
        verify(demographicCustDao).findByDemographicNos(Set.of(888));
        verify(ticklerDao).findActiveByDemographicNosAndDate(List.of(888), ScheduleWallClock.date(day));
        verify(preventionManager).getWarningsForPatients(org.mockito.ArgumentMatchers.argThat(
                patients -> patients.size() == 1 && patients.contains(patient)));
        assertThat(result.preventionWarningUnavailable(888)).isTrue();
        assertThat(result.preventionWarningUnavailable(777)).isFalse();
        verify(securityInfoManager, never()).hasDemographicReadPrivileges(any(), anyCollection());
    }

    @Test
    void shouldDistinguishDeniedAlertsFromReadFailuresAndRespectPatientDirectives() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        var visit = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 777, "");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(visit));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(777))).thenReturn(Set.of(777));
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection()))
                .thenReturn(mock(SecurityInfoManager.PrivilegeSnapshot.class));
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null))
                .thenReturn(false)
                .thenThrow(new IllegalStateException("policy unavailable"))
                .thenReturn(true)
                .thenThrow(new io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException());
        when(demographicCustDao.findByDemographicNos(Set.of(777))).thenThrow(new IllegalStateException("read failed"));
        java.util.function.Supplier<PreloadedSchedule> load = () -> preloader.preload(loggedInInfo,
                List.of(new ColumnRequest(0, "100", day)), 0, true, 0, 8, 17, false, 15,
                false, null, Map.of(), true, false);
        assertThat(load.get().patientAlertsUnavailable()).isFalse();
        var policyFailure = load.get();
        assertThat(policyFailure.patientAlertsUnavailable()).isTrue();
        assertThat(policyFailure.demographicCusts()).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(demographicCustDao);
        assertThat(load.get().patientAlertsUnavailable()).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(load::get)
                .isInstanceOf(io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException.class);
    }

    @Test
    void shouldWarnWithoutReadingAnyTicklers_whenThePrivilegeBatchFails() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        var ids = new java.util.LinkedHashSet<Integer>();
        var visits = new java.util.ArrayList<Appointment>();
        for (int id = 0; id <= 501; id++) {
            if (id != 0) ids.add(id);
            visits.add(appointment(id + 1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), id, ""));
        }
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(visits);
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, ids)).thenReturn(ids);
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), org.mockito.ArgumentMatchers.argThat(
                names -> names.size() == 502 && names.contains("_tickler$501")))).thenReturn(snapshot);
        // The first question loads all chunks, even when the failure occurs after row 500.
        when(snapshot.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null))
                .thenThrow(new IllegalStateException("policy batch unavailable"))
                .thenThrow(new io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException());

        List<ColumnRequest> columns = List.of(new ColumnRequest(0, "100", day));
        PreloadedSchedule result = preloader.preload(loggedInInfo, columns, 0, true, 0, 8, 17, false, 15,
                false, null, Map.of(), true, false);
        assertThat(result.ticklersUnavailable()).isTrue();
        assertThat(result.ticklersByDemo()).isEmpty();
        verify(snapshot).hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null);
        org.mockito.Mockito.verifyNoInteractions(ticklerDao);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> preloader.preload(loggedInInfo, columns,
                        0, true, 0, 8, 17, false, 15, false, null, Map.of(), true, false))
                .isInstanceOf(io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException.class);
    }

    @Test
    void shouldSkipGeneralOnlyReads_whenPatientAccessIsGrantedByException() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        Appointment patient = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 777, "");
        Appointment walkIn = appointment(2, "100", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 0, "");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(patient, walkIn));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(777))).thenReturn(Set.of(777));
        SecurityInfoManager.PrivilegeSnapshot ticklers = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection())).thenReturn(ticklers);
        when(ticklers.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, "777")).thenReturn(true);

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(new ColumnRequest(0, "100", day)),
                0, true, 0, 8, 17, false, 15, false, null, Map.of(), true, false);

        assertThat(result.ticklersUnavailable()).isFalse();
        assertThat(result.readablePatients()).containsExactly(777);
        verify(demographicDao).getDemographics(List.of(777));
        verify(demographicCustDao, never()).findByDemographicNos(anyCollection());
        verify(demographicCustDao, never()).find(0);
        verify(ticklerDao, never()).findActiveByDemographicNosAndDate(anyCollection(), any());
        verify(ticklerDao, never()).search_tickler(eq(0), any());
    }

    private static ScheduleDate scheduleDate(String providerNo, LocalDate date, char available, char priority, int id) {
        ScheduleDate sd = new ScheduleDate();
        org.springframework.test.util.ReflectionTestUtils.setField(sd, "id", id);
        sd.setProviderNo(providerNo);
        sd.setDate(ScheduleWallClock.date(date));
        sd.setAvailable(available);
        sd.setPriority(priority);
        sd.setStatus('A');
        return sd;
    }

    private static Appointment appointment(int id, String providerNo, LocalDate date, LocalTime start, LocalTime end,
                                           int demoNo, String location) {
        Appointment appt = new Appointment();
        appt.setId(id);
        appt.setProviderNo(providerNo);
        appt.setAppointmentDate(ScheduleWallClock.date(date));
        appt.setStartTime(ScheduleWallClock.time(start));
        appt.setEndTime(ScheduleWallClock.time(end));
        appt.setDemographicNo(demoNo);
        appt.setLocation(location);
        appt.setStatus("t");
        return appt;
    }

    private static Demographic demographic(int id, String mrp) {
        Demographic demo = new Demographic();
        demo.setDemographicNo(id);
        demo.setProviderNo(mrp);
        demo.setFirstName("Test");
        demo.setLastName("Patient");
        return demo;
    }

    private static Tickler tickler(int id, int demoNo, LocalDate serviceDate, String message) {
        Tickler t = new Tickler();
        t.setId(id);
        t.setDemographicNo(demoNo);
        t.setServiceDate(ScheduleWallClock.date(serviceDate));
        t.setMessage(message);
        t.setStatus(Tickler.STATUS.A);
        return t;
    }
}
