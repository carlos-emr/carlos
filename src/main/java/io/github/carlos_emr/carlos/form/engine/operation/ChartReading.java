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

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import io.github.carlos_emr.carlos.form.engine.operation.ResultVersions.Objection;
import java.time.LocalDate;
import java.util.Date;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A measurement with what laboratories say about it.
 *
 * @param observed when it was taken, or null when that is not recorded
 * @param unit that the laboratory named, or null
 * @param status null when no laboratory gave one
 * @param objection why the value must not be used, or null when nothing speaks against it
 * @param remark what the clinician has to know beside the reading, in whole sentences, or null
 */
record ChartReading(Measurement measurement, Date observed, String unit, ResultStatus status, Objection objection, Remark remark) {
    /** @param other what another result says against this one, or null */
    static ChartReading of(Measurement measurement, ReadingDetails details, Objection other) {
        var stored = details.text(measurement, ResultStatus.KEY);
        var status = stored == null ? null : ResultStatus.of(stored);
        var observed = details.observed(measurement);
        var objection = other;
        if (status != null && status.isWithdrawn()) {
            objection = new Objection(Objection.WITHDRAWN, status.withdrawal());
        } else if (observed == null && details.isReported(measurement)) {
            var arrived = Row.day(measurement.getCreateDate());
            objection = new Objection(Objection.DATE, arrived == null ? Remark.of("result.noTimeUndated") : Remark.of("result.noTime", arrived));
        }
        return new ChartReading(measurement, observed, details.text(measurement, ReadingDetails.UNIT), status, objection, objection == null ? own(status) : notOffered(objection.reason()));
    }

    static Remark notOffered(Remark reason) {
        return Remark.of("result.notOffered", reason);
    }

    /** Two whole sentences. Each of them can be missing. */
    static Remark both(Remark first, Remark second) {
        if (first == null || second == null) return first == null ? second : first;
        return Remark.of("result.both", first, second);
    }

    private static Remark own(ResultStatus status) {
        if (status == null) return null;
        if (status.isCorrected()) return Remark.of("result.isCorrected");
        if (status.words() == null) return null;
        return status.isUnfinished() ? Remark.of("result.notFinal", status.quoted()) : Remark.of("result.hasStatus", status.quoted());
    }

    /**
     * Value and unit as they were filed, or null. A laboratory names its unit. For other readings the measuring instruction tells it, and
     * the filing of a report writes the one of the clinic, whatever the laboratory sent.
     */
    String reading() {
        var value = Row.blankToNull(measurement.getDataField());
        return value == null ? null : Stream.of(value, unit == null ? Row.blankToNull(measurement.getMeasuringInstruction()) : unit).filter(Objects::nonNull).collect(Collectors.joining(" "));
    }

    LocalDate day() {
        return Row.day(observed);
    }

    boolean isWithdrawn() {
        return status != null && status.isWithdrawn();
    }

    boolean isUnfinished() {
        return status != null && status.isUnfinished();
    }

    /** Two of an unknown time are not of the same one. */
    boolean hasTimeOf(ChartReading other) {
        return this == other || observed != null && other.observed != null && observed.getTime() == other.observed.getTime();
    }

    /** Whether the clinician has to hear of it beside {@code shown}. The usual way from a preliminary result to the final one is no news. */
    boolean isMissedBeside(ChartReading shown, boolean isNewer) {
        if (objection == null || Objection.UNFINISHED.equals(objection.issue()) || shown.tellsOf(this)) return false;
        if (isNewer || day() != null && day().equals(shown.day())) return true;
        // Nobody knows how old it is, only that the test was done before the report arrived.
        var arrived = Row.day(measurement.getCreateDate());
        return day() == null && (arrived == null || shown.day() == null || !arrived.isBefore(shown.day()));
    }

    /** Whether the reason against this one quotes the other one, or would be repeated for it word for word. */
    private boolean tellsOf(ChartReading other) {
        return objection != null && (objection.quoted().contains(other.measurement.getId().toString()) || leftOut().equals(other.leftOut()));
    }

    ChartReading remarking(Remark more) {
        return new ChartReading(measurement, observed, unit, status, objection, both(remark, more));
    }

    /** For a list of what is not offered. The number of a withdrawn result is not repeated: it can be the one of another patient. */
    Remark leftOut() {
        Object left = isWithdrawn() || reading() == null ? Remark.of("result.unnamed") : reading();
        return Remark.of("result.leftOut", day() == null ? left : Remark.of("readingDay", left, day()), objection.reason());
    }

    @Override
    public String toString() {
        return "ChartReading[" + measurement.getId() + "]";
    }
}
