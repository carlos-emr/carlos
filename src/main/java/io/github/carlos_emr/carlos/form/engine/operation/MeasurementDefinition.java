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

import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A measurement as the package defines it, for a clinic that does not have it. The clinic gets it with the first reading.
 *
 * @param replaces whether the rule of the package also decides where the clinic has the measurement with a rule of its own
 */
record MeasurementDefinition(MeasurementType measurement, Validations rule, boolean replaces) {
    static final String INPUT = "definitions";
    /** Written like the rule for blood pressures that CARLOS and its older forms use, so that this rule is found and used again. */
    static final String PRESSURE = "[0-9]{2,3}/{1}[0-9]{2,3}";
    private static final Set<String> FIELDS = Set.of("type", "instruction", "name", "description", "rule", "least", "most", "words", "pressure", "date", "replaces");
    /** Words between bars. Nothing else, because a package must not bring a pattern of its own to the server. */
    private static final String WORDS = "[\\p{L}\\p{N} /-]++(?:\\|[\\p{L}\\p{N} /-]++)*+";

    /** The definition of this measurement in the input, or null. */
    static MeasurementDefinition find(Input input, MeasurementRead.Wanted wanted) {
        return all(input.values()).stream().filter(each -> MeasurementRead.isSameType(each.measurement().getType(), wanted.type())
                && MeasurementRead.isSame(wanted.instructions().getFirst(), each.measurement().getMeasuringInstruction())).findFirst().orElse(null);
    }

    /** @throws IllegalArgumentException when the package describes a measurement that cannot be stored or used */
    static List<MeasurementDefinition> all(Map<String, Object> values) {
        if (!(values.get(INPUT) instanceof List<?> rows)) return List.of();
        var found = rows.stream().map(row -> of((Map<?, ?>) row)).toList();
        require(found.stream().map(each -> each.measurement().getType().toLowerCase(Locale.ROOT) + "\n"
                + each.measurement().getMeasuringInstruction().toLowerCase(Locale.ROOT)).distinct().count() == found.size(), "a measurement twice");
        return found;
    }

    private static MeasurementDefinition of(Map<?, ?> row) {
        require(FIELDS.containsAll(row.keySet()), "an unknown field");
        var least = value(row, "least", BigDecimal.class);
        var most = value(row, "most", BigDecimal.class);
        var words = text(row, "words", 250);
        boolean isPressure = Boolean.TRUE.equals(value(row, "pressure", Boolean.class));
        boolean isDate = Boolean.TRUE.equals(value(row, "date", Boolean.class));
        require(Stream.of(least != null || most != null, words != null, isPressure, isDate).filter(kind -> kind).count() <= 1, "limits of more than one kind");
        require(words == null || words.matches(WORDS), "words that are not separated by |");
        // The table of rules uses the pair 0 and 0 for "no limits".
        require(most == null || (least == null ? most.signum() != 0 : least.compareTo(most) < 0), "limits that leave no value");

        var rule = new Validations();
        rule.setName(required(row, "rule", 100));
        if (least != null) rule.setMinValue(least.doubleValue());
        if (most != null) rule.setMaxValue(most.doubleValue());
        if (least != null || most != null) rule.setNumeric(true);
        if (words != null || isPressure) rule.setRegularExp(isPressure ? PRESSURE : words);
        if (isDate) rule.setDate(true);

        var measurement = new MeasurementType();
        measurement.setType(required(row, "type", 50));
        measurement.setMeasuringInstruction(Objects.requireNonNullElse(text(row, "instruction", 255), ""));
        measurement.setTypeDisplayName(required(row, "name", 255));
        measurement.setTypeDescription(Objects.requireNonNullElse(text(row, "description", 255), measurement.getTypeDisplayName()));
        return new MeasurementDefinition(measurement, rule, Boolean.TRUE.equals(value(row, "replaces", Boolean.class)));
    }

    private static String required(Map<?, ?> row, String field, int longest) {
        return Optional.ofNullable(text(row, field, longest)).orElseThrow(() -> new IllegalArgumentException(INPUT + " has no " + field));
    }

    private static String text(Map<?, ?> row, String field, int longest) {
        var text = Row.blankToNull(value(row, field, String.class));
        require(text == null || text.length() <= longest, field + " longer than " + longest + " characters");
        return text;
    }

    private static <T> T value(Map<?, ?> row, String field, Class<T> type) {
        var value = row.get(field);
        require(value == null || type.isInstance(value), field + " of another type");
        return type.cast(value);
    }

    private static void require(boolean isMet, String fault) {
        if (!isMet) throw new IllegalArgumentException(INPUT + " has " + fault);
    }
}
