/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.THIRD;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.TemplateCode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.mockito.MockedStatic;

/**
 * A drag or resize is checked in a fixed order before it is stored (#7452): well-formed fields
 * (400), a target column the caller is offered (403), one date (422), an appointment that exists and
 * is not deleted (404), one the caller may move: its patient, its site and its column (403, before
 * anything else is said about it), the version the page drew (409), the target slot's template
 * rule (422 or a confirmation), then overlaps (a confirmation). What needs confirming is refused
 * with 428 until the page sends back every code it asked about; one confirmation never covers
 * another. The day is read as booking reads it, overnight visits included.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleMoveValidator")
class ScheduleMoveValidatorUnitTest {

    private static final ScheduleRangeComposer.ViewContext VIEW =
            new ScheduleRangeComposer.ViewContext("/carlos", null, false, null);

    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleResourceResolver resourceResolver;
    private ScheduleTemplateComposer templateComposer;
    private OscarAppointmentDao appointmentDao;
    private SecurityInfoManager security;
    private ScheduleMoveValidator validator;
    private LoggedInInfo info;
    private final List<Appointment> sameDay = new ArrayList<>();

    @BeforeEach
    void setUp() {
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        resourceResolver = mock(ScheduleResourceResolver.class);
        templateComposer = mock(ScheduleTemplateComposer.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        security = mock(SecurityInfoManager.class);
        validator = new ScheduleMoveValidator(settingsLoader, resourceResolver, templateComposer, appointmentDao,
                security, ScheduleWorkspaceFixtures.clock());
        info = loggedIn(SELF);
        when(settingsLoader.load(SELF)).thenReturn(settings().build());
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(ScheduleSiteScope.SINGLE_SITE);
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), anyString())).thenReturn(true);
        when(resourceResolver.worksAt(any(), anyString(), any())).thenReturn(true);
        when(templateComposer.codesInForce(anyString(), any())).thenReturn(List.of());
        when(appointmentDao.findDayForAvailability(anyString(), any())).thenReturn(sameDay);
        when(appointmentDao.find(anyInt())).thenAnswer(call -> stored(call.getArgument(0), SELF, 1_766_300_000_000L));
    }

    /** The appointment as stored, booked with {@code providerNo} at the given version. */
    private static Appointment stored(int id, String providerNo, long version) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setProviderNo(providerNo);
        appointment.setUpdateDateTime(new Date(version));
        return appointment;
    }

    private static MockHttpServletRequest move(String... overrides) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/schedule/workspace/move");
        request.setParameter("appointmentNo", "42");
        request.setParameter("editVersion", "1766300000000");
        request.setParameter("providerNo", OTHER);
        request.setParameter("start", "2026-12-21T09:00");
        request.setParameter("end", "2026-12-21T09:15");
        for (int i = 0; i < overrides.length; i += 2) {
            if (overrides[i + 1] == null) {
                request.removeParameter(overrides[i]);
            } else {
                request.setParameter(overrides[i], overrides[i + 1]);
            }
        }
        return request;
    }

    private static String day(LocalDate date, String time) {
        return date + "T" + time;
    }

    private void templateRule(String... confirms) {
        List<TemplateCode> codes = new ArrayList<>();
        for (String confirm : confirms) {
            codes.add(new TemplateCode((char) ('A' + codes.size()), "FAKE Rule", 15, "#ffffff", confirm));
        }
        when(templateComposer.codesInForce(anyString(), any())).thenReturn(codes);
    }

    private void existing(int id, String status, LocalTime start, LocalTime storedEnd) {
        existing(id, status, TODAY, start, storedEnd);
    }

    private void existing(int id, String status, LocalDate date, LocalTime start, LocalTime storedEnd) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setStatus(status);
        appointment.setProviderNo(OTHER);
        appointment.setAppointmentDate(ScheduleWallClock.date(date));
        appointment.setStartTime(start == null ? null : ScheduleWallClock.time(start));
        appointment.setEndTime(storedEnd == null ? null : ScheduleWallClock.time(storedEnd));
        sameDay.add(appointment);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource(nullValues = "null", value = {
            "appointmentNo,null", "appointmentNo,0", "appointmentNo,abc", "appointmentNo,12345678901",
            "appointmentNo,9999999999", "appointmentNo,2147483648",
            "editVersion,null", "editVersion,'v 1'", "editVersion,''",
            "providerNo,null", "providerNo,'999997<'", "providerNo,'../x'",
            "start,null", "start,2026-12-21 09:00", "start,2026-12-21T09:00Z", "start,1899-12-31T09:00",
            "end,null", "end,FAKE", "end,3000-01-01T00:01", "end,3000-01-01T09:15",
            "acknowledged,1", "acknowledged,2", "acknowledged,yes", "acknowledged,OVERLAP",
            "acknowledged,'overlap,'", "acknowledged,',overlap'", "acknowledged,'overlap,FAKE'",
            "acknowledged,'overlap confirmBooking'",
            "acknowledged,'overlap,overlap,overlap,overlap,overlap,overlap,overlap,overlap,overlap,overlap'"})
    @DisplayName("a malformed field is 400 before anything else is read")
    void shouldRefuseBadRequest_forMalformedField(String name, String value) {
        ScheduleMoveValidator.Result result = validator.validate(move(name, value), info, VIEW);

        assertThat(result.accepted()).isFalse();
        assertThat(result.status()).isEqualTo(400);
        assertThat(result.error()).isEqualTo("badRequest");
        assertThat(result.confirm()).isNull();
        verifyNoInteractions(settingsLoader, resourceResolver, templateComposer, appointmentDao);
    }

    @Test
    @DisplayName("a target column the caller's selector does not offer is 403 before the slot is checked")
    void shouldRefuseForbidden_whenTargetNotOffered() {
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(OTHER))).thenReturn(false);

        ScheduleMoveValidator.Result result = validator.validate(move("end", "2026-12-22T09:15"), info, VIEW);

        assertThat(result.status()).isEqualTo(403);
        assertThat(result.error()).isEqualTo("forbidden");
        verifyNoInteractions(templateComposer, appointmentDao);
    }

    @Test
    @DisplayName("the target check uses the session's group, site and mobile flag")
    void shouldCheckTarget_withSessionViewContext() {
        ScheduleRangeComposer.ViewContext view = new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", true,
                "FAKE Group");

        validator.validate(move(), info, view);

        verify(resourceResolver).siteScope(info, "FAKE Clinic", false);
        verify(resourceResolver).mayView(eq(info), argThat(settings -> "FAKE Group".equals(settings.myGroupNo())),
                eq(ScheduleSiteScope.SINGLE_SITE), eq(true), eq(OTHER));
    }

    @Test
    @DisplayName("the target check uses the saved group read with the site, not the preference read again")
    void shouldCheckTarget_withGroupSnapshot() {
        ScheduleRangeComposer.ViewContext view = new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", false,
                null, "FAKE Snapshot");

        validator.validate(move(), info, view);

        verify(resourceResolver).mayView(eq(info), argThat(settings -> "FAKE Snapshot".equals(settings.myGroupNo())),
                eq(ScheduleSiteScope.SINGLE_SITE), eq(false), eq(OTHER));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"2026-12-21T09:00,2026-12-21T09:00", "2026-12-21T09:15,2026-12-21T09:00",
            "2026-12-21T09:00:00,2026-12-21T09:00:30", "2026-12-21T09:00:30,2026-12-21T09:15:45",
            "2026-12-21T09:00:59,2026-12-21T09:01:00", "2026-12-21T09:00,2026-12-21T09:15:00.000"})
    @DisplayName("an empty or reversed interval, or one with seconds, is 400 before any other check")
    void shouldRefuseBadRequest_whenIntervalEmptyOrNotWholeMinutes(String start, String end) {
        ScheduleMoveValidator.Result result = validator.validate(move("start", start, "end", end), info, VIEW);

        assertThat(result.status()).isEqualTo(400);
        assertThat(result.error()).isEqualTo("badRequest");
        verifyNoInteractions(resourceResolver, templateComposer, appointmentDao);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"2026-12-21T09:00:00,2026-12-21T09:15:00", "2026-12-21T09:00,2026-12-21T09:15:00"})
    @DisplayName("a seconds field of :00 is the same whole minute")
    void shouldAccept_whenSecondsAreZero(String start, String end) {
        ScheduleMoveValidator.Result result = validator.validate(move("start", start, "end", end), info, VIEW);

        assertThat(result.accepted()).isTrue();
        assertThat(result.move().stored().start()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.move().stored().end()).isEqualTo(LocalTime.of(9, 14));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"2026-12-21T23:30,2026-12-22T00:30", "2026-12-21T09:00,2026-12-22T09:00"})
    @DisplayName("an interval that does not end on its own date is 422 crossesMidnight")
    void shouldRefuseCrossesMidnight_whenNotOnOneDate(String start, String end) {
        ScheduleMoveValidator.Result result = validator.validate(move("start", start, "end", end), info, VIEW);

        assertThat(result.status()).isEqualTo(422);
        assertThat(result.error()).isEqualTo("crossesMidnight");
        verifyNoInteractions(templateComposer, appointmentDao);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"2026-12-21T23:00,2026-12-22T00:00", "2999-12-31T23:45,3000-01-01T00:00"})
    @DisplayName("an interval ending at the next midnight is on one date and stored ending 23:59")
    void shouldAccept_whenEndingAtMidnight(String start, String end) {
        ScheduleMoveValidator.Result result = validator.validate(move("start", start, "end", end), info, VIEW);

        assertThat(result.accepted()).isTrue();
        assertThat(result.move().stored().date()).isEqualTo(LocalDate.parse(start.substring(0, 10)));
        assertThat(result.move().stored().end()).isEqualTo(LocalTime.of(23, 59));
    }

    @Test
    @DisplayName("the midnight that ends the last year a visit may be in never begins one")
    void shouldRefuseBadRequest_whenStartingAtTheLastMidnight() {
        ScheduleMoveValidator.Result result = validator.validate(
                move("start", "3000-01-01T00:00", "end", "3000-01-01T00:15"), info, VIEW);

        assertThat(result.status()).isEqualTo(400);
        verifyNoInteractions(settingsLoader, resourceResolver, templateComposer, appointmentDao);
    }

    @Test
    @DisplayName("a same-day code refuses another date and allows today")
    void shouldApplySameDayRule_relativeToToday() {
        templateRule("Day");

        ScheduleMoveValidator.Result tomorrow = validator.validate(move("start", day(TODAY.plusDays(1), "09:00"),
                "end", day(TODAY.plusDays(1), "09:15"), "acknowledged", "confirmBooking,confirmOnCall,overlap"),
                info, VIEW);
        ScheduleMoveValidator.Result today = validator.validate(move(), info, VIEW);

        assertThat(tomorrow.status()).isEqualTo(422);
        assertThat(tomorrow.error()).isEqualTo("templateSameDay");
        assertThat(today.accepted()).isTrue();
    }

    @Test
    @DisplayName("a same-week code refuses a date a week or more ahead and allows six days ahead")
    void shouldApplySameWeekRule_relativeToToday() {
        templateRule("Wk");

        ScheduleMoveValidator.Result week = validator.validate(move("start", day(TODAY.plusDays(7), "09:00"),
                "end", day(TODAY.plusDays(7), "09:15")), info, VIEW);
        ScheduleMoveValidator.Result sixDays = validator.validate(move("start", day(TODAY.plusDays(6), "09:00"),
                "end", day(TODAY.plusDays(6), "09:15")), info, VIEW);

        assertThat(week.status()).isEqualTo(422);
        assertThat(week.error()).isEqualTo("templateSameWeek");
        assertThat(sixDays.accepted()).isTrue();
    }

    @Test
    @DisplayName("the template rules are read for the target provider from the first minute through the last")
    void shouldReadTemplate_forTargetInterval() {
        validator.validate(move("start", "2026-12-23T14:30", "end", "2026-12-23T15:30"), info, VIEW);

        verify(templateComposer).codesInForce(OTHER, new ScheduleWallClock.Stored(LocalDate.of(2026, 12, 23),
                LocalTime.of(14, 30), LocalTime.of(15, 29)));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"Day,templateSameDay", "Wk,templateSameWeek"})
    @DisplayName("a same-day or same-week block after the first slot refuses the move too")
    void shouldRefuseMove_whenLaterSlotRefuses(String rule, String error) {
        templateRule("", rule);

        ScheduleMoveValidator.Result result = validator.validate(move("start", day(TODAY.plusDays(8), "08:45"),
                "end", day(TODAY.plusDays(8), "12:00")), info, VIEW);

        assertThat(result.status()).isEqualTo(422);
        assertThat(result.error()).isEqualTo(error);
    }

    @Test
    @DisplayName("every reserved or on-call slot the move covers is asked about, each kind once")
    void shouldAskOncePerKind_whenSeveralSlotsNeedConfirming() {
        templateRule("", "Yes", "Onc", "Yes");

        ScheduleMoveValidator.Result result = validator.validate(move("start", day(TODAY.plusDays(1), "08:45"),
                "end", day(TODAY.plusDays(1), "12:00")), info, VIEW);

        assertThat(result.status()).isEqualTo(428);
        assertThat(result.confirm()).containsExactly("confirmBooking", "confirmOnCall");
    }

    @Test
    @DisplayName("a Yes code needs the booking confirmed: 428 until confirmBooking comes back")
    void shouldRequireConfirmBooking_forYesCode() {
        templateRule("Yes");

        ScheduleMoveValidator.Result first = validator.validate(move(), info, VIEW);
        ScheduleMoveValidator.Result notAcknowledged = validator.validate(move("acknowledged", "0"), info, VIEW);
        ScheduleMoveValidator.Result empty = validator.validate(move("acknowledged", ""), info, VIEW);
        ScheduleMoveValidator.Result otherCode = validator.validate(move("acknowledged", "overlap"), info, VIEW);
        ScheduleMoveValidator.Result acknowledged = validator.validate(move("acknowledged", "confirmBooking"), info,
                VIEW);

        assertThat(first.status()).isEqualTo(428);
        assertThat(first.error()).isEqualTo("confirm");
        assertThat(first.confirm()).containsExactly("confirmBooking");
        assertThat(first.accepted()).isFalse();
        assertThat(notAcknowledged.status()).isEqualTo(428);
        assertThat(empty.status()).isEqualTo(428);
        assertThat(otherCode.status()).isEqualTo(428);
        assertThat(otherCode.confirm()).containsExactly("confirmBooking");
        assertThat(acknowledged.accepted()).isTrue();
        assertThat(acknowledged.move().acknowledged()).containsExactly("confirmBooking");
    }

    @Test
    @DisplayName("confirming one prompt does not cover another: every code asked about must come back")
    void shouldRequireEveryCode_whenSeveralNeedConfirming() {
        templateRule("Yes");
        existing(7, "t", LocalTime.of(9, 0), LocalTime.of(9, 14));

        ScheduleMoveValidator.Result templateOnly = validator.validate(move("acknowledged", "confirmBooking"), info,
                VIEW);
        ScheduleMoveValidator.Result both = validator.validate(move("acknowledged", "overlap,confirmBooking"), info,
                VIEW);

        assertThat(templateOnly.status()).isEqualTo(428);
        assertThat(templateOnly.confirm()).containsExactly("confirmBooking", "overlap");
        assertThat(both.accepted()).isTrue();
        assertThat(both.move().acknowledged()).containsExactlyInAnyOrder("overlap", "confirmBooking");
    }

    @Test
    @DisplayName("an on-call code needs confirming on another day but not today")
    void shouldRequireConfirmOnCall_onlyOnOtherDays() {
        templateRule("Onc");

        ScheduleMoveValidator.Result tomorrow = validator.validate(move("start", day(TODAY.plusDays(1), "09:00"),
                "end", day(TODAY.plusDays(1), "09:15")), info, VIEW);
        ScheduleMoveValidator.Result today = validator.validate(move(), info, VIEW);

        assertThat(tomorrow.status()).isEqualTo(428);
        assertThat(tomorrow.confirm()).containsExactly("confirmOnCall");
        assertThat(today.accepted()).isTrue();
    }

    @Test
    @DisplayName("an appointment stored without a status still takes its time")
    void shouldRequireConfirmOverlap_whenOtherHasNoStatus() {
        existing(7, null, LocalTime.of(9, 10), LocalTime.of(9, 24));

        assertThat(validator.validate(move(), info, VIEW).confirm()).containsExactly("overlap");
    }

    @Test
    @DisplayName("the application's validator, on the system clock, checks the request first")
    void shouldRefuseMalformedRequest_withSystemClock() {
        ScheduleMoveValidator application = new ScheduleMoveValidator(settingsLoader, resourceResolver,
                templateComposer, appointmentDao, security);

        assertThat(application.validate(move("start", null), info, VIEW).status()).isEqualTo(400);
        verifyNoInteractions(appointmentDao);
    }

    @Test
    @DisplayName("an overlap with another active appointment of the target provider needs confirming")
    void shouldRequireConfirmOverlap_whenIntervalsMeet() {
        existing(7, "t", LocalTime.of(9, 10), LocalTime.of(9, 24));

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(428);
        assertThat(result.confirm()).containsExactly("overlap");
        verify(appointmentDao).findDayForAvailability(OTHER, ScheduleWallClock.date(TODAY));
    }

    @Test
    @DisplayName("the previous night's visit that runs past midnight occupies the morning, as booking reads it")
    void shouldRequireConfirmOverlap_forPreviousNightsOvernightVisit() {
        existing(7, "t", TODAY.minusDays(1), LocalTime.of(22, 0), LocalTime.of(0, 29));

        ScheduleMoveValidator.Result meets = validator.validate(move("start", "2026-12-21T00:15",
                "end", "2026-12-21T00:45"), info, VIEW);
        ScheduleMoveValidator.Result after = validator.validate(move("start", "2026-12-21T00:30",
                "end", "2026-12-21T00:45"), info, VIEW);

        assertThat(meets.status()).isEqualTo(428);
        assertThat(meets.confirm()).containsExactly("overlap");
        assertThat(after.accepted()).isTrue();
    }

    @Test
    @DisplayName("a visit that starts late today and runs past midnight occupies the rest of today")
    void shouldRequireConfirmOverlap_forTodaysOvernightVisit() {
        existing(7, "t", LocalTime.of(23, 0), LocalTime.of(1, 0));

        ScheduleMoveValidator.Result late = validator.validate(move("start", "2026-12-21T23:30",
                "end", "2026-12-22T00:00"), info, VIEW);
        ScheduleMoveValidator.Result before = validator.validate(move("start", "2026-12-21T22:00",
                "end", "2026-12-21T23:00"), info, VIEW);

        assertThat(late.status()).isEqualTo(428);
        assertThat(late.confirm()).containsExactly("overlap");
        assertThat(before.accepted()).isTrue();
    }

    @Test
    @DisplayName("the previous day's ordinary visit does not occupy today")
    void shouldIgnorePreviousDay_whenVisitEndsSameDay() {
        existing(7, "t", TODAY.minusDays(1), LocalTime.of(9, 0), LocalTime.of(9, 14));

        assertThat(validator.validate(move(), info, VIEW).accepted()).isTrue();
    }

    @ParameterizedTest(name = "{0} to {1}")
    @CsvSource(nullValues = "null", value = {"null,null", "14:00,null", "null,14:14"})
    @DisplayName("a visit without a start or an end fills its day, as when booking: a move there is asked about")
    void shouldAskToConfirmOverlap_whenAVisitHasNoTimes(LocalTime start, LocalTime storedEnd) {
        existing(7, "t", start, storedEnd);

        ScheduleMoveValidator.Result asked = validator.validate(move(), info, VIEW);

        assertThat(asked.status()).isEqualTo(428);
        assertThat(asked.confirm()).containsExactly("overlap");
    }

    @Test
    @DisplayName("touching intervals, cancelled or no-show bookings and the moved appointment itself do not overlap")
    void shouldIgnoreNonOverlaps_forOverlapCheck() {
        existing(7, "t", LocalTime.of(9, 15), LocalTime.of(9, 29));
        existing(8, "t", LocalTime.of(8, 45), LocalTime.of(8, 59));
        existing(9, "C", LocalTime.of(9, 0), LocalTime.of(9, 14));
        existing(10, "NS", LocalTime.of(9, 0), LocalTime.of(9, 14));
        existing(11, " CV ", LocalTime.of(9, 0), LocalTime.of(9, 14));
        existing(42, "t", LocalTime.of(9, 0), LocalTime.of(9, 14));

        assertThat(validator.validate(move(), info, VIEW).accepted()).isTrue();
    }

    @Test
    @DisplayName("a deleted booking, which no schedule draws, does not ask for an overlap confirmation")
    void shouldIgnoreDeletedBooking_forOverlapCheck() {
        existing(7, "D", LocalTime.of(9, 0), LocalTime.of(9, 14));
        existing(8, " D ", LocalTime.of(9, 5), LocalTime.of(9, 10));

        assertThat(validator.validate(move(), info, VIEW).accepted()).isTrue();
        // The move persister reads the same rule under the provider lock.
        assertThat(ScheduleMoveValidator.overlaps(sameDay, 42,
                new ScheduleWallClock.Stored(TODAY, LocalTime.of(9, 0), LocalTime.of(9, 14)))).isFalse();
    }

    @Test
    @DisplayName("with programs enabled an appointment of a program the schedule does not draw cannot be moved")
    void shouldRefuseMove_whenProgramNotDrawn() {
        when(appointmentDao.find(anyInt())).thenAnswer(call -> {
            Appointment other = stored(call.getArgument(0), SELF, 1_766_300_000_000L);
            other.setProgramId(7);
            return other;
        });
        CarlosProperties clinic = mock(CarlosProperties.class);
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(clinic);
            assertThat(validator.validate(move(), info, VIEW).accepted()).as("no programs").isTrue();

            when(clinic.isProgramsEnabled()).thenReturn(true);
            assertThat(validator.validate(move(), info, VIEW).error()).isEqualTo("forbidden");
        }
    }

    @Test
    @DisplayName("status d is one of the clinic's own, not deleted: it takes its time and can be moved")
    void shouldTreatLowerCaseD_asLiveStatus() {
        existing(7, "d", LocalTime.of(9, 0), LocalTime.of(9, 14));

        assertThat(validator.validate(move(), info, VIEW).confirm()).containsExactly("overlap");

        Appointment custom = new Appointment();
        custom.setStatus("d");
        assertThat(ScheduleMoveValidator.isGone(custom)).isFalse();
        custom.setStatus("D");
        assertThat(ScheduleMoveValidator.isGone(custom)).isTrue();
    }

    @Test
    @DisplayName("every confirmation is listed together, the template's first")
    void shouldListAllConfirmations_inRuleOrder() {
        templateRule("Yes");
        existing(7, "H", LocalTime.of(8, 0), LocalTime.of(10, 0));

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(428);
        assertThat(result.confirm()).containsExactly("confirmBooking", "overlap");
    }

    @Test
    @DisplayName("a template refusal comes before an overlap confirmation")
    void shouldRefuseTemplate_beforeOverlap() {
        templateRule("Day");
        // On the requested date, so the move does overlap it: only the order of the checks decides.
        existing(7, "t", TODAY.plusDays(2), LocalTime.of(9, 0), LocalTime.of(9, 14));

        ScheduleMoveValidator.Result result = validator.validate(move("start", day(TODAY.plusDays(2), "09:00"),
                "end", day(TODAY.plusDays(2), "09:15")), info, VIEW);

        assertThat(result.status()).isEqualTo(422);
        assertThat(result.error()).isEqualTo("templateSameDay");
    }

    @Test
    @DisplayName("a provider who does not work at the appointment's site cannot take it: 422 siteMismatch")
    void shouldRefuseSiteMismatch_whenTargetWorksElsewhere() {
        templateRule("Yes");
        when(appointmentDao.find(anyInt())).thenAnswer(call -> {
            Appointment north = stored(call.getArgument(0), SELF, 1_766_300_000_000L);
            north.setLocation("FAKE North");
            return north;
        });
        when(resourceResolver.worksAt(any(), eq(OTHER), eq("FAKE North"))).thenReturn(false);

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        // Refused outright, before the user is asked to confirm anything.
        assertThat(result.status()).isEqualTo(422);
        assertThat(result.error()).isEqualTo("siteMismatch");
        assertThat(result.confirm()).isNull();
    }

    @Test
    @DisplayName("a move within the appointment's own column does not ask where its provider works")
    void shouldNotAskSite_forSameColumn() {
        when(resourceResolver.worksAt(any(), anyString(), any())).thenReturn(false);

        assertThat(validator.validate(move("providerNo", SELF), info, VIEW).accepted()).isTrue();
    }

    /** A clinic of two sites: the visit is SELF's of today at FAKE Clinic, and every day is worked at {@code daySite}. */
    private void multisite(String daySite) {
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(new ScheduleSiteScope(true,
                List.of("FAKE Clinic"), null, Map.of(), Map.of("FAKE Clinic", "FC", "FAKE Annex", ""), List.of(),
                List.of()));
        when(appointmentDao.find(anyInt())).thenAnswer(call -> {
            Appointment visit = stored(call.getArgument(0), SELF, 1_766_300_000_000L);
            visit.setAppointmentDate(ScheduleWallClock.date(TODAY));
            visit.setLocation("FAKE Clinic ");
            return visit;
        });
        when(templateComposer.siteInForce(anyString(), any())).thenReturn(daySite);
    }

    @ParameterizedTest(name = "to {0} on 2026-12-{1}")
    @CsvSource({SELF + ",22", OTHER + ",21", OTHER + ",22"})
    @DisplayName("a move to a day its provider works at another site needs confirming, as the visit keeps its own")
    void shouldAskAboutTheSite_whenTheProviderWorksAtAnotherThatDay(String providerNo, String day) {
        multisite("FAKE Annex");
        String[] move = {"providerNo", providerNo, "start", "2026-12-" + day + "T09:00", "end",
                "2026-12-" + day + "T09:15"};

        ScheduleMoveValidator.Result asked = validator.validate(move(move), info, VIEW);
        String[] again = java.util.Arrays.copyOf(move, move.length + 2);
        again[move.length] = "acknowledged";
        again[move.length + 1] = "otherSite";
        ScheduleMoveValidator.Result confirmed = validator.validate(move(again), info, VIEW);

        assertThat(asked.status()).isEqualTo(428);
        assertThat(asked.confirm()).containsExactly("otherSite");
        assertThat(confirmed.accepted()).isTrue();
        // The persister asks the same question again under the lock.
        assertThat(confirmed.move().sites()).containsExactlyInAnyOrder("FAKE Clinic", "FAKE Annex");
        verify(templateComposer, times(2)).siteInForce(providerNo, LocalDate.parse("2026-12-" + day));
    }

    @ParameterizedTest(name = "day at {0}")
    @CsvSource(nullValues = "null", value = {"null", "NONE", "FAKE Clinic", "FAKE reason"})
    @DisplayName("a day at the visit's own site, or at none of the clinic's, is not asked about")
    void shouldNotAskAboutTheSite_forADayAtNoOther(String daySite) {
        multisite(daySite);

        assertThat(validator.validate(move(), info, VIEW).accepted()).isTrue();
    }

    @Test
    @DisplayName("another time or length on the same provider's same day is not asked about, whatever the day's site")
    void shouldNotAskAboutTheSite_whenOnlyTheTimeChanges() {
        multisite("FAKE Annex");

        assertThat(validator.validate(move("providerNo", SELF), info, VIEW).accepted()).isTrue();
    }

    @Test
    @DisplayName("the site is asked about after the template's rules and before the overlap")
    void shouldAskAboutTheSite_inRuleOrder() {
        multisite("FAKE Annex");
        templateRule("Yes");
        existing(7, "t", LocalTime.of(9, 0), LocalTime.of(9, 14));

        assertThat(validator.validate(move(), info, VIEW).confirm())
                .containsExactly("confirmBooking", "otherSite", "overlap");
    }

    @Test
    @DisplayName("a clinic without multisite scheduling never reads a day's site")
    void shouldNotReadTheSite_forSingleSite() {
        validator.validate(move(), info, VIEW);

        verify(templateComposer, never()).siteInForce(anyString(), any());
    }

    @Test
    @DisplayName("the largest appointment number an int holds is well formed")
    void shouldAccept_forLargestAppointmentNumber() {
        ScheduleMoveValidator.Result result = validator.validate(move("appointmentNo", "2147483647"), info, VIEW);

        assertThat(result.accepted()).isTrue();
        assertThat(result.move().appointmentNo()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("an accepted move carries the appointment, version, target provider and stored columns")
    void shouldCarryStoredColumns_whenAccepted() {
        ScheduleMoveValidator.Result result = validator.validate(move("start", "2026-12-22T10:30:00",
                "end", "2026-12-22T11:00:00", "acknowledged", "overlap"), info, VIEW);

        assertThat(result.accepted()).isTrue();
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.error()).isNull();
        assertThat(result.confirm()).isNull();
        assertThat(result.move()).isEqualTo(new ScheduleMoveValidator.Move(42, "1766300000000", SELF, null, OTHER,
                new ScheduleWallClock.Stored(LocalDate.of(2026, 12, 22), LocalTime.of(10, 30), LocalTime.of(10, 59)),
                Set.of("overlap"), Set.of()));
    }

    @Test
    @DisplayName("an appointment removed since the page drew it is 404 before the slot is checked")
    void shouldRefuseNotFound_whenAppointmentRemoved() {
        when(appointmentDao.find(anyInt())).thenReturn(null);

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(404);
        assertThat(result.error()).isEqualTo("notFound");
        assertThat(result.confirm()).isNull();
        verifyNoInteractions(templateComposer);
        verify(appointmentDao, never()).findDayForAvailability(anyString(), any());
    }

    @Test
    @DisplayName("an appointment changed since the page drew it is 409 before anything is asked")
    void shouldRefuseStale_whenVersionChanged() {
        when(appointmentDao.find(anyInt())).thenReturn(stored(42, SELF, 1_766_300_001_000L));
        templateRule("Yes");

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(409);
        assertThat(result.error()).isEqualTo("stale");
        assertThat(result.confirm()).isNull();
        verifyNoInteractions(templateComposer);
        verify(appointmentDao, never()).findDayForAvailability(anyString(), any());
    }

    @Test
    @DisplayName("an accepted move names the column the appointment leaves, or none for a row without one")
    void shouldCarrySourceColumn_whenAccepted() {
        when(appointmentDao.find(anyInt())).thenReturn(stored(42, null, 1_766_300_000_000L));

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.accepted()).isTrue();
        assertThat(result.move().sourceProviderNo()).isNull();
        assertThat(result.move().providerNo()).isEqualTo(OTHER);
    }

    @Test
    @DisplayName("a deleted appointment is 404, as one no schedule draws, before anything else is read")
    void shouldRefuseNotFound_whenAppointmentDeleted() {
        Appointment deleted = stored(42, SELF, 1_766_300_000_000L);
        deleted.setStatus("D");
        when(appointmentDao.find(anyInt())).thenReturn(deleted);

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(404);
        assertThat(result.error()).isEqualTo("notFound");
        verifyNoInteractions(templateComposer, security);
    }

    @Test
    @DisplayName("a patient the caller may not write is 403 before the version, the slot or neighbours are said")
    void shouldRefuseForbidden_whenPatientNotWritable() {
        Appointment changed = stored(42, SELF, 1_766_300_001_000L);
        changed.setDemographicNo(1001);
        when(appointmentDao.find(anyInt())).thenReturn(changed);
        templateRule("Yes");

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(403);
        assertThat(result.error()).isEqualTo("forbidden");
        verify(security).hasPrivilege(info, "_appointment", "w", "1001");
        verifyNoInteractions(templateComposer);
        verify(appointmentDao, never()).findDayForAvailability(anyString(), any());
    }

    @Test
    @DisplayName("a patient whose record the caller may not open is 403 too")
    void shouldRefuseForbidden_whenPatientRecordClosed() {
        Appointment booked = stored(42, SELF, 1_766_300_000_000L);
        booked.setDemographicNo(1001);
        when(appointmentDao.find(anyInt())).thenReturn(booked);
        when(security.hasPrivilege(info, "_appointment", "w", "1001")).thenReturn(true);

        assertThat(validator.validate(move(), info, VIEW).status()).isEqualTo(403);

        when(security.isAllowedAccessToPatientRecord(info, 1001)).thenReturn(true);
        assertThat(validator.validate(move(), info, VIEW).accepted()).isTrue();
    }

    @Test
    @DisplayName("an appointment at a site the view does not draw is 403")
    void shouldRefuseForbidden_whenSiteNotDrawn() {
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(new ScheduleSiteScope(true,
                List.of("FAKE Clinic", "FAKE Annex"), "FAKE Clinic", Map.of(), Map.of(), List.of(), List.of()));
        Appointment elsewhere = stored(42, SELF, 1_766_300_000_000L);
        elsewhere.setLocation("FAKE Annex");
        when(appointmentDao.find(anyInt())).thenReturn(elsewhere);

        assertThat(validator.validate(move(), info, VIEW).status()).isEqualTo(403);

        elsewhere.setLocation("FAKE Clinic");
        ScheduleMoveValidator.Result accepted = validator.validate(move(), info, VIEW);
        assertThat(accepted.accepted()).isTrue();
        assertThat(accepted.move().sourceLocation()).isEqualTo("FAKE Clinic");
    }

    @Test
    @DisplayName("an appointment in a column the caller may not see is 403, whatever the target")
    void shouldRefuseForbidden_whenSourceColumnNotOffered() {
        when(appointmentDao.find(anyInt())).thenReturn(stored(42, THIRD, 1_766_300_000_000L));
        when(resourceResolver.mayView(any(), any(), any(), anyBoolean(), eq(THIRD))).thenReturn(false);

        ScheduleMoveValidator.Result result = validator.validate(move(), info, VIEW);

        assertThat(result.status()).isEqualTo(403);
        verifyNoInteractions(templateComposer);
    }

    @Test
    @DisplayName("a move within the same column checks mayView only once")
    void shouldCheckMayViewOnce_whenMovingWithinSameColumn() {
        when(appointmentDao.find(anyInt())).thenReturn(stored(42, OTHER, 1_766_300_000_000L));

        ScheduleMoveValidator.Result result = validator.validate(move("providerNo", OTHER), info, VIEW);

        assertThat(result.accepted()).isTrue();
        verify(resourceResolver).mayView(any(), any(), any(), anyBoolean(), eq(OTHER));
    }
}
