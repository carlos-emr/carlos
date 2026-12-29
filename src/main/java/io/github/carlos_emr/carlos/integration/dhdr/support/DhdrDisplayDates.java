/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The one date format of every DHDR view and of the printout (DHDR03.06): {@code yyyy-MM-dd},
 * with the time of day where the source has one.
 *
 * @since 2026-12-08
 */
public final class DhdrDisplayDates {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT);

    private DhdrDisplayDates() {
    }

    /**
     * @param date LocalDate a day, or {@code null}
     * @return String the day as {@code yyyy-MM-dd}, or an empty string
     */
    public static String date(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    /**
     * @param moment Instant a moment, or {@code null}
     * @param zone   ZoneId the clinic's time zone
     * @return String the moment at the clinic as {@code yyyy-MM-dd HH:mm}, or an empty string
     */
    public static String dateTime(Instant moment, ZoneId zone) {
        return moment == null ? "" : DATE_TIME.format(moment.atZone(zone));
    }

    /**
     * @param birthDate LocalDate a date of birth, or {@code null}
     * @param today     LocalDate today's date at the clinic
     * @return Integer the age in whole years, or {@code null} when the birth date is missing or in the future
     */
    public static Integer ageInYears(LocalDate birthDate, LocalDate today) {
        if (birthDate == null || today == null || birthDate.isAfter(today)) {
            return null;
        }
        return Period.between(birthDate, today).getYears();
    }
}
