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
package io.github.carlos_emr.carlos.form.engine.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Which answers the paper repeats when it shows the value of an expression or draws a tick for a condition: the answer itself,
 * alone or unchanged beside other text. A total, a part, a comparison of several answers or a choice between two texts repeats
 * nothing, because the reader could not write the answers down again from the paper.
 *
 * <p>The compiler asks which questions can be repeated at all, without a context. The renderer asks for one record.
 */
public final class RepeatedAnswers {
    /** A date can stand in three boxes. It is complete when all three parts are on the paper. */
    enum Part { YEAR, MONTH, DAY }

    static final Set<Part> WHOLE = Set.copyOf(EnumSet.allOf(Part.class));

    private final EvaluationContext scope;
    private final BiConsumer<String, Set<Part>> found;

    private RepeatedAnswers(EvaluationContext scope, BiConsumer<String, Set<Part>> found) {
        this.scope = scope;
        this.found = found;
    }

    /** Questions that these values can repeat, one value alone or several together. */
    public static Set<String> ofValues(Collection<JsonNode> values) {
        var found = new HashMap<String, Set<Part>>();
        var walk = new RepeatedAnswers(null, (question, parts) -> found.computeIfAbsent(question, _ -> EnumSet.noneOf(Part.class)).addAll(parts));
        values.forEach(walk::value);
        found.values().removeIf(parts -> !parts.containsAll(WHOLE));
        return found.keySet();
    }

    /** Questions whose answer is certain where this condition holds. Only for a condition that reads a single question. */
    public static Set<String> ofCondition(JsonNode condition) {
        var questions = new HashSet<String>();
        ofCondition(condition, questions::add);
        return questions;
    }

    static void ofValue(JsonNode value, EvaluationContext scope, BiConsumer<String, Set<Part>> found) {
        new RepeatedAnswers(scope, found).value(value);
    }

    private void value(JsonNode node) {
        value(node, false);
    }

    /** @param one only the first entry of a list is on the paper, and nobody can tell from here which one that is */
    private void value(JsonNode node, boolean one) {
        if (!node.isObject() || node.isEmpty()) return;
        String operator = node.fieldNames().next();
        List<JsonNode> arguments = arguments(node.get(operator));
        switch (operator) {
            case "item", "written" -> answer(node, WHOLE);
            // A list leaves out what it cannot express, so it is certain only when it has every row.
            case "column" -> {
                if (one) return;
                if (scope == null || !scope.column(node.get(operator).asText()).contains(null)) found.accept(node.get(operator).asText(), WHOLE);
            }
            case "items" -> {
                if (!one) arguments.forEach(id -> item(id.asText(), WHOLE));
            }
            case "concat", "join", "text", "trim" -> arguments.forEach(this::value);
            case "first" -> first(arguments);
            case "if" -> chosen(arguments, one);
            case "format" -> format(arguments);
            case "fixed", "round" -> rounded(arguments);
            case "map" -> wording(arguments);
            default -> { }
        }
    }

    private void item(String question, Set<Part> parts) {
        if (scope == null || scope.item(question) != null) found.accept(question, parts);
    }

    /** For a node that is an answer or the text of one. */
    private void answer(JsonNode node, Set<Part> parts) {
        if (scope == null || isAnswered(node)) found.accept(question(node), parts);
    }

    /** The question whose answer or text a node is, null when it is anything else. */
    private static String question(JsonNode node) {
        JsonNode question = node.path(node.has("written") ? "written" : "item");
        return question.isTextual() ? question.asText() : null;
    }

    /** Whether a node is an answer by the rule of the conditions: white space is none. */
    private boolean isAnswered(JsonNode node) {
        return Values.isAnswer(read(node));
    }

    private Object read(JsonNode node) {
        return node.has("written") ? scope.written(question(node)) : scope.item(question(node));
    }

    private static List<JsonNode> arguments(JsonNode operand) {
        return operand.isArray() ? StreamSupport.stream(operand.spliterator(), false).toList() : List.of(operand);
    }

    /** Only the entry that was chosen is on the paper. Behind an entry that may or may not be missing nothing is certain. */
    private void first(List<JsonNode> entries) {
        for (JsonNode entry : entries) {
            if (scope == null || entry == entries.getLast()) {
                value(entry, true);
                continue;
            }
            Boolean missing = isMissing(entry);
            if (missing == null) return;
            if (!missing) {
                value(entry);
                return;
            }
        }
    }

    /** Whether a value is missing, which one that only words an answer is together with the answer. Null when only the expression can tell. */
    private Boolean isMissing(JsonNode node) {
        if (question(node) != null) return read(node) == null;
        if (!node.isObject() || node.isEmpty()) return null;
        String operator = node.fieldNames().next();
        return Set.of("text", "trim", "format", "fixed", "round").contains(operator) ? isMissing(arguments(node.get(operator)).getFirst()) : null;
    }

    /** Words around an answer that is not always there. A condition that asks for more than answers of the record is not decided here. */
    private void chosen(List<JsonNode> arguments, boolean one) {
        if (scope == null) {
            arguments.stream().skip(1).forEach(branch -> value(branch, one));
            return;
        }
        Boolean holds = holds(arguments.getFirst());
        if (holds != null && arguments.size() > (holds ? 1 : 2)) value(arguments.get(holds ? 1 : 2), one);
    }

    /** Whether a condition holds, null when only the expression itself can tell. A missing answer does not hold, so its opposite does. */
    private Boolean holds(JsonNode condition) {
        if (!condition.isObject() || condition.isEmpty()) return null;
        String operator = condition.fieldNames().next();
        List<JsonNode> parts = arguments(condition.get(operator));
        JsonNode first = parts.isEmpty() ? MissingNode.getInstance() : parts.getFirst();
        return switch (operator) {
            case "item" -> scope.item(first.asText()) instanceof Boolean answer ? answer : scope.item(first.asText()) == null ? false : null;
            case "answered" -> question(first) == null ? null : (Boolean) isAnswered(first);
            case "missing" -> question(first) == null ? null : (Boolean) !isAnswered(first);
            case "not" -> opposite(holds(first));
            case "and" -> every(parts, true);
            case "or" -> every(parts, false);
            default -> null;
        };
    }

    private static Boolean opposite(Boolean holds) {
        return holds == null ? null : (Boolean) !holds;
    }

    /** An "and" is decided by one part that does not hold, an "or" by one that holds. */
    private Boolean every(List<JsonNode> parts, boolean and) {
        boolean open = false;
        for (JsonNode part : parts) {
            Boolean holds = holds(part);
            if (holds == null) open = true;
            else if (holds != and) return !and;
        }
        return open ? null : (Boolean) and;
    }

    /** Two digits of a year do not tell the century. */
    private void format(List<JsonNode> arguments) {
        JsonNode item = arguments.getFirst().path("item");
        if (!item.isTextual()) return;
        String pattern = arguments.getLast().asText();
        var parts = EnumSet.noneOf(Part.class);
        if (pattern.contains("yyyy")) parts.add(Part.YEAR);
        if (pattern.contains("M")) parts.add(Part.MONTH);
        if (pattern.contains("d")) parts.add(Part.DAY);
        item(item.asText(), parts);
    }

    private void rounded(List<JsonNode> arguments) {
        JsonNode item = arguments.getFirst().path("item");
        if (!item.isTextual() || !arguments.getLast().isInt()) return;
        if (scope == null || scope.item(item.asText()) instanceof BigDecimal number
                && number.setScale(arguments.getLast().asInt(), RoundingMode.HALF_UP).compareTo(number) == 0) item(item.asText(), WHOLE);
    }

    /** The package may word a code differently, as long as no other code gets the same words. */
    private void wording(List<JsonNode> arguments) {
        JsonNode source = arguments.getFirst();
        if (question(source) == null || arguments.size() < 2) return;
        if (scope == null) {
            answer(source, WHOLE);
            return;
        }
        JsonNode codes = arguments.get(1);
        JsonNode other = arguments.size() > 2 ? arguments.get(2) : MissingNode.getInstance();
        String code = String.valueOf(read(source));
        // An unlisted code can be printed as it is.
        String words = codes.has(code) ? codes.get(code).asText() : source.equals(other) ? code : "";
        long equal = Stream.concat(StreamSupport.stream(codes.spliterator(), false), Stream.of(other)).filter(each -> words.equals(each.asText())).count();
        if (!words.isBlank() && equal == (codes.has(code) ? 1 : 0)) answer(source, WHOLE);
    }

    /** The parts of an {@code and} all hold when it holds. Whoever asks has made sure that it reads one answer only. */
    private static void ofCondition(JsonNode condition, Consumer<String> found) {
        if (!condition.isObject() || condition.isEmpty()) return;
        String operator = condition.fieldNames().next();
        List<JsonNode> arguments = arguments(condition.get(operator));
        switch (operator) {
            case "item" -> found.accept(condition.get(operator).asText());
            case "and" -> arguments.forEach(part -> ofCondition(part, found));
            case "eq" -> {
                JsonNode one = arguments.getFirst();
                JsonNode other = arguments.getLast();
                if (question(one) != null && other.isValueNode()) found.accept(question(one));
                if (question(other) != null && one.isValueNode()) found.accept(question(other));
            }
            case "in" -> {
                JsonNode codes = arguments.getLast();
                if (question(arguments.getFirst()) != null && codes.isArray() && codes.size() == 1 && codes.get(0).isValueNode()) found.accept(question(arguments.getFirst()));
            }
            default -> { }
        }
    }
}
