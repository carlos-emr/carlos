/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.contract;

import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Units that a measuring instruction can name, such as {@code in lbs}. They are only compared, never converted: a unit is
 * another one when both measure the same quantity.
 */
public final class MeasurementUnits {
    /** For each quantity its units, each with the words that clinics write for it. */
    private static final List<List<Pattern>> QUANTITIES = List.of(
            units("kgs?|kilos?|kilogram(?:me)?s?", "g|gms?|gr|gram(?:me)?s?", "mg|milligram(?:me)?s?", "[uµμ]g|mcg|microgram(?:me)?s?", "lbs?|pounds?", "oz|ounces?", "(?<!\\d)st|stones?"),
            // "in" alone is a unit only where nothing follows that it could belong to: "in cm" is not in inches.
            units("mms?|millimet(?:er|re)s?", "cms?|centimet(?:er|re)s?", "(?<!\\d)m|met(?:er|re)s?", "inch(?:es)?|in(?=\\.?\\s*(?:$|[)\\],;]|/|\\(n))", "ft|foot|feet"),
            units("°?c|celsius|centigrade", "°?f|fahrenheit"),
            units("mmol/l", "[uµμ]mol/l", "nmol/l", "pmol/l", "meq/l", "g/l", "g/dl", "mg/l", "mg/dl", "(?:[uµμ]|mc)g/l", "(?:[uµμ]|mc)g/dl", "ng/ml", "mmol/mol", "%|percent"),
            units("mg/mmol", "g/mmol", "(?:[uµμ]|mc)g/mmol", "mg/g"),
            units("ml/min/1\\.73\\s*m(?:2|²)(?!\\d)"));

    private MeasurementUnits() {
    }

    private static List<Pattern> units(String... words) {
        return Stream.of(words).map(unit -> Pattern.compile("(?<!\\p{L})(?:" + unit.replace("/", "\\s*/\\s*") + ")(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)).toList();
    }

    public static boolean isKnown(String unit) {
        return all().anyMatch(words -> words.matcher(unit).matches());
    }

    private static Stream<Pattern> all() {
        return QUANTITIES.stream().flatMap(List::stream);
    }

    /** Whether two units are known, and not the same. Unlike words in an instruction, a unit alone can be compared with one of any quantity. */
    public static boolean isOther(String unit, String laboratory) {
        return isKnown(unit) && isKnown(laboratory) && all().noneMatch(words -> words.matcher(unit).matches() && words.matcher(laboratory).matches());
    }

    /** @return the unit that an instruction names, or an empty text when it names none that is known, or several */
    public static String named(String instruction) {
        var named = all().map(words -> alone(words, instruction)).filter(Objects::nonNull).toList();
        return named.size() == 1 ? named.getFirst() : "";
    }

    /** The {@code mg} of {@code mg/24h} or {@code mg / 24h} is no unit of its own, nor a piece of a longer known unit. */
    private static String alone(Pattern words, String instruction) {
        return words.matcher(instruction).results()
                .filter(found -> !besideSlash(instruction, found.start(), found.end()) && !isInsideLongerUnit(instruction, found.start(), found.end()))
                .map(MatchResult::group).findFirst().orElse(null);
    }

    private static boolean besideSlash(String instruction, int start, int end) {
        int before = start - 1;
        while (before >= 0 && Character.isWhitespace(instruction.charAt(before))) before--;
        if (before >= 0 && instruction.charAt(before) == '/') return true;
        int after = end;
        while (after < instruction.length() && Character.isWhitespace(instruction.charAt(after))) after++;
        return after < instruction.length() && instruction.charAt(after) == '/';
    }

    private static boolean isInsideLongerUnit(String text, int start, int end) {
        return all().anyMatch(words -> words.matcher(text).results()
                .anyMatch(other -> other.start() <= start && other.end() >= end && (other.start() < start || other.end() > end)));
    }

    /**
     * A match beside {@code /} counts only when the opposite side of the slash is another unit of the same quantity
     * (e.g. {@code kg/lbs}, {@code cm/in}, {@code C/F}), not an unrelated compound or rate (e.g. {@code mg/24h}, {@code mm/h}).
     */
    private static boolean isUnitInQuantity(String stored, int start, int end, List<Pattern> quantity) {
        if (isInsideLongerUnit(stored, start, end)) return false;
        int before = start - 1;
        while (before >= 0 && Character.isWhitespace(stored.charAt(before))) before--;
        if (before >= 0 && stored.charAt(before) == '/') {
            int leftEnd = before;
            while (leftEnd > 0 && Character.isWhitespace(stored.charAt(leftEnd - 1))) leftEnd--;
            if (!endsWithUnit(stored, leftEnd, quantity)) return false;
        }
        int after = end;
        while (after < stored.length() && Character.isWhitespace(stored.charAt(after))) after++;
        if (after < stored.length() && stored.charAt(after) == '/') {
            int rightStart = after + 1;
            while (rightStart < stored.length() && Character.isWhitespace(stored.charAt(rightStart))) rightStart++;
            if (!startsWithUnit(stored, rightStart, quantity)) return false;
        }
        return true;
    }

    private static boolean endsWithUnit(String stored, int end, List<Pattern> quantity) {
        return quantity.stream().anyMatch(words -> words.matcher(stored).results()
                .anyMatch(found -> found.end() == end && !isInsideLongerUnit(stored, found.start(), found.end())));
    }

    private static boolean startsWithUnit(String stored, int start, List<Pattern> quantity) {
        return quantity.stream().anyMatch(words -> words.matcher(stored).results()
                .anyMatch(found -> found.start() == start && !isInsideLongerUnit(stored, found.start(), found.end())));
    }

    /**
     * @param unit a known one, the unit of a question
     * @param stored what the chart says about the unit of a reading
     * @return the units of the reading in the words of the chart, or null when it names none or only the one of the question
     */
    public static String other(String unit, String stored) {
        var quantity = QUANTITIES.stream().filter(units -> units.stream().anyMatch(words -> words.matcher(unit).matches())).findFirst().orElseThrow();
        var named = new TreeMap<Integer, String>();
        boolean isOther = false;
        for (var words : quantity) {
            var found = words.matcher(stored);
            while (found.find()) {
                if (!isUnitInQuantity(stored, found.start(), found.end(), quantity)) continue;
                named.put(found.start(), found.group());
                isOther |= !words.matcher(unit).matches();
                break;
            }
        }
        return isOther ? named.values().stream().collect(Collectors.joining("/")) : null;
    }
}
