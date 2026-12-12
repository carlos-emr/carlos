/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * Lossless binding for new UTC DATETIME(6) columns only. Use a direct JDBC
 * LocalDateTime binding, with SQL NULL handled separately by the caller.
 * Existing local clocks and TIMESTAMP columns have different contracts.
 */
public final class UtcDateTime {
    private static final Instant FIRST = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant END = Instant.parse("+10000-01-01T00:00:00Z");

    private UtcDateTime() { }

    /**
     * Check the UTC value after applying the source offset, including date rollover.
     * @param instant resolved event to check
     * @return true for whole microseconds in UTC years 1000 through 9999
     * @throws NullPointerException for a missing event
     */
    public static boolean canStore(Instant instant) {
        Objects.requireNonNull(instant);
        return !instant.isBefore(FIRST) && instant.isBefore(END) && instant.getNano() % 1_000 == 0;
    }

    /**
     * Convert an instant to the clock stored in a UTC column.
     * @param instant resolved event, with SQL nulls handled by the caller
     * @return UTC wall clock for a direct DATETIME(6) binding
     * @throws IllegalArgumentException if precision or range would be lost
     * @throws NullPointerException for a missing event
     */
    public static LocalDateTime encode(Instant instant) {
        if (!canStore(instant)) {
            throw new IllegalArgumentException("Instant cannot be stored exactly in UTC DATETIME(6)");
        }
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /**
     * Interpret the stored clock in UTC without consulting the JVM default.
     * @param utc clock read directly from a UTC DATETIME(6) column
     * @return the stored instant, independent of the host time zone
     * @throws IllegalArgumentException if outside DATETIME(6) range or scale
     * @throws NullPointerException for a missing clock
     */
    public static Instant decode(LocalDateTime utc) {
        Instant instant = utc.toInstant(ZoneOffset.UTC);
        if (!canStore(instant)) {
            throw new IllegalArgumentException("Invalid UTC DATETIME(6) value");
        }
        return instant;
    }
}
