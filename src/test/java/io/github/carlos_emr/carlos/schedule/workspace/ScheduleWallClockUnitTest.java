/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The appointment table stores an inclusive last minute and the calendar draws an exclusive end
 * (#7452): a read adds one minute, a write takes it off, 23:59 is drawn as the next midnight, and a
 * row whose stored times cannot be drawn is marked invalid instead of being dropped.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWallClock")
class ScheduleWallClockUnitTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 21);

    @Test
    @DisplayName("a read turns the stored last minute into an exclusive end")
    void shouldAddOneMinute_whenReadingStoredEnd() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(9, 0), LocalTime.of(9, 14));

        assertThat(interval.start()).isEqualTo(DAY.atTime(9, 0));
        assertThat(interval.end()).isEqualTo(DAY.atTime(9, 15));
        assertThat(interval.valid()).isTrue();
    }

    @Test
    @DisplayName("a one-minute booking (start equals stored end) is valid and one minute long")
    void shouldDrawOneMinute_whenStartEqualsStoredEnd() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(9, 0), LocalTime.of(9, 0));

        assertThat(interval.end()).isEqualTo(DAY.atTime(9, 1));
        assertThat(interval.valid()).isTrue();
    }

    @Test
    @DisplayName("a booking ending at 23:59 ends at midnight, the start of the next day")
    void shouldEndAtNextMidnight_whenStoredEndIs2359() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(23, 30), LocalTime.of(23, 59));

        assertThat(interval.end()).isEqualTo(DAY.plusDays(1).atStartOfDay());
        assertThat(ScheduleWallClock.iso(interval.end())).isEqualTo("2026-12-22T00:00:00");
        assertThat(interval.valid()).isTrue();
    }

    @Test
    @DisplayName("a row whose end is before its start runs past midnight, as booking reads it")
    void shouldRunPastMidnight_whenEndBeforeStart() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(22, 0), LocalTime.of(9, 29));

        assertThat(interval.valid()).isTrue();
        assertThat(interval.start()).isEqualTo(DAY.atTime(22, 0));
        assertThat(interval.end()).isEqualTo(DAY.plusDays(1).atTime(9, 30));
        assertThat(interval.overnight()).isTrue();
    }

    @Test
    @DisplayName("the minutes a visit takes of the day it starts stop at midnight")
    void shouldStopAtMidnight_forTheMinutesOfADay() {
        ScheduleWallClock.Interval ordinary = ScheduleWallClock.read(DAY, LocalTime.of(9, 0), LocalTime.of(9, 14));
        ScheduleWallClock.Interval toMidnight = ScheduleWallClock.read(DAY, LocalTime.of(23, 30), LocalTime.of(23, 59));
        ScheduleWallClock.Interval night = ScheduleWallClock.read(DAY, LocalTime.of(22, 0), LocalTime.of(9, 29));
        ScheduleWallClock.Interval morning = ScheduleWallClock.occupied(DAY.plusDays(1), DAY, LocalTime.of(22, 0),
                LocalTime.of(9, 29)).orElseThrow();

        assertThat(List.of(ordinary.firstMinute(), ordinary.lastMinute())).containsExactly(540, 554);
        assertThat(List.of(toMidnight.firstMinute(), toMidnight.lastMinute())).containsExactly(1410, 1439);
        assertThat(List.of(night.firstMinute(), night.lastMinute())).containsExactly(1320, 1439);
        assertThat(List.of(morning.firstMinute(), morning.lastMinute())).containsExactly(0, 569);
        assertThat(ordinary.overnight()).isFalse();
        assertThat(toMidnight.overnight()).isFalse();
        assertThat(morning.overnight()).isFalse();
    }

    @Test
    @DisplayName("a row without a start is an invalid marker at midnight")
    void shouldMarkInvalidAtMidnight_whenStartMissing() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, null, LocalTime.of(9, 0));

        assertThat(interval.valid()).isFalse();
        assertThat(interval.start()).isEqualTo(DAY.atStartOfDay());
        assertThat(interval.end()).isEqualTo(DAY.atTime(0, 1));
    }

    @Test
    @DisplayName("a row without an end is an invalid marker at its start")
    void shouldMarkInvalid_whenEndMissing() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(14, 30), null);

        assertThat(interval.valid()).isFalse();
        assertThat(interval.start()).isEqualTo(DAY.atTime(14, 30));
        assertThat(interval.end()).isEqualTo(DAY.atTime(14, 31));
    }

    @Test
    @DisplayName("a row without a date cannot be drawn at all")
    void shouldRefuse_whenDateMissing() {
        assertThatThrownBy(() -> ScheduleWallClock.read(null, LocalTime.of(9, 0), LocalTime.of(9, 14)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a write takes the minute off the exclusive end again")
    void shouldSubtractOneMinute_whenWriting() {
        ScheduleWallClock.Stored stored = ScheduleWallClock.write(DAY.atTime(9, 0), DAY.atTime(9, 15)).orElseThrow();

        assertThat(stored).isEqualTo(new ScheduleWallClock.Stored(DAY, LocalTime.of(9, 0), LocalTime.of(9, 14)));
    }

    @Test
    @DisplayName("an interval ending at the next midnight is stored ending at 23:59 on its own date")
    void shouldStore2359_whenEndIsNextMidnight() {
        ScheduleWallClock.Stored stored = ScheduleWallClock.write(DAY.atTime(23, 0), DAY.plusDays(1).atStartOfDay())
                .orElseThrow();

        assertThat(stored.date()).isEqualTo(DAY);
        assertThat(stored.end()).isEqualTo(LocalTime.of(23, 59));
    }

    @Test
    @DisplayName("an interval that crosses midnight cannot be stored in one appointment row")
    void shouldRefuseWrite_whenIntervalCrossesMidnight() {
        assertThat(ScheduleWallClock.write(DAY.atTime(23, 30), DAY.plusDays(1).atTime(0, 30))).isEmpty();
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0), DAY.plusDays(1).atTime(9, 0))).isEmpty();
    }

    @Test
    @DisplayName("an empty, reversed or missing interval is refused")
    void shouldRefuseWrite_whenIntervalEmptyOrMissing() {
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0), DAY.atTime(9, 0))).isEmpty();
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 15), DAY.atTime(9, 0))).isEmpty();
        assertThat(ScheduleWallClock.write(null, DAY.atTime(9, 0))).isEmpty();
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0), null)).isEmpty();
    }

    @Test
    @DisplayName("an interval shorter than a minute, or not on whole minutes, is refused")
    void shouldRefuseWrite_whenIntervalNotWholeMinutes() {
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0), DAY.atTime(9, 0, 30))).isEmpty();
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0, 30), DAY.atTime(9, 1, 30))).isEmpty();
        assertThat(ScheduleWallClock.write(DAY.atTime(9, 0), DAY.atTime(9, 15, 0, 1))).isEmpty();
    }

    @Test
    @DisplayName("a stored row read and written back gives the same columns")
    void shouldRoundTrip_betweenReadAndWrite() {
        ScheduleWallClock.Interval interval = ScheduleWallClock.read(DAY, LocalTime.of(16, 45), LocalTime.of(17, 29));

        assertThat(ScheduleWallClock.write(interval.start(), interval.end())).contains(
                new ScheduleWallClock.Stored(DAY, LocalTime.of(16, 45), LocalTime.of(17, 29)));
    }

    @Test
    @DisplayName("ISO times are offset-free with seconds")
    void shouldFormatIso_withoutOffset() {
        assertThat(ScheduleWallClock.iso(LocalDateTime.of(2026, 1, 5, 7, 5))).isEqualTo("2026-01-05T07:05:00");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"2026-12-21T09:05", "2026-12-21T09:05:00"})
    @DisplayName("an offset-free ISO time in whole minutes parses to that minute")
    void shouldParseToMinute_forOffsetFreeIso(String value) {
        assertThat(ScheduleWallClock.parse(value)).isEqualTo(DAY.atTime(9, 5));
    }

    @ParameterizedTest(name = "[{0}]")
    @NullSource
    @ValueSource(strings = {"", "2026-12-21", "2026-12-21T9:05", "2026-12-21T09:05Z", "2026-12-21T09:05:00Z",
            "2026-12-21T09:05:59", "2026-12-21T09:05:01",
            "2026-12-21T09:05:00.000", "2026-12-21T25:00", "2026-02-30T09:00", "2026-12-21 09:05", "FAKE-not-a-time"})
    @DisplayName("anything but an offset-free ISO date-time in whole minutes parses to null")
    void shouldReturnNull_forMalformedIso(String value) {
        assertThat(ScheduleWallClock.parse(value)).isNull();
    }

    @Test
    @DisplayName("column values convert to calendar dates and times to the minute")
    void shouldConvertColumns_toLocalValues() {
        assertThat(ScheduleWallClock.localDate(java.sql.Date.valueOf(DAY))).isEqualTo(DAY);
        assertThat(ScheduleWallClock.localDate(ScheduleWallClock.date(DAY))).isEqualTo(DAY);
        assertThat(ScheduleWallClock.localTime(java.sql.Time.valueOf("09:05:42"))).isEqualTo(LocalTime.of(9, 5));
        assertThat(ScheduleWallClock.localDate(null)).isNull();
        assertThat(ScheduleWallClock.localTime(null)).isNull();
    }

    @Test
    @DisplayName("an ordinary visit occupies its own date as it is drawn, and no other date")
    void shouldOccupyOwnDate_forOrdinaryVisit() {
        LocalTime start = LocalTime.of(9, 0);
        LocalTime end = LocalTime.of(9, 14);

        assertThat(ScheduleWallClock.occupied(DAY, DAY, start, end))
                .contains(new ScheduleWallClock.Interval(DAY.atTime(9, 0), DAY.atTime(9, 15), true));
        assertThat(ScheduleWallClock.occupied(DAY.plusDays(1), DAY, start, end)).isEmpty();
        assertThat(ScheduleWallClock.occupied(DAY.minusDays(1), DAY, start, end)).isEmpty();
    }

    @Test
    @DisplayName("a visit stored ending before it starts runs to midnight and through the next morning")
    void shouldOccupyBothDates_forOvernightVisit() {
        LocalTime start = LocalTime.of(22, 0);
        LocalTime end = LocalTime.of(0, 29);

        assertThat(ScheduleWallClock.occupied(DAY, DAY, start, end))
                .contains(new ScheduleWallClock.Interval(DAY.atTime(22, 0), DAY.plusDays(1).atStartOfDay(), true));
        assertThat(ScheduleWallClock.occupied(DAY.plusDays(1), DAY, start, end)).contains(
                new ScheduleWallClock.Interval(DAY.plusDays(1).atStartOfDay(), DAY.plusDays(1).atTime(0, 30), true));
        assertThat(ScheduleWallClock.occupied(DAY.plusDays(2), DAY, start, end)).isEmpty();
    }

    @Test
    @DisplayName("a row with a missing time occupies its whole date, as booking reads it; without a date, no day")
    void shouldOccupyWholeDate_whenTimesMissing() {
        ScheduleWallClock.Interval wholeDate =
                new ScheduleWallClock.Interval(DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), true);
        assertThat(ScheduleWallClock.occupied(DAY, DAY, null, LocalTime.of(9, 0))).contains(wholeDate);
        assertThat(ScheduleWallClock.occupied(DAY, DAY, LocalTime.of(9, 0), null)).contains(wholeDate);
        assertThat(ScheduleWallClock.occupied(DAY, DAY, null, null)).contains(wholeDate);
        assertThat(ScheduleWallClock.occupied(DAY.plusDays(1), DAY, LocalTime.of(9, 0), null)).isEmpty();
        assertThat(ScheduleWallClock.occupied(DAY, null, LocalTime.of(9, 0), LocalTime.of(9, 14))).isEmpty();
        assertThat(ScheduleWallClock.occupied(null, DAY, LocalTime.of(9, 0), LocalTime.of(9, 14))).isEmpty();
    }

    @Test
    @DisplayName("a stored time column reads back as the minute that was written")
    void shouldRoundTripTimeColumn_toSameMinute() {
        Date stored = ScheduleWallClock.time(LocalTime.of(23, 59, 40));

        assertThat(ScheduleWallClock.localTime(stored)).isEqualTo(LocalTime.of(23, 59));
        assertThat(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(stored)).isEqualTo("23:59:00");
    }
}
