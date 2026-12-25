/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;

/**
 * Page-scoped civil age display for the legacy Rourke 2017 and 2020 JSPs.
 *
 * @since 2026-12-25
 */
public final class LegacyRourkeAge {
    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final LocalDate today;

    public LegacyRourkeAge() {
        this(LocalDate.now(ZoneId.systemDefault()));
    }

    LegacyRourkeAge(LocalDate today) {
        this.today = today;
    }

    /**
     * Computes completed calendar days, weeks, months and years from a displayed birth date.
     * Missing or unusable imported dates return an empty map without fabricating an age.
     *
     * @param birthDate String birth date formatted as {@code d/M/uuuu}
     * @return Map of completed age units ({@code day}, {@code week}, {@code month}, {@code year}), or empty map
     */
    public Map<String, Long> completed(String birthDate) {
        if (birthDate == null || !birthDate.contains("/")) return Map.of();
        LocalDate birth;
        try {
            birth = LocalDate.parse(birthDate, INPUT);
        } catch (DateTimeParseException _) {
            return Map.of();
        }
        if (birth.getYear() < 1 || birth.isAfter(today)) return Map.of();
        long days = ChronoUnit.DAYS.between(birth, today);
        long months = ChronoUnit.MONTHS.between(YearMonth.from(birth), YearMonth.from(today));
        if (birth.plusMonths(months).isAfter(today)) {
            months--;
        }
        return Map.of("day", days, "week", days / 7, "month", months, "year", months / 12);
    }
}
