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
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Latest reading of each named type and instruction, in the order of {@code types}. */
@Component
class MeasurementLatestOperation extends MeasurementRead {
    static final Contract CONTRACT = Contract.of(Kind.READ, "measurement.latest@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(MeasurementRead::requireInstructions).agreeing(MeasurementRead::requireUnits)
            .explaining(MeasurementRead::explanations).reasoning(MeasurementRead::otherUnits).optional(ValueType.DATE, "onOrBefore")
            .option(ValueType.TEXTS, UNITS).option(ValueType.TEXT, "by").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", OTHER_UNIT, READING, "unit", "instruction", "comments", "id", "time")
            .gives(ValueType.DATE, "date", "entered").rows();

    MeasurementLatestOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details) {
        super(CONTRACT, security, measurements, details);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        boolean entered = "entered".equals(input.word("by", "observed", "observed", "entered"));
        var limit = input.date("onOrBefore");
        var wanted = wanted(input);
        var newest = readings(context, wanted).stream()
                .filter(reading -> limit == null || reading.getDateObserved() != null && !Row.day(reading.getDateObserved()).isAfter(limit))
                .sorted(newestBy(entered ? Measurement::getCreateDate : Measurement::getDateObserved)).toList();
        return rows(wanted, wanted.stream().flatMap(one -> newest.stream().filter(one::fits).limit(1)).distinct().toList(), false);
    }

    /** It is the one that a form would suggest, so the clinician is told why nothing is there. */
    @Override
    String unshown(OperationContext context, Input input, List<Map<String, Object>> rows) throws OperationFailure {
        var units = wanted(input).stream().collect(Collectors.toMap(Wanted::type, Wanted::unit, String::concat));
        var others = rows.stream().filter(row -> row.containsKey(OTHER_UNIT)).map(row -> row.get("type") + ": This reading is in " + row.get(OTHER_UNIT)
                + ". This box is in " + units.get((String) row.get("type")) + '.');
        var told = Stream.concat(Stream.ofNullable(super.unshown(context, input, rows)), others).collect(Collectors.joining(" "));
        return told.isEmpty() ? null : told;
    }
}
