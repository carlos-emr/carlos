/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleRangeDto.TemplateEventDto;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.TemplateCode;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleTemplateComposer.Column;

/**
 * A template timecode is one character per equal slice of the day (#7452): the strip coalesces
 * adjacent identical defined codes into one interval, the booking rule checked for a move reads the
 * same slice the strip draws, and the slot length follows the provider or the finest template.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleTemplateComposer")
class ScheduleTemplateComposerUnitTest {

    private static final TemplateCode VISIT = new TemplateCode('1', "FAKE Visit", 15, "#ccffcc", "");
    private static final TemplateCode BREAK = new TemplateCode('B', "FAKE Break", 0, "#999999", "No");
    private static final TemplateCode SAME_DAY = new TemplateCode('D', "FAKE Same day", 10, "#ffcc00", "Day");

    private ScheduleDateDao scheduleDateDao;
    private ScheduleTemplateDao scheduleTemplateDao;
    private ScheduleReferenceLoader references;
    private ScheduleTemplateComposer composer;

    @BeforeEach
    void setUp() {
        scheduleDateDao = mock(ScheduleDateDao.class);
        scheduleTemplateDao = mock(ScheduleTemplateDao.class);
        references = mock(ScheduleReferenceLoader.class);
        Map<Character, TemplateCode> codes = Map.of('1', VISIT, 'B', BREAK, 'D', SAME_DAY);
        when(references.templateCodes()).thenReturn(codes);
        when(references.templateCodeInForce(org.mockito.ArgumentMatchers.anyChar()))
                .thenAnswer(call -> Optional.ofNullable(codes.get(call.<Character>getArgument(0))));
        composer = new ScheduleTemplateComposer(scheduleDateDao, scheduleTemplateDao, references);
    }

    /** A 96-slice (15-minute) timecode of undefined {@code _} with the given runs painted. */
    private static String quarterHours(Object... runs) {
        char[] slices = new char[96];
        Arrays.fill(slices, '_');
        for (int i = 0; i < runs.length; i += 3) {
            Arrays.fill(slices, (Integer) runs[i], (Integer) runs[i + 1], (Character) runs[i + 2]);
        }
        return new String(slices);
    }

    /** A provider's scheduled day that names a template. */
    private static ScheduleDate day(char available, String template) {
        ScheduleDate day = new ScheduleDate();
        day.setAvailable(available);
        day.setPriority('b');
        day.setHour(template);
        return day;
    }

    private void template(String owner, String name, String timecode) {
        ScheduleTemplate template = new ScheduleTemplate();
        template.setTimecode(timecode);
        when(scheduleTemplateDao.findByProviderNoAndName(owner, name)).thenReturn(List.of(template));
    }

    /** The provider works today by a template of their own. */
    private void worksToday(String timecode) {
        when(scheduleDateDao.findByProviderNoAndDate(SELF, ScheduleWallClock.date(TODAY)))
                .thenReturn(day('1', "FAKE Day"));
        template(SELF, "FAKE Day", timecode);
    }

    private List<TemplateCode> codes(String start, String last) {
        return composer.codesInForce(SELF, new ScheduleWallClock.Stored(TODAY, LocalTime.parse(start),
                LocalTime.parse(last)));
    }

    @Test
    @DisplayName("a provider's own template wins over the public one of the same name")
    void shouldPreferOwnTemplate_overPublic() {
        template(SELF, "FAKE Day", "1111");
        template("Public", "FAKE Day", "BBBB");
        Map<Column, ScheduleDate> scheduled = Map.of(new Column(SELF, TODAY), day('1', "FAKE Day"),
                new Column(OTHER, TODAY), day('1', "FAKE Day"));

        assertThat(composer.timecodes(scheduled, List.of(SELF, OTHER), List.of(TODAY)))
                .containsOnly(Map.entry(new Column(SELF, TODAY), "1111"), Map.entry(new Column(OTHER, TODAY), "BBBB"));
    }

    @Test
    @DisplayName("a template used on several days is read once")
    void shouldReadTemplateOnce_forSeveralDays() {
        template(SELF, "FAKE Day", "1111");
        Map<Column, ScheduleDate> scheduled = Map.of(new Column(SELF, TODAY), day('1', "FAKE Day"),
                new Column(SELF, TODAY.plusDays(1)), day('Y', "FAKE Day"));

        assertThat(composer.timecodes(scheduled, List.of(SELF), List.of(TODAY, TODAY.plusDays(1))))
                .hasSize(2).containsValue("1111");
        verify(scheduleTemplateDao).findByProviderNoAndName(SELF, "FAKE Day");
    }

    @Test
    @DisplayName("a day not scheduled, marked unavailable, or naming no, a missing or an empty template has none")
    void shouldLeaveOut_daysWithoutTimecode() {
        template(SELF, "FAKE Day", "1111");
        template(SELF, "FAKE Empty", "");
        Map<Column, ScheduleDate> scheduled = Map.of(new Column(SELF, TODAY), day('0', "FAKE Day"),
                new Column(SELF, TODAY.plusDays(1)), day('1', null),
                new Column(SELF, TODAY.plusDays(2)), day('1', "FAKE Missing"),
                new Column(SELF, TODAY.plusDays(3)), day('1', "FAKE Empty"));

        assertThat(composer.timecodes(scheduled, List.of(SELF, OTHER), List.of(TODAY, TODAY.plusDays(1),
                TODAY.plusDays(2), TODAY.plusDays(3), TODAY.plusDays(4)))).isEmpty();
    }

    @Test
    @DisplayName("adjacent identical defined codes become one interval; undefined letters draw nothing")
    void shouldCoalesceAdjacentCodes_intoIntervals() {
        String timecode = quarterHours(32, 48, '1', 52, 56, 'B', 56, 64, '1');

        List<TemplateEventDto> events = composer.events(Map.of(new Column(SELF, TODAY), timecode), TODAY);

        assertThat(events).extracting(TemplateEventDto::code, TemplateEventDto::start, TemplateEventDto::end)
                .containsExactly(
                        tuple("1", "2026-12-21T08:00:00", "2026-12-21T12:00:00"),
                        tuple("B", "2026-12-21T13:00:00", "2026-12-21T14:00:00"),
                        tuple("1", "2026-12-21T14:00:00", "2026-12-21T16:00:00"));
        TemplateEventDto first = events.get(0);
        assertThat(first.resourceId()).isEqualTo(SELF);
        assertThat(first.description()).isEqualTo("FAKE Visit");
        assertThat(first.colour()).isEqualTo("#ccffcc");
        assertThat(first.duration()).isEqualTo(15);
        assertThat(first.periodMinutes()).isEqualTo(15);
        assertThat(events.get(1).confirm()).isEqualTo("No");
    }

    @Test
    @DisplayName("a code running to the end of the day ends at the next midnight")
    void shouldEndAtNextMidnight_whenCodeRunsToEndOfDay() {
        List<TemplateEventDto> events = composer.events(Map.of(new Column(SELF, TODAY), "1".repeat(24)), TODAY);

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.start()).isEqualTo("2026-12-21T00:00:00");
            assertThat(event.end()).isEqualTo("2026-12-22T00:00:00");
            assertThat(event.periodMinutes()).isEqualTo(60);
        });
    }

    @Test
    @DisplayName("a timecode longer than the day draws no empty interval and no zero-minute period")
    void shouldSkipEmptyRuns_whenTimecodeLongerThanDay() {
        // 2,880 slots of half a minute: each single-slot run rounds to no time, so only runs
        // that cover at least a minute are drawn.
        String timecode = "1B".repeat(1440).substring(0, 2878) + "11";
        List<TemplateEventDto> events = composer.events(Map.of(new Column(SELF, TODAY), timecode), TODAY);

        assertThat(events).isNotEmpty().allSatisfy(event -> {
            assertThat(event.start()).isNotEqualTo(event.end());
            assertThat(event.periodMinutes()).isEqualTo(1);
        });
        assertThat(events.getFirst().code()).isEqualTo("B");
        assertThat(events.getLast()).satisfies(last -> {
            assertThat(last.code()).isEqualTo("1");
            assertThat(last.start()).isEqualTo("2026-12-21T23:59:00");
            assertThat(last.end()).isEqualTo("2026-12-22T00:00:00");
        });
    }

    @Test
    @DisplayName("same-day is allowed only today and same-week only before a week from today")
    void shouldMarkBookingWindows_relativeToToday() {
        Map<Column, String> timecodes = new LinkedHashMap<>();
        timecodes.put(new Column(SELF, TODAY), "D");
        timecodes.put(new Column(SELF, TODAY.plusDays(6)), "D");
        timecodes.put(new Column(SELF, TODAY.plusDays(7)), "D");

        List<TemplateEventDto> events = composer.events(timecodes, TODAY);

        assertThat(events).extracting(TemplateEventDto::allowDay, TemplateEventDto::allowWeek)
                .containsExactly(tuple(true, true), tuple(false, true), tuple(false, false));
    }

    @Test
    @DisplayName("the strip is ordered by provider and then date, whatever the map order")
    void shouldOrderEvents_byProviderThenDate() {
        Map<Column, String> timecodes = new LinkedHashMap<>();
        timecodes.put(new Column(SELF, TODAY.plusDays(1)), "1");
        timecodes.put(new Column(SELF, TODAY), "1");
        timecodes.put(new Column(OTHER, TODAY.plusDays(2)), "1");

        assertThat(composer.events(timecodes, TODAY)).extracting(TemplateEventDto::resourceId,
                TemplateEventDto::start).containsExactly(
                tuple(OTHER, "2026-12-23T00:00:00"),
                tuple(SELF, "2026-12-21T00:00:00"),
                tuple(SELF, "2026-12-22T00:00:00"));
    }

    @Test
    @DisplayName("the code at a minute is slice minuteOfDay * length / 1440")
    void shouldReadSlice_forCodesInForce() {
        worksToday(quarterHours(36, 37, 'D'));

        assertThat(codes("09:00", "09:00")).containsExactly(SAME_DAY);
        assertThat(codes("09:14", "09:14")).containsExactly(SAME_DAY);
        assertThat(codes("09:15", "09:15")).isEmpty();
        assertThat(codes("08:59", "08:59")).isEmpty();
    }

    @Test
    @DisplayName("every slice from the first minute through the last counts, each code once in time order")
    void shouldReadEveryCoveredSlice_forCodesInForce() {
        worksToday(quarterHours(35, 36, '1', 36, 40, 'D', 40, 41, 'B', 41, 42, 'D'));

        assertThat(codes("08:45", "08:59")).containsExactly(VISIT);
        assertThat(codes("08:45", "09:00")).containsExactly(VISIT, SAME_DAY);
        assertThat(codes("08:30", "10:29")).containsExactly(VISIT, SAME_DAY, BREAK);
        assertThat(codes("23:59", "23:59")).isEmpty();
    }

    @Test
    @DisplayName("the rule a move is stored under is the code's definition read past the cache")
    void shouldReadDefinitionFromDatabase_forCodesInForce() {
        worksToday(quarterHours(36, 37, 'D'));
        // Saved since the cache was filled: the same letter now asks before booking.
        TemplateCode saved = new TemplateCode('D', "FAKE Same day", 10, "#ffcc00", "Yes");
        when(references.templateCodeInForce('D')).thenReturn(Optional.of(saved));

        assertThat(codes("09:00", "09:14")).containsExactly(saved);
        verify(references, never()).templateCodes();
    }

    @Test
    @DisplayName("a day not scheduled, or marked unavailable, has no code in force, and no code is read")
    void shouldReturnEmpty_whenDayHasNoTemplateForCodesInForce() {
        assertThat(codes("09:00", "09:14")).isEmpty();

        worksToday("D");
        when(scheduleDateDao.findByProviderNoAndDate(SELF, ScheduleWallClock.date(TODAY)))
                .thenReturn(day('0', "FAKE Day"));

        assertThat(codes("09:00", "09:14")).isEmpty();
        verify(references, never()).templateCodeInForce(org.mockito.ArgumentMatchers.anyChar());
    }

    @Test
    @DisplayName("a working day is at the site the schedule was set up for, and a day not worked at none")
    void shouldReadTheSite_ofAWorkingDayOnly() {
        ScheduleDate worked = day('1', "FAKE Day");
        worked.setReason(" FAKE Annex ");
        ScheduleDate away = day('0', "FAKE Day");
        away.setReason("FAKE Annex");
        ScheduleDate plain = day('1', "FAKE Day");
        plain.setReason(" ");
        when(scheduleDateDao.findByProviderNoAndDate(SELF, ScheduleWallClock.date(TODAY))).thenReturn(worked);
        when(scheduleDateDao.findByProviderNoAndDate(SELF, ScheduleWallClock.date(TODAY.plusDays(1)))).thenReturn(away);
        when(scheduleDateDao.findByProviderNoAndDate(SELF, ScheduleWallClock.date(TODAY.plusDays(2)))).thenReturn(plain);

        assertThat(composer.siteInForce(SELF, TODAY)).isEqualTo("FAKE Annex");
        assertThat(composer.siteInForce(SELF, TODAY.plusDays(1))).isNull();
        assertThat(composer.siteInForce(SELF, TODAY.plusDays(2))).isNull();
        assertThat(composer.siteInForce(SELF, TODAY.plusDays(3))).isNull();
    }

    @Test
    @DisplayName("the code a move checks is the code the strip draws at every minute, for an uneven slice length")
    void shouldAgreeWithStrip_forEveryMinute() {
        String timecode = "1BD_1D1";
        worksToday(timecode);
        List<TemplateEventDto> strip = composer.events(Map.of(new Column(SELF, TODAY), timecode), TODAY);

        for (int minute = 0; minute < 24 * 60; minute++) {
            LocalTime time = LocalTime.of(minute / 60, minute % 60);
            String at = ScheduleWallClock.iso(TODAY.atTime(time));
            List<String> drawn = strip.stream()
                    .filter(event -> event.start().compareTo(at) <= 0 && event.end().compareTo(at) > 0)
                    .map(TemplateEventDto::code).toList();
            List<String> checked = codes(time.toString(), time.toString()).stream()
                    .map(code -> String.valueOf(code.code())).toList();
            assertThat(checked).as("minute %s", time).isEqualTo(drawn);
        }
    }

    @Test
    @DisplayName("without the receptionist view the slot is the provider's own length")
    void shouldUseEveryMin_whenNotReceptionistAltView() {
        assertThat(composer.slotMinutes(settings().everyMin(10).build(),
                Map.of(new Column(SELF, TODAY), "1".repeat(48)), 1)).isEqualTo(10);
    }

    @Test
    @DisplayName("a timecode longer than the day is checked as it is drawn: a slice of no minute has no rule")
    void shouldLeaveOutUndrawnSlices_forTimecodeLongerThanTheDay() {
        worksToday("D1".repeat(1440));

        assertThat(codes("09:00", "09:01")).containsExactly(VISIT);
        assertThat(composer.events(Map.of(new Column(SELF, TODAY), "D1".repeat(1440)), TODAY))
                .extracting(TemplateEventDto::code).containsOnly("1");
    }

    @Test
    @DisplayName("under the receptionist view the slot is the finest template period, 15 for a column without one")
    void shouldUseFinestTemplatePeriod_whenReceptionistAltView() {
        ScheduleWorkspaceSettings alt = settings().everyMin(10).receptionistAltView().build();
        Map<Column, String> half = Map.of(new Column(SELF, TODAY), "1".repeat(48));
        Map<Column, String> mixed = Map.of(new Column(SELF, TODAY), "1".repeat(48),
                new Column(OTHER, TODAY), "1".repeat(288));

        assertThat(composer.slotMinutes(alt, half, 1)).isEqualTo(30);
        assertThat(composer.slotMinutes(alt, half, 2)).isEqualTo(15);
        assertThat(composer.slotMinutes(alt, Map.of(), 1)).isEqualTo(15);
        assertThat(composer.slotMinutes(alt, mixed, 2)).isEqualTo(5);
        assertThat(composer.slotMinutes(alt, Map.of(new Column(SELF, TODAY), "1".repeat(2880)), 1)).isEqualTo(1);
    }

    @Test
    @DisplayName("each column keeps its own template's period under the receptionist view, and the caller's length otherwise")
    void shouldKeepColumnPeriod_whenReceptionistAltView() {
        ScheduleWorkspaceSettings alt = settings().everyMin(20).receptionistAltView().build();

        assertThat(composer.columnSlotMinutes(alt, "1".repeat(144))).isEqualTo(10);
        assertThat(composer.columnSlotMinutes(alt, "1".repeat(96))).isEqualTo(15);
        assertThat(composer.columnSlotMinutes(alt, null)).isEqualTo(15);
        assertThat(composer.columnSlotMinutes(alt, "")).isEqualTo(15);
        assertThat(composer.columnSlotMinutes(alt, "1".repeat(2880))).isEqualTo(1);
        assertThat(composer.columnSlotMinutes(settings().everyMin(20).build(), "1".repeat(144))).isEqualTo(20);
    }

    @Test
    @DisplayName("a template on another date checks booking windows against that date")
    void shouldCompareAgainstColumnDate_forAllowDay() {
        LocalDate yesterday = TODAY.minusDays(1);

        List<TemplateEventDto> events = composer.events(Map.of(new Column(SELF, yesterday), "D"), TODAY);

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.allowDay()).isFalse();
            assertThat(event.allowWeek()).isTrue();
        });
    }
}
