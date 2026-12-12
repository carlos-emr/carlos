/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class UtcDateTimeUnitTest {
    @Test
    void shouldBindVerbatimUtc_withoutApplyingAnySessionOrHostZone() {
        for (String utc : List.of("1000-01-01T00:00:00", "1582-10-10T15:30:00", "1969-12-31T23:59:59.999999",
                "1970-01-01T00:00:00", "2025-03-09T02:30:00", "2106-02-07T06:28:16", "9999-12-31T23:59:59.999999")) {
            Instant instant = Instant.parse(utc + "Z");
            LocalDateTime columns = LocalDateTime.parse(utc);
            assertEquals(columns, UtcDateTime.encode(instant));
            assertEquals(instant, UtcDateTime.decode(columns));
        }
    }

    @Test
    void shouldRefuseLossyOrInvalidValues_withoutRounding() {
        for (Instant invalid : List.of(Instant.MIN, Instant.MAX, Instant.ofEpochSecond(-1, 999_999_999))) {
            assertFalse(UtcDateTime.canStore(invalid));
            assertThrows(IllegalArgumentException.class, () -> UtcDateTime.encode(invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> UtcDateTime.decode(LocalDateTime.MIN));
        assertThrows(IllegalArgumentException.class, () -> UtcDateTime.decode(LocalDateTime.MAX));
        var subMicrosecond = LocalDateTime.of(2025, Month.JANUARY, 1, 0, 0, 0, 1);
        assertThrows(IllegalArgumentException.class, () -> UtcDateTime.decode(subMicrosecond));
        assertThrows(NullPointerException.class, () -> UtcDateTime.encode(null));
        assertThrows(NullPointerException.class, () -> UtcDateTime.decode(null));
    }
}
