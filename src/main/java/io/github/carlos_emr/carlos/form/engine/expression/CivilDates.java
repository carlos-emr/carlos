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
package io.github.carlos_emr.carlos.form.engine.expression;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

/** Calendar days and clinic-local times of the expression language. Nothing here reads a clock. */
final class CivilDates {
    static final List<String> ORDERS = List.of("year-first", "day-first", "month-first");
    static final List<String> UNITS = List.of("years", "months", "weeks", "days");
    private static final Pattern YEAR_FIRST = Pattern.compile("(\\d{4})([-/])(\\d{1,2})\\2(\\d{1,2})");
    private static final Pattern YEAR_LAST = Pattern.compile("(\\d{1,2})([-/])(\\d{1,2})\\2(\\d{4})");
    private static final Pattern CLOCK = Pattern.compile("(?:([01]?\\d|2[0-3]):|([01]\\d|2[0-3]))([0-5]\\d)");
    private static final Pattern CLOCK_WITH_SECONDS = Pattern.compile("([01]?\\d|2[0-3]):([0-5]\\d):[0-5]\\d");
    private static final Pattern PATTERN_PART = Pattern.compile("y+|M+|d+|[ /.,-]");
    private static final Pattern PATTERN = Pattern.compile(
            "(?:(?<!y)(?:yyyy|yy)(?!y)|(?<!M)M{1,4}(?!M)|(?<!d)d{1,2}(?!d)|[ /.,-]){1,40}");

    static final List<String> LANGUAGES = List.of("en", "fr", "es", "pl", "pt");
    /** Fixed here because Java and the browsers abbreviate months differently, and change that between versions. */
    private static final Map<String, List<String>> MONTHS = Map.of(
            "en", names("January February March April May June July August September October November December"),
            "fr", names("janvier février mars avril mai juin juillet août septembre octobre novembre décembre"),
            "es", names("enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre"),
            "pl", names("stycznia lutego marca kwietnia maja czerwca lipca sierpnia września października listopada grudnia"),
            "pt", names("janeiro fevereiro março abril maio junho julho agosto setembro outubro novembro dezembro"));
    private static final Map<String, List<String>> SHORT_MONTHS = Map.of(
            "en", names("Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec"),
            "fr", names("janv. févr. mars avr. mai juin juil. août sept. oct. nov. déc."),
            "es", names("ene feb mar abr may jun jul ago sept oct nov dic"),
            "pl", names("sty lut mar kwi maj cze lip sie wrz paź lis gru"),
            "pt", names("jan. fev. mar. abr. mai. jun. jul. ago. set. out. nov. dez."));

    private CivilDates() { }

    private static List<String> names(String text) {
        return List.of(text.split(" "));
    }

    static LocalDate of(int year, int month, int day) {
        return year >= 1 && year <= 9999 && month >= 1 && month <= 12 && day >= 1
                && day <= YearMonth.of(year, month).lengthOfMonth() ? LocalDate.of(year, month, day) : null;
    }

    static LocalDate parse(String text, String order) {
        boolean yearFirst = order.equals(ORDERS.getFirst());
        var match = (yearFirst ? YEAR_FIRST : YEAR_LAST).matcher(text);
        if (!match.matches()) return null;
        int first = Integer.parseInt(match.group(1));
        int second = Integer.parseInt(match.group(3));
        int third = Integer.parseInt(match.group(4));
        if (yearFirst) return of(first, second, third);
        return order.equals("day-first") ? of(third, second, first) : of(third, first, second);
    }

    static boolean isPattern(String pattern) {
        return PATTERN.matcher(pattern).matches();
    }

    static String format(LocalDate date, String pattern, Locale locale) {
        var result = new StringBuilder();
        var parts = PATTERN_PART.matcher(pattern);
        while (parts.find()) {
            result.append(switch (parts.group()) {
                case "yyyy" -> padded(date.getYear(), 4);
                case "yy" -> padded(date.getYear() % 100, 2);
                case "MMMM" -> month(MONTHS, date, locale);
                case "MMM" -> month(SHORT_MONTHS, date, locale);
                case "MM" -> padded(date.getMonthValue(), 2);
                case "M" -> Integer.toString(date.getMonthValue());
                case "dd" -> padded(date.getDayOfMonth(), 2);
                case "d" -> Integer.toString(date.getDayOfMonth());
                default -> parts.group();
            });
        }
        return result.toString();
    }

    private static String month(Map<String, List<String>> names, LocalDate date, Locale locale) {
        return names.getOrDefault(locale.getLanguage(), names.get("en")).get(date.getMonthValue() - 1);
    }

    private static String padded(int value, int length) {
        var digits = Integer.toString(value);
        return "0".repeat(Math.max(0, length - digits.length())) + digits;
    }

    /** A moved date, or null outside the years 1 to 9999 and for an amount that is not whole. */
    static LocalDate moved(BigDecimal amount, IntFunction<LocalDate> move) {
        var distance = DecimalArithmetic.whole(amount);
        if (distance == null) return null;
        try {
            var result = move.apply(distance);
            return result.getYear() >= 1 && result.getYear() <= 9999 ? result : null;
        } catch (DateTimeException _) {
            return null;
        }
    }

    /**
     * Completed units. A birthday that a month lacks falls on the first day of the next one: born on 29 February, a year older on
     * 1 March. The chart header and the original pages count it in this way.
     */
    static BigDecimal age(LocalDate birth, LocalDate on, String unit) {
        if (on.isBefore(birth)) return null;
        long days = ChronoUnit.DAYS.between(birth, on);
        long months = ChronoUnit.MONTHS.between(birth, on);
        return BigDecimal.valueOf(switch (unit) {
            case "days" -> days;
            case "weeks" -> days / 7;
            case "months" -> months;
            default -> months / 12;
        });
    }

    /** Completed minutes after midnight of {@code H:MM}, {@code HH:MM}, {@code HH:MM:SS} or {@code HHMM}, or null. */
    static Integer minutes(String time) {
        var clock = CLOCK.matcher(time);
        if (clock.matches()) {
            var hour = clock.group(1) != null ? clock.group(1) : clock.group(2);
            return Integer.parseInt(hour) * 60 + Integer.parseInt(clock.group(3));
        }
        var precise = CLOCK_WITH_SECONDS.matcher(time);
        return precise.matches() ? Integer.parseInt(precise.group(1)) * 60 + Integer.parseInt(precise.group(2)) : null;
    }

    /**
     * Completed minutes, negative when the second moment is the earlier one. A time that occurs twice, on the night when the clocks
     * go back, is the first of the two, as in the browsers of the original pages. Null when the clocks skip one of the times.
     */
    static BigDecimal elapsed(LocalDate from, String fromTime, LocalDate to, String toTime, ZoneId zone) {
        var start = instant(from, fromTime, zone);
        var end = instant(to, toTime, zone);
        if (start == null || end == null) return null;
        // Before the time zones, about 1890, the clocks of a place differ from today's by a fraction of a minute.
        return BigDecimal.valueOf((end - start) / 60);
    }

    private static Long instant(LocalDate date, String time, ZoneId zone) {
        var minutes = minutes(time);
        if (minutes == null) return null;
        var local = date.atTime(minutes / 60, minutes % 60);
        var offsets = zone.getRules().getValidOffsets(local);
        return offsets.isEmpty() ? null : local.toEpochSecond(offsets.getFirst());
    }
}
