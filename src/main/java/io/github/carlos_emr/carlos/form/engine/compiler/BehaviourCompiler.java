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

import static io.github.carlos_emr.carlos.form.engine.compiler.PackageScope.DERIVED;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.google.common.collect.Iterables;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageScope.Variable;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContracts;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Calculation;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.ChartRefresh;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Check;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Choice;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Copy;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Dependency;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Effect;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Lifecycle;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Link;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.OperationUse;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Prefill;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.RefreshItem;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Submission;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Checks and compiles the behaviour file. Commands and events only run in the browser and are checked, not kept. */
final class BehaviourCompiler {
    /** After a session that ended, what was typed must still be there, also in a form whose package says nothing about it. */
    private static final String AUTOSAVE = "draft";
    private static final int DRAFT_SECONDS = 60;
    private static final int WINDOW_WIDTH = 900;
    private static final int WINDOW_HEIGHT = 700;
    /** Not MMM and MMMM: the name of a month can be longer than its pattern. "yyyy" is "yy" twice, so a text has one reading. */
    private static final Pattern DATE_IN_FIGURES = Pattern.compile("(?!.*MMM)(?:yy|MM|dd|[ /.,-])++");

    private final Checker check;
    private final PackageScope scope;
    private final Cursor behaviour;
    private final OperationContracts catalogue;
    /** What each calculated answer and derived value reads, in the order in which the browser lists them too. */
    private final Map<String, Set<String>> inputs = new LinkedHashMap<>();
    /** Questions that are only calculated when a command asks for it. */
    private final Set<String> byCommand = new HashSet<>();

    BehaviourCompiler(Checker check, Cursor behaviour, OperationContracts catalogue) {
        this.check = check;
        this.scope = check.scope();
        this.behaviour = behaviour;
        this.catalogue = catalogue;
    }

    /**
     * Compiles derived values and enters their types in the names of the package, which everything else can then use.
     */
    static Map<String, Expression> derived(Checker check, Cursor behaviour) throws SpecException {
        var names = check.scope().names();
        var derived = behaviour.at("derived");
        var mentions = new LinkedHashMap<String, Set<String>>();
        for (var value : derived.entries()) mentions.put(value.key(), derivedNames(value.at("value").node(), new HashSet<>()));
        var order = EvaluationOrder.of(mentions);
        for (var value : derived.entries()) if (!order.contains(value.key())) throw value.error(Code.CYCLE, "depends on its own result");
        var compiled = new LinkedHashMap<String, Expression>();
        var wrong = new HashSet<String>();
        for (var name : order) {
            // What reads a value with a problem has this problem and not one of its own.
            if (!Collections.disjoint(mentions.get(name), wrong)) {
                wrong.add(name);
                continue;
            }
            var value = derived.at(name);
            String declared = value.text("type", null);
            var expression = check.expression(value.at("value"), check.scope(), declared == null ? null : ValueType.valueOf(declared.toUpperCase(Locale.ROOT)));
            if (check.isUnknown(expression)) {
                wrong.add(name);
                continue;
            }
            if (expression.type() == ValueType.ROWS || declared == null && expression.type() == ValueType.MISSING) throw value.error(Code.TYPE, "needs a value with a type");
            compiled.put(name, expression);
            if (expression.readsNumber()) names.numbers().add(DERIVED + name);
            names.derived().put(name, declared == null ? expression.type() : ValueType.valueOf(declared.toUpperCase(Locale.ROOT)));
        }
        return compiled;
    }

    private static Set<String> derivedNames(JsonNode node, Set<String> result) {
        if (node.isObject() && node.path("derived").isTextual()) result.add(node.get("derived").textValue());
        for (var entry : node) derivedNames(entry, result);
        return result;
    }

    /** @param submissions of {@link #submissions(Cursor)} */
    Behaviour compile(Map<String, Expression> derived, Map<String, Submission> submissions) throws SpecException {
        var calculations = calculations();
        for (var name : behaviour.at("derived").entries()) reads(DERIVED + name.key(), derived.get(name.key()));
        var copies = copies(calculations);
        var order = EvaluationOrder.of(inputs);
        for (var name : inputs.keySet()) {
            // What only reads a result of the circle has no order either, but correcting it would not help.
            if (!order.contains(name) && needsItself(name, inputs)) throw result(name).error(Code.CYCLE, '"' + name + "\" depends on its own result");
        }
        var choices = choices();
        var dependencies = dependencies();
        if (check.isSound()) requireEnd(choices, dependencies);
        return new Behaviour(prefill(), live(), chartRefresh(), derived, calculations, choices, dependencies, copies, checks(submissions.keySet()),
                operations(derived), effects(submissions.keySet()), submissions, lifecycle(submissions.keySet()), links(), List.copyOf(order), browser(), List.of());
    }

    // ---- values from the chart

    private List<Prefill> prefill() throws SpecException {
        var result = new ArrayList<Prefill>();
        check.each(behaviour.at("prefill"), entry -> {
            var question = single(entry.at("item"));
            var overflow = entry.at("overflow");
            boolean isText = question.type() == Type.STRING || question.type() == Type.TEXT;
            if (overflow.exists() && !isText) throw overflow.error(Code.TYPE, "belongs to a text");
            var value = loaded(entry.at("value"), check.answer(entry.at("value"), scope, question));
            if (isText && entry.text("overflow", "refuse").equals("refuse") && !question.isEditable() && !isWithin(entry.at("value"), question.maxLength())) {
                // The clinician could neither save the form nor shorten the text, so a long name in the chart would block the form for that patient.
                throw entry.error(Code.COVERAGE, "needs \"overflow\" with " + (value.readsNumber() ? "" : "\"cut\", \"ellipsis\" or ") + "\"blank\", because nobody can shorten the text of \""
                        + question.linkId() + '"');
            }
            if ("page".equals(entry.text("record", "always"))) {
                for (var reader : inputs.keySet()) {
                    if (scope.names().questions().containsKey(reader) && scope.names().questions().get(reader).group() != null) {
                        requireUnread(entry.at("item"), question, reader, "is not made again in the rows of a saved record");
                    }
                }
            }
            if (Set.of("cut", "ellipsis").contains(entry.text("overflow", "refuse")) && value.readsNumber()) {
                throw overflow.error(Code.COVERAGE, "must be " + (question.isEditable() ? "\"blank\" or \"refuse\"" : "\"blank\"") + " here, because a part of a number of somebody or of a code is another number or another code");
            }
            result.add(new Prefill(question.linkId(), value,
                    loaded(entry.at("when"), check.condition(entry.at("when"), scope)), entry.text("record", "always"), entry.text("overflow", "refuse"),
                    check.message(entry.at("missing"), scope)));
        });
        return List.copyOf(result);
    }

    /**
     * Whether the package itself shows that the text fits: a constant, or a date in figures, which is as long as its pattern.
     *
     * @param limit greatest number of characters, 0 for none
     */
    private static boolean isWithin(Cursor value, int limit) {
        var pattern = value.at("format").node().path(1);
        var text = pattern.isTextual() && DATE_IN_FIGURES.matcher(pattern.textValue()).matches() ? pattern : value.node();
        return limit == 0 || text.isTextual() && text.textValue().codePointCount(0, text.textValue().length()) <= limit;
    }

    private Map<String, Expression> live() throws SpecException {
        var result = new LinkedHashMap<String, Expression>();
        check.each(behaviour.at("live"), entry -> {
            var question = single(entry.at("item"));
            var value = loaded(entry.at("value"), check.answer(entry.at("value"), scope, question));
            if (result.put(question.linkId(), value) != null) throw entry.at("item").error(Code.REFERENCE, "is listed twice");
            // A command calculates with what the page shows, when the clinician asks for it.
            for (var reader : inputs.keySet()) {
                if (!byCommand.contains(reader)) requireUnread(entry.at("item"), question, reader, "is not made again when the chart value replaces this answer");
            }
        });
        return Collections.unmodifiableMap(result);
    }

    private ChartRefresh chartRefresh() throws SpecException {
        var refresh = behaviour.at("chartRefresh");
        if (!refresh.exists()) return null;
        var items = new ArrayList<RefreshItem>();
        for (var entry : refresh.at("items").entries()) {
            var question = single(entry.at("item"));
            items.add(new RefreshItem(question.linkId(), loaded(entry.at("value"), check.answer(entry.at("value"), scope, question)),
                    check.message(entry.at("label"), scope)));
        }
        return new ChartRefresh(refresh.text("mode", "offer"), check.message(refresh.at("message"), scope), List.copyOf(items));
    }

    /** The server calculates these values while it opens the record, so only operations that are read then can give one. */
    private Expression loaded(Cursor at, Expression expression) throws SpecException {
        if (expression == null) return null;
        for (var reference : expression.references()) {
            if (reference.kind() == Kind.RESULT && "demand".equals(behaviour.at("operations").at(reference.name()).text("load", "open"))) {
                throw at.error(Code.REFERENCE, "\"" + reference.name() + "\" is not read when the record is opened");
            }
        }
        return expression;
    }

    /** A question outside repeating groups. */
    private Question single(Cursor at) throws SpecException {
        var question = check.question(at);
        if (question.group() != null) throw at.error(Code.REFERENCE, "\"" + question.linkId() + "\" is in a repeating group, which starts without rows");
        return question;
    }

    // ---- results

    private void reads(String result, Expression... expressions) {
        inputs.computeIfAbsent(result, _ -> new LinkedHashSet<>()).addAll(read(expressions));
    }

    private Set<String> read(Expression... expressions) {
        var read = new LinkedHashSet<String>();
        for (var expression : expressions) {
            Checker.questions(expression, scope, read);
            if (expression == null) continue;
            for (var reference : expression.references()) if (reference.kind() == Kind.DERIVED) read.add(DERIVED + reference.name());
        }
        return read;
    }

    private Map<String, Calculation> calculations() throws SpecException {
        var result = new LinkedHashMap<String, Calculation>();
        check.each(behaviour.at("calculations"), entry -> {
            var question = check.question(entry.at("item"));
            var value = check.answer(entry.at("value"), check.place(List.of(question.linkId())), question);
            var calculation = new Calculation(question.linkId(), value, !"command".equals(entry.text("mode", "automatic")), isLocked(entry), entry.text("missing", "clear"));
            if (result.put(question.linkId(), calculation) != null) throw entry.at("item").error(Code.REFERENCE, "\"" + question.linkId() + "\" is calculated twice");
            // The save would refuse a locked result as soon as an answer behind it is changed after the button.
            if (!calculation.automatic() && calculation.locked()) {
                throw entry.at("mode").error(Code.COVERAGE, "needs \"override\" with \"allowed\", because this result can be older than the answers that it is made of");
            }
            if (!calculation.automatic()) byCommand.add(question.linkId());
            reads(question.linkId(), value);
        });
        return Collections.unmodifiableMap(result);
    }

    static boolean isLocked(Cursor calculation) {
        return !"allowed".equals(calculation.text("override", "locked"));
    }

    private List<Copy> copies(Map<String, Calculation> calculations) throws SpecException {
        var result = new ArrayList<Copy>();
        var always = new HashSet<String>();
        var targets = new HashSet<String>();
        check.each(behaviour.at("copies"), entry -> {
            var from = check.question(entry.at("from"));
            var to = check.question(entry.at("to"));
            requireSameNotation(entry, from, to);
            if (from.group() != null && !from.group().equals(to.group())) throw entry.at("from").error(Code.REFERENCE, "is in a repeating group and the target is not in the same row");
            if (calculations.containsKey(to.linkId()) || always.contains(to.linkId()) || !entry.at("when").exists() && targets.contains(to.linkId())) {
                throw entry.at("to").error(Code.REFERENCE, "\"" + to.linkId() + "\" already follows something else");
            }
            targets.add(to.linkId());
            if (scope.names().numbers().contains(from.linkId())) scope.names().numbers().add(to.linkId());
            if (!entry.at("when").exists()) always.add(to.linkId());
            var when = check.condition(entry.at("when"), check.place(List.of(to.linkId())));
            result.add(new Copy(from.linkId(), to.linkId(), when));
            reads(to.linkId(), when);
            inputs.get(to.linkId()).add(from.linkId());
        });
        return List.copyOf(result);
    }

    /** A copy moves the text of an answer, and nobody can correct a locked target. So the target must read every text that the source accepts, and read it as the source does. */
    private static void requireSameNotation(Cursor copy, Question from, Question to) throws SpecException {
        if (from.valueType() != to.valueType()) {
            throw copy.error(Code.TYPE, "One question is a " + from.valueType().name().toLowerCase(Locale.ROOT) + " and the other a " + to.valueType().name().toLowerCase(Locale.ROOT)
                    + ". A text whose control is a date or a number counts as one, so both need the same control");
        }
        if (from.valueType() == ValueType.DATE && !notation(from).equals(notation(to))) {
            throw copy.error(Code.TYPE, "The two questions write a date differently, " + notation(from) + " and " + notation(to) + ": use a calculation, which converts it");
        }
        if (accepts(from) > accepts(to)) throw copy.error(Code.TYPE, "The source accepts texts that the target refuses");
        if (to.type() != Type.CHOICE) return;
        var codes = new HashSet<String>();
        from.options().forEach(option -> codes.add(option.code()));
        to.options().forEach(option -> codes.remove(option.code()));
        if (from.type() != Type.CHOICE || !codes.isEmpty()) throw copy.error(Code.TYPE, "The target has no option for each answer of the source");
    }

    private static String notation(Question question) {
        var date = question.control().source().path("date");
        return question.type() == Type.DATE ? "year-first with -" : date.path("order").asText("year-first") + " with " + date.path("separator").asText("/");
    }

    /** From 0, a full date or a number only, to 2, any text. */
    private static int accepts(Question question) {
        if (question.type() != Type.STRING && question.type() != Type.TEXT) return 0;
        var control = question.control().source();
        return switch (control.path(control.has("date") ? "date" : "number").path("accept").asText(control.has("date") || control.has("number") ? "date" : "text")) {
            case "text" -> 2;
            case "partial" -> 1;
            default -> 0;
        };
    }

    // ---- rules

    private List<Choice> choices() throws SpecException {
        var result = new ArrayList<Choice>();
        var mirrored = new HashSet<String>();
        check.each(behaviour.at("choices"), entry -> {
            boolean isMirror = "mirror".equals(entry.text("relation", "exclusive"));
            var groups = new HashSet<String>();
            for (var member : entry.at("members").entries()) {
                var question = check.question(member);
                if (question.type() != Type.BOOLEAN) throw member.error(Code.TYPE, "is not a yes or no question");
                groups.add(question.group());
                if (!isMirror) continue;
                // Two rules would decide one answer against each other, and no save would come to an end.
                if (!mirrored.add(question.linkId())) throw member.error(Code.REFERENCE, "is in two choices with the relation \"mirror\"");
                if (inputs.containsKey(question.linkId())) throw member.error(Code.REFERENCE, "already follows a calculation or a copy. Let the other answers copy this one");
            }
            if (groups.size() > 1) throw entry.at("members").error(Code.REFERENCE, "must be in the same row");
            if (!isMirror && behaviour.at("prefill").entries().stream().filter(prefill -> prefill.at("value").node().equals(BooleanNode.TRUE)
                    && !prefill.at("when").exists() && entry.texts("members").contains(prefill.text("item", null))).count() > 1) {
                throw entry.at("members").error(Code.REFERENCE, "has two answers in every new record, and they exclude each other");
            }
            if (!isMirror) requireOwnNames(entry.at("members"));
            result.add(new Choice(check.questions(entry.at("members")), isMirror, entry.flag("required", false),
                    check.message(entry.at("label"), scope)));
        });
        return List.copyOf(result);
    }

    /** The history, a message and the added page of a report say "name: yes". With one name for two options nobody can tell which one was chosen. */
    private void requireOwnNames(Cursor options) throws SpecException {
        for (var language : check.languages()) {
            var said = new HashMap<String, String>();
            for (var option : options.entries()) {
                String name = check.name(check.question(option), language);
                String other = said.putIfAbsent(name.toLowerCase(Locale.ROOT), option.text());
                if (other != null) {
                    throw option.error(Code.REFERENCE, "has the same name as \"" + other + "\", \"" + name + "\" in " + language + ", and only one of them can be chosen. Let each name say its option");
                }
            }
        }
    }

    private List<Dependency> dependencies() throws SpecException {
        var result = new ArrayList<Dependency>();
        check.each(behaviour.at("dependencies"), entry -> {
            var items = check.questions(entry.at("items"));
            var place = check.place(items);
            result.add(new Dependency(items, check.condition(entry.at("when"), place), Dependency.Effects.valueOf(entry.text("effect", "").toUpperCase(Locale.ROOT)),
                    "clear".equals(entry.text("otherwise", "keep")), entry.texts("on", "save"), check.message(entry.at("message"), place)));
        });
        return List.copyOf(result);
    }

    /**
     * Whether an answer is cleared must not follow from this answer, neither at once nor through other rules: the page would take
     * it away and give it back without end, and of two answers that clear each other the order of the rules would choose one.
     * What the form itself fills in would be filled in again. Answers that mirror each other are one answer here, so they are
     * cleared together or not at all.
     */
    private void requireEnd(List<Choice> choices, List<Dependency> dependencies) throws SpecException {
        var entries = behaviour.at("dependencies").entries();
        var conditions = new HashMap<String, Set<JsonNode>>();
        for (int i = 0; i < entries.size(); i++) {
            var cleared = cleared(dependencies.get(i));
            for (var item : entries.get(i).at("items").entries()) {
                if (!cleared.contains(item.text()) || !inputs.containsKey(item.text()) || byCommand.contains(item.text())) continue;
                throw item.error(Code.REFERENCE, "is calculated or copied, so no condition can clear it. Put the condition into the calculation, {\"if\": [condition, value, null]}, or into \"when\" of the copy");
            }
            for (var question : cleared) conditions.computeIfAbsent(question, _ -> new HashSet<>()).add(entries.get(i).at("when").node());
        }
        var one = new HashMap<String, String>();
        for (int i = 0; i < choices.size(); i++) {
            if (!choices.get(i).mirror()) continue;
            var members = choices.get(i).members();
            for (var member : members) {
                one.put(member, members.getFirst());
                if (!conditions.getOrDefault(member, Set.of()).equals(conditions.getOrDefault(members.getFirst(), Set.of()))) {
                    throw behaviour.at("choices").entries().get(i).at("members").error(Code.REFERENCE, "mirror each other, so a rule that clears one of them must clear all of them");
                }
            }
        }
        var needs = new LinkedHashMap<String, Set<String>>();
        inputs.forEach((result, read) -> read.forEach(source -> needs.computeIfAbsent(one.getOrDefault(result, result), _ -> new HashSet<>()).add(one.getOrDefault(source, source))));
        for (var dependency : dependencies) {
            var read = new HashSet<String>();
            for (var source : read(dependency.when())) read.add(one.getOrDefault(source, source));
            for (var question : cleared(dependency)) needs.computeIfAbsent(one.getOrDefault(question, question), _ -> new HashSet<>()).addAll(read);
        }
        if (EvaluationOrder.of(needs).size() == needs.size()) return;
        for (int i = 0; i < entries.size(); i++) {
            for (var question : cleared(dependencies.get(i))) {
                if (needsItself(one.getOrDefault(question, question), needs)) {
                    throw entries.get(i).at("when").error(Code.CYCLE, "decides whether \"" + question + "\" is cleared, and it follows from this same answer");
                }
            }
        }
    }

    /** The questions whose answers this rule can take away. */
    private Set<String> cleared(Dependency dependency) {
        return dependency.clear() && dependency.effect() != Dependency.Effects.LOCK ? new LinkedHashSet<>(dependency.items()) : Set.of();
    }

    /** The entry that gives a result: a derived value, a calculation or a copy. */
    private Cursor result(String name) {
        if (name.startsWith(DERIVED)) return behaviour.at("derived").at(name.substring(DERIVED.length()));
        return Stream.concat(behaviour.at("calculations").entries().stream().filter(entry -> name.equals(entry.text("item", null))),
                behaviour.at("copies").entries().stream().filter(entry -> name.equals(entry.text("to", null)))).findFirst().orElse(behaviour);
    }

    private static boolean needsItself(String name, Map<String, Set<String>> needs) {
        var seen = new HashSet<String>();
        var open = new ArrayDeque<String>(List.of(name));
        while (!open.isEmpty()) {
            for (var source : needs.getOrDefault(open.pop(), Set.of())) {
                if (source.equals(name)) return true;
                if (seen.add(source)) open.push(source);
            }
        }
        return false;
    }

    private List<Check> checks(Set<String> submissions) throws SpecException {
        var result = new ArrayList<Check>();
        var ids = new HashSet<String>();
        check.each(behaviour.at("checks"), entry -> {
            if (!ids.add(entry.text("id", null))) throw entry.at("id").error(Code.REFERENCE, "is used by two checks");
            var items = check.questions(entry.at("items"));
            var place = check.place(items);
            result.add(new Check(entry.text("id", null), check.condition(entry.at("valid"), place), items,
                    Check.Severity.valueOf(entry.text("severity", "error").toUpperCase(Locale.ROOT)), entry.texts("on", "save"),
                    !"always".equals(entry.text("scope", usualScope(entry))), check.message(entry.at("message"), place)));
        });
        return List.copyOf(result);
    }

    /**
     * Without questions of its own a check is about the whole form. And a form that is saved today and completed tomorrow has no edited
     * answers tomorrow, so a check that only the completion makes looks at all of them.
     */
    private static String usualScope(Cursor check) {
        var on = check.texts("on", "save");
        return check.at("items").entries().isEmpty() || on.contains("complete") && !on.contains("save") ? "always" : "edited";
    }

    // ---- operations

    private Map<String, OperationUse> operations(Map<String, Expression> derived) throws SpecException {
        var result = new LinkedHashMap<String, OperationUse>();
        check.each(behaviour.at("operations"), entry -> {
            var operation = scope.names().operations().get(entry.key());
            boolean onOpen = "open".equals(entry.text("load", "open"));
            if (operation.kind() == OperationContract.Kind.WRITE && onOpen) throw entry.error(Code.REFERENCE, "changes the chart and needs \"load\": \"demand\"");
            if (!onOpen && entry.at("when").exists()) {
                throw entry.at("when").error(Code.REFERENCE, "is only asked at the opening. With \"load\": \"demand\" the condition belongs to the step of the command that invokes the operation");
            }
            var input = check.inputs(entry.at("input"), operation.input(), scope);
            if (onOpen) Checker.requireInputs(entry, operation.input(), input.keySet());
            Checker.requireAgreement(entry, operation, input);
            result.put(entry.key(), new OperationUse(entry.key(), operation.id(), Collections.unmodifiableMap(input), onOpen,
                    check.condition(entry.at("when"), scope), check.message(entry.at("unavailable"), scope), arguments(entry)));
        });
        requireOrder(result, derived);
        return Collections.unmodifiableMap(result);
    }

    /** What the page may send with a request for this operation. */
    private Set<String> arguments(Cursor use) {
        var result = new LinkedHashSet<String>();
        use.at("input").entries().stream().filter(this::readsAnswers).forEach(input -> result.add(input.key()));
        for (var command : behaviour.at("commands").entries()) {
            for (var step : command.at("steps").entries()) {
                if (use.key().equals(step.text("operation", null))) step.at("input").entries().forEach(input -> result.add(input.key()));
            }
        }
        return Collections.unmodifiableSet(result);
    }

    /** An operation can use the result of another one, also through a derived value, but never its own. */
    private void requireOrder(Map<String, OperationUse> uses, Map<String, Expression> derived) throws SpecException {
        var needs = new LinkedHashMap<String, Set<String>>();
        derived.forEach((name, value) -> needs.put(DERIVED + name, results(value)));
        for (var use : uses.values()) {
            var needed = results(use.when());
            for (var value : use.input().values()) if (value instanceof Expression expression) needed.addAll(results(expression));
            needs.put(use.name(), needed);
        }
        var order = EvaluationOrder.of(needs);
        for (var use : uses.keySet()) if (!order.contains(use)) throw behaviour.at("operations").at(use).error(Code.CYCLE, "depends on its own result");
    }

    /** A field that says too little alone must not stand anywhere without the one that explains it. Everything else is compiled by now. */
    void requireExplained(Map<String, OperationUse> uses) {
        uses.values().forEach(use -> check.attempt(null, () -> requireExplained(use)));
    }

    private void requireExplained(OperationUse use) throws SpecException {
        var operation = scope.names().operations().get(use.name());
        var fixed = Checker.plain(use.input());
        for (var field : Iterables.concat(operation.explained(fixed).entrySet(), operation.reasons(fixed).entrySet())) {
            if (scope.names().read().lacks(use.name(), field.getKey(), field.getValue())) {
                throw behaviour.at("operations").at(use.name()).at("input").error(Code.COVERAGE, "leaves open what \"" + field.getKey()
                        + "\" means, so the package has to read \"" + field.getValue() + "\" as well");
            }
        }
    }

    private static Set<String> results(Expression expression) {
        var result = new LinkedHashSet<String>();
        if (expression == null) return result;
        for (var reference : expression.references()) {
            if (reference.kind() == Kind.RESULT) result.add(reference.name());
            if (reference.kind() == Kind.DERIVED) result.add(DERIVED + reference.name());
        }
        return result;
    }

    private List<Effect> effects(Set<String> submissions) throws SpecException {
        var result = new ArrayList<Effect>();
        var ids = new HashSet<String>();
        var assigned = new HashSet<String>();
        for (var entry : behaviour.at("effects").entries()) {
            if (!ids.add(entry.text("id", null))) throw entry.at("id").error(Code.REFERENCE, "is used by two effects");
            var operation = catalogue.find(entry.text("operation", null)).orElseThrow(() -> unknownOperation(entry));
            if (operation.kind() != OperationContract.Kind.WRITE) throw entry.at("operation").error(Code.REFERENCE, "does not write anything");
            for (var submission : entry.at("on").entries()) if (!submissions.contains(submission.text())) throw submission.unknown("submission");
            var edited = check.questions(entry.at("edited"));
            var place = check.place(edited);
            var input = check.inputs(entry.at("input"), operation.input(), place);
            Checker.requireInputs(entry, operation.input(), input.keySet());
            Checker.requireAgreement(entry, operation, input);
            result.add(new Effect(entry.text("id", null), operation.id(), entry.texts("on"), check.condition(entry.at("when"), place), Set.copyOf(edited),
                    Collections.unmodifiableMap(input), assign(entry, operation, edited, assigned), check.message(entry.at("label"), scope)));
        }
        return List.copyOf(result);
    }

    /** Answers that take the result of a write. What a clinician can enter is never replaced by it. */
    private Map<String, Expression> assign(Cursor effect, OperationContract operation, List<String> edited, Set<String> assigned) throws SpecException {
        var assign = effect.at("assign");
        var result = new LinkedHashMap<String, Expression>();
        if (!assign.exists()) return result;
        if (operation.rows()) throw assign.error(Code.REFERENCE, "needs a write that gives a single result");
        if (edited.stream().anyMatch(item -> scope.names().questions().get(item).group() != null)) throw assign.error(Code.REFERENCE, "cannot be used, because this effect runs once for each edited row");
        if (operation.needsRecord()) throw assign.error(Code.REFERENCE, "cannot be used, because " + operation.id() + " needs the saved record");
        var gives = scope.with("row", Variable.row(operation));
        for (var value : assign.entries()) {
            var question = scope.names().questions().get(value.key());
            if (question == null) throw value.unknown("question");
            if (question.group() != null) throw value.error(Code.REFERENCE, "is in a repeating group");
            if (question.isEditable()) throw value.error(Code.REFERENCE, "can be entered by the clinician, so a write must not replace it");
            if (!assigned.add(value.key())) throw value.error(Code.REFERENCE, "is assigned by another effect already");
            for (var reader : inputs.keySet()) {
                requireUnread(value, question, reader, "has run before this write");
            }
            result.put(value.key(), check.answer(value, gives, question));
        }
        return Collections.unmodifiableMap(result);
    }

    /** @param result calculated or copied question, or a derived value. The calculation of the question itself is no reader of it */
    private void requireUnread(Cursor at, Question question, String result, String why) throws SpecException {
        if (!result.startsWith(DERIVED) && !result.equals(question.linkId()) && isReadBy(question.linkId(), result, new HashSet<>())) {
            throw at.error(Code.REFERENCE, "is read by the calculation or copy of \"" + result + "\", which " + why);
        }
    }

    /**
     * Also through derived values and other calculations. A way ends at a result that only a command calculates: it stays as it is when its
     * own answers change, so nothing behind it gets old.
     */
    private boolean isReadBy(String source, String result, Set<String> seen) {
        return seen.add(result) && inputs.getOrDefault(result, Set.of()).stream()
                .anyMatch(read -> read.equals(source) || !byCommand.contains(read) && isReadBy(source, read, seen));
    }

    static SpecException unknownOperation(Cursor use) {
        return use.at("operation").error(Code.UNSUPPORTED, "This version of CARLOS has no operation " + use.text("operation", null));
    }

    private Map<String, Link> links() throws SpecException {
        var result = new LinkedHashMap<String, Link>();
        check.each(behaviour.at("links"), entry -> {
            String target = entry.text("to", "");
            var ports = catalogue.link(target);
            if (ports == null) throw entry.at("to").error(Code.UNSUPPORTED, "This version of CARLOS has no link \"" + target + '"');
            var values = new LinkedHashMap<String, Expression>();
            check.inputs(entry.at("with"), ports, scope);
            for (var value : entry.at("with").entries()) values.put(value.key(), check.expression(value, scope, null));
            boolean asset = target.equals("asset");
            if (asset != entry.at("asset").exists()) throw entry.error(Code.SCHEMA, "\"asset\" belongs to a link to \"asset\"");
            if (asset) check.asset(entry.at("asset"), false);
            else Checker.requireInputs(entry, ports, values.keySet());
            result.put(entry.key(), new Link(target, Collections.unmodifiableMap(values), entry.text("asset", null),
                    entry.number("width", WINDOW_WIDTH), entry.number("height", WINDOW_HEIGHT)));
        });
        return Collections.unmodifiableMap(result);
    }

    // ---- saving

    /** Built-in and own ways to save, by name. */
    static Map<String, Submission> submissions(Cursor behaviour) throws SpecException {
        var lifecycle = behaviour.at("lifecycle");
        var completing = lifecycle.texts("completeOn", "saveExit");
        boolean readOnlyAfter = lifecycle.flag("readOnlyAfterSave", false);
        var result = new LinkedHashMap<String, Submission>();
        result.put("save", new Submission("save", completing.contains("save"), "stay", readOnlyAfter));
        result.put("saveExit", new Submission("saveExit", completing.contains("saveExit"), "exit", readOnlyAfter));
        for (var entry : lifecycle.at("submissions").entries()) {
            var submission = new Submission(entry.key(), entry.flag("complete", completing.contains(entry.key())), entry.text("then", "stay"),
                    entry.flag("readOnlyAfter", readOnlyAfter));
            if (result.putIfAbsent(entry.key(), submission) != null) throw entry.error(Code.REFERENCE, "\"" + entry.key() + "\" is a submission of CARLOS");
        }
        for (var name : lifecycle.at("completeOn").entries()) if (!result.containsKey(name.text())) throw name.unknown("submission");
        return Collections.unmodifiableMap(result);
    }

    private Lifecycle lifecycle(Set<String> submissions) throws SpecException {
        var lifecycle = behaviour.at("lifecycle");
        if (lifecycle.at("initialFocus").exists()) single(lifecycle.at("initialFocus"));
        for (var question : lifecycle.at("confirmSave").entries()) {
            if (!submissions.contains(question.key())) throw question.unknown("submission");
            check.message(question, scope);
        }
        var autosave = lifecycle.at("autosave");
        // The clock can say neither that a form is complete nor that its text is final.
        if ("revision".equals(autosave.text("mode", AUTOSAVE))) {
            if (lifecycle.texts("completeOn").contains("save")) {
                throw autosave.at("mode").error(Code.REFERENCE, "A timed save is a \"save\", which completes this form. Use \"draft\" or leave \"save\" out of completeOn");
            }
            if (lifecycle.flag("readOnlyAfterSave", false)) {
                throw autosave.at("mode").error(Code.REFERENCE, "A timed save would close this form for ever while somebody still writes, because of readOnlyAfterSave. Use \"draft\"");
            }
        }
        return new Lifecycle(autosave.text("mode", AUTOSAVE), autosave.number("seconds", DRAFT_SECONDS), "always".equals(lifecycle.text("saveWhen", "changed")),
                lifecycle.flag("readOnlyAfterSave", false), check.message(lifecycle.at("encounterText"), scope));
    }

    // ---- browser

    /** An event gives its command the question that it happened on as {@code {"var":"item"}}. */
    void events(CommandCompiler commands) throws SpecException {
        check.each(behaviour.at("events"), event -> {
            String on = event.text("on", "");
            var items = event.at("items");
            boolean key = on.equals("key");
            if (key != event.at("key").exists()) throw event.error(Code.SCHEMA, "\"key\" belongs to the event \"key\"");
            if (!key && on.equals("open") == items.exists()) throw event.error(Code.SCHEMA, on.equals("open") ? "cannot have \"items\"" : "needs \"items\"");
            if (!items.exists()) commands.use(event.at("command"), scope, check);
            for (var item : items.entries()) {
                var question = check.question(item);
                commands.use(event.at("command"), check.place(List.of(question.linkId())).with("item", Variable.of(question)), check);
            }
        });
    }

    /**
     * What the page needs: no effects, of the prefill only the constants with which every new record begins, and of an operation when and on
     * which condition it is loaded, whether it writes and the words for a refused write, and the inputs that read unsaved answers.
     */
    private ObjectNode browser() {
        var result = JsonNodeFactory.instance.objectNode();
        for (var entry : behaviour.entries()) {
            switch (entry.key()) {
                case "effects" -> { }
                case "prefill" -> {
                    // Such an answer, for example "not discussed", is nobody's. A button that replaces it has nothing to ask.
                    var constants = entry.entries().stream().filter(each -> each.at("value").node().isValueNode() && !each.at("value").node().isNull()
                            && !each.at("when").exists() && "always".equals(each.text("record", "always"))).toList();
                    if (constants.isEmpty()) continue;
                    var prefill = result.putArray(entry.key());
                    for (var each : constants) prefill.addObject().put("item", each.text("item", null)).set("value", each.at("value").node());
                }
                case "live" -> {
                    var live = result.putArray(entry.key());
                    entry.entries().forEach(item -> live.addObject().set("item", item.at("item").node()));
                }
                case "lifecycle" -> result.set(entry.key(), entry.node().deepCopy());
                case "checks" -> {
                    // The page and the server have to agree on what a check without a scope looks at.
                    var checks = result.putArray(entry.key());
                    for (var each : entry.entries()) checks.add(((ObjectNode) each.node().deepCopy()).put("scope", each.text("scope", usualScope(each))));
                }
                case "chartRefresh" -> result.set(entry.key(), ((ObjectNode) entry.node()).deepCopy().without(List.of("items")));
                case "operations" -> {
                    var operations = result.putObject(entry.key());
                    for (var use : entry.entries()) {
                        var operation = operations.putObject(use.key()).put("load", use.text("load", "open"));
                        // After a lost answer the page must not say that nothing has changed, and must not write a second time.
                        if (scope.names().operations().get(use.key()).kind() == OperationContract.Kind.WRITE) {
                            operation.put("writes", true);
                        }
                        // The server gives its reason for a refused write or a request that failed; what this means for the form is in the words of the package.
                        if (use.at("unavailable").exists()) operation.set("unavailable", use.at("unavailable").node());
                        // The save that turns a new record into a saved one can make it true. The page then asks for the result.
                        if (use.at("when").exists()) operation.set("when", use.at("when").node());
                        var input = operation.putObject("input");
                        use.at("input").entries().stream().filter(this::readsAnswers).forEach(value -> input.set(value.key(), value.node()));
                    }
                }
                default -> result.set(entry.key(), entry.node());
            }
        }
        result.withObjectProperty("lifecycle").withObjectProperty("autosave").putIfAbsent("mode", TextNode.valueOf(AUTOSAVE));
        return result;
    }

    private boolean readsAnswers(Cursor input) {
        var expression = check.compiled().get(input.pointer());
        return expression != null && expression.references().stream().anyMatch(reference -> switch (reference.kind()) {
            case ITEM, WRITTEN, COLUMN, GROUP -> true;
            case DERIVED -> isOfAnswers(DERIVED + reference.name());
            default -> false;
        });
    }

    /** A derived value of what the server has read is decided by the server too: the page cannot send another one. */
    private boolean isOfAnswers(String derived) {
        return inputs.get(derived).stream().anyMatch(read -> !read.startsWith(DERIVED) || isOfAnswers(read));
    }
}
