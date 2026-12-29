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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * What the chart keeps beside measurements, most of it from the filing of laboratory reports.
 *
 * @param byReading the texts by the identifier of the measurement and their name. A name with an empty text is among them
 */
record ReadingDetails(Map<Integer, Map<String, String>> byReading) {
    /** Number of the report. */
    static final String REPORT = "lab_no";
    static final String UNIT = "unit";
    /** The code of the laboratory, for which the clinic has a type. */
    static final String CODE = "identifier";
    private static final String TIME = "datetime";
    private static final DateTimeFormatter LOCAL_DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final List<DateTimeFormatter> LOCAL_TIME_FORMATS = List.of(
            new DateTimeFormatterBuilder().append(LOCAL_DATE_FORMAT).appendLiteral(' ').appendPattern("HH:mm:ss")
                    .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
            new DateTimeFormatterBuilder().append(LOCAL_DATE_FORMAT).appendLiteral(' ').appendPattern("HH:mm")
                    .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
            new DateTimeFormatterBuilder().append(LOCAL_DATE_FORMAT).appendLiteral(' ').appendPattern("HH")
                    .parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
                    .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
                    .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT));

    /** One read for all of them, however many there are. */
    static ReadingDetails of(MeasurementsExtDao details, Collection<Measurement> readings) {
        return new ReadingDetails(readings.isEmpty() ? Map.of() : details.getMeasurementsExtListByMeasurementIdList(readings.stream().map(Measurement::getId).toList()).stream()
                .collect(Collectors.groupingBy(MeasurementsExt::getMeasurementId, Collectors.toMap(MeasurementsExt::getKeyVal, one -> Objects.toString(one.getVal(), "").strip(), (first, _) -> first))));
    }

    /** Null when there is none. */
    String text(Measurement reading, String name) {
        return Row.blankToNull(all(reading).get(name));
    }

    private Map<String, String> all(Measurement reading) {
        return byReading.getOrDefault(reading.getId(), Map.of());
    }

    /** Whether it was filed from the report of a laboratory. */
    boolean isReported(Measurement reading) {
        return text(reading, REPORT) != null;
    }

    /**
     * When the measurement was taken, or null when that is not recorded. A result without a readable time is filed under the moment at
     * which its report arrived, and only the text of the report tells. The database driver reads a zero date as a day of the year 1.
     */
    Date observed(Measurement reading) {
        var details = all(reading);
        if (isReported(reading) && details.containsKey(TIME)) return ObservationTime.parse(details.get(TIME));
        var day = Row.day(reading.getDateObserved());
        return day == null || day.getYear() <= 1 ? null : reading.getDateObserved();
    }

    /**
     * Wall-clock observation time without converting through the JVM timezone via {@code SimpleDateFormat}.
     *
     * @param reading Measurement the measurement record
     * @return LocalDateTime wall-clock observation time, or null when absent, unparseable, or a zero date
     */
    LocalDateTime observedLocal(Measurement reading) {
        var details = all(reading);
        if (isReported(reading) && details.containsKey(TIME)) {
            return parseObservationLocal(details.get(TIME));
        }
        Date stored = reading.getDateObserved();
        if (stored == null) return null;
        LocalDateTime local = switch (stored) {
            case Timestamp timestamp -> timestamp.toLocalDateTime();
            case java.sql.Date date -> date.toLocalDate().atStartOfDay();
            default -> LocalDateTime.ofInstant(stored.toInstant(), ZoneId.systemDefault());
        };
        return local.getYear() <= 1 ? null : local;
    }

    private static LocalDateTime parseObservationLocal(String observationDate) {
        if (observationDate == null) return null;
        String trimmed = observationDate.trim();
        if (trimmed.isEmpty()) return null;
        for (DateTimeFormatter format : LOCAL_TIME_FORMATS) {
            try {
                return LocalDateTime.parse(trimmed, format);
            } catch (DateTimeParseException _) {
                // Try the next supported observation-time layout.
            }
        }
        try {
            return LocalDate.parse(trimmed, LOCAL_DATE_FORMAT).atStartOfDay();
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    @Override
    public String toString() {
        return "ReadingDetails[" + byReading.size() + "]";
    }
}
