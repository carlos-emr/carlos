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
import org.springframework.stereotype.Component;

/** Latest reading of each named type and instruction, in the order of {@code types}. */
@Component
class MeasurementLatestOperation extends MeasurementRead {
    static final Contract CONTRACT = Contract.of(Kind.READ, "measurement.latest@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(MeasurementRead::requireInstructions)
            .explaining(fixed -> leavesUnitOpen(fixed) ? Map.of("value", "instruction") : Map.of()).optional(ValueType.DATE, "onOrBefore")
            .option(ValueType.TEXT, "by").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", "unit", "instruction", "comments", "id", "time").gives(ValueType.DATE, "date", "entered").rows();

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
}
