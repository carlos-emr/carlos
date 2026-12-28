/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader.ColumnRequest;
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
    void shouldExcludeHiddenColumnsAndBucketOvernightAppointments_whenPreloadingWeekView() {
        LocalDate monday = LocalDate.of(2026, 8, 3);
        LocalDate tuesday = LocalDate.of(2026, 8, 4);

        ScheduleDate availMon = scheduleDate("100", monday, '1', 'b', 1);
        ScheduleDate availTue = scheduleDate("100", tuesday, '1', 'b', 2);
        // Provider 200 has no ScheduleDate and is not "me" -> hidden under viewall=0
        when(scheduleDateDao.search_scheduledate_teamp(
                ScheduleWallClock.date(monday), ScheduleWallClock.date(tuesday), 'A', List.of("100", "200")))
                .thenReturn(List.of(availMon, availTue));

        // Overnight appointment starting Monday 23:00 ending Tuesday 01:00
        Appointment overnight = appointment(1, "100", monday, LocalTime.of(23, 0), LocalTime.of(1, 0), 42, "Main");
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
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        Demographic demo42 = demographic(42, "100");
        Demographic demo43 = demographic(43, "100");
        Demographic demo99 = demographic(99, "100");
        when(demographicDao.getDemographics(any())).thenReturn(List.of(demo42, demo43, demo99));
        when(demographicCustDao.findByDemographicNos(anyCollection())).thenReturn(Map.of(42, new DemographicCust()));

        SecurityInfoManager.PrivilegeSnapshot ticklerSnapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), anyCollection())).thenReturn(ticklerSnapshot);
        when(ticklerSnapshot.hasPrivilege("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
        when(ticklerSnapshot.hasPrivilege("_tickler", SecurityInfoManager.READ, "42")).thenReturn(true);
        when(ticklerSnapshot.hasPrivilege("_tickler", SecurityInfoManager.READ, "43")).thenReturn(false);
        when(ticklerSnapshot.hasPrivilege("_tickler", SecurityInfoManager.READ, "99")).thenReturn(false);

        Tickler monTickler = tickler(10, 42, monday, "Monday note");
        Tickler tueTickler = tickler(11, 42, tuesday, "Tuesday note");
        when(ticklerDao.findActiveByDemographicNosAndDate(eq(List.of(42)), eq(ScheduleWallClock.date(tuesday))))
                .thenReturn(Map.of(42, List.of(tueTickler, monTickler)));

        when(preventionManager.getWarnings(demo42)).thenReturn("[Flu=Due]");
        when(preventionManager.getWarnings(demo43)).thenThrow(new IllegalStateException("Bad Drools rule"));
        when(preventionManager.getWarnings(demo99)).thenReturn("");

        UserProperty olderColor = new UserProperty();
        olderColor.setId(1);
        olderColor.setProviderNo("100");
        olderColor.setValue("#112233");
        UserProperty newerColor = new UserProperty();
        newerColor.setId(5);
        newerColor.setProviderNo("100");
        newerColor.setValue("#445566");
        when(userPropertyDao.getAllProperties(eq(UserPropertyDAO.COLOR_PROPERTY), any()))
                .thenReturn(List.of(newerColor, olderColor));

        PreloadedSchedule result = preloader.preload(
                loggedInInfo,
                List.of(
                        new ColumnRequest(0, "100", monday),
                        new ColumnRequest(0, "100", tuesday),
                        new ColumnRequest(1, "200", monday)),
                0,
                true,
                0,
                0,
                23,
                false,
                null,
                Map.of(),
                false,
                true);

        // Overnight appointment is bucketed onto BOTH Monday and Tuesday
        assertThat(result.appointments("100", monday)).containsExactly(overnight);
        assertThat(result.appointments("100", tuesday)).containsExactly(overnight, outOfHours, regular);
        // Provider 200 was hidden so no appointments bucketed
        assertThat(result.appointments("200", monday)).isEmpty();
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
        assertThat(result.doctorColor("100")).isEqualTo("#112233");
    }

    @Test
    void shouldSkipHiddenMultisiteAndOutOfHoursPatients_andKeepUnassignedTicklers() {
        LocalDate day = LocalDate.of(2026, 8, 5);
        when(scheduleDateDao.search_scheduledate_teamp(any(), any(), eq('A'), any()))
                .thenReturn(List.of(scheduleDate("100", day, '1', 'b', 1)));

        Appointment hiddenSite = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 501, "ClinicB");
        Appointment outOfHours = appointment(2, "100", day, LocalTime.of(6, 0), LocalTime.of(6, 14), 502, "ClinicA");
        Appointment unassigned = appointment(3, "100", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 0, "ClinicA");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(outOfHours, hiddenSite, unassigned));

        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        DemographicCust cust0 = new DemographicCust();
        cust0.setAlert("Unassigned alert");
        when(demographicCustDao.find(0)).thenReturn(cust0);

        SecurityInfoManager.PrivilegeSnapshot ticklerSnapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(eq(loggedInInfo), eq(List.of("_tickler")))).thenReturn(ticklerSnapshot);
        when(ticklerSnapshot.hasPrivilege("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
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
                true,
                "ClinicA",
                Map.of("ClinicA", "Y"),
                true,
                false);

        verify(securityInfoManager, never()).getReadableDemographicIds(any(), anyCollection());
        verify(demographicDao, never()).getDemographics(any());
        verify(preventionManager, never()).getWarnings(any(Demographic.class));
        assertThat(result.demographicCust(0)).isSameAs(cust0);
        assertThat(result.ticklersFor(0, ScheduleWallClock.date(day))).containsExactly(unassignedTickler);
    }

    @Test
    void shouldKeepOccupiedTimeWithoutLoadingRestrictedPatients_whenOnlySomeAppointmentsAreReadable() {
        LocalDate day = LocalDate.of(2026, 8, 6);
        Appointment closed = appointment(1, "100", day, LocalTime.of(9, 0), LocalTime.of(9, 14), 777, "");
        Appointment open = appointment(2, "100", day, LocalTime.of(10, 0), LocalTime.of(10, 14), 888, "");
        when(appointmentDao.findByProvidersAndDateRange(anyCollection(), any(), any(), eq(0), isNull()))
                .thenReturn(List.of(closed, open));
        when(securityInfoManager.getReadableDemographicIds(loggedInInfo, Set.of(777, 888))).thenReturn(Set.of(888));
        when(securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)).thenReturn(true);
        Demographic patient = demographic(888, "100");
        when(demographicDao.getDemographics(List.of(888))).thenReturn(List.of(patient));
        SecurityInfoManager.PrivilegeSnapshot ticklers = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(securityInfoManager.readOnlySnapshot(loggedInInfo, List.of("_tickler", "_tickler$888"))).thenReturn(ticklers);
        when(ticklers.hasPrivilege("_tickler", SecurityInfoManager.READ, null)).thenReturn(true);
        when(ticklers.hasPrivilege("_tickler", SecurityInfoManager.READ, "888")).thenReturn(true);

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(new ColumnRequest(0, "100", day)),
                0, true, 0, 8, 17, false, null, Map.of(), false, false);

        assertThat(result.appointments("100", day)).containsExactly(closed, open);
        assertThat(result.readablePatients()).containsExactly(888);
        assertThat(result.demographic(777)).isNull();
        verify(demographicDao).getDemographics(List.of(888));
        verify(demographicCustDao).findByDemographicNos(Set.of(888));
        verify(ticklerDao).findActiveByDemographicNosAndDate(List.of(888), ScheduleWallClock.date(day));
        verify(preventionManager).getWarnings(patient);
        verify(securityInfoManager, never()).hasDemographicReadPrivileges(any(), anyCollection());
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
        when(ticklers.hasPrivilege("_tickler", SecurityInfoManager.READ, "777")).thenReturn(true);

        PreloadedSchedule result = preloader.preload(loggedInInfo, List.of(new ColumnRequest(0, "100", day)),
                0, true, 0, 8, 17, false, null, Map.of(), true, false);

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
