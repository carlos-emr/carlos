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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Port;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Asset;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.awt.Dimension;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Checks and compiles the parts that all files share: expressions, wording, and references to questions and media. */
final class Checker {
    /** Parts of all expressions of one file. A form of this size can be evaluated several times within the limit of one request. */
    private static final int MAX_PARTS = 20_000;
    private static final Pattern BLANKS = Pattern.compile("\\s+");
    private static final Pattern PLACE = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_.-]*)}");

    private final ExpressionCompiler expressions;
    private final PackageScope scope;
    private final Map<String, Cursor> locales;
    private final String language;
    private final PackageFiles files;
    private final Findings findings;
    private final Expression unknown;
    private final Map<String, Expression> compiled = new LinkedHashMap<>();
    private int parts;

    /** @param locales the locale files by language */
    Checker(ExpressionCompiler expressions, PackageScope scope, Map<String, Cursor> locales, String language, PackageFiles files, Findings findings) throws SpecException {
        this.expressions = expressions;
        this.scope = scope;
        this.locales = locales;
        this.language = language;
        this.files = files;
        this.findings = findings;
        this.unknown = expressions.compile(NullNode.getInstance(), scope, null, "", "");
    }

    /** A checker for another file, with its own list of expressions and its own limit. */
    Checker another() throws SpecException {
        return new Checker(expressions, scope, locales, language, files, findings);
    }

    /** Takes every entry on its own, so that a problem in one does not hide the problems of the others. */
    void each(Cursor list, Entry entry) {
        for (var at : list.entries()) findings.attempt(() -> entry.take(at));
    }

    /** @see Findings#attempt(Cursor, Findings.Step) */
    void attempt(Cursor usedBy, Findings.Step step) {
        findings.attempt(usedBy, step);
    }

    /** Whether everything so far is right, so that a rule about several parts can be checked. */
    boolean isSound() {
        return findings.isEmpty();
    }

    @FunctionalInterface
    interface Entry {
        void take(Cursor at) throws SpecException;
    }

    /** Names of the package without a row or variables. */
    PackageScope scope() {
        return scope;
    }

    /** Another part of the package uses this one. */
    void use(Cursor part) {
        findings.use(part);
    }

    /** Every compiled expression by its pointer. An expression that was checked for several uses is the last one. */
    Map<String, Expression> compiled() {
        return compiled;
    }

    // ---- expressions

    /** @return null when there is no such entry; for one with a problem, which is kept, a value of any type */
    Expression expression(Cursor at, PackageScope scope, ValueType expected) {
        if (!at.exists()) return null;
        var expression = findings.get(() -> compile(at, scope, expected));
        return expression == null ? unknown : expression;
    }

    boolean isUnknown(Expression expression) {
        return expression == unknown;
    }

    private Expression compile(Cursor at, PackageScope scope, ValueType expected) throws SpecException {
        parts += parts(at.node());
        if (parts > MAX_PARTS) throw at.error(Code.LIMIT, "All expressions of a file together can have " + MAX_PARTS + " parts");
        String pointer = at.pointer();
        var expression = expressions.compile(at.node(), scope, expected, at.file(), pointer);
        compiled.put(pointer, expression);
        return expression;
    }

    Expression condition(Cursor at, PackageScope scope) {
        return expression(at, scope, ValueType.BOOLEAN);
    }

    /** An expression whose result can be shown: one value or a list of values. */
    Expression shown(Cursor at, PackageScope scope) throws SpecException {
        var expression = expression(at, scope, null);
        if (expression != null && expression.type() == ValueType.ROWS) throw at.error(Code.TYPE, "Rows cannot be shown as a value, name a field");
        return expression;
    }

    /** Never null. A constant null is no rows either, because nothing would tell what its fields are. */
    Expression rows(Cursor at, PackageScope scope) throws SpecException {
        var expression = at.exists() ? compile(at, scope, ValueType.ROWS) : null;
        if (expression == null || expression.type() != ValueType.ROWS) throw at.error(Code.TYPE, "needs the rows of a repeating group or of an operation result");
        return expression;
    }

    /**
     * An expression whose result can become the answer, never null. An original text column that is read as a number or date also takes
     * any other text.
     */
    Expression answer(Cursor at, PackageScope scope, Question question) throws SpecException {
        var expression = expression(at, scope, null);
        if (expression == null) throw at.error(Code.SCHEMA, "is missing");
        var type = expression.type();
        boolean text = question.type() == Question.Type.STRING || question.type() == Question.Type.TEXT;
        if (type != ValueType.MISSING && type != question.valueType() && !(text && type == ValueType.TEXT)) {
            throw at.error(Code.TYPE, "gives " + type.name().toLowerCase(Locale.ROOT) + ", but \"" + question.linkId() + "\" takes " + question.valueType().name().toLowerCase(Locale.ROOT));
        }
        if (question.type() == Question.Type.CHOICE) codes(at, expression, question);
        if (expression.readsNumber()) this.scope.names().numbers().add(question.linkId());
        return expression;
    }

    /** The clinician could not save a calculated answer that is no option, and could not correct it either. */
    private void codes(Cursor at, Expression expression, Question question) {
        var results = new LinkedHashMap<>(expression.literals());
        // A derived value that is the whole answer gives its results too.
        if (at.node().path("derived").isTextual()) results.putAll(compiled.getOrDefault("/derived/" + at.text("derived", null) + "/value", unknown).literals());
        results.forEach((place, code) -> {
            if (question.options().stream().noneMatch(option -> option.code().equals(code))) {
                findings.add(new SpecException(Code.REFERENCE, at.file(), place, "gives \"" + code + "\", which is not a code of \"" + question.linkId() + '"'));
            }
        });
    }

    private static int parts(JsonNode node) {
        int count = 1;
        if (node.isContainerNode()) for (var entry : node) count += parts(entry);
        return count;
    }

    /** Adds every question that an expression reads, also through a whole repeating group. */
    static void questions(Expression expression, PackageScope scope, Set<String> result) {
        if (expression == null) return;
        for (var reference : expression.references()) {
            switch (reference.kind()) {
                case ITEM, WRITTEN, COLUMN -> result.add(reference.name());
                case GROUP -> result.addAll(scope.names().groups().get(reference.name()).items());
                default -> { }
            }
        }
    }

    // ---- wording

    Message message(Cursor at, PackageScope scope) throws SpecException {
        if (!at.exists()) return null;
        if (at.node().isTextual()) return Message.of(at.text());
        if (at.at("value").exists()) return new Message(null, null, shown(at.at("value"), scope), Map.of());
        String key = at.text("text", null);
        var values = new LinkedHashMap<String, Expression>();
        for (var value : at.at("with").entries()) values.put(value.key(), shown(value, scope));
        if (!locales.containsKey(language) || !words(language).at(key).exists()) {
            throw at.at("text").error(Code.REFERENCE, "The wording \"" + key + "\" is missing in the locale file for " + language);
        }
        var said = new HashMap<String, Set<String>>();
        for (var locale : locales.keySet()) {
            var words = words(locale).at(key);
            if (!words.exists()) {
                findings.miss(words(locale), key);
                continue;
            }
            findings.use(words);
            var places = PLACE.matcher(words.text());
            while (places.find()) {
                if (!values.containsKey(places.group(1))) {
                    throw at.error(Code.REFERENCE, "The wording \"" + key + "\" for " + locale + " needs a value for {" + places.group(1) + '}');
                }
                said.computeIfAbsent(places.group(1), _ -> new HashSet<>()).add(locale);
            }
        }
        for (var value : at.at("with").entries()) {
            var languages = said.getOrDefault(value.key(), Set.of());
            if (languages.isEmpty()) findings.hint(value, "is used by no language of \"" + key + '"');
            else for (var locale : locales.keySet()) {
                var words = words(locale).at(key);
                if (words.exists() && !languages.contains(locale)) findings.hint(words, "does not say {" + value.key() + "}, which another language of this wording says");
            }
        }
        return new Message(null, key, null, values);
    }

    /** Languages in which the package has words, the one of its questions among them. */
    Set<String> languages() {
        var all = new TreeSet<>(locales.keySet());
        all.add(language);
        return all;
    }

    /** Language of the questions. */
    String language() {
        return language;
    }

    /** What a message says in one language. A message with values stands for itself, because nobody knows yet what they are. */
    String wording(JsonNode message, String language) {
        if (message.isTextual()) return message.textValue();
        String key = message.path("text").textValue();
        if (key == null || message.has("with")) return message.toString();
        return Stream.of(language, this.language).filter(locales::containsKey).map(locale -> words(locale).text(key, null)).filter(Objects::nonNull).findFirst().orElse(key);
    }

    /** What a message, the history and a report call the question. Every other space is left out. */
    String name(Question question, String language) {
        var label = question.control().source().path("label");
        String name = question.text() != null && !question.text().isBlank() ? question.text() : label.isMissingNode() ? question.linkId() : wording(label, language);
        return BLANKS.matcher(name.strip()).replaceAll(" ");
    }

    private Cursor words(String locale) {
        return locales.get(locale).at("messages");
    }

    // ---- references

    Question question(Cursor at) throws SpecException {
        var question = scope.names().questions().get(at.text());
        if (question == null) throw at.unknown("question");
        return question;
    }

    List<String> questions(Cursor list) throws SpecException {
        var result = new ArrayList<String>();
        for (var entry : list.entries()) result.add(question(entry).linkId());
        return List.copyOf(result);
    }

    /** Scope for a rule about these questions: the row when all are in the same repeating group. */
    PackageScope place(List<String> items) {
        var groups = items.stream().map(item -> scope.names().questions().get(item).group()).distinct().toList();
        return groups.size() == 1 && groups.getFirst() != null ? scope.inside(groups.getFirst()) : scope;
    }

    Asset asset(Cursor at, boolean picture) throws SpecException {
        var asset = files.media().get(at.text());
        if (asset == null) throw at.unknown("asset");
        if (picture && !asset.contentType().startsWith("image/")) throw at.error(Code.TYPE, "must be a PNG or JPEG file");
        files.use(asset.path());
        return asset;
    }

    /** @see PackageFiles#size */
    Dimension size(Cursor asset, int page) throws SpecException {
        return files.size(asset(asset, false), page);
    }

    // ---- inputs of operations and links

    /**
     * @return an {@link Expression} for each input that is calculated, and the Java value of its type for a fixed one
     */
    Map<String, Object> inputs(Cursor inputs, Map<String, Port> ports, PackageScope scope) throws SpecException {
        var result = new LinkedHashMap<String, Object>();
        for (var input : inputs.entries()) {
            var port = OperationContract.named(ports, input.key());
            if (port == null) throw input.error(Code.REFERENCE, "Unknown input \"" + input.key() + '"');
            result.put(input.key(), port.fixed() || input.node().isArray() ? fixed(input, input.node(), port.type()) : expression(input, scope, port.type()));
        }
        return result;
    }

    static void requireInputs(Cursor at, Map<String, Port> ports, Set<String> given) throws SpecException {
        for (var port : ports.entrySet()) {
            if (port.getValue().required() && !given.contains(port.getKey())) throw at.error(Code.REFERENCE, "needs the input \"" + port.getKey() + '"');
        }
    }

    /** The options of the package have to make sense together, or the operation would refuse every call. */
    static void requireAgreement(Cursor at, OperationContract operation, Map<String, Object> given) throws SpecException {
        try {
            operation.checkFixed(plain(given));
        } catch (IllegalArgumentException wrong) {
            throw at.at("input").error(Code.TYPE, wrong.getMessage());
        }
    }

    /** Inputs that the package writes as plain JSON. Any other one is an expression, also a constant text. */
    static Map<String, Object> plain(Map<String, Object> given) {
        var plain = new LinkedHashMap<>(given);
        plain.values().removeIf(Expression.class::isInstance);
        return plain;
    }

    private static Object fixed(Cursor at, JsonNode node, ValueType type) throws SpecException {
        Object value = switch (type) {
            case TEXT -> node.textValue();
            case DECIMAL -> node.isNumber() ? node.decimalValue() : null;
            case BOOLEAN -> node.isBoolean() ? node.booleanValue() : null;
            case DATE -> date(node);
            case TEXTS, DECIMALS, BOOLEANS, DATES -> node.isArray() ? list(at, node, type.element()) : null;
            case ROWS -> node.isArray() ? rows(at, node) : null;
            case MISSING -> null;
        };
        if (value == null) throw at.error(Code.TYPE, "must be fixed JSON of type " + type.name().toLowerCase(Locale.ROOT));
        return value;
    }

    private static LocalDate date(JsonNode node) {
        try {
            return node.isTextual() ? LocalDate.parse(node.textValue()) : null;
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    private static List<Object> list(Cursor at, JsonNode node, ValueType type) throws SpecException {
        var result = new ArrayList<>();
        for (var entry : node) result.add(fixed(at, entry, type));
        return List.copyOf(result);
    }

    private static List<Map<String, Object>> rows(Cursor at, JsonNode node) throws SpecException {
        var result = new ArrayList<Map<String, Object>>();
        for (var entry : node) {
            var row = new LinkedHashMap<String, Object>();
            for (var field : entry.properties()) {
                var value = field.getValue();
                row.put(field.getKey(), fixed(at, value, value.isNumber() ? ValueType.DECIMAL : value.isBoolean() ? ValueType.BOOLEAN : ValueType.TEXT));
            }
            result.add(row);
        }
        return List.copyOf(result);
    }
}
