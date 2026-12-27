/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

/**
 * Completed gestational week calculation on the clinic calendar for the legacy Rh Immune Globulin JSP pages.
 *
 * @since 2026-12-25
 */
public final class LegacyPregnancyWeeks {

    private LegacyPregnancyWeeks() {}

    /**
     * Computes completed gestational weeks from an ISO date and an ISO expected date of delivery.
     *
     * @param day String event date in {@code yyyy-MM-dd} format
     * @param due String expected date of delivery in {@code yyyy-MM-dd} format
     * @return String completed weeks, empty string when either date is blank, or {@code "Unknown"} when unparseable/before LMP
     */
    public static String weeks(String day, String due) {
        if (day == null || due == null || day.isBlank() || due.isBlank()) return "";
        try {
            var start = LocalDate.parse(due).minusWeeks(40);
            long days = ChronoUnit.DAYS.between(start, LocalDate.parse(day));
            return days < 0 ? "Unknown" : Long.toString(days / 7);
        } catch (DateTimeParseException _) {
            // Preserve noncanonical imported dates and withhold the derived result.
            return "Unknown";
        }
    }
}
