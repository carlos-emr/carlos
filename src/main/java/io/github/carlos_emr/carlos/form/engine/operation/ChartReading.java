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

import io.github.carlos_emr.carlos.commn.model.Measurement;
import java.time.LocalDate;
import java.util.Date;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A measurement with what laboratories say about it.
 *
 * @param unit that the laboratory named, or null
 * @param status null when no laboratory gave one
 * @param objection why the value must not be used, as part of a sentence, or null when nothing speaks against it
 * @param remark what the clinician has to know beside the reading, in whole sentences, or null
 */
record ChartReading(Measurement measurement, String unit, ResultStatus status, String objection, String remark) {
    static ChartReading of(Measurement measurement, String unit, ResultStatus status, ResultVersions.Objection other) {
        var reason = other == null ? null : other.reason();
        var objection = status != null && status.isWithdrawn() ? status.withdrawal() : reason;
        return new ChartReading(measurement, unit, status, objection, objection == null ? own(status) : "This result is not offered, because " + objection + '.');
    }

    private static String own(ResultStatus status) {
        if (status == null) return null;
        if (status.isCorrected()) return "This is a corrected result.";
        if (status.words() == null) return null;
        return status.isUnfinished() ? "This laboratory result is not final (" + status.quoted() + ")." : "The laboratory gave this result the status " + status.quoted() + '.';
    }

    /** When the measurement was taken, or null when that is not recorded. The database driver reads a zero date as a day of the year 1. */
    static Date observed(Measurement measurement) {
        var day = Row.day(measurement.getDateObserved());
        return day == null || day.getYear() <= 1 ? null : measurement.getDateObserved();
    }

    /** Value and unit as they were filed, or null. The measuring instruction tells the unit where there is one. */
    String reading() {
        var value = Row.blankToNull(measurement.getDataField());
        var instruction = Row.blankToNull(measurement.getMeasuringInstruction());
        return value == null ? null : Stream.of(value, instruction == null ? unit : instruction).filter(Objects::nonNull).collect(Collectors.joining(" "));
    }

    LocalDate day() {
        return Row.day(observed(measurement));
    }

    boolean isWithdrawn() {
        return status != null && status.isWithdrawn();
    }

    ChartReading remarking(String more) {
        return new ChartReading(measurement, unit, status, objection, remark == null ? more : remark + ' ' + more);
    }

    /** For a list of what is not offered. The number of a withdrawn result is not repeated: it can be the one of another patient. */
    String leftOut() {
        return (isWithdrawn() ? "a result" : reading()) + (day() == null ? "" : " of " + day()) + " (" + objection + ')';
    }

    @Override
    public String toString() {
        return "ChartReading[" + measurement.getId() + "]";
    }
}
