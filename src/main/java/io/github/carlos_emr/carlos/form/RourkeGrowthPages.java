/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.OptionalInt;

/**
 * Calendar boundaries shared by the two-page Rourke growth plots.
 *
 * @since 2026-12-24
 */
final class RourkeGrowthPages {
    private final ZoneId clinic;
    private final LocalDate birth;
    private final LocalDate secondBirthday;
    private final LocalDate nineteenthBirthday;

    RourkeGrowthPages(Date birthDate, ZoneId clinic) {
        this.clinic = clinic;
        birth = localDate(birthDate);
        secondBirthday = birth.plusYears(2);
        nineteenthBirthday = birth.plusYears(19);
    }

    /**
     * Returns the growth chart page for the given observation date: page {@code 0} through the
     * second birthday inclusive, page {@code 1} through the nineteenth birthday inclusive, or empty
     * outside that range.
     *
     * @param observation Date measurement observation or creation date
     * @return OptionalInt page index ({@code 0} or {@code 1}), or empty if out of range
     */
    OptionalInt page(Date observation) {
        var day = localDate(observation);
        if (day.isBefore(birth) || day.isAfter(nineteenthBirthday)) return OptionalInt.empty();
        return OptionalInt.of(day.isAfter(secondBirthday) ? 1 : 0);
    }

    private LocalDate localDate(Date date) {
        if (date == null) throw new IllegalStateException("Missing growth chart date");
        // A JDBC DATE is already a civil day and has no instant to convert.
        return date instanceof java.sql.Date day ? day.toLocalDate() : date.toInstant().atZone(clinic).toLocalDate();
    }
}
