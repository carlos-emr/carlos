/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.THIRD;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleDayDataLoader.ScheduleDayData;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.AppointmentEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ColumnDayDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.LinkDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ResourceDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.SelectionDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.ShiftEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.WeekProviderDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.ScheduleResource;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleTemplateComposer.Column;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * One Schedule Workspace range (#7452). A patient the caller may not read (read policy, patient
 * access rule or appointment read check) is drawn as a restricted block and their data is never
 * loaded; the provider header count leaves out cancelled and no-show statuses and unassigned
 * bookings but still counts restricted ones; with {@code viewall=0} the day views hide providers
 * without an available schedule except the caller; a week or zoomed provider the caller is not
 * offered is refused before any appointment is read.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleRangeComposer")
class ScheduleRangeComposerUnitTest {

    private static final int READABLE = 5001;
    private static final int HIDDEN = 5002;
    private static final ScheduleRangeComposer.ViewContext VIEW =
            new ScheduleRangeComposer.ViewContext("/carlos", null, false, null);

    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleResourceResolver resourceResolver;
    private ScheduleShiftLoader shiftLoader;
    private ScheduleTemplateComposer templateComposer;
    private ScheduleReferenceLoader referenceLoader;
    private ScheduleDayDataLoader dayDataLoader;
    private OscarAppointmentDao appointmentDao;
    private SecurityInfoManager security;
    private ScheduleRangeComposer composer;
    private MockedStatic<AppointmentStatusMgrImpl> statuses;
    private final LoggedInInfo info = loggedIn(SELF);
    private final List<Appointment> appointments = new ArrayList<>();
    private final Map<Column, ScheduleDate> scheduled = new HashMap<>();
    private final Set<Integer> denied = new HashSet<>();
    private final Set<Integer> readOnly = new HashSet<>();
    private List<String> dataWarnings = List.of();

    @BeforeEach
    void setUp() {
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        resourceResolver = mock(ScheduleResourceResolver.class);
        shiftLoader = mock(ScheduleShiftLoader.class);
        templateComposer = mock(ScheduleTemplateComposer.class);
        referenceLoader = mock(ScheduleReferenceLoader.class);
        dayDataLoader = mock(ScheduleDayDataLoader.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        security = mock(SecurityInfoManager.class);
        composer = new ScheduleRangeComposer(settingsLoader, resourceResolver, shiftLoader, templateComposer,
                referenceLoader, dayDataLoader, new ScheduleAppointmentComposer(), appointmentDao, security,
                ScheduleWorkspaceFixtures.clock());

        AppointmentStatus todo = new AppointmentStatus();
        todo.setStatus("t");
        todo.setDescription("FAKE To Do");
        todo.setActive(1);
        statuses = mockStatic(AppointmentStatusMgrImpl.class);
        statuses.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(List.of(todo));
        statuses.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(List.of(todo));

        when(settingsLoader.load(SELF)).thenReturn(settings().build());
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(ScheduleSiteScope.SINGLE_SITE);
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), any())).thenReturn(true);
        when(resourceResolver.resolve(any(), any(), any(), anyBoolean())).thenReturn(List.of(
                new ScheduleResource(SELF, "FAKE-First FAKE-Doctor", "FAKE-Doctor,FAKE-First", 0, true),
                new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 1, false),
                new ScheduleResource(THIRD, "FAKE-Third FAKE-Locum", "FAKE-Locum,FAKE-Third", 2, false)));
        scheduled.put(new Column(OTHER, TODAY), scheduleDate(OTHER, TODAY, '1'));
        scheduled.put(new Column(THIRD, TODAY), scheduleDate(THIRD, TODAY, '0'));
        when(shiftLoader.scheduleDates(anyList(), any(), any())).thenReturn(scheduled);
        when(shiftLoader.holidays(any(), any())).thenReturn(List.of());
        when(templateComposer.timecodes(anyMap(), anyList(), anyList())).thenReturn(Map.of());
        when(templateComposer.events(any(), any())).thenReturn(List.of());
        when(templateComposer.slotMinutes(any(), any(), anyInt())).thenReturn(15);
        when(referenceLoader.reasonLabels()).thenReturn(Map.of());
        when(appointmentDao.findByProvidersAndDateRange(any(), any(), any(), any(), any())).thenReturn(appointments);

        // The interface's own snapshot asks hasPrivilegeReadOnly and isAllowedAccessToPatientRecord.
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnlyOrThrow(any(), any(), any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), anyString()))
                .thenAnswer(call -> !denied.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.hasPrivilegeReadOnly(any(), eq("_appointment"), eq("r"), anyString())).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), eq("_appointment"), eq("w"), anyString()))
                .thenAnswer(call -> !readOnly.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(dayDataLoader.load(any(), any(), any(), anyBoolean())).thenAnswer(call -> {
            Map<Integer, Demographic> demographics = new HashMap<>();
            for (Integer patient : call.<Collection<Integer>>getArgument(1)) {
                demographics.put(patient, demographic(patient));
            }
            return new ScheduleDayData(demographics, Map.of(), Map.of(), Map.of(), Map.of(), dataWarnings);
        });
    }

    @AfterEach
    void tearDown() {
        statuses.close();
    }

    private static ScheduleDate scheduleDate(String providerNo, LocalDate date, char available) {
        ScheduleDate day = new ScheduleDate();
        day.setProviderNo(providerNo);
        day.setDate(ScheduleWallClock.date(date));
        day.setAvailable(available);
        day.setPriority('b');
        day.setHour("FAKE template");
        return day;
    }

    private static Demographic demographic(int patient) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(patient);
        demographic.setLastName("FAKE-PATIENT" + patient);
        demographic.setFirstName("FAKE");
        return demographic;
    }

    private Appointment book(int id, String providerNo, int patient, String status) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setProviderNo(providerNo);
        appointment.setAppointmentDate(ScheduleWallClock.date(TODAY));
        appointment.setStartTime(ScheduleWallClock.time(LocalTime.of(10, 0)));
        appointment.setEndTime(ScheduleWallClock.time(LocalTime.of(10, 14)));
        appointment.setDemographicNo(patient);
        appointment.setStatus(status);
        appointment.setName("FAKE-Booked" + patient);
        appointment.setReason("FAKE reason " + patient);
        appointment.setNotes("FAKE notes " + patient);
        // Fixed: the clock's own digits would reach the answer, and could hold a patient's number.
        appointment.setUpdateDateTime(new Date(1_766_300_000_000L));
        appointments.add(appointment);
        return appointment;
    }

    private ScheduleWorkspaceRequest day(boolean viewAll) {
        return new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.DAY, TODAY, TODAY.plusDays(1), null, null,
                viewAll, false, Locale.ENGLISH);
    }

    private static AppointmentEventDto event(ScheduleRangeDto range, String id) {
        return range.appointments().stream().filter(event -> event.id().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError("no appointment " + id));
    }

    private static ColumnDayDto header(ScheduleRangeDto range, String providerNo) {
        return range.resources().stream().filter(resource -> resource.id().equals(providerNo)).findFirst()
                .orElseThrow(() -> new AssertionError("no column " + providerNo)).days().get(0);
    }

    @Test
    @ResourceLock("java.util.Locale.default")
    @DisplayName("the day's bounds keep plain digits, which the page counts with, on a server whose locale has others")
    void shouldKeepPlainDigits_whenServerLocaleHasOthers() throws Throwable {
        ScheduleWorkspaceFixtures.withArabicDigits(() -> {
            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.slotMinTime()).isEqualTo("08:00:00");
            assertThat(range.slotMaxTime()).isEqualTo("19:00:00");
        });
    }

    @Test
    @DisplayName("a visit of the day before that runs past midnight is drawn, counted on its own day and never here")
    void shouldDrawButNotCount_whenTheDayBeforeRunsPastMidnight() {
        Appointment night = book(1, OTHER, READABLE, "t");
        night.setAppointmentDate(ScheduleWallClock.date(TODAY.minusDays(1)));
        night.setStartTime(ScheduleWallClock.time(LocalTime.of(22, 0)));
        night.setEndTime(ScheduleWallClock.time(LocalTime.of(9, 29)));
        book(2, OTHER, READABLE, "t");

        ScheduleRangeDto range = composer.compose(day(true), VIEW);

        assertThat(event(range, "1").start()).isEqualTo(TODAY.minusDays(1) + "T22:00:00");
        assertThat(event(range, "1").end()).isEqualTo(TODAY + "T09:30:00");
        assertThat(event(range, "1").editable()).isFalse();
        assertThat(header(range, OTHER).count()).isEqualTo(1);
        assertThat(header(range, OTHER).date()).isEqualTo(TODAY.toString());
        assertThat(event(range, "1").links()).filteredOn(link -> link.kind().equals("encounter"))
                .allSatisfy(link -> assertThat(link.url()).contains("appointmentDate=" + TODAY.minusDays(1)));
    }

    @Nested
    @DisplayName("privacy")
    class Privacy {

        @Test
        @DisplayName("a patient outside the read policy is a restricted block and their data is never loaded")
        void shouldRestrictPatient_outsideReadPolicy() throws Exception {
            book(1, OTHER, READABLE, "t");
            book(2, OTHER, HIDDEN, "t");
            denied.add(HIDDEN);

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(event(range, "1").restricted()).isFalse();
            // Three provider columns: the cell shows the clinic's long length, the tooltip the whole name.
            assertThat(event(range, "1").name()).isEqualTo("Fake-patien");
            assertThat(event(range, "1").tooltip().get(0).text()).startsWith("Fake-patient5001, Fake");
            AppointmentEventDto hidden = event(range, "2");
            assertThat(hidden.restricted()).isTrue();
            assertThat(hidden.name()).isNull();
            assertThat(hidden.reason()).isNull();
            assertThat(hidden.notes()).isNull();
            assertThat(hidden.tooltip()).isNull();
            assertThat(hidden.badges()).isNull();
            assertThat(hidden.links()).isNull();
            assertThat(hidden.demographicNo()).isNull();

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<Integer>> readable = ArgumentCaptor.forClass(Collection.class);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<Integer, Set<LocalDate>>> dates = ArgumentCaptor.forClass(Map.class);
            verify(dayDataLoader).load(any(), readable.capture(), dates.capture(), eq(false));
            assertThat(readable.getValue()).containsExactly(READABLE);
            assertThat(dates.getValue()).containsOnlyKeys(READABLE);

            String json = ScheduleWorkspaceFixtures.mapper().writeValueAsString(range);
            assertThat(json).doesNotContain("FAKE-Booked5002").doesNotContain("FAKE reason 5002")
                    .doesNotContain("FAKE notes 5002").doesNotContain("5002");
        }

        @Test
        @DisplayName("a cancelled or no-show booking of a hidden patient takes no time, so nothing is drawn")
        void shouldLeaveOutRestricted_whenCancelled() {
            denied.add(HIDDEN);
            int id = 1;
            for (String status : ScheduleAppointmentComposer.CANCELLED_STATUSES) {
                book(id++, OTHER, HIDDEN, status);
            }
            book(20, OTHER, HIDDEN, "t");
            book(21, OTHER, READABLE, "C");

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.appointments()).extracting(AppointmentEventDto::id).containsExactly("20", "21");
        }

        @Test
        @DisplayName("a patient failing the read-only appointment check is restricted")
        void shouldRestrictPatient_whenAppointmentReadFails() {
            book(2, OTHER, HIDDEN, "t");
            when(security.hasPrivilegeReadOnly(any(), eq("_appointment"), eq("r"), eq(String.valueOf(HIDDEN))))
                    .thenReturn(false);

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(event(range, "2").restricted()).isTrue();
            assertThat(event(range, "2").name()).isNull();
        }

        @Test
        @DisplayName("a patient whose access rule refuses the caller is restricted")
        void shouldRestrictPatient_whenAccessRuleRefuses() {
            book(2, OTHER, HIDDEN, "t");
            when(security.isAllowedAccessToPatientRecord(any(), eq(HIDDEN))).thenReturn(false);

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(event(range, "2").restricted()).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"_demographic", "_appointment", "_billing", "_appointment.doctorLink", "_masterLink", "_program"})
        @DisplayName("a right that could not be read fails the range, instead of hiding a patient or a link without a word")
        void shouldFailRange_whenARightCannotBeRead(String object) {
            book(2, OTHER, READABLE, "t");
            // Not when(...): it would run the real method, and stub the call that one makes.
            doThrow(new IllegalStateException("FAKE failure"))
                    .when(security).hasPrivilegeReadOnlyOrThrow(any(), eq(object), any(), any());

            assertThatThrownBy(() -> composer.compose(day(true), VIEW)).isInstanceOf(IllegalStateException.class);
            verifyNoInteractions(dayDataLoader);
        }

        @Test
        @DisplayName("an unassigned booking is never restricted and checks no patient")
        void shouldNotRestrict_forUnassignedBooking() {
            book(3, OTHER, 0, "t");

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(event(range, "3").restricted()).isFalse();
            // The booking's own name, cut like a patient's and marked as typed by hand.
            assertThat(event(range, "3").name()).isEqualTo(".FAKE-BOOKED");
            verify(security, never()).hasPrivilegeReadOnly(any(), any(), any(), anyString());
            verify(security, never()).isAllowedAccessToPatientRecord(any(), any());
        }

        @Test
        @DisplayName("every privilege question of a range is named to one read-only snapshot, none asked statefully")
        void shouldAskOneSnapshot_forEveryPatientRule() {
            book(1, OTHER, READABLE, "t");
            book(2, OTHER, HIDDEN, "t");
            denied.add(HIDDEN);

            composer.compose(day(true), VIEW);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Collection<String>> objects = ArgumentCaptor.forClass(Collection.class);
            verify(security).readOnlySnapshot(eq(info), objects.capture());
            assertThat(objects.getValue()).contains("_demographic", "_appointment", "_tickler", "_prevention", "_billing",
                    "_appointment.doctorLink", "_masterLink", "_program",
                    "_demographic$" + READABLE, "_appointment$" + READABLE, "_eChart$" + READABLE,
                    "_tickler$" + READABLE, "_prevention$" + READABLE, "_demographic$" + HIDDEN, "_eChart$" + HIDDEN);
            // A stateful check of a patient can lock the account; a schedule read must never make one.
            verify(security, never()).hasPrivilege(any(), any(), any(), anyString());
            verify(security, never()).hasPrivilegeOrThrow(any(), any(), any(), anyString());
            verify(dayDataLoader).load(any(), eq(Set.of(READABLE)), any(), anyBoolean());
        }

        @Test
        @DisplayName("write access that could not be read fails the range instead of drawing it read-only")
        void shouldThrow_whenWriteAccessCannotBeRead() {
            RuntimeException failure = new IllegalStateException("FAKE policy read failed");
            org.mockito.Mockito.doThrow(failure).when(security)
                    .hasPrivilegeOrThrow(any(), eq("_appointment"), eq("w"), isNull());

            assertThatThrownBy(() -> composer.compose(day(true), VIEW)).isSameAs(failure);
        }

        @Test
        @DisplayName("MRP colours are read only when the clinic shows them and the caller has the doctor link")
        void shouldReadDoctorColours_onlyWithDoctorLink() {
            when(settingsLoader.load(SELF)).thenReturn(settings().doctorColour().build());
            book(1, OTHER, READABLE, "t");

            composer.compose(day(true), VIEW);
            verify(dayDataLoader).load(any(), any(), any(), eq(false));

            when(security.hasPrivilegeReadOnly(any(), eq("_appointment.doctorLink"), eq("r"), isNull()))
                    .thenReturn(true);
            composer.compose(day(true), VIEW);
            verify(dayDataLoader).load(any(), any(), any(), eq(true));
        }

        @Test
        @DisplayName("a week view of a provider the caller is not offered is refused before anything is read")
        void shouldThrow_whenWeekProviderNotOffered() {
            when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(OTHER))).thenReturn(false);
            ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                    TODAY.plusDays(7), null, OTHER, true, false, Locale.ENGLISH);

            assertThatThrownBy(() -> composer.compose(week, VIEW)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(appointmentDao, dayDataLoader, shiftLoader);
        }

        @Test
        @DisplayName("a zoom on a provider the caller is not offered is refused before anything is read")
        void shouldThrow_whenZoomProviderNotOffered() {
            when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(THIRD))).thenReturn(false);
            ScheduleWorkspaceRequest zoom = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.DAY, TODAY,
                    TODAY.plusDays(1), THIRD, null, true, false, Locale.ENGLISH);

            assertThatThrownBy(() -> composer.compose(zoom, VIEW)).isInstanceOf(SecurityException.class);
            verifyNoInteractions(appointmentDao, dayDataLoader, shiftLoader);
        }
    }

    @Nested
    @DisplayName("provider header")
    class Header {

        @Test
        @DisplayName("counts booked patients, leaving out cancelled, no-show and unassigned bookings")
        void shouldCountBookedPatients_excludingCancelledAndUnassigned() {
            int id = 10;
            for (String status : List.of("C", "CS", "CV", "N", "NS", "NV")) {
                book(id++, OTHER, READABLE, status);
            }
            book(id++, OTHER, READABLE, "t");
            book(id++, OTHER, READABLE, " H ");
            book(id++, OTHER, 0, "t");
            book(id, OTHER, HIDDEN, "t");
            denied.add(HIDDEN);

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(header(range, OTHER).count()).isEqualTo(3);
            assertThat(header(range, SELF).count()).isZero();
            assertThat(range.appointments()).hasSize(10);
        }

        @Test
        @DisplayName("marks which columns have an available schedule that day")
        void shouldMarkScheduledColumns_forDate() {
            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(header(range, OTHER).scheduled()).isTrue();
            assertThat(header(range, THIRD).scheduled()).isFalse();
            assertThat(header(range, SELF).scheduled()).isFalse();
            assertThat(header(range, SELF).date()).isEqualTo("2026-12-21");
        }

        @Test
        @DisplayName("the day views link each column to its day sheet, appointment search and flip view")
        void shouldLinkHeader_inDayView() {
            when(settingsLoader.load(SELF)).thenReturn(settings().daySheetButton().build());

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            List<LinkDto> links = range.resources().get(1).links();
            assertThat(links).extracting(LinkDto::kind).containsExactly("daySheet", "search", "flip");
            assertThat(links.get(0).url()).isEqualTo("/carlos/report/ViewReportdaysheet?dsmode=all&provider_no="
                    + OTHER + "&sdate=2026-12-21&edate=2026-12-21&sTime=8&eTime=20");
            assertThat(links.get(1).url()).isEqualTo("/carlos/appointment/appointmentsearch?provider_no=" + OTHER);
        }

        @Test
        @DisplayName("the week view's columns have no header links")
        void shouldOmitHeaderLinks_inWeekView() {
            ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                    TODAY.plusDays(7), null, OTHER, false, false, Locale.ENGLISH);

            ScheduleRangeDto range = composer.compose(week, VIEW);

            assertThat(range.resources()).isNotEmpty().allSatisfy(resource -> {
                assertThat(resource.links()).isEmpty();
                assertThat(resource.days()).hasSize(7);
            });
        }
    }

    @Test
    @DisplayName("each provider's column carries its own slot length beside the shared one")
    void shouldCarryColumnSlots_forEveryProvider() {
        when(templateComposer.timecodes(anyMap(), anyList(), anyList())).thenReturn(Map.of(new Column(SELF, TODAY), "FAKE ten"));
        when(templateComposer.slotMinutes(any(), any(), anyInt())).thenReturn(10);
        when(templateComposer.columnSlotMinutes(any(), eq("FAKE ten"))).thenReturn(10);
        when(templateComposer.columnSlotMinutes(any(), isNull())).thenReturn(15);

        ScheduleRangeDto range = composer.compose(day(true), VIEW);

        assertThat(range.slotMinutes()).isEqualTo(10);
        assertThat(range.resources()).extracting(resource -> resource.days().get(0).slotMinutes())
                .containsExactly(10, 15, 15);
    }

    @Nested
    @DisplayName("selection")
    class Selection {

        @Test
        @DisplayName("the day names the group and site it was read for, and no week providers")
        void shouldNameGroupAndSite_forDay() {
            when(resourceResolver.groupOptions(any(), any())).thenReturn(List.of(
                    new ScheduleResourceResolver.GroupOption("_grp_FAKE Group", "FAKE Group", true)));

            ScheduleRangeDto range = composer.compose(day(true),
                    new ScheduleRangeComposer.ViewContext("/carlos", null, false, "FAKE Group"));

            assertThat(range.selection()).isEqualTo(new SelectionDto("_grp_FAKE Group", "none", null));
            assertThat(range.clinicMessages()).isNull();
        }

        @Test
        @DisplayName("the week offers its group's providers, and the one shown when it is not among them")
        void shouldOfferWeekProviders_forWeek() {
            ScheduleResource own = new ScheduleResource(SELF, "FAKE-First FAKE-Doctor", "FAKE-Doctor,FAKE-First", 0, true);
            ScheduleResource other = new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 1, false);
            ScheduleResource third = new ScheduleResource(THIRD, "FAKE-Third FAKE-Locum", "FAKE-Locum,FAKE-Third", 0, false);
            when(resourceResolver.resolve(any(), any(), any(), anyBoolean())).thenAnswer(call ->
                    call.<ScheduleWorkspaceRequest>getArgument(0).mode() == ScheduleWorkspaceMode.WEEK
                            ? List.of(third) : List.of(own, other));
            ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                    TODAY.plusDays(7), null, THIRD, false, false, Locale.ENGLISH);

            assertThat(composer.compose(week, VIEW).selection().weekProviders()).containsExactly(
                    new WeekProviderDto(SELF, "FAKE-First FAKE-Doctor"), new WeekProviderDto(OTHER, "FAKE-Other FAKE-Nurse"),
                    new WeekProviderDto(THIRD, "FAKE-Third FAKE-Locum"));
        }
    }

    @Nested
    @DisplayName("viewall")
    class ViewAll {

        @Test
        @DisplayName("viewall=0 hides providers without an available schedule, except the caller's own column")
        void shouldHideUnscheduledProviders_exceptSelf() {
            ScheduleRangeDto range = composer.compose(day(false), VIEW);

            assertThat(range.resources()).extracting(ResourceDto::id).containsExactly(SELF, OTHER);
            assertThat(range.resources()).extracting(ResourceDto::order).containsExactly(0, 1);
            verify(appointmentDao).findByProvidersAndDateRange(eq(List.of(SELF, OTHER)),
                    eq(ScheduleWallClock.date(TODAY)), eq(ScheduleWallClock.date(TODAY)), eq(0), isNull());
        }

        @Test
        @DisplayName("viewall=1 shows every provider column")
        void shouldShowEveryProvider_whenViewAll() {
            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.resources()).extracting(ResourceDto::id).containsExactly(SELF, OTHER, THIRD);
        }

        @Test
        @DisplayName("the week view shows its provider every day whatever viewall says")
        void shouldShowWeekProvider_whenViewAllOff() {
            when(resourceResolver.resolve(any(), any(), any(), anyBoolean())).thenReturn(List.of(
                    new ScheduleResource(THIRD, "FAKE-Third FAKE-Locum", "FAKE-Locum,FAKE-Third", 0, false)));
            ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                    TODAY.plusDays(7), null, THIRD, false, false, Locale.ENGLISH);

            ScheduleRangeDto range = composer.compose(week, VIEW);

            assertThat(range.resources()).extracting(ResourceDto::id).containsExactly(THIRD);
            verify(appointmentDao).findByProvidersAndDateRange(eq(List.of(THIRD)), eq(ScheduleWallClock.date(TODAY)),
                    eq(ScheduleWallClock.date(TODAY.plusDays(6))), eq(0), isNull());
        }

        @Test
        @DisplayName("with no visible column no appointment is read")
        void shouldNotQueryAppointments_whenNoColumns() {
            when(resourceResolver.resolve(any(), any(), any(), anyBoolean())).thenReturn(List.of());

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.resources()).isEmpty();
            assertThat(range.appointments()).isEmpty();
            verifyNoInteractions(appointmentDao);
        }
    }

    @Nested
    @DisplayName("sites")
    class Sites {

        private void multisite(String selected) {
            when(settingsLoader.load(SELF)).thenReturn(settings().multisites().build());
            when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(new ScheduleSiteScope(true,
                    List.of("FAKE Clinic"), selected, Map.of("FAKE Clinic", "#00ff00"), Map.of("FAKE Clinic", "FC"),
                    List.of(), List.of()));
            book(1, OTHER, READABLE, "t").setLocation("FAKE Clinic");
            book(2, OTHER, READABLE, "t").setLocation("FAKE Annex");
        }

        @Test
        @DisplayName("with a site selected, another site's appointment is neither drawn nor counted")
        void shouldHideAndNotCount_otherSiteWhenSelected() {
            multisite("FAKE Clinic");

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.appointments()).extracting(AppointmentEventDto::id).containsExactly("1");
            assertThat(event(range, "1").site()).isEqualTo("FAKE Clinic");
            assertThat(event(range, "1").siteColour()).isEqualTo("#00ff00");
            assertThat(header(range, OTHER).count()).isEqualTo(1);
        }

        @Test
        @DisplayName("with All Clinics, a site the caller is not offered is neither drawn nor counted")
        void shouldHideAndNotCount_unofferedSiteWhenNoneSelected() {
            multisite(null);

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(range.appointments()).extracting(AppointmentEventDto::id).containsExactly("1");
            // A count of bookings the caller cannot see would tell them another site's patients are there.
            assertThat(header(range, OTHER).count()).isEqualTo(1);
        }

        @Test
        @DisplayName("a column's day names the site it is worked at, with the site's short name and colour")
        void shouldNameTheSite_ofAWorkingDay() {
            multisite(null);
            scheduled.get(new Column(OTHER, TODAY)).setReason("FAKE Clinic");

            ColumnDayDto day = header(composer.compose(day(true), VIEW), OTHER);

            assertThat(day.site()).isEqualTo("FAKE Clinic");
            assertThat(day.siteShort()).isEqualTo("FC");
            assertThat(day.siteColour()).isEqualTo("#00ff00");
        }

        @Test
        @DisplayName("a day not worked, at no site or at one the caller is not offered names none")
        void shouldNameNoSite_forOtherDays() {
            multisite(null);
            scheduled.get(new Column(OTHER, TODAY)).setReason("FAKE Annex");
            scheduled.get(new Column(THIRD, TODAY)).setReason("FAKE Clinic");

            ScheduleRangeDto range = composer.compose(day(true), VIEW);

            assertThat(List.of(OTHER, THIRD, SELF)).allSatisfy(providerNo ->
                    assertThat(header(range, providerNo)).extracting(ColumnDayDto::site, ColumnDayDto::siteShort,
                            ColumnDayDto::siteColour).containsOnlyNulls());
        }
    }

    @Test
    @DisplayName("the range carries its mode, dates, slot bounds, edit right and the data loader's warnings")
    void shouldDescribeRange_withSettingsAndWarnings() {
        when(settingsLoader.load(SELF)).thenReturn(settings().hours(7, 23).build());
        grant(security, "_appointment", "w");
        dataWarnings = List.of("preventions", "ticklers");
        book(1, OTHER, READABLE, "t");

        ScheduleRangeDto range = composer.compose(day(true), VIEW);

        assertThat(range.mode()).isEqualTo("day");
        assertThat(range.start()).isEqualTo("2026-12-21");
        assertThat(range.end()).isEqualTo("2026-12-22");
        assertThat(range.today()).isEqualTo("2026-12-21");
        assertThat(range.now()).isEqualTo("2026-12-21T12:00:00");
        assertThat(range.slotMinTime()).isEqualTo("07:00:00");
        assertThat(range.slotMaxTime()).isEqualTo("24:00:00");
        assertThat(range.slotMinutes()).isEqualTo(15);
        assertThat(range.canEdit()).isTrue();
        assertThat(event(range, "1").editable()).isTrue();
        assertThat(range.warnings()).containsExactly("preventions", "ticklers");
        assertThat(range.shifts()).isEmpty();
    }

    @Test
    @DisplayName("a patient whose own rule allows reading alone is shown in full, without a drag or a status to store")
    void shouldNotAllowEdit_forPatientTheCallerMayOnlyRead() {
        grant(security, "_appointment", "w");
        readOnly.add(HIDDEN);
        book(1, OTHER, READABLE, "t");
        book(2, OTHER, HIDDEN, "t");
        book(3, OTHER, 0, "t");

        ScheduleRangeDto range = composer.compose(day(true), VIEW);

        assertThat(range.canEdit()).as("free time can still be booked").isTrue();
        AppointmentEventDto shown = event(range, "2");
        assertThat(shown.restricted()).isFalse();
        assertThat(shown.name()).isNotBlank();
        assertThat(shown.status()).isEqualTo("t");
        assertThat(shown.editable()).isFalse();
        assertThat(shown.nextStatus()).isEmpty();
        assertThat(List.of(event(range, "1"), event(range, "3"))).allSatisfy(event -> {
            assertThat(event.editable()).isTrue();
            assertThat(event.nextStatus()).isNotEmpty();
        });
    }

    @Test
    @DisplayName("without the appointment write right nothing can be dragged")
    void shouldNotAllowEdit_withoutWriteRight() {
        book(1, OTHER, READABLE, "t");

        ScheduleRangeDto range = composer.compose(day(true), VIEW);

        assertThat(range.canEdit()).isFalse();
        assertThat(event(range, "1").editable()).isFalse();
        assertThat(event(range, "1").nextStatus()).isEmpty();
    }

    @Test
    @DisplayName("a session-only view replaces the saved group for this read")
    void shouldUseSessionGroup_whenChosenForSession() {
        ScheduleRangeComposer.ViewContext sessionOnly = new ScheduleRangeComposer.ViewContext("/carlos", null, false,
                "FAKE Group");

        composer.compose(day(true), sessionOnly);

        ArgumentCaptor<ScheduleWorkspaceSettings> used = ArgumentCaptor.forClass(ScheduleWorkspaceSettings.class);
        verify(resourceResolver).resolve(any(), used.capture(), any(), anyBoolean());
        assertThat(used.getValue().myGroupNo()).isEqualTo("FAKE Group");
    }

    @Test
    @DisplayName("the group snapshot read with the site is used, not the preference read again")
    void shouldUseGroupSnapshot_whenReadWithSite() {
        ScheduleRangeComposer.ViewContext snapshot = new ScheduleRangeComposer.ViewContext("/carlos", null, false,
                null, "FAKE Snapshot");

        composer.compose(day(true), snapshot);

        ArgumentCaptor<ScheduleWorkspaceSettings> used = ArgumentCaptor.forClass(ScheduleWorkspaceSettings.class);
        verify(resourceResolver).resolve(any(), used.capture(), any(), anyBoolean());
        assertThat(used.getValue().myGroupNo()).isEqualTo("FAKE Snapshot");
    }

    @Test
    @DisplayName("the month view lists working days instead of appointments, with names cut to 15 characters")
    void shouldListShifts_inMonthView() {
        when(resourceResolver.resolveMonth(any(), any(), any())).thenReturn(List.of(
                new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 0, false)));
        List<ShiftEventDto> shifts = List.of(new ShiftEventDto(OTHER, "FAKE-Nurse,FAKE", "2026-12-21",
                "FAKE template", null, null, null));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> titles = ArgumentCaptor.forClass(Map.class);
        when(shiftLoader.shifts(any(), titles.capture(), any())).thenReturn(shifts);
        ScheduleWorkspaceRequest month = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.MONTH,
                LocalDate.of(2026, 11, 30), LocalDate.of(2027, 1, 11), null, null, true, false, Locale.ENGLISH);

        ScheduleRangeDto range = composer.compose(month, VIEW);

        assertThat(range.mode()).isEqualTo("month");
        assertThat(range.shifts()).isEqualTo(shifts);
        assertThat(range.appointments()).isEmpty();
        assertThat(range.templates()).isEmpty();
        assertThat(range.warnings()).isEmpty();
        assertThat(range.slotMinutes()).isEqualTo(15);
        assertThat(range.resources()).singleElement().satisfies(resource -> {
            assertThat(resource.days()).isEmpty();
            assertThat(resource.links()).isEmpty();
        });
        assertThat(titles.getValue()).containsExactly(Map.entry(OTHER, "FAKE-Nurse,FAKE"));
        verifyNoInteractions(appointmentDao, dayDataLoader);
    }
}
