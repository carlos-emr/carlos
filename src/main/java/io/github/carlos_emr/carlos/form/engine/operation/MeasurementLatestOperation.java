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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Latest reading of each named type and instruction, in the order of {@code types}. One that a laboratory has
 * corrected or taken back does not count.
 */
@Component
class MeasurementLatestOperation extends MeasurementRead {
    static final Contract CONTRACT = Contract.of(Kind.READ, "measurement.latest@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(MeasurementRead::requireInstructions).agreeing(MeasurementRead::requireUnits)
            .explaining(MeasurementRead::explanations).reasoning(MeasurementRead::otherUnits).optional(ValueType.DATE, "onOrBefore")
            .option(ValueType.TEXTS, UNITS).option(ValueType.TEXT, "by").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", OTHER_UNIT, READING, "unit", "instruction", STATUS, REMARK, "comments", "id", "time")
            .gives(ValueType.DATE, "date", "entered").rows();

    MeasurementLatestOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details, ReportedLabResults laboratory) {
        super(CONTRACT, security, measurements, details, laboratory);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        boolean entered = "entered".equals(input.word("by", "observed", "observed", "entered"));
        var limit = input.date("onOrBefore");
        var wanted = wanted(input);
        var newest = readings(context, wanted, true).stream()
                .filter(reading -> limit == null || !isUndated(reading) && (reading.day() == null || !reading.day().isAfter(limit)))
                .sorted(newestBy(entered ? MeasurementRead::entered : ChartReading::observed)).toList();
        var latest = new LinkedHashMap<Integer, ChartReading>();
        for (var one : wanted) latest(newest.stream().filter(reading -> one.fits(reading.measurement())).toList()).ifPresent(reading -> latest.putIfAbsent(reading.measurement().getId(), reading));
        return rows(wanted, List.copyOf(latest.values()), false);
    }

    /** A result of a laboratory without a day is not one of them: nobody knows that it is later, so the clinician hears of it. */
    private static boolean isUndated(ChartReading reading) {
        return reading.day() == null && reading.objection() == null;
    }

    /** The latest one that nothing speaks against, or else the one that tells why there is none. */
    private static Optional<ChartReading> latest(List<ChartReading> newest) {
        return newest.stream().filter(reading -> reading.objection() == null).findFirst().or(() -> doubtful(newest)).map(shown -> withOthers(shown, newest));
    }

    /** It names the others of its day and of later days, and those whose day nobody knows. */
    private static ChartReading withOthers(ChartReading shown, List<ChartReading> newest) {
        int at = newest.indexOf(shown);
        var others = IntStream.range(0, newest.size()).filter(other -> newest.get(other).isMissedBeside(shown, other < at))
                .mapToObj(other -> newest.get(other).leftOut()).distinct().toList();
        if (others.isEmpty()) return shown;
        return shown.remarking(others.size() <= MOST_TOLD ? OperationResult.Remark.of("result.others", others)
                : OperationResult.Remark.of("result.othersMore", others.subList(0, MOST_TOLD), others.size() - MOST_TOLD));
    }

    /**
     * The latest one, with what speaks against it. One that another report speaks against tells the clinician about both. One that is
     * not finished knows only a finished one of its time, and not whether that one counts, so the finished one tells it.
     */
    private static Optional<ChartReading> doubtful(List<ChartReading> newest) {
        var kept = newest.stream().filter(reading -> !reading.isWithdrawn()).toList();
        if (kept.isEmpty()) return newest.stream().findFirst();
        return kept.stream().filter(reading -> reading.hasTimeOf(kept.getFirst())).min(Comparator.comparing(ChartReading::isUnfinished));
    }

    /** It is the one that a form would suggest, so the clinician is told why nothing is there. */
    @Override
    List<OperationResult.Remark> unshown(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        // Of a package that names the instruction, the remark of the reading says it already.
        var units = wanted(input).stream().filter(Wanted::takesAny).collect(Collectors.toMap(Wanted::type, Wanted::unit, (first, _) -> first));
        var others = rows.stream().filter(row -> row.containsKey(OTHER_UNIT) && units.containsKey((String) row.get("type")))
                .map(row -> OperationResult.Remark.of("measurementOtherUnit", row.get("type"), row.get(OTHER_UNIT), units.get((String) row.get("type"))));
        var told = Stream.concat(super.unshown(context, input, rows).stream(), others).toList();
        if (input.date("onOrBefore") == null) return told;
        return withUndated(told, readings(context, wanted(input), true).stream().filter(MeasurementLatestOperation::isUndated).count());
    }
}
