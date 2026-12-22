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
package io.github.carlos_emr.carlos.form.engine.expression;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * The closed operator table. A signature lists the parameters and the result:
 * {@code T} is any one plain type, {@code O} one that has an order (text, decimal, date), {@code []} a list,
 * {@code +} one or more values and lists of that type in any mix, {@code ?} an optional parameter.
 * {@code digits}, {@code size}, {@code character}, {@code order}, {@code unit}, {@code pattern} and {@code language} are literals.
 * The compiler implements the operators without a body here, because they evaluate only some of their arguments or take
 * a table or rows. The browser module has the same table, and the shared fixtures compare both.
 */
final class Operators {
    /** Calculates from evaluated arguments. A {@code +} parameter arrives as one list, missing entries included. */
    @FunctionalInterface
    interface Body {
        Object apply(Object[] arguments, EvaluationContext context);
    }

    record Parameter(String type, boolean list, boolean many, boolean optional) { }

    /** @param open the body wants to see missing arguments; otherwise one of them makes the result missing */
    record Operator(String signature, List<Parameter> parameters, String result, boolean open, Body body) { }

    static final Map<String, Operator> TABLE = table();
    private static final Pattern LINE = Pattern.compile("\r\n|\r|\n");

    private Operators() { }

    private static Map<String, Operator> table() {
        var table = new LinkedHashMap<String, Operator>();
        special(table, "and", "boolean+ -> boolean");
        special(table, "or", "boolean+ -> boolean");
        special(table, "if", "boolean, T, T -> T");
        special(table, "in", "T, T[] -> boolean");
        special(table, "map", "T, table -> T");
        special(table, "bands", "decimal, table -> T");
        special(table, "cases", "table -> T");
        special(table, "rows", "group -> rows");
        special(table, "countRows", "rows, boolean? -> decimal");
        special(table, "where", "rows, boolean -> rows");
        special(table, "each", "rows, T -> T[]");

        open(table, "not", "boolean -> boolean", (a, _) -> !Boolean.TRUE.equals(a[0]));
        open(table, "answered", "any -> boolean", (a, _) -> Values.isAnswer(a[0]));
        open(table, "missing", "any -> boolean", (a, _) -> !Values.isAnswer(a[0]));
        strict(table, "anyAnswered", "any+ -> boolean", (a, _) -> list(a[0]).stream().anyMatch(Values::isAnswer));
        strict(table, "allAnswered", "any+ -> boolean", (a, _) -> list(a[0]).stream().allMatch(Values::isAnswer));

        test(table, "eq", "T, T -> boolean", Operators::same);
        test(table, "ne", "T, T -> boolean", (a, b) -> !same(a, b));
        test(table, "contains", "text, text -> boolean", (a, b) -> text(a).contains(text(b)));
        test(table, "startsWith", "text, text -> boolean", (a, b) -> text(a).startsWith(text(b)));
        test(table, "consistsOf", "text, text -> boolean",
                (a, b) -> text(a).codePoints().allMatch(c -> text(b).indexOf(c) >= 0));
        order(table, "lt", sign -> sign < 0);
        order(table, "le", sign -> sign <= 0);
        order(table, "gt", sign -> sign > 0);
        order(table, "ge", sign -> sign >= 0);

        for (var name : List.of("add", "sumOf"))
            complete(table, name, numbers -> numbers.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        complete(table, "mul", numbers -> numbers.stream().reduce(BigDecimal.ONE, BigDecimal::multiply));
        numbers(table, "sub", (a, b) -> DecimalArithmetic.limit(a.subtract(b)));
        numbers(table, "div", DecimalArithmetic::divide);
        numbers(table, "idiv", DecimalArithmetic::floorDivide);
        numbers(table, "mod", DecimalArithmetic::floorRemainder);
        numbers(table, "pow", DecimalArithmetic::power);
        numbers(table, "min2", BigDecimal::min);
        numbers(table, "max2", BigDecimal::max);
        number(table, "neg", value -> DecimalArithmetic.strip(value.negate()));
        number(table, "abs", value -> DecimalArithmetic.strip(value.abs()));
        number(table, "floor", value -> DecimalArithmetic.floorDivide(value, BigDecimal.ONE));
        number(table, "ceil", value -> DecimalArithmetic.floorDivide(value.negate(), BigDecimal.ONE).negate());
        strict(table, "round", "decimal, digits -> decimal", (a, _) -> DecimalArithmetic.round(number(a[0]), (int) a[1]));

        some(table, "sum", "decimal+ -> decimal", values -> DecimalArithmetic.limit(total(values)));
        some(table, "mean", "decimal+ -> decimal",
                values -> DecimalArithmetic.divide(total(values), BigDecimal.valueOf(values.size())));
        some(table, "min", "O+ -> O", values -> values.stream().reduce((a, b) -> compare(b, a) < 0 ? b : a).orElseThrow());
        some(table, "max", "O+ -> O", values -> values.stream().reduce((a, b) -> compare(b, a) > 0 ? b : a).orElseThrow());
        some(table, "first", "T+ -> T", List::getFirst);
        strict(table, "count", "any+ -> decimal", (a, _) -> BigDecimal.valueOf(
                list(a[0]).stream().filter(value -> Values.isAnswer(value) && !Boolean.FALSE.equals(value)).count()));
        strict(table, "at", "T[], decimal -> T", (a, _) -> {
            var index = DecimalArithmetic.whole(number(a[1]));
            return index != null && index >= 0 && index < list(a[0]).size() ? list(a[0]).get(index) : null;
        });

        some(table, "concat", "text+ -> text", values -> joined("", values));
        strict(table, "join", "text, text+ -> text",
                (a, _) -> joined(text(a[0]), list(a[1]).stream().filter(Objects::nonNull).toList()));
        strict(table, "split", "text, text -> text[]", (a, _) -> pieces(Pattern.compile(text(a[1]), Pattern.LITERAL), a[0]));
        strict(table, "lines", "text -> text[]", (a, _) -> pieces(LINE, a[0]));
        words(table, "trim", Values::trim);
        words(table, "upper", value -> value.toUpperCase(Locale.ROOT));
        words(table, "lower", value -> value.toLowerCase(Locale.ROOT));
        strict(table, "slice", "text, decimal, decimal? -> text", (a, _) -> slice(text(a[0]), number(a[1]), number(a[2])));
        strict(table, "part", "text, decimal, decimal? -> text", (a, _) -> slice(text(a[0]), number(a[1]), number(a[2])));
        strict(table, "padLeft", "text, size, character -> text",
                (a, _) -> text(a[2]).repeat(Math.max(0, (int) a[1] - length(text(a[0])))) + a[0]);
        strict(table, "length", "text -> decimal", (a, _) -> BigDecimal.valueOf(length(text(a[0]))));
        strict(table, "replace", "text, text, text -> text", (a, _) -> replaced(text(a[0]), text(a[1]), text(a[2])));
        strict(table, "text", "any -> text", (a, _) -> Values.text(a[0]));
        strict(table, "number", "text -> decimal", (a, _) -> Values.number(text(a[0])));
        strict(table, "leadingNumber", "text -> decimal", (a, _) -> DecimalArithmetic.leading(Values.trim(text(a[0]))));

        strict(table, "fixed", "decimal, digits -> text", (a, _) -> DecimalArithmetic.fixed(number(a[0]), (int) a[1]));
        strict(table, "format", "date, pattern, language? -> text",
                (a, context) -> CivilDates.format(date(a[0]), text(a[1]), a[2] == null ? context.locale() : Locale.forLanguageTag(text(a[2]))));
        strict(table, "date", "decimal, decimal, decimal -> date", (a, _) -> {
            var parts = Arrays.stream(a).map(value -> DecimalArithmetic.whole(number(value))).toList();
            return parts.contains(null) ? null : CivilDates.of(parts.get(0), parts.get(1), parts.get(2));
        });
        strict(table, "toDate", "text, order -> date", (a, _) -> Values.date(text(a[0]), text(a[1])));
        strict(table, "year", "date -> decimal", (a, _) -> BigDecimal.valueOf(date(a[0]).getYear()));
        strict(table, "month", "date -> decimal", (a, _) -> BigDecimal.valueOf(date(a[0]).getMonthValue()));
        strict(table, "day", "date -> decimal", (a, _) -> BigDecimal.valueOf(date(a[0]).getDayOfMonth()));
        strict(table, "addDays", "date, decimal -> date", (a, _) -> CivilDates.moved(number(a[1]), date(a[0])::plusDays));
        strict(table, "addMonths", "date, decimal -> date", (a, _) -> CivilDates.moved(number(a[1]), date(a[0])::plusMonths));
        strict(table, "addYears", "date, decimal -> date", (a, _) -> CivilDates.moved(number(a[1]), date(a[0])::plusYears));
        strict(table, "days", "date, date -> decimal",
                (a, _) -> BigDecimal.valueOf(date(a[1]).toEpochDay() - date(a[0]).toEpochDay()));
        strict(table, "age", "date, date, unit -> decimal", (a, _) -> CivilDates.age(date(a[0]), date(a[1]), text(a[2])));
        strict(table, "minutes", "text -> decimal", (a, _) -> {
            var minutes = CivilDates.minutes(text(a[0]));
            return minutes == null ? null : BigDecimal.valueOf(minutes);
        });
        strict(table, "elapsed", "date, text, date, text -> decimal", (a, context) ->
                CivilDates.elapsed(date(a[0]), text(a[1]), date(a[2]), text(a[3]), context.zone()));
        return Collections.unmodifiableMap(table);
    }

    private static void special(Map<String, Operator> table, String name, String signature) {
        put(table, name, signature, true, null);
    }

    private static void strict(Map<String, Operator> table, String name, String signature, Body body) {
        put(table, name, signature, false, body);
    }

    private static void open(Map<String, Operator> table, String name, String signature, Body body) {
        put(table, name, signature, true, body);
    }

    /** False when a side is missing. */
    private static void test(Map<String, Operator> table, String name, String signature, BiPredicate<Object, Object> test) {
        open(table, name, signature, (a, _) -> a[0] != null && a[1] != null && test.test(a[0], a[1]));
    }

    private static void order(Map<String, Operator> table, String name, IntPredicate test) {
        strict(table, name, "O, O -> boolean", (a, _) -> test.test(compare(a[0], a[1])));
    }

    private static void number(Map<String, Operator> table, String name, UnaryOperator<BigDecimal> body) {
        strict(table, name, "decimal -> decimal", (a, _) -> body.apply(number(a[0])));
    }

    private static void numbers(Map<String, Operator> table, String name, BinaryOperator<BigDecimal> body) {
        strict(table, name, "decimal, decimal -> decimal", (a, _) -> body.apply(number(a[0]), number(a[1])));
    }

    /** Missing as soon as one entry is missing. */
    private static void complete(Map<String, Operator> table, String name, Function<List<BigDecimal>, BigDecimal> body) {
        strict(table, name, "decimal+ -> decimal", (a, _) -> list(a[0]).contains(null) ? null
                : DecimalArithmetic.limit(body.apply(list(a[0]).stream().map(Operators::number).toList())));
    }

    /** Leaves missing entries out, and is missing when none is left. */
    private static void some(Map<String, Operator> table, String name, String signature, Function<List<Object>, Object> body) {
        strict(table, name, signature, (a, _) -> {
            var values = list(a[0]).stream().filter(Objects::nonNull).toList();
            return values.isEmpty() ? null : body.apply(values);
        });
    }

    private static void words(Map<String, Operator> table, String name, UnaryOperator<String> body) {
        strict(table, name, "text -> text", (a, _) -> body.apply(text(a[0])));
    }

    private static void put(Map<String, Operator> table, String name, String signature, boolean open, Body body) {
        var sides = signature.split(" -> ");
        var parameters = Arrays.stream(sides[0].split(", ")).map(source -> {
            var type = source.replaceAll("[+?]|\\[]", "");
            return new Parameter(type, source.endsWith("[]"), source.endsWith("+"), source.endsWith("?"));
        }).toList();
        table.put(name, new Operator(signature, parameters, sides[1], open, body));
    }

    static boolean same(Object a, Object b) {
        return a instanceof BigDecimal number ? number.compareTo(number(b)) == 0 : a.equals(b);
    }

    @SuppressWarnings("unchecked")
    private static int compare(Object a, Object b) {
        return ((Comparable<Object>) a).compareTo(b);
    }

    private static BigDecimal total(List<Object> values) {
        return values.stream().map(Operators::number).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String joined(String separator, List<Object> values) {
        long length = (long) separator.length() * values.size();
        for (var value : values) length += text(value).length();
        WorkLimit.characters(length);
        return String.join(separator, values.stream().map(Operators::text).toList());
    }

    private static List<Object> pieces(Pattern separator, Object value) {
        if (separator.pattern().isEmpty()) return null;
        var pieces = new ArrayList<Object>();
        for (var piece : separator.split(text(value), -1)) pieces.add(piece.isEmpty() ? null : piece);
        return Collections.unmodifiableList(pieces);
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String slice(String value, BigDecimal from, BigDecimal to) {
        var start = DecimalArithmetic.whole(from);
        int length = length(value);
        var end = to == null ? Integer.valueOf(length) : DecimalArithmetic.whole(to);
        if (start == null || end == null) return null;
        start = Math.clamp(start, 0, length);
        end = Math.clamp(end, start, length);
        int offset = value.offsetByCodePoints(0, start);
        return value.substring(offset, value.offsetByCodePoints(offset, end - start));
    }

    private static String replaced(String value, String find, String with) {
        if (find.isEmpty()) return value;
        long count = 0;
        for (int at = value.indexOf(find); at >= 0; at = value.indexOf(find, at + find.length())) count++;
        WorkLimit.characters(value.length() + count * (with.length() - find.length()));
        return value.replace(find, with);
    }

    static BigDecimal number(Object value) {
        return (BigDecimal) value;
    }

    private static String text(Object value) {
        return (String) value;
    }

    private static LocalDate date(Object value) {
        return (LocalDate) value;
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object value) {
        return (List<Object>) value;
    }
}
