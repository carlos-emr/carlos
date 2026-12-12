/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ScheduledTimeUnitTest {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final ZoneOffset EDT = ZoneOffset.ofHours(-4);
    private static final ZoneOffset EST = ZoneOffset.ofHours(-5);

    @Test
    void shouldKeepTheWallClock_whenRepeatedAcrossAnOffsetChange() {
        LocalDate date = LocalDate.of(2025, Month.MARCH, 8);
        LocalTime time = LocalTime.of(9, 30);
        var before = new ScheduledTime(date, time, TORONTO);
        var after = new ScheduledTime(date.plusDays(1), time, TORONTO);
        assertEquals(Instant.parse("2025-03-08T14:30:00Z"), before.resolve().toInstant());
        assertEquals(Instant.parse("2025-03-09T13:30:00Z"), after.resolve().toInstant());
        assertEquals(after.resolve(), after.resolve(EDT));
        assertThrows(DateTimeException.class, () -> after.resolve(EST));
    }

    @Test
    void shouldRetainTheClockAndRefuseAnInstant_inAGap() {
        LocalDate day = LocalDate.of(2025, Month.MARCH, 9);
        LocalTime clock = LocalTime.of(2, 30);
        var gap = new ScheduledTime(day, clock, TORONTO);
        assertTrue(gap.validOffsets().isEmpty());
        var error = assertThrows(DateTimeException.class, gap::resolve);
        assertEquals("Scheduled time falls in a gap", error.getMessage());
        assertThrows(DateTimeException.class, () -> gap.resolve(EDT));
        assertThrows(DateTimeException.class, () -> gap.resolve(EST));
        assertEquals(day, gap.localDate());
        assertEquals(clock, gap.localTime());
        assertEquals(TORONTO, gap.bookingZone());
        assertEquals("ScheduledTime[protected]", gap.toString());
    }

    @Test
    void shouldRequireAnExplicitValidChoice_duringAnOverlap() {
        var booking = new ScheduledTime(LocalDate.of(2025, Month.NOVEMBER, 2), LocalTime.of(1, 30), TORONTO);
        var choices = booking.validOffsets();
        assertEquals(List.of(EDT, EST), choices);
        assertThrows(UnsupportedOperationException.class, choices::clear);
        assertThrows(DateTimeException.class, booking::resolve);
        assertThrows(DateTimeException.class, () -> booking.resolve(ZoneOffset.UTC));
        assertEquals(Instant.parse("2025-11-02T05:30:00Z"), booking.resolve(EDT).toInstant());
        assertEquals(Instant.parse("2025-11-02T06:30:00Z"), booking.resolve(EST).toInstant());
        assertEquals(TORONTO, booking.resolve(EST).getZone());
    }

    @Test
    void shouldRequireANamedZone_evenWhenItsCurrentOffsetIsFixed() {
        LocalDate date = LocalDate.of(2025, Month.JULY, 1);
        assertThrows(IllegalArgumentException.class, () -> new ScheduledTime(date, LocalTime.NOON, EDT));
        var regina = new ScheduledTime(date, LocalTime.NOON, ZoneId.of("America/Regina"));
        assertEquals(Instant.parse("2025-07-01T18:00:00Z"), regina.resolve().toInstant());
    }
}
