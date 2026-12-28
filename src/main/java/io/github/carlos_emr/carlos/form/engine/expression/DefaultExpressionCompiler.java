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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Alternative;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Choice;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Some.Taken;
import io.github.carlos_emr.carlos.form.engine.expression.Operators.Operator;
import io.github.carlos_emr.carlos.form.engine.expression.Operators.Parameter;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Compiles the expression language of {@code docs/native-forms/spec/expressions.md} to immutable nodes. Every name,
 * argument count, literal and type is checked here, so evaluation only meets missing values and the work limit.
 */
@Component
public final class DefaultExpressionCompiler implements ExpressionCompiler {
    private static final int DEPTH = 200;
    private static final int NODES = 5000;
    private static final int ARGUMENTS = 1000;
    private static final int LITERAL_DIGITS = 15;
    /** What a database keeps in a date column that has to have a value. */
    private static final Pattern NOTHING_RECORDED = Pattern.compile("0000-00-00( 00:00:00(\\.0+)?)?");
    private static final Set<String> COMPARISONS = Set.of("eq", "ne", "lt", "le", "gt", "ge");
    private static final Set<String> OF_PRESENCE = Set.of("answered", "missing");
    /** Operators that count something in a text and do not give any of it. */
    private static final Set<String> ABOUT_TEXT = Set.of("length", "count");
    /** Operators that leave missing arguments out, so that one of them is enough for a value. The results of if and cases are alternatives too. */
    private static final Set<String> CONTENT_WITH_ONE = Set.of("first", "concat", "join", "sum", "mean", "min", "max");
    private static final String FIELD = "field";
    private static final String RELEASE = "release";
    private static final String ROW = "row";
    private static final String SAVED_BEFORE = "savedBefore";
    private static final Map<String, ValueType> RECORD = Map.of("isNew", ValueType.BOOLEAN, "isReadOnly", ValueType.BOOLEAN,
            "isLatest", ValueType.BOOLEAN, "created", ValueType.DATE, "edited", ValueType.DATE, "author", ValueType.TEXT,
            "id", ValueType.TEXT, "origin", ValueType.TEXT, "page", ValueType.TEXT);

    @Override
    public Expression compile(JsonNode source, ExpressionScope scope, ValueType expected, String file, String pointer)
            throws SpecException {
        var compilation = new Compilation(file);
        var root = compilation.expression(source, new Site(scope, null, false), pointer, 0);
        if (expected != null) compilation.require(root, expected, pointer, "The expression");
        if (root.origin.cut != null) {
            throw new SpecException(Code.COVERAGE, file, root.origin.cut, "shortens a number of somebody or a code, and what is left of it is another number or another code. "
                    + "Give all of it, or write \"part\" instead of \"slice\" where a part is meant, such as an area code");
        }
        return new Compiled(root.type, Collections.unmodifiableSet(compilation.references), List.copyOf(compilation.needs), root.origin.isNumber, root.origin.literals, root.node);
    }

    /** Evaluates to a value of its type, or null. */
    @FunctionalInterface
    private interface Node {
        Object value(Frame frame);
    }

    /**
     * What one evaluation reads: the context, and the row of the innermost loop.
     *
     * @param isStrict whether a comparison with something missing is missing as well, instead of false. It tells whether a condition can be decided
     */
    private record Frame(EvaluationContext context, Map<String, Object> row, WorkLimit work, boolean isStrict) {
        Frame(EvaluationContext context) {
            this(context, null, context.work(), false);
        }

        Frame strict() {
            return new Frame(context, row, work, true);
        }
    }

    private record Compiled(ValueType type, Set<Reference> references, List<Expression.Need> needs, boolean readsNumber, Map<String, String> literals, Node node) implements Expression {
        @Override
        public Object evaluate(EvaluationContext context) {
            return node.value(new Frame(context));
        }
    }

    /**
     * What a value is made of.
     *
     * @param isNumber whether a number of somebody or a code is in it, see {@link ExpressionScope#isNumber}
     * @param cut place of a {@code slice} that shortened such a number, or null. Comparing with the result is harmless, showing it is not
     * @param literals written texts that can be the value, by their place
     */
    private record Origin(boolean isNumber, String cut, Map<String, String> literals) {
        private static final Origin PLAIN = new Origin(false, null, Map.of());

        Origin(boolean isNumber, String cut) {
            this(isNumber, cut, Map.of());
        }

        Origin and(Origin other) {
            if (other == PLAIN || this == PLAIN) return this == PLAIN ? other : this;
            var both = new LinkedHashMap<>(literals);
            both.putAll(other.literals);
            return new Origin(isNumber || other.isNumber, cut == null ? other.cut : cut, Collections.unmodifiableMap(both));
        }

        /** Of a value that is made from these values and is not one of them. */
        Origin changed() {
            return literals.isEmpty() ? this : new Origin(isNumber, cut);
        }
    }

    /** @param fields types of the fields when the value is rows, otherwise null */
    private record Typed(ValueType type, Node node, Rows fields, Origin origin) {
        Typed(ValueType type, Node node) {
            this(type, node, null, Origin.PLAIN);
        }

        Typed(ValueType type, Node node, Origin origin) {
            this(type, node, null, origin);
        }
    }

    /**
     * @param isNumber whether a field is a number of somebody or a code
     * @param group scope inside the repeating group, null for rows of an operation
     * @param name of the repeating group, null for rows of an operation
     * @param selection which rows a condition selects or can select, null without one
     */
    private record Rows(Function<String, ValueType> field, Predicate<String> isNumber, ExpressionScope group, String name,
                        Function<Frame, List<Expression.Selected>> selection) {
        Rows(Function<String, ValueType> field, Predicate<String> isNumber) {
            this(field, isNumber, null, null, null);
        }
    }

    /** Results of {@code map} or {@code bands} with the needs of each, and at last those of the key that finds one of them. */
    private record Table(List<Node> results, List<Alternative> alternatives) {
        Table() {
            this(new ArrayList<>(), new ArrayList<>());
        }
    }

    /** The conditions of {@code if} or {@code cases}. */
    private record Choices(List<Node> conditions) {
        /** Position of the first one that holds, or the place behind the last one. */
        int first(Frame frame) {
            int position = 0;
            while (position < conditions.size() && !Boolean.TRUE.equals(conditions.get(position).value(frame))) position++;
            return position;
        }

        boolean canBeDecided(Frame frame) {
            var strict = frame.strict();
            return conditions.stream().limit(first(frame) + 1L).allMatch(condition -> condition.value(strict) != null);
        }

        /** @param results how many there are: one more than conditions when there is one for the case that none of them holds */
        Function<Frame, Choice> of(int results) {
            return frame -> {
                int position = first(frame);
                return new Choice(position < results ? position : -1, canBeDecided(frame));
            };
        }
    }

    /** Where an expression stands: names in reach, the row type of the innermost loop, and whether it reads a whole group. */
    private record Site(ExpressionScope scope, Rows row, boolean overGroup) {
        Site inside(Rows rows) {
            return rows.group == null ? new Site(scope, rows, overGroup) : new Site(rows.group, rows, true);
        }
    }

    /** State of one compilation. */
    private static final class Compilation {
        private final String file;
        private final Set<Reference> references = new LinkedHashSet<>();
        /** What the part that is being compiled needs, see {@link Expression#needs}. */
        private List<Expression.Need> needs = new ArrayList<>();
        private int nodes;

        Compilation(String file) {
            this.file = file;
        }

        Typed expression(JsonNode source, Site site, String pointer, int depth) throws SpecException {
            count(pointer);
            if (source == null || !source.isObject()) return literal(source, pointer);
            if (depth == DEPTH) throw error(Code.LIMIT, pointer, "An expression can be " + DEPTH + " operators deep");
            var names = source.propertyStream().map(Map.Entry::getKey).filter(name -> !name.equals(FIELD) && !name.equals(RELEASE)).toList();
            if (names.size() != 1) throw error(Code.SCHEMA, pointer, "An expression has exactly one operator");
            var name = names.getFirst();
            var value = source.get(name);
            var at = pointer + '/' + name.replace("~", "~0").replace("/", "~1");
            var field = source.get(FIELD);
            if (field != null && !(field.isTextual() && (name.equals("result") || name.equals("var"))))
                throw error(Code.SCHEMA, pointer + "/field", "Only result and var have a field, which is a name");
            if (name.equals("record") && SAVED_BEFORE.equals(value.textValue())) return savedBefore(source.get(RELEASE), site, pointer + '/' + RELEASE);
            if (source.has(RELEASE)) throw error(Code.SCHEMA, pointer + '/' + RELEASE, "Only the record value savedBefore has a release");
            var reference = reference(name, value, field == null ? null : field.textValue(), site, at);
            return reference != null ? reference : operator(name, value, site, at, depth + 1);
        }

        private void refer(Reference reference) {
            references.add(reference);
            needs.add(reference);
        }

        private void count(String pointer) throws SpecException {
            if (++nodes > NODES) throw error(Code.LIMIT, pointer, "An expression can have " + NODES + " parts");
        }

        private Typed literal(JsonNode source, String pointer) throws SpecException {
            if (source == null || source.isNull()) return constant(ValueType.MISSING, null);
            if (source.isTextual()) return new Typed(ValueType.TEXT, _ -> source.textValue(), new Origin(false, null, Map.of(pointer, source.textValue())));
            if (source.isBoolean()) return constant(ValueType.BOOLEAN, source.booleanValue());
            if (!source.isNumber()) throw error(Code.SCHEMA, pointer, "A literal or an operator is expected");
            var number = DecimalArithmetic.strip(source.decimalValue());
            // The browser reads JSON numbers as binary64, which keeps 15 digits.
            if (number.precision() > LITERAL_DIGITS || number.scale() > LITERAL_DIGITS)
                throw error(Code.SCHEMA, pointer, "A number can have " + LITERAL_DIGITS + " digits");
            return constant(ValueType.DECIMAL, number);
        }

        private static Typed constant(ValueType type, Object value) {
            return new Typed(type, _ -> value);
        }

        // ---- references

        private Typed reference(String name, JsonNode value, String field, Site site, String at) throws SpecException {
            var scope = site.scope;
            return switch (name) {
                case "item" -> read(Kind.ITEM, value, null, at, scope::item, (context, key) -> context.item(key), site);
                case "column" -> read(Kind.COLUMN, value, null, at, scope::column, (context, key) -> context.column(key), site);
                case "written" -> read(Kind.WRITTEN, value, null, at, scope::written, (context, key) -> recorded(context.written(key)), site);
                case "stored" -> read(Kind.STORED, value, null, at, scope::item, (context, key) -> context.stored(key), site);
                case "fact" -> read(Kind.FACT, value, null, at, scope::fact, (context, key) -> context.fact(key), site);
                case "derived" -> read(Kind.DERIVED, value, null, at, scope::derived, (context, key) -> context.derived(key), site);
                case "parameter" -> read(Kind.PARAMETER, value, null, at, scope::parameter, (context, key) -> context.parameter(key), site);
                case "record" -> read(Kind.RECORD, value, null, at, RECORD::get, (context, key) -> context.record(key), site);
                case "result" -> {
                    var typed = read(Kind.RESULT, value, field, at, key -> scope.result(key, field),
                            (context, key) -> context.result(key, field), site);
                    yield new Typed(typed.type, typed.node, new Rows(output -> scope.result(value.textValue(), output),
                            output -> scope.isNumber(new Reference(Kind.RESULT, value.textValue(), output))), typed.origin);
                }
                case "var" -> variable(value, field, site, at);
                case "submission" -> {
                    if (!value.isBoolean() || !value.booleanValue()) throw error(Code.SCHEMA, at, "submission is written as true");
                    refer(new Reference(Kind.SUBMISSION, name, null));
                    yield new Typed(ValueType.TEXT, frame -> read(frame, frame.context.submission()));
                }
                case "items" -> items(value, site, at);
                default -> null;
            };
        }

        /** Reads one named value. */
        private interface Source {
            Object read(EvaluationContext context, String name);
        }

        private Typed read(Kind kind, JsonNode value, String field, String at, Function<String, ValueType> types,
                           Source source, Site site) throws SpecException {
            if (!value.isTextual()) throw error(Code.SCHEMA, at, "A name is expected");
            var name = value.textValue();
            var type = types.apply(name);
            if (type == null) throw error(Code.REFERENCE, at, unknown(kind, name, field, site.scope));
            boolean isOfEveryRow = site.overGroup && site.scope.column(name) != null;
            if (isOfEveryRow && kind == Kind.STORED) {
                throw error(Code.REFERENCE, at, quoted(name, null) + " cannot be read as it was stored while the rows of its group are gone through. Read it in a rule for a question of the group");
            }
            var used = kind == Kind.ITEM && isOfEveryRow ? Kind.COLUMN : kind;
            var reference = new Reference(used, name, field);
            refer(reference);
            return new Typed(type, frame -> read(frame, source.read(frame.context, name)), new Origin(site.scope.isNumber(reference), null));
        }

        /** A question that exists is not unknown, it only cannot be read like this at this place. */
        private static String unknown(Kind kind, String name, String field, ExpressionScope scope) {
            var group = scope.groupOf(name);
            boolean isOfAnswer = kind == Kind.ITEM || kind == Kind.WRITTEN || kind == Kind.STORED;
            if (isOfAnswer && group != null) return quoted(name, null) + " belongs to the repeating group " + quoted(group, null) + ". Read it in a row of this group, or use \"column\" for all rows";
            if (kind == Kind.COLUMN && group == null && scope.item(name) != null) return quoted(name, null) + " is in no repeating group. Read it with \"item\"";
            return "Unknown " + kind.name().toLowerCase(Locale.ROOT) + " " + quoted(name, field);
        }

        /** True for a saved record whose first revision was saved by the earlier program or by a release before this one. */
        private Typed savedBefore(JsonNode source, Site site, String at) throws SpecException {
            var release = source == null ? null : Release.of(source.textValue());
            if (release == null) throw error(Code.SCHEMA, at, "savedBefore needs a release, such as 1.2.0");
            var own = Release.of(site.scope.release());
            if (own != null && release.compareTo(own) > 0) throw error(Code.REFERENCE, at, "is higher than the release of the package");
            refer(new Reference(Kind.RECORD, SAVED_BEFORE, null));
            return new Typed(ValueType.BOOLEAN, frame -> {
                frame.work.spend();
                if ("".equals(frame.context.record("firstRelease"))) return true;
                var first = Release.of((String) frame.context.record("firstRelease"));
                return first == null ? null : first.compareTo(release) < 0;
            });
        }

        private Typed variable(JsonNode value, String field, Site site, String at) throws SpecException {
            if (site.row != null && field != null && ROW.equals(value.textValue())) {
                var type = site.row.field.apply(field);
                if (type == null) throw error(Code.REFERENCE, at, "The row has no field " + quoted(field, null));
                if (site.row.group != null) refer(new Reference(Kind.COLUMN, field, null));
                return new Typed(type, frame -> read(frame, frame.row.get(field)), new Origin(site.row.isNumber.test(field), null));
            }
            var typed = read(Kind.VARIABLE, value, field, at, key -> site.scope.variable(key, field),
                    (context, key) -> member(context.variable(key), field), site);
            return new Typed(typed.type, typed.node, new Rows(output -> site.scope.variable(value.textValue(), output),
                    output -> site.scope.isNumber(new Reference(Kind.VARIABLE, value.textValue(), output))), typed.origin);
        }

        private static String recorded(String text) {
            return text == null || NOTHING_RECORDED.matcher(text).matches() ? null : text;
        }

        private static Object member(Object value, String field) {
            if (field == null) return value;
            return value instanceof Map<?, ?> row ? row.get(field) : null;
        }

        private Typed items(JsonNode value, Site site, String at) throws SpecException {
            if (!value.isArray() || value.isEmpty()) throw error(Code.SCHEMA, at, "A list of names is expected");
            var types = new Unifier();
            var nodes = new ArrayList<Node>();
            for (int i = 0; i < value.size(); i++) {
                count(at + '/' + i);
                var item = read(Kind.ITEM, value.get(i), null, at + '/' + i, site.scope::item, (context, key) -> context.item(key), site);
                if (item.type.isList()) throw error(Code.TYPE, at + '/' + i, "A single answer is expected");
                types.add(item, at + '/' + i);
                nodes.add(item.node);
            }
            return new Typed(types.type.list(), frame -> values(nodes, frame), types.origin);
        }

        /** An empty text of the chart or of a record is missing. */
        private static Object read(Frame frame, Object value) {
            frame.work.spend();
            if (value instanceof List<?> list) return list.stream().map(entry -> "".equals(entry) ? null : (Object) entry).toList();
            return "".equals(value) ? null : value;
        }

        // ---- operators

        private Typed operator(String name, JsonNode value, Site site, String at, int depth) throws SpecException {
            var operator = Operators.TABLE.get(name);
            if (operator == null) throw error(Code.SCHEMA, at, "Unknown operator " + quoted(name, null));
            var sources = arguments(value, at);
            return switch (name) {
                case "rows" -> {
                    limit(name, sources, 1, 1, at);
                    yield rows(sources.getFirst(), site, depth);
                }
                case "where", "each", "countRows" -> loop(name, sources, site, at, depth);
                case "in" -> in(sources, site, at, depth);
                case "map" -> map(sources, site, at, depth);
                case "bands" -> bands(sources, site, at, depth);
                case "cases" -> cases(sources, site, at, depth);
                default -> call(name, operator, sources, site, at, depth);
            };
        }

        /** One argument with its position. */
        private record Argument(JsonNode source, String pointer) { }

        private static List<Argument> arguments(JsonNode value, String at) {
            if (!value.isArray()) return List.of(new Argument(value, at));
            var result = new ArrayList<Argument>();
            for (int i = 0; i < value.size(); i++) result.add(new Argument(value.get(i), at + '/' + i));
            return result;
        }

        private void limit(String name, List<Argument> sources, int least, int most, String at) throws SpecException {
            if (sources.size() < least || sources.size() > most)
                throw error(Code.SCHEMA, at, name + " takes " + (least == most ? "" + least : least + " to " + most)
                        + (most == 1 ? " argument" : " arguments") + ", found " + sources.size());
        }

        private Typed call(String name, Operator operator, List<Argument> sources, Site site, String at, int depth)
                throws SpecException {
            var parameters = operator.parameters();
            var last = parameters.getLast();
            limit(name, sources, parameters.size() - (last.optional() ? 1 : 0), last.many() ? ARGUMENTS : parameters.size(), at);
            var generic = new Unifier();
            var nodes = new ArrayList<Node>();
            var around = needs;
            var alternatives = new ArrayList<Alternative>();
            // A value can be recorded in a result of if whatever its condition finds, so the condition does not count.
            boolean isChoice = name.equals("if");
            boolean isOneEnough = CONTENT_WITH_ONE.contains(name) || isChoice;
            for (int i = 0; i < sources.size(); i++) {
                var parameter = parameters.get(Math.min(i, parameters.size() - 1));
                if (isOneEnough) needs = new ArrayList<>();
                nodes.add(argument(name, parameter, sources.get(i), generic, site, depth));
                if (isOneEnough && !(isChoice && i == 0)) alternatives.addAll(alternatives(nodes.getLast(), sources.get(i).source.has("items"), site));
            }
            needs = around;
            Choices choices = isChoice ? new Choices(nodes.subList(0, 1)) : null;
            if (isOneEnough) needs.add(new Expression.Some(List.copyOf(alternatives), isChoice ? Taken.CHOSEN : name.equals("first") ? Taken.FIRST : Taken.ALL, isChoice ? alone(choices.of(2), site) : null));
            var type = result(operator.result(), generic);
            return new Typed(type, switch (name) {
                case "and" -> decide(nodes, false);
                case "or" -> decide(nodes, true);
                case "if" -> frame -> {
                    frame.work.spend();
                    return frame.isStrict && !choices.canBeDecided(frame) ? null : nodes.get(1 + choices.first(frame)).value(frame);
                };
                default -> apply(operator, nodes, OF_PRESENCE.contains(name));
            }, origin(name, type, generic.origin, at));
        }

        /** What the argument that was compiled last needs, as an alternative. Every answer of a list of answers is one of its own. */
        private List<Alternative> alternatives(Node node, boolean isOfAnswers, Site site) {
            if (!isOfAnswers) return List.of(new Alternative(List.copyOf(needs), alone(node::value, site)));
            var each = new ArrayList<Alternative>();
            for (var need : needs) {
                int position = each.size();
                each.add(new Alternative(List.of(need), alone(frame -> ((List<?>) node.value(frame)).get(position), site)));
            }
            return each;
        }

        /** A part of an expression without the rest. Inside of a loop every row gives another value, so there is no single one. */
        private static <T> Function<EvaluationContext, T> alone(Function<Frame, T> part, Site site) {
            return site.row == null ? context -> part.apply(new Frame(context)) : null;
        }

        /** The origin of a result: that of its arguments, unless it only says something about them. */
        private static Origin origin(String name, ValueType type, Origin arguments, String at) {
            boolean isStatement = type == ValueType.BOOLEAN || type == ValueType.DATE || ABOUT_TEXT.contains(name);
            if (isStatement) return Origin.PLAIN;
            if (name.equals("if") || name.equals("first")) return arguments;
            return name.equals("slice") && arguments.isNumber && arguments.cut == null ? new Origin(true, at) : arguments.changed();
        }

        private Node argument(String name, Parameter parameter, Argument source, Unifier generic, Site site, int depth)
                throws SpecException {
            if (isLiteral(parameter.type())) {
                var value = literalArgument(parameter.type(), source);
                return _ -> value;
            }
            var typed = expression(source.source, site, source.pointer, depth);
            boolean list = typed.type.isList();
            boolean fits = list ? parameter.list() || parameter.many() : !parameter.list() || typed.type == ValueType.MISSING;
            if (typed.type == ValueType.ROWS || !fits)
                throw error(Code.TYPE, source.pointer, name + ": " + (parameter.list() ? "a list" : "a single value")
                        + " is expected, found " + name(typed.type));
            var plain = list ? typed.type.element() : typed.type;
            generic.add(typed.origin);
            switch (parameter.type()) {
                case "any" -> { }
                case "T", "O" -> {
                    if (typed.type == ValueType.MISSING && COMPARISONS.contains(name))
                        throw error(Code.TYPE, source.pointer, name + " cannot compare with null, use missing");
                    if (parameter.type().equals("O") && plain == ValueType.BOOLEAN)
                        throw error(Code.TYPE, source.pointer, name + ": yes and no have no order");
                    generic.add(new Typed(plain, typed.node), source.pointer);
                }
                default -> require(new Typed(plain, typed.node), ValueType.valueOf(parameter.type().toUpperCase(Locale.ROOT)), source.pointer, name);
            }
            return typed.node;
        }

        private static ValueType result(String type, Unifier generic) {
            return switch (type) {
                case "T", "O" -> generic.type;
                case "T[]" -> generic.type.list();
                case "text[]" -> ValueType.TEXTS;
                default -> ValueType.valueOf(type.toUpperCase(Locale.ROOT));
            };
        }

        /** @param isOfPresence whether the operator asks whether something is missing, so that the answer is certain when it is */
        private static Node apply(Operator operator, List<Node> nodes, boolean isOfPresence) {
            var parameters = operator.parameters();
            int single = parameters.size() - (parameters.getLast().many() ? 1 : 0);
            boolean many = single < parameters.size();
            return frame -> {
                frame.work.spend();
                var arguments = new Object[parameters.size()];
                for (int i = 0; i < single && i < nodes.size(); i++) {
                    arguments[i] = nodes.get(i).value(frame);
                    if (arguments[i] == null && (!operator.open() || frame.isStrict && !isOfPresence)) return null;
                }
                if (many) arguments[single] = values(nodes.subList(single, nodes.size()), frame);
                var result = operator.body().apply(arguments, frame.context);
                return "".equals(result) ? null : result;
            };
        }

        /** Values of all arguments, with the entries of a list in its place. */
        private static List<Object> values(List<Node> nodes, Frame frame) {
            var values = new ArrayList<Object>(nodes.size());
            for (var node : nodes) {
                var value = node.value(frame);
                if (value instanceof List<?> list) values.addAll(list);
                else values.add(value);
            }
            return Collections.unmodifiableList(values);
        }

        /** {@code and} and {@code or}: the deciding value wins, otherwise a missing entry makes the result missing. */
        private static Node decide(List<Node> nodes, boolean deciding) {
            return frame -> {
                frame.work.spend();
                Boolean result = !deciding;
                for (var node : nodes) {
                    var value = node.value(frame);
                    for (var entry : value instanceof List<?> list ? list : Collections.singletonList(value)) {
                        if (entry == null) result = null;
                        else if (entry.equals(deciding)) return deciding;
                    }
                }
                return result;
            };
        }

        // ---- selection

        private Typed in(List<Argument> sources, Site site, String at, int depth) throws SpecException {
            limit("in", sources, 2, 2, at);
            var generic = new Unifier();
            var value = plain("in", sources.getFirst(), site, depth);
            generic.add(value, sources.getFirst().pointer);
            var choices = sources.getLast();
            Node list;
            if (choices.source.isArray()) {
                if (choices.source.isEmpty()) throw error(Code.SCHEMA, choices.pointer, "in needs at least one choice");
                var constants = new ArrayList<Object>();
                for (var choice : arguments(choices.source, choices.pointer)) {
                    count(choice.pointer);
                    if (choice.source.isNull() || choice.source.isContainerNode()) throw error(Code.SCHEMA, choice.pointer, "A choice is a literal");
                    var literal = literal(choice.source, choice.pointer);
                    generic.add(literal, choice.pointer);
                    constants.add(literal.node.value(null));
                }
                list = _ -> constants;
            } else {
                list = argument("in", new Parameter("T", true, false, false), choices, generic, site, depth);
            }
            return new Typed(ValueType.BOOLEAN, frame -> {
                frame.work.spend();
                var wanted = value.node.value(frame);
                if (wanted == null && frame.isStrict) return null;
                var entries = wanted == null ? null : Operators.list(list.value(frame));
                return entries != null && entries.stream().anyMatch(entry -> entry != null && Operators.same(entry, wanted));
            });
        }

        private Typed map(List<Argument> sources, Site site, String at, int depth) throws SpecException {
            limit("map", sources, 2, 3, at);
            var around = needs;
            needs = new ArrayList<>();
            var value = plain("map", sources.getFirst(), site, depth);
            var key = alternatives(value.node, false, site);
            if (value.type == ValueType.DATE) throw error(Code.TYPE, sources.getFirst().pointer, "map: a text, a number or a yes/no value is expected");
            var table = sources.get(1);
            if (!table.source.isObject() || table.source.isEmpty()) throw error(Code.SCHEMA, table.pointer, "map needs an object with results by code");
            var generic = new Unifier();
            var found = new Table();
            var positions = new HashMap<String, Integer>();
            for (var entry : table.source.properties()) {
                var pointer = table.pointer + '/' + entry.getKey().replace("~", "~0").replace("/", "~1");
                if (!canonical(entry.getKey(), value.type)) throw error(Code.TYPE, pointer, "map: the code is not a plain " + name(value.type));
                positions.put(entry.getKey(), found.results.size());
                add(found, "map", new Argument(entry.getValue(), pointer), generic, site, depth);
            }
            int other = sources.size() < 3 ? -1 : found.results.size();
            if (other >= 0) add(found, "map", sources.get(2), generic, site, depth);
            found.alternatives.addAll(key);
            needs = around;
            return find(value.node, found, code -> positions.getOrDefault(code instanceof BigDecimal number ? DecimalArithmetic.strip(number).toPlainString() : code.toString(), other), generic, site);
        }

        private void add(Table table, String name, Argument source, Unifier generic, Site site, int depth) throws SpecException {
            needs = new ArrayList<>();
            table.results.add(result(name, source, generic, site, depth));
            table.alternatives.addAll(alternatives(table.results.getLast(), false, site));
        }

        /** @param position of the result for the value of a key, -1 for none */
        private Typed find(Node key, Table table, ToIntFunction<Object> position, Unifier generic, Site site) {
            ToIntFunction<Frame> found = frame -> {
                var value = key.value(frame);
                return value == null ? -1 : position.applyAsInt(value);
            };
            needs.add(new Expression.Some(List.copyOf(table.alternatives), Taken.KEYED, alone(frame -> new Choice(found.applyAsInt(frame), key.value(frame.strict()) != null), site)));
            return new Typed(generic.type, frame -> {
                frame.work.spend();
                int at = found.applyAsInt(frame);
                return at < 0 ? null : table.results.get(at).value(frame);
            }, generic.origin);
        }

        private static boolean canonical(String code, ValueType type) {
            return switch (type) {
                case DECIMAL -> {
                    var number = DecimalArithmetic.parse(code);
                    yield number != null && DecimalArithmetic.strip(number).toPlainString().equals(code);
                }
                case BOOLEAN -> code.equals("true") || code.equals("false");
                default -> true;
            };
        }

        private Typed bands(List<Argument> sources, Site site, String at, int depth) throws SpecException {
            limit("bands", sources, 2, 3, at);
            var around = needs;
            needs = new ArrayList<>();
            var value = plain("bands", sources.getFirst(), site, depth);
            var key = alternatives(value.node, false, site);
            require(value, ValueType.DECIMAL, sources.getFirst().pointer, "bands");
            var table = sources.get(1);
            var generic = new Unifier();
            var minimums = new ArrayList<BigDecimal>();
            var found = new Table();
            for (var pair : pairs("bands", table)) {
                count(pair.pointer);
                var minimum = pair.source.get(0);
                if (!minimum.isNumber()) throw error(Code.SCHEMA, pair.pointer + "/0", "The minimum of a band is a number");
                var least = (BigDecimal) literal(minimum, pair.pointer + "/0").node.value(null);
                if (!minimums.isEmpty() && least.compareTo(minimums.getLast()) <= 0)
                    throw error(Code.SCHEMA, pair.pointer + "/0", "Bands are listed in ascending order");
                minimums.add(least);
                add(found, "bands", new Argument(pair.source.get(1), pair.pointer + "/1"), generic, site, depth);
            }
            int below = sources.size() < 3 ? -1 : minimums.size();
            if (below >= 0) add(found, "bands", sources.get(2), generic, site, depth);
            found.alternatives.addAll(key);
            needs = around;
            return find(value.node, found, number -> {
                int band = minimums.size() - 1;
                while (band >= 0 && ((BigDecimal) number).compareTo(minimums.get(band)) < 0) band--;
                return band < 0 ? below : band;
            }, generic, site);
        }

        private Typed cases(List<Argument> sources, Site site, String at, int depth) throws SpecException {
            limit("cases", sources, 1, ARGUMENTS, at);
            var generic = new Unifier();
            var conditions = new ArrayList<Node>();
            var results = new ArrayList<Node>();
            var around = needs;
            var alternatives = new ArrayList<Alternative>();
            for (var source : sources) {
                needs = new ArrayList<>();
                if (source.source.isArray()) {
                    if (source.source.size() != 2) throw error(Code.SCHEMA, source.pointer, "A case is a condition and a result");
                    var condition = plain("cases", new Argument(source.source.get(0), source.pointer + "/0"), site, depth);
                    require(condition, ValueType.BOOLEAN, source.pointer + "/0", "cases");
                    conditions.add(condition.node);
                    needs = new ArrayList<>();
                    results.add(result("cases", new Argument(source.source.get(1), source.pointer + "/1"), generic, site, depth));
                } else if (source == sources.getLast() && !conditions.isEmpty()) {
                    results.add(result("cases", source, generic, site, depth));
                } else {
                    throw error(Code.SCHEMA, source.pointer, "A case is a condition and a result");
                }
                alternatives.addAll(alternatives(results.getLast(), false, site));
            }
            needs = around;
            var choices = new Choices(conditions);
            needs.add(new Expression.Some(List.copyOf(alternatives), Taken.CHOSEN, alone(choices.of(results.size()), site)));
            return new Typed(generic.type, frame -> {
                frame.work.spend();
                int position = choices.first(frame);
                return position == results.size() || frame.isStrict && !choices.canBeDecided(frame) ? null : results.get(position).value(frame);
            }, generic.origin);
        }

        private List<Argument> pairs(String name, Argument table) throws SpecException {
            var pairs = table.source.isArray() ? arguments(table.source, table.pointer) : List.<Argument>of();
            if (pairs.isEmpty()) throw error(Code.SCHEMA, table.pointer, name + " needs a list of pairs");
            for (var pair : pairs)
                if (!pair.source.isArray() || pair.source.size() != 2) throw error(Code.SCHEMA, pair.pointer, name + ": a pair is expected");
            return pairs;
        }

        private Typed plain(String name, Argument source, Site site, int depth) throws SpecException {
            var typed = expression(source.source, site, source.pointer, depth);
            if (typed.type.isList()) throw error(Code.TYPE, source.pointer, name + ": a single value is expected, found " + name(typed.type));
            return typed;
        }

        private Node result(String name, Argument source, Unifier generic, Site site, int depth) throws SpecException {
            var typed = plain(name, source, site, depth);
            generic.add(typed, source.pointer);
            return typed.node;
        }

        // ---- rows

        /** Rows are written as the name of a repeating group, or come from an operation, a variable or a filter. */
        private Typed rows(Argument source, Site site, int depth) throws SpecException {
            if (source.source.isTextual()) {
                var group = source.source.textValue();
                var inside = site.scope.isGroup(group) ? site.scope.inside(group) : null;
                if (inside == null) throw error(Code.REFERENCE, source.pointer, "Unknown repeating group " + quoted(group, null));
                refer(new Reference(Kind.GROUP, group, null));
                return new Typed(ValueType.ROWS, frame -> {
                    frame.work.spend();
                    return frame.context.rows(group);
                }, new Rows(inside::item, item -> inside.isNumber(new Reference(Kind.ITEM, item, null)), inside, group, null), Origin.PLAIN);
            }
            var typed = expression(source.source, site, source.pointer, depth);
            if (typed.type != ValueType.ROWS) throw error(Code.TYPE, source.pointer, "Rows are expected, found " + name(typed.type));
            return typed;
        }

        private Typed loop(String name, List<Argument> sources, Site site, String at, int depth) throws SpecException {
            limit(name, sources, name.equals("countRows") ? 1 : 2, 2, at);
            var rows = rows(sources.getFirst(), site, depth);
            var around = needs;
            needs = new ArrayList<>();
            var body = sources.size() < 2 ? null : plain(name, sources.getLast(), site.inside(rows.fields), depth);
            if (body != null && !name.equals("each")) require(body, ValueType.BOOLEAN, sources.getLast().pointer, name);
            var ofBody = needs;
            needs = around;
            boolean group = rows.fields.group != null;
            if (name.equals("each")) {
                if (body.type == ValueType.MISSING) throw error(Code.TYPE, sources.getLast().pointer, "each: a value is expected");
                if (group && rows.fields.selection != null) needs.add(new Expression.OfRows(rows.fields.name, List.copyOf(ofBody), alone(rows.fields.selection, site)));
                else needs.addAll(ofBody);
                return new Typed(body.type.list(), frame -> entries(rows.node, frame).stream()
                        .map(row -> body.node.value(at(frame, row, group))).toList(), body.origin);
            }
            Function<Frame, List<Map<String, Object>>> chosen = frame -> entries(rows.node, frame).stream()
                    .filter(row -> body == null || Boolean.TRUE.equals(body.node.value(at(frame, row, group)))).toList();
            if (name.equals("countRows")) return new Typed(ValueType.DECIMAL, frame -> BigDecimal.valueOf(chosen.apply(frame).size()));
            var fields = new Rows(rows.fields.field, rows.fields.isNumber, rows.fields.group, rows.fields.name, frame -> select(rows, body.node, frame));
            return new Typed(ValueType.ROWS, chosen::apply, fields, Origin.PLAIN);
        }

        /** The rows for which a condition holds, and those for which nobody knows it. */
        private static List<Expression.Selected> select(Typed rows, Node condition, Frame frame) {
            var selection = rows.fields.selection;
            var before = selection != null ? selection.apply(frame) : entries(rows.node, frame).stream().map(row -> new Expression.Selected(row, true, false)).toList();
            boolean group = rows.fields.group != null;
            return before.stream().map(each -> new Expression.Selected(each.row(), each.isChosen() && Boolean.TRUE.equals(condition.value(at(frame, each.row(), group))),
                    isOpen(each, condition.value(at(frame.strict(), each.row(), group))))).filter(each -> each.isChosen() || each.isOpen()).toList();
        }

        private static boolean isOpen(Expression.Selected before, Object holds) {
            return holds == null || before.isOpen() && holds.equals(true);
        }

        @SuppressWarnings("unchecked")
        private static List<Map<String, Object>> entries(Node node, Frame frame) {
            frame.work.spend();
            var rows = (List<Map<String, Object>>) node.value(frame);
            return rows == null ? List.of() : rows;
        }

        private static Frame at(Frame frame, Map<String, Object> row, boolean group) {
            return new Frame(group ? frame.context.at(row) : frame.context, row, frame.work, frame.isStrict);
        }

        // ---- literals of the operator table

        private static boolean isLiteral(String type) {
            return switch (type) {
                case "digits", "size", "character", "order", "unit", "pattern", "language" -> true;
                default -> false;
            };
        }

        private Object literalArgument(String type, Argument source) throws SpecException {
            count(source.pointer);
            var node = source.source;
            var text = node.textValue();
            return switch (type) {
                case "digits" -> whole(node, 0, 20, source.pointer);
                case "size" -> whole(node, 1, 1000, source.pointer);
                case "character" -> {
                    if (text == null || text.codePointCount(0, text.length()) != 1) throw error(Code.SCHEMA, source.pointer, "One character is expected");
                    yield text;
                }
                case "order" -> oneOf(CivilDates.ORDERS, text, source.pointer);
                case "unit" -> oneOf(CivilDates.UNITS, text, source.pointer);
                case "language" -> oneOf(CivilDates.LANGUAGES, text, source.pointer);
                default -> {
                    if (text == null || !CivilDates.isPattern(text))
                        throw error(Code.SCHEMA, source.pointer, "A date pattern of yyyy yy MM M MMM MMMM dd d and separators is expected");
                    yield text;
                }
            };
        }

        private Integer whole(JsonNode node, int least, int most, String pointer) throws SpecException {
            if (!node.isNumber() || !(DecimalArithmetic.whole(node.decimalValue()) instanceof Integer value) || value < least || value > most)
                throw error(Code.SCHEMA, pointer, "A whole number from " + least + " to " + most + " is expected");
            return value;
        }

        private String oneOf(List<String> choices, String text, String pointer) throws SpecException {
            if (text == null || !choices.contains(text)) throw error(Code.SCHEMA, pointer, "One of " + String.join(", ", choices) + " is expected");
            return text;
        }

        // ---- types

        void require(Typed typed, ValueType expected, String pointer, String name) throws SpecException {
            if (typed.type != expected && typed.type != ValueType.MISSING)
                throw error(Code.TYPE, pointer, name + ": " + name(expected) + " is expected, found " + name(typed.type));
        }

        /** Finds the one type that several arguments share, and what they are made of together. */
        private final class Unifier {
            private ValueType type = ValueType.MISSING;
            private Origin origin = Origin.PLAIN;

            void add(Typed next, String pointer) throws SpecException {
                add(next.origin);
                if (type == ValueType.MISSING) type = next.type;
                else if (next.type != type && next.type != ValueType.MISSING)
                    throw error(Code.TYPE, pointer, name(type) + " is expected, found " + name(next.type));
            }

            void add(Origin next) {
                origin = origin.and(next);
            }
        }

        private static String name(ValueType type) {
            return switch (type) {
                case ROWS -> "rows";
                case MISSING -> "null";
                default -> type.isList() ? "a list of " + name(type.element()) : type.name().toLowerCase(Locale.ROOT);
            };
        }

        private static String quoted(String name, String field) {
            var text = field == null ? name : name + "." + field;
            return '"' + (text.length() > 100 ? text.substring(0, 100) + "..." : text) + '"';
        }

        private SpecException error(Code code, String pointer, String message) {
            return new SpecException(code, file, pointer, message);
        }
    }
}
