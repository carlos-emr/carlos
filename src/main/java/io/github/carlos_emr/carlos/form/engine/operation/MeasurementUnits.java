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

import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Units that a measuring instruction can name, such as {@code in lbs}. They are only compared, never converted: a unit is
 * another one when both measure the same quantity.
 */
final class MeasurementUnits {
    /** For each quantity its units, each with the words that clinics write for it. */
    private static final List<List<Pattern>> QUANTITIES = List.of(
            units("kgs?|kilos?|kilogram(?:me)?s?", "g|gms?|gr|gram(?:me)?s?", "mg|milligram(?:me)?s?", "[uµμ]g|mcg|microgram(?:me)?s?", "lbs?|pounds?", "oz|ounces?", "(?<!\\d)st|stones?"),
            // "in" alone is a unit only where nothing follows that it could belong to: "in cm" is not in inches.
            units("mms?|millimet(?:er|re)s?", "cms?|centimet(?:er|re)s?", "(?<!\\d)m|met(?:er|re)s?", "inch(?:es)?|in(?=\\.?\\s*(?:$|\\(n))", "ft|foot|feet"),
            units("°?c|celsius|centigrade", "°?f|fahrenheit"),
            units("mmol/l", "[uµμ]mol/l", "nmol/l", "pmol/l", "g/l", "g/dl", "mg/l", "mg/dl", "[uµμ]g/l", "ng/ml", "mmol/mol", "%|percent"));

    private MeasurementUnits() {
    }

    private static List<Pattern> units(String... words) {
        return Stream.of(words).map(unit -> Pattern.compile("(?<!\\p{L})(?:" + unit + ")(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)).toList();
    }

    static boolean isKnown(String unit) {
        return QUANTITIES.stream().flatMap(List::stream).anyMatch(words -> words.matcher(unit).matches());
    }

    /**
     * @param unit a known one, the unit of a question
     * @param stored what the chart says about the unit of a reading
     * @return the units of the reading in the words of the chart, or null when it names none or only the one of the question
     */
    static String other(String unit, String stored) {
        var quantity = QUANTITIES.stream().filter(units -> units.stream().anyMatch(words -> words.matcher(unit).matches())).findFirst().orElseThrow();
        var named = new TreeMap<Integer, String>();
        boolean isOther = false;
        for (var words : quantity) {
            var found = words.matcher(stored);
            if (!found.find()) continue;
            named.put(found.start(), found.group());
            isOther |= !words.matcher(unit).matches();
        }
        return isOther ? named.values().stream().collect(Collectors.joining("/")) : null;
    }
}
