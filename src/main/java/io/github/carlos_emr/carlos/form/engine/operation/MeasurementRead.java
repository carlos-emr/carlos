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
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads measurements of named types. {@code instructions} stands beside {@code types}; a missing entry accepts every instruction. */
abstract class MeasurementRead extends ClinicalOperation {
    private final MeasurementManager measurements;
    private final MeasurementsExtDao details;

    MeasurementRead(Contract contract, SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details) {
        super(contract, security);
        this.measurements = measurements;
        this.details = details;
    }

    /** Newest first. Equal times are told apart by the time of entry and the identifier. */
    static Comparator<Measurement> newestBy(Function<Measurement, Date> time) {
        var latestFirst = Comparator.nullsLast(Comparator.<Date>reverseOrder());
        return Comparator.comparing(time, latestFirst).thenComparing(Measurement::getCreateDate, latestFirst)
                .thenComparing(Measurement::getId, Comparator.reverseOrder());
    }

    List<Measurement> readings(OperationContext context, Input input) {
        var types = input.column("types");
        var instructions = input.column("instructions");
        var wanted = new HashMap<String, String>();
        for (int i = 0; i < types.size(); i++) {
            if (Row.blankToNull(types.get(i)) != null) wanted.put(types.get(i).strip(), i < instructions.size() ? instructions.get(i) : null);
        }
        if (wanted.isEmpty()) return List.of();
        return measurements.getMeasurementByType(context.user(), context.demographicNo(), List.copyOf(wanted.keySet())).stream()
                .filter(reading -> wanted.containsKey(reading.getType()))
                .filter(reading -> wanted.get(reading.getType()) == null || wanted.get(reading.getType()).equals(reading.getMeasuringInstruction()))
                .toList();
    }

    /** The unit stands with results that a laboratory sent. For others the measuring instruction tells it. */
    List<Map<String, Object>> rows(List<Measurement> readings, boolean more) {
        if (readings.isEmpty()) return List.of();
        var units = details.findByMeasurementIdsAndKey(readings.stream().map(Measurement::getId).toList(), "unit").stream()
                .filter(unit -> unit.getVal() != null).collect(Collectors.toMap(MeasurementsExt::getMeasurementId, MeasurementsExt::getVal, (first, _) -> first));
        return readings.stream().map(reading -> new Row().text("type", reading.getType()).text("value", reading.getDataField())
                .text("unit", units.get(reading.getId())).date("date", reading.getDateObserved()).date("entered", reading.getCreateDate())
                .text("instruction", reading.getMeasuringInstruction()).text("comments", reading.getComments())
                .text("id", reading.getId().toString()).put("more", more ? true : null).map()).toList();
    }
}
