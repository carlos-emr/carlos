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

/** Dated readings of the named types. When there are more than the limit, the newest are given and every row says {@code more}. */
@Component
class MeasurementHistoryOperation extends MeasurementRead {
    static final Contract CONTRACT = Contract.of(Kind.READ, "measurement.history@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(MeasurementRead::requireInstructions).agreeing(MeasurementRead::requireUnits)
            .explaining(MeasurementRead::explanations).reasoning(MeasurementRead::otherUnits).optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXTS, UNITS).option(ValueType.DECIMAL, "limit").option(ValueType.TEXT, "order").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", OTHER_UNIT, READING, "unit", "instruction", "comments", "id", "time")
            .gives(ValueType.DATE, "date", "entered").gives(ValueType.BOOLEAN, "more").rows();

    MeasurementHistoryOperation(SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details) {
        super(CONTRACT, security, measurements, details);
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        int limit = input.whole("limit", 1, 1000, 200);
        boolean oldestFirst = "oldest".equals(input.word("order", "newest", "newest", "oldest"));
        var since = input.date("since");
        var until = input.date("until");
        var wanted = wanted(input);
        var found = readings(context, wanted).stream().filter(reading -> {
            var day = Row.day(reading.getDateObserved());
            return day != null && (since == null || !day.isBefore(since)) && (until == null || !day.isAfter(until));
        }).sorted(newestBy(Measurement::getDateObserved)).toList();
        var newest = found.subList(0, Math.min(limit, found.size()));
        return rows(wanted, oldestFirst ? newest.reversed() : newest, found.size() > limit);
    }
}
