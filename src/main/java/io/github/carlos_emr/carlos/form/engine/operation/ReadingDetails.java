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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import java.util.Collection;
import java.util.Date;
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

    @Override
    public String toString() {
        return "ReadingDetails[" + byReading.size() + "]";
    }
}
