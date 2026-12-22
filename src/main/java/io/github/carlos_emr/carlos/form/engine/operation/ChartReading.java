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
record ChartReading(Measurement measurement, Date observed, String unit, ResultStatus status, Objection objection, String remark) {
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
            objection = new Objection(Objection.DATE, (arrived == null ? "its report" : "the report that arrived on " + arrived) + " has no readable time for it");
        }
        return new ChartReading(measurement, observed, details.text(measurement, ReadingDetails.UNIT), status, objection, objection == null ? own(status) : notOffered(objection.reason()));
    }

    static String notOffered(String reason) {
        return "This result is not offered, because " + reason + '.';
    }

    private static String own(ResultStatus status) {
        if (status == null) return null;
        if (status.isCorrected()) return "This is a corrected result.";
        if (status.words() == null) return null;
        return status.isUnfinished() ? "This laboratory result is not final (" + status.quoted() + ")." : "The laboratory gave this result the status " + status.quoted() + '.';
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

    /** Whether the clinician has to hear of it beside {@code offered}. The usual way from a preliminary result to the final one is no news. */
    boolean isMissedBeside(ChartReading offered, boolean isNewer) {
        if (objection == null || Objection.UNFINISHED.equals(objection.issue())) return false;
        if (isNewer || day() != null && day().equals(offered.day())) return true;
        // Nobody knows how old it is, only that the test was done before the report arrived.
        var arrived = Row.day(measurement.getCreateDate());
        return day() == null && (arrived == null || offered.day() == null || !arrived.isBefore(offered.day()));
    }

    ChartReading remarking(String more) {
        return new ChartReading(measurement, observed, unit, status, objection, remark == null ? more : remark + ' ' + more);
    }

    /** For a list of what is not offered. The number of a withdrawn result is not repeated: it can be the one of another patient. */
    String leftOut() {
        return (isWithdrawn() ? "a result" : reading()) + (day() == null ? "" : " of " + day()) + " (" + objection.reason() + ')';
    }

    @Override
    public String toString() {
        return "ChartReading[" + measurement.getId() + "]";
    }
}
