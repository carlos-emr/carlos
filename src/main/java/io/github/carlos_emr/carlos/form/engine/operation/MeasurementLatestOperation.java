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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Latest reading of each named type, one row per type in the order of {@code types}. */
@Component
class MeasurementLatestOperation extends MeasurementRead {
    static final Contract CONTRACT = Contract.of(Kind.READ, "measurement.latest@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types").optional(ValueType.TEXTS, "instructions").optional(ValueType.DATE, "onOrBefore")
            .option(ValueType.TEXT, "by")
            .gives(ValueType.TEXT, "type", "value", "unit", "instruction", "comments", "id").gives(ValueType.DATE, "date", "entered")
            .gives(ValueType.BOOLEAN, "more").rows();

    MeasurementLatestOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details) {
        super(CONTRACT, security, measurements, details);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) {
        boolean entered = "entered".equals(input.word("by", "observed", "observed", "entered"));
        var limit = input.date("onOrBefore");
        var latest = new LinkedHashMap<String, Measurement>();
        input.texts("types").forEach(type -> latest.put(type, null));
        readings(context, input).stream()
                .filter(reading -> limit == null || reading.getDateObserved() != null && !Row.day(reading.getDateObserved()).isAfter(limit))
                .sorted(newestBy(entered ? Measurement::getCreateDate : Measurement::getDateObserved))
                .forEach(reading -> latest.putIfAbsent(reading.getType(), reading));
        return rows(latest.values().stream().filter(java.util.Objects::nonNull).toList(), false);
    }
}
