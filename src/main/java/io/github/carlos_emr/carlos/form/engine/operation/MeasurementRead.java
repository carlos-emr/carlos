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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reads measurements of named types. The unit of a value is in its measuring instruction, so a package says for each type which
 * instruction it expects, or that it takes any and shows it.
 */
abstract class MeasurementRead extends ClinicalOperation {
    static final String INSTRUCTIONS = "instructions";
    /** Accepts every instruction. The package then has to read the instruction beside the value. */
    static final String ANY = "any";
    /** Accepts every instruction, because the values have no unit, for example a blood group. */
    private static final String UNITLESS = "unitless";

    private final MeasurementManager measurements;
    private final MeasurementsExtDao details;

    MeasurementRead(Contract contract, SecurityInfoManager security, MeasurementManager measurements, MeasurementsExtDao details) {
        super(contract, security);
        this.measurements = measurements;
        this.details = details;
    }

    /** @throws IllegalArgumentException when not every type has its instruction */
    static void requireInstructions(Map<String, Object> values) {
        if (values.get("types") instanceof List<?> types && values.get(INSTRUCTIONS) instanceof List<?> instructions && types.size() != instructions.size()) {
            throw new IllegalArgumentException(INSTRUCTIONS + " needs one entry for each of the types");
        }
    }

    /** Whether readings with another unit than the package expects can be among the result. */
    static boolean leavesUnitOpen(Map<String, Object> fixed) {
        return !(fixed.get(INSTRUCTIONS) instanceof List<?> instructions) || instructions.contains(ANY);
    }

    /** Whether a stored instruction is one that was asked for. An empty text asks for those without one. */
    static boolean fits(String wanted, String stored) {
        return ANY.equals(wanted) || UNITLESS.equals(wanted) || isSame(wanted, stored);
    }

    static boolean isSame(String instruction, String other) {
        return instruction(instruction).equalsIgnoreCase(instruction(other));
    }

    /** Without an instruction the text is empty, as the tables of measurements have it. */
    static String instruction(String stored) {
        return Objects.requireNonNullElse(Row.blankToNull(stored), "");
    }

    /** Newest first. Equal times are told apart by the time of entry and the identifier. */
    static Comparator<Measurement> newestBy(Function<Measurement, Date> time) {
        var latestFirst = Comparator.nullsLast(Comparator.<Date>reverseOrder());
        return Comparator.comparing(time, latestFirst).thenComparing(Measurement::getCreateDate, latestFirst)
                .thenComparing(Measurement::getId, Comparator.reverseOrder());
    }

    /** One type, and the instruction it was measured with. */
    record Wanted(String type, String instruction) {
        boolean fits(Measurement reading) {
            return type.equals(reading.getType()) && MeasurementRead.fits(instruction, reading.getMeasuringInstruction());
        }
    }

    /** A type can be asked for with several instructions. */
    static Set<Wanted> wanted(Input input) {
        var types = input.column("types");
        var instructions = input.column(INSTRUCTIONS);
        var wanted = new LinkedHashSet<Wanted>();
        for (int i = 0; i < types.size(); i++) {
            if (Row.blankToNull(types.get(i)) != null) wanted.add(new Wanted(types.get(i).strip(), instructions.get(i)));
        }
        return wanted;
    }

    List<Measurement> readings(OperationContext context, Set<Wanted> wanted) {
        if (wanted.isEmpty()) return List.of();
        return measurements.getMeasurementByType(context.user(), context.demographicNo(), wanted.stream().map(Wanted::type).distinct().toList()).stream()
                .filter(reading -> wanted.stream().anyMatch(one -> one.fits(reading))).toList();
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
