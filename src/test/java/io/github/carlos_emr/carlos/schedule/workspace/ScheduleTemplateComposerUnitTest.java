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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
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
    private ScheduleReferenceLoader references;
    private ScheduleTemplateComposer composer;

    @BeforeEach
    void setUp() {
        scheduleDateDao = mock(ScheduleDateDao.class);
        references = mock(ScheduleReferenceLoader.class);
        when(references.templateCodes()).thenReturn(Map.of('1', VISIT, 'B', BREAK, 'D', SAME_DAY));
        composer = new ScheduleTemplateComposer(scheduleDateDao, references);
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

    private void stubTimecodes(String providerNo, String... timecodes) {
        List<Object[]> rows = new java.util.ArrayList<>();
        for (String timecode : timecodes) {
            ScheduleTemplate template = new ScheduleTemplate();
            template.setTimecode(timecode);
            rows.add(new Object[]{template});
        }
        when(scheduleDateDao.search_appttimecode(any(Date.class), eq(providerNo))).thenReturn(rows);
    }

    @Test
    @DisplayName("the template of a provider's day is the last row the query returns")
    void shouldUseLastRow_forTimecode() {
        stubTimecodes(SELF, "1111", "BBBB");

        Map<Column, String> timecodes = composer.timecodes(List.of(SELF), List.of(TODAY));

        assertThat(timecodes).containsExactly(Map.entry(new Column(SELF, TODAY), "BBBB"));
    }

    @Test
    @DisplayName("a day without rows, or with an empty timecode, has no template")
    void shouldLeaveOut_daysWithoutTimecode() {
        when(scheduleDateDao.search_appttimecode(any(Date.class), eq(SELF))).thenReturn(null);
        stubTimecodes(OTHER, "");

        assertThat(composer.timecodes(List.of(SELF, OTHER), List.of(TODAY, TODAY.plusDays(1)))).isEmpty();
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
    void shouldReadSlice_forCodeAt() {
        stubTimecodes(SELF, quarterHours(36, 37, 'D'));

        assertThat(composer.codeAt(SELF, TODAY, LocalTime.of(9, 0))).contains(SAME_DAY);
        assertThat(composer.codeAt(SELF, TODAY, LocalTime.of(9, 14))).contains(SAME_DAY);
        assertThat(composer.codeAt(SELF, TODAY, LocalTime.of(9, 15))).isEmpty();
        assertThat(composer.codeAt(SELF, TODAY, LocalTime.of(8, 59))).isEmpty();
    }

    @Test
    @DisplayName("the rule a move is stored under reads the same slice, with the code's definition read past the cache")
    void shouldReadSameSliceFromDatabase_forCodeInForceAt() {
        stubTimecodes(SELF, quarterHours(36, 37, 'D'));
        // Saved since the cache was filled: the same letter now asks before booking.
        TemplateCode saved = new TemplateCode('D', "FAKE Same day", 10, "#ffcc00", "Yes");
        when(references.templateCodeInForce('D')).thenReturn(Optional.of(saved));

        assertThat(composer.codeInForceAt(SELF, TODAY, LocalTime.of(9, 0))).contains(saved);
        assertThat(composer.codeInForceAt(SELF, TODAY, LocalTime.of(9, 14))).contains(saved);
        assertThat(composer.codeInForceAt(SELF, TODAY, LocalTime.of(9, 15))).isEmpty();
        verify(references, never()).templateCodes();
    }

    @Test
    @DisplayName("a day without a template has no code in force, and no code is read")
    void shouldReturnEmpty_whenDayHasNoTemplateForCodeInForceAt() {
        when(scheduleDateDao.search_appttimecode(any(Date.class), eq(SELF))).thenReturn(List.of());

        assertThat(composer.codeInForceAt(SELF, TODAY, LocalTime.of(9, 0))).isEmpty();
        verify(references, never()).templateCodeInForce(org.mockito.ArgumentMatchers.anyChar());
    }

    @Test
    @DisplayName("a day without a template has no code at any minute")
    void shouldReturnEmpty_whenDayHasNoTemplate() {
        when(scheduleDateDao.search_appttimecode(any(Date.class), eq(SELF))).thenReturn(List.of());

        assertThat(composer.codeAt(SELF, TODAY, LocalTime.of(9, 0))).isEmpty();
    }

    @Test
    @DisplayName("the code a move checks is the code the strip draws at every minute, for an uneven slice length")
    void shouldAgreeWithStrip_forEveryMinute() {
        String timecode = "1BD_1D1";
        stubTimecodes(SELF, timecode);
        List<TemplateEventDto> strip = composer.events(Map.of(new Column(SELF, TODAY), timecode), TODAY);

        for (int minute = 0; minute < 24 * 60; minute++) {
            LocalTime time = LocalTime.of(minute / 60, minute % 60);
            String at = ScheduleWallClock.iso(TODAY.atTime(time));
            String drawn = strip.stream()
                    .filter(event -> event.start().compareTo(at) <= 0 && event.end().compareTo(at) > 0)
                    .map(TemplateEventDto::code).findFirst().orElse(null);
            String checked = composer.codeAt(SELF, TODAY, time).map(code -> String.valueOf(code.code())).orElse(null);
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
