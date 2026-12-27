/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import java.text.SimpleDateFormat;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * Reads the date and time a result was observed from either OLIS transport: FHIR sends ISO 8601
 * ({@code 2025-03-04T10:20:00-05:00}), and HL7 messages arrive in the handler layout that
 * {@link ObservationTime} reads.
 *
 * @since 2026-12-24
 */
public final class OlisObservationTime {

    private OlisObservationTime() {
    }

    /**
     * Reads one source time. A time with an offset is that exact instant; one without is local time.
     * A month or a year alone becomes its first day, as it does in the report's own list date.
     *
     * @param source String the time as the report states it (nullable)
     * @return Date the time to the second, or {@code null} when it cannot be read
     */
    static Date read(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        String text = source.trim();
        try {
            if (text.indexOf('T') > 0) {
                var stated = DateTimeFormatter.ISO_DATE_TIME.parseBest(text, OffsetDateTime::from, LocalDateTime::from);
                var instant = stated instanceof OffsetDateTime exact ? exact.toInstant()
                        : LocalDateTime.from(stated).atZone(ZoneId.systemDefault()).toInstant();
                return Date.from(instant.truncatedTo(ChronoUnit.SECONDS));
            }
            if (text.length() == 7) {
                return startOf(YearMonth.parse(text).atDay(1));
            }
            if (text.length() == 4) {
                return startOf(Year.parse(text).atDay(1));
            }
        } catch (DateTimeException | IllegalArgumentException unreadable) {
            return null;
        }
        return ObservationTime.parse(text);
    }

    /**
     * The text stored beside a measurement, and shown in the search results and on the print. Its readers
     * (the chart's lab values and the CDS export) know the handler layout only, so an ISO time is written
     * in that layout, on the clinic's clock, and anything else, a partial date included, stays as the
     * report states it.
     *
     * @param source String the time as the report states it
     * @return String the time in the handler layout, or the source text
     */
    public static String storedText(String source) {
        if (source == null) {
            return "";
        }
        Date read = source.indexOf('T') > 0 ? read(source) : null;
        return read == null ? source.trim() : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(read);
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
