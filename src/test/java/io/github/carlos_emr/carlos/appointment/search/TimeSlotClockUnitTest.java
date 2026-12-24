/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.search;

import java.time.ZonedDateTime;
import java.util.GregorianCalendar;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("appointment")
class TimeSlotClockUnitTest {
    @ParameterizedTest
    @CsvSource({
            "2026-03-08T01:30-05:00[America/Toronto], 30, 30",
            "2026-03-08T01:30-05:00[America/Toronto], 31, 91",
            "2026-11-01T00:30-04:00[America/Toronto], 90, 90",
            "2026-11-01T00:30-04:00[America/Toronto], 120, 60",
            "2026-11-01T01:15-05:00[America/Toronto], 15, 15",
            "2026-10-04T01:45+10:30[Australia/Lord_Howe], 16, 46",
            "2026-08-01T23:45-04:00[America/Toronto], 30, 30"
    })
    void shouldCountThroughTheLastOccupiedLocalMinute(String start, int elapsed, int expected) {
        var calendar = GregorianCalendar.from(ZonedDateTime.parse(start));
        var slot = new TimeSlot("200", "Test", calendar);
        assertThat(slot.occupiedClockMinutes(elapsed)).isEqualTo(expected);
    }
}
