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
import io.github.carlos_emr.carlos.form.engine.compiler.PackageScope.Variable;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Dependency;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Lookup;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.OperationUse;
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

/**
 * Checks commands and each place that uses one. An argument of type {@code item} has the type of the question that it
 * names, so the steps are checked once for every different combination of arguments.
 */
final class CommandCompiler {
    private static final Set<String> SIMPLE = Set.of("save", "saveExit", "exit", "print", "nextPage", "previousPage", "refreshChart", "help");
    /** Commands of the row buttons that a page without its own layout has. */
    private static final Set<String> ROWS = Set.of("rowAdd", "rowRemove", "rowUp", "rowDown");
    /** Steps that a record which is only being read can carry out. */
    private static final Set<String> READING = Set.of("confirm", "alert", "choose", "ask", "invoke", "open", "exit", "print", "page",
            "focus", "toggle", "help", "refresh", "stop");

    private final Checker check;
    private final Cursor commands;
    private final Parts parts;
    private final Set<String> used = new HashSet<>();
    private final Set<String> signatures = new HashSet<>();
    /** Questions that are given to a command as an argument. */
    private final Set<String> arguments = new HashSet<>();
    private final ArrayDeque<Use> waiting = new ArrayDeque<>();
    private final Map<String, Map<String, Set<String>>> itemBindings = new HashMap<>();
    private final List<BindingEdge> bindingEdges = new ArrayList<>();
    private boolean tracking = true;
    private String activeCommand;
    private Set<String> reachable = Set.of();
    private NodeCompiler pages;

    /** Other parts of the package that a step can refer to. */
    record Parts(Set<String> pages, Set<String> calculations, Set<String> locked, Cursor operations, Cursor links,
                 Set<String> submissions, Cursor reports) { }

    private record Use(Cursor place, Cursor command, PackageScope scope) { }

    private record BindingEdge(String fromCommand, String fromArg, String toCommand, String toArg) { }

    CommandCompiler(Checker check, Cursor commands, Parts parts) throws SpecException {
        this.check = check;
        this.commands = commands;
        this.parts = parts;
        for (var command : commands.entries()) {
            if (SIMPLE.contains(command.key()) || ROWS.contains(command.key()) || command.key().equals("page")) {
                throw command.error(Code.REFERENCE, "\"" + command.key() + "\" is a command of CARLOS");
            }
        }
    }

    /** A button, key or event that starts a command. */
    void use(Cursor at, PackageScope scope, Checker place) throws SpecException {
        String name = at.node().isTextual() ? at.text() : at.text("name", null);
        if (name == null) throw at.error(Code.SCHEMA, "needs the name of a command");
        var with = at.at("with");
        var command = commands.at(name);
        if (SIMPLE.contains(name)) {
            requireArguments(at, with, Set.of());
        } else if (name.equals("page")) {
            requireArguments(at, with, Set.of("page"));
            page(with.at("page"), scope, place);
        } else if (ROWS.contains(name)) {
            requireArguments(at, with, Set.of("group"));
            group(with.at("group"), scope, !name.equals("rowAdd"));
        } else if (command.exists()) {
            used.add(name);
            check.use(command);
            start(at, with, command, scope, place);
        } else {
            throw at.error(Code.REFERENCE, "Unknown command \"" + name + '"');
        }
    }

    private void start(Cursor at, Cursor with, Cursor command, PackageScope scope, Checker place) throws SpecException {
        var declared = command.at("arguments");
        var names = new LinkedHashSet<String>();
        declared.entries().forEach(argument -> names.add(argument.key()));
        requireArguments(at, with, names);
        var variables = new HashMap<String, Variable>();
        var signature = new StringBuilder(command.key()).append('|').append(scope.group());
        for (var argument : declared.entries()) {
            var value = with.at(argument.key());
            if (argument.text().equals("item")) {
                var question = target(value, scope);
                arguments.add(question.linkId());
                if (tracking) {
                    if (activeCommand != null && !value.node().isTextual()) {
                        bindingEdges.add(new BindingEdge(activeCommand, value.text("var", ""), command.key(), argument.key()));
                    } else {
                        itemBindings.computeIfAbsent(command.key(), _ -> new HashMap<>())
                                .computeIfAbsent(argument.key(), _ -> new HashSet<>())
                                .add(question.linkId());
                    }
                }
                variables.put(argument.key(), Variable.of(question));
                signature.append('|').append(kind(question));
            } else {
                boolean isNumber = place.expression(value, scope, type(argument)).readsNumber();
                variables.put(argument.key(), Variable.of(type(argument), isNumber));
                signature.append('|').append(isNumber);
            }
        }
        if (signatures.add(signature.toString())) waiting.add(new Use(at, command, new PackageScope(scope.names(), scope.group(), variables)));
    }

    private static ValueType type(Cursor argument) {
        return ValueType.valueOf(argument.text().toUpperCase(Locale.ROOT));
    }

    /** Everything about a question that decides whether a step can use it. */
    private String kind(Question question) {
        return question.type() + " " + question.valueType() + ' ' + question.group() + ' ' + parts.locked.contains(question.linkId()) + ' '
                + parts.calculations.contains(question.linkId()) + ' ' + (question.type() == Type.CHOICE ? question.linkId() : "");
    }

    private static void requireArguments(Cursor at, Cursor with, Set<String> names) throws SpecException {
        for (var argument : with.entries()) if (!names.contains(argument.key())) throw argument.error(Code.REFERENCE, "The command has no argument \"" + argument.key() + '"');
        for (var name : names) if (!with.at(name).exists()) throw at.error(Code.REFERENCE, "The command needs the argument \"" + name + '"');
    }

    /**
     * Checks the steps of every command for every use, including the uses inside the commands.
     *
     * @param pages the compiled pages, whose regions a step can name
     * @param operations the compiled uses of the operations that a step can invoke
     */
    void finish(NodeCompiler pages, Map<String, OperationUse> operations) throws SpecException {
        this.pages = pages;
        // A command can have its only button in the help window of another one. So the used ones come first, then those that nothing uses.
        checkWaiting(operations);
        reachable = Set.copyOf(used);
        tracking = false;
        for (var command : commands.entries()) {
            var arguments = command.at("arguments").entries();
            if (used.contains(command.key()) || arguments.stream().anyMatch(argument -> argument.text().equals("item"))) continue;
            var variables = new HashMap<String, Variable>();
            for (var argument : arguments) variables.put(argument.key(), Variable.of(type(argument), false));
            waiting.add(new Use(command, command, new PackageScope(check.scope().names(), null, variables)));
        }
        checkWaiting(operations);
        for (var command : commands.entries()) {
            if (used.contains(command.key()) || command.at("arguments").entries().stream().noneMatch(argument -> argument.text().equals("item"))) continue;
            throw command.error(Code.REFERENCE, "\"" + command.key() + "\" is never used, so its arguments cannot be checked");
        }
    }

    /** Questions that a reachable, non-read-only command can change directly via assign, clear, calculate, or rows. */
    Set<String> targets() {
        var resolved = new HashMap<String, Map<String, Set<String>>>();
        itemBindings.forEach((command, args) -> {
            var copy = new HashMap<String, Set<String>>();
            args.forEach((arg, items) -> copy.put(arg, new HashSet<>(items)));
            resolved.put(command, copy);
        });
        boolean changed;
        do {
            changed = false;
            for (var edge : bindingEdges) {
                var fromArgs = resolved.get(edge.fromCommand);
                if (fromArgs == null) continue;
                var sourceItems = fromArgs.get(edge.fromArg);
                if (sourceItems == null || sourceItems.isEmpty()) continue;
                var targetItems = resolved.computeIfAbsent(edge.toCommand, _ -> new HashMap<>())
                        .computeIfAbsent(edge.toArg, _ -> new HashSet<>());
                if (targetItems.addAll(sourceItems)) changed = true;
            }
        } while (changed);

        var targets = new LinkedHashSet<String>();
        for (String name : reachable) {
            var command = commands.at(name);
            if (!command.exists() || command.flag("readOnly", false)) continue;
            var bound = resolved.getOrDefault(name, Map.of());
            for (var step : command.at("steps").entries()) {
                switch (step.text("do", "")) {
                    case "assign" -> {
                        for (var assignment : step.at("assign").entries()) {
                            addTarget(assignment.at("item"), bound, targets);
                        }
                    }
                    case "clear" -> {
                        for (var item : step.at("items").entries()) {
                            addTarget(item, bound, targets);
                        }
                    }
                    case "calculate" -> {
                        var items = step.at("items");
                        if (!items.exists()) {
                            targets.addAll(parts.calculations);
                        } else {
                            for (var item : items.entries()) {
                                addTarget(item, bound, targets);
                            }
                        }
                    }
                    case "rows" -> {
                        for (var value : step.at("assign").entries()) {
                            targets.add(value.key());
                        }
                    }
                    default -> { }
                }
            }
        }
        return Set.copyOf(targets);
    }

    private static void addTarget(Cursor target, Map<String, Set<String>> bound, Set<String> targets) {
        if (target.node().isTextual()) {
            targets.add(target.text());
        } else {
            var items = bound.get(target.text("var", ""));
            if (items != null) targets.addAll(items);
        }
    }

    private void checkWaiting(Map<String, OperationUse> operations) throws SpecException {
        while (!waiting.isEmpty()) {
            var use = waiting.remove();
            String previous = activeCommand;
            activeCommand = tracking && used.contains(use.command.key()) ? use.command.key() : null;
            try {
                check.attempt(use.place == use.command ? null : use.place, () -> {
                    use.scope.names().read().startCommand();
                    steps(use.command, use.scope);
                    requireReasons(use, operations);
                });
            } finally {
                activeCommand = previous;
            }
        }
    }

    private static void requireReasons(Use use, Map<String, OperationUse> operations) throws SpecException {
        var names = use.scope.names();
        for (var operation : operations.values()) {
            for (var field : names.operations().get(operation.name()).reasons(Checker.plain(operation.input())).entrySet()) {
                if (names.read().commandLacks(operation.name(), field.getKey(), field.getValue())) {
                    throw use.command.error(Code.COVERAGE, "takes \"" + field.getKey() + "\" of \"" + operation.name() + "\" without a look at \"" + field.getValue()
                            + "\", which says why it can be missing");
                }
            }
        }
    }

    /**
     * What the used commands take from the rows of an operation, as far as the server can compare it with the rows that it has read
     * for the page. A step is left out as soon as a correct answer could be another one: after a refusal that is wrong nobody could save.
     *
     * @param rules the compiled behaviour, whose rules can change an answer too
     */
    List<Lookup> lookups(Behaviour rules) {
        var others = new HashSet<>(arguments);
        others.addAll(rules.calculations().keySet());
        others.addAll(rules.live().keySet());
        rules.copies().forEach(copy -> others.add(copy.to()));
        rules.effects().forEach(effect -> others.addAll(effect.assign().keySet()));
        rules.choices().forEach(choice -> others.addAll(choice.members()));
        rules.dependencies().stream().filter(rule -> rule.clear() || rule.effect() != Dependency.Effects.REQUIRE).forEach(rule -> others.addAll(rule.items()));
        var found = new ArrayList<Lookup>();
        for (var name : used) {
            var loaded = new HashMap<String, String>();
            for (var step : commands.at(name).at("steps").entries()) {
                // A choice that is not always asked for leaves nothing behind, and the answers are then emptied without a row.
                if (step.at("as").exists()) {
                    boolean isOneRow = !step.at("when").exists() && !step.flag("multiple", false);
                    loaded.put(step.text("as", null), isOneRow ? loadedRows(step.at("from").node(), rules.browser().path("operations")) : null);
                }
                if (step.text("do", "").equals("clear")) step.at("items").entries().forEach(item -> others.add(item.text()));
                if (!step.text("do", "").equals("assign")) continue;
                var hidden = step.at("assign").entries().stream().filter(entry -> isUntyped(entry.at("item").text())).toList();
                var lookup = step.at("confirmReplace").exists() ? null : lookup(hidden, loaded);
                if (lookup != null) found.add(lookup);
                else hidden.forEach(entry -> others.add(entry.at("item").text()));
            }
        }
        // Two steps that share only some answers can leave a mixture of two rows. A step that is left out is one more source for the others.
        List<Lookup> mixed;
        do {
            mixed = found.stream().filter(lookup -> !Collections.disjoint(lookup.values().keySet(), others)
                    || found.stream().map(other -> other.values().keySet()).anyMatch(items -> !items.equals(lookup.values().keySet()) && !Collections.disjoint(items, lookup.values().keySet()))).toList();
            mixed.forEach(lookup -> others.addAll(lookup.values().keySet()));
        } while (found.removeAll(mixed));
        return List.copyOf(found);
    }

    /** An answer of the record itself that the clinician cannot type. */
    private boolean isUntyped(String linkId) {
        var question = check.scope().names().questions().get(linkId);
        return question != null && !question.isEditable() && question.group() == null;
    }

    /** @return the operation whose rows can be chosen, or null when the page can have other rows than its opening */
    private static String loadedRows(JsonNode from, JsonNode operations) {
        if (from.has("where")) return loadedRows(from.path("where").path(0), operations);
        var operation = operations.path(from.path("result").asText(""));
        return operation.path("load").asText("").equals("open") && !operation.has("when") && operation.path("input").isEmpty() ? from.get("result").textValue() : null;
    }

    private Lookup lookup(List<Cursor> entries, Map<String, String> loaded) {
        var values = new LinkedHashMap<String, Expression>();
        var read = new HashSet<String>();
        for (var entry : entries) {
            var value = check.compiled().get(entry.at("value").pointer());
            if (value == null || entry.at("when").exists() || entry.flag("ifEmpty", false) || values.put(entry.at("item").text(), value) != null) return null;
            for (var reference : value.references()) {
                if (reference.kind() != Reference.Kind.VARIABLE) return null;
                read.add(reference.name());
            }
        }
        if (read.size() != 1) return null;
        String variable = read.iterator().next();
        return loaded.get(variable) == null ? null : new Lookup(loaded.get(variable), variable, Collections.unmodifiableMap(values));
    }

    private void steps(Cursor command, PackageScope arguments) throws SpecException {
        var scope = arguments;
        boolean reading = command.flag("readOnly", false);
        boolean confirmed = false;
        for (var step : command.at("steps").entries()) {
            String action = step.text("do", "");
            if (reading && !READING.contains(action)) throw step.error(Code.REFERENCE, "A command for a record that is only read cannot " + action);
            check.condition(step.at("when"), scope);
            var result = step(step, action, scope, confirmed && !reading);
            if (result != null && step.at("as").exists()) scope = scope.with(step.text("as", null), result);
            confirmed |= action.equals("confirm");
        }
    }

    /** @return what the step gives to the steps after it, or null */
    private Variable step(Cursor step, String action, PackageScope scope, boolean canWrite) throws SpecException {
        switch (action) {
            case "assign" -> {
                for (var assignment : step.at("assign").entries()) {
                    check.answer(assignment.at("value"), scope, changeable(assignment.at("item"), scope));
                    check.condition(assignment.at("when"), scope);
                }
                check.message(step.at("confirmReplace"), scope);
            }
            case "clear" -> {
                for (var item : step.at("items").entries()) changeable(item, scope);
            }
            case "calculate" -> {
                for (var item : step.at("items").entries()) {
                    if (!parts.calculations.contains(target(item, scope).linkId())) throw item.error(Code.REFERENCE, "has no calculation");
                }
            }
            case "confirm", "alert" -> check.message(step.at("message"), scope);
            case "choose" -> { return choose(step, scope); }
            case "ask" -> {
                check.message(step.at("message"), scope);
                var type = ValueType.valueOf(step.text("type", "text").toUpperCase(Locale.ROOT));
                var suggested = check.expression(step.at("value"), scope, type);
                return Variable.of(type, suggested != null && suggested.readsNumber());
            }
            case "enter" -> { return enter(step, scope); }
            case "invoke" -> { return invoke(step, scope, canWrite); }
            case "open" -> {
                var link = parts.links.at(step.text("link", null));
                if (!link.exists()) throw step.at("link").unknown("link");
                check.use(link);
                return Variable.row(_ -> ValueType.TEXT, _ -> false);
            }
            case "submit" -> {
                if (!parts.submissions.contains(step.text("submission", null))) throw step.at("submission").unknown("submission");
            }
            case "print" -> print(step);
            case "page" -> page(step.at("page"), scope, check);
            case "focus" -> target(step.at("item"), scope);
            case "toggle" -> {
                for (var region : step.at("regions").entries()) if (!pages.regions().contains(region.text())) throw region.unknown("region");
            }
            case "rows" -> rows(step, scope);
            case "help" -> {
                check.message(step.at("title"), scope);
                if (step.at("asset").exists()) check.asset(step.at("asset"), false);
                pages.nodes(step.at("items"), new NodeCompiler.Place(scope, NodeCompiler.Use.OTHER, null, false));
            }
            default -> { }
        }
        return null;
    }

    /** A question that is named here or by an argument. */
    private Question target(Cursor at, PackageScope scope) throws SpecException {
        Question question;
        if (at.node().isTextual()) {
            question = check.question(at);
        } else {
            var variable = scope.variables().get(at.text("var", ""));
            if (variable == null || variable.question() == null) throw at.error(Code.REFERENCE, "is neither a question nor an argument that names one");
            question = variable.question();
        }
        if (question.group() != null && !question.group().equals(scope.group())) {
            throw at.error(Code.REFERENCE, "\"" + question.linkId() + "\" can only be used in a row of \"" + question.group() + '"');
        }
        return question;
    }

    private Question changeable(Cursor at, PackageScope scope) throws SpecException {
        var question = target(at, scope);
        if (parts.locked.contains(question.linkId())) throw at.error(Code.REFERENCE, "\"" + question.linkId() + "\" is calculated and locked");
        return question;
    }

    private Variable choose(Cursor step, PackageScope scope) throws SpecException {
        check.message(step.at("title"), scope);
        boolean multiple = step.flag("multiple", false);
        if (step.at("options").exists() == step.at("from").exists()) throw step.error(Code.SCHEMA, "needs either \"options\" or \"from\"");
        if (step.at("from").exists()) {
            var row = scope.rowOf(check.rows(step.at("from"), scope));
            if (!step.at("label").exists()) throw step.error(Code.SCHEMA, "needs \"label\", which names each row");
            if (step.at("other").exists() || step.at("selected").exists()) throw step.error(Code.SCHEMA, "\"other\" and \"selected\" need \"options\"");
            check.shown(step.at("label"), scope.with("row", row));
            return multiple ? row.asRows() : row;
        }
        if (step.at("label").exists()) throw step.at("label").error(Code.SCHEMA, "needs \"from\"");
        var type = optionType(step.at("options"), scope);
        check.message(step.at("other"), scope);
        if (step.at("other").exists() && type != ValueType.TEXT) throw step.at("other").error(Code.TYPE, "needs options whose values are texts");
        var chosen = Variable.of(multiple ? type.list() : type, false);
        check.expression(step.at("selected"), scope, chosen.type());
        return chosen;
    }

    private ValueType optionType(Cursor options, PackageScope scope) throws SpecException {
        ValueType type = null;
        for (var option : options.entries()) {
            var value = option.node().isTextual() ? option : option.at("value");
            check.message(option.at("label"), scope);
            var found = switch (value.node().getNodeType()) {
                case STRING -> ValueType.TEXT;
                case NUMBER -> ValueType.DECIMAL;
                case BOOLEAN -> ValueType.BOOLEAN;
                default -> type;
            };
            if (type != null && found != type) throw value.error(Code.TYPE, "has another type than the options before it");
            type = found;
        }
        if (type == null) throw options.error(Code.TYPE, "needs an option with a value");
        return type;
    }

    private Variable invoke(Cursor step, PackageScope scope, boolean canWrite) throws SpecException {
        var name = step.at("operation");
        var operation = scope.names().operations().get(name.text());
        if (operation == null) throw name.unknown("operation");
        if (operation.kind() == Kind.WRITE && !canWrite) {
            throw step.error(Code.REFERENCE, "changes the chart, so it needs a confirm step before it and a record that can be changed");
        }
        requireInputs(step, operation, scope);
        return scope.resultOf(name.text());
    }

    private void requireInputs(Cursor step, OperationContract operation, PackageScope scope) throws SpecException {
        for (var input : step.at("input").entries()) {
            var port = OperationContract.named(operation.input(), input.key());
            if (port != null && port.fixed()) throw input.error(Code.TYPE, "is fixed by the package and cannot be calculated by a command");
        }
        var given = new HashSet<>(check.inputs(step.at("input"), operation.input(), scope).keySet());
        parts.operations.at(step.text("operation", null)).at("input").entries().forEach(input -> given.add(input.key()));
        Checker.requireInputs(step, operation.input(), given);
    }

    /** A window for entries that are never part of the record. Its button is the confirmation of the write that it carries out. */
    private Variable enter(Cursor step, PackageScope scope) throws SpecException {
        check.message(step.at("title"), scope);
        check.message(step.at("accept"), scope);
        var fields = new HashMap<String, ValueType>();
        var numbers = new HashSet<String>();
        var entered = Variable.row(fields::get, numbers::contains);
        var inside = scope.with(step.text("as", null), entered);
        for (var section : step.at("sections").entries()) {
            check.message(section.at("title"), scope);
            for (var field : section.at("fields").entries()) {
                // A condition can only read what stands before the field, so that no two fields wait for each other.
                check.condition(field.at("when"), inside);
                var type = field(field, scope, numbers);
                if (fields.put(field.text("id", null), type) != null) throw field.at("id").error(Code.REFERENCE, "is used by two fields");
            }
        }
        var operation = scope.names().operations().get(step.text("operation", null));
        if (operation == null) {
            if (step.at("operation").exists()) throw step.at("operation").unknown("operation");
            if (step.at("input").exists()) throw step.at("input").error(Code.SCHEMA, "needs \"operation\"");
            return entered;
        }
        scope.names().read().use(step.text("operation", null));
        if (operation.kind() != Kind.WRITE) throw step.at("operation").error(Code.REFERENCE, "changes nothing, so it belongs in a step after the window");
        requireInputs(step, operation, inside);
        return entered;
    }

    /** @param numbers takes the field when it suggests or offers a number of somebody or a code */
    private ValueType field(Cursor field, PackageScope scope, Set<String> numbers) throws SpecException {
        check.message(field.at("label"), scope);
        check.message(field.at("unit"), scope);
        String kind = field.text("type", "");
        boolean isChoice = kind.equals("choice");
        for (var rule : field.entries()) {
            boolean fits = switch (rule.key()) {
                case "from", "options", "control" -> isChoice;
                case "maxLength" -> kind.equals("text");
                case "unit" -> kind.equals("text") || kind.equals("decimal");
                case "required" -> !kind.equals("boolean");
                default -> true;
            };
            if (!fits) throw rule.error(Code.SCHEMA, "has no meaning for a field of the type " + kind);
        }
        // Somebody may know only the month or the year. That is no day to calculate with, so the entry is a text.
        var type = isChoice || kind.equals("partialDate") ? ValueType.TEXT : ValueType.valueOf(kind.toUpperCase(Locale.ROOT));
        var suggested = check.expression(field.at("value"), scope, type);
        boolean offersNumber = isChoice && choices(field, scope);
        if (offersNumber || suggested != null && suggested.readsNumber()) numbers.add(field.text("id", null));
        return type;
    }

    /** @return whether a choice is a number of somebody or a code */
    private boolean choices(Cursor field, PackageScope scope) throws SpecException {
        var from = field.at("from");
        if (!from.exists() && !field.at("options").exists()) throw field.error(Code.SCHEMA, "needs \"options\" or \"from\"");
        boolean isNumber = false;
        if (from.exists()) {
            var row = scope.with("row", scope.rowOf(check.rows(from.at("rows"), scope)));
            check.shown(from.at("label"), row);
            isNumber = check.expression(from.at("value"), row, ValueType.TEXT).readsNumber();
        }
        var values = new HashSet<String>();
        for (var option : field.at("options").entries()) {
            check.message(option.at("label"), scope);
            if (!values.add(option.text("value", null))) throw option.at("value").error(Code.REFERENCE, "is the value of two options");
        }
        return isNumber;
    }

    private void print(Cursor step) throws SpecException {
        var report = step.at("report");
        var definition = parts.reports.at(step.text("report", ""));
        if (report.exists() && !definition.exists()) throw report.unknown("report");
        var selection = step.at("selection");
        if (selection.exists() && !definition.at("selections").at(selection.text()).exists()) throw selection.unknown("selection of the report:");
        var pages = step.at("pages");
        if (!pages.exists()) return;
        if (report.exists() != "choose".equals(pages.text())) throw pages.error(Code.REFERENCE, "\"choose\" belongs to a report, the other ways to the screen");
        if (!report.exists()) return;
        if (selection.exists()) throw pages.error(Code.REFERENCE, "leaves nothing to choose together with \"selection\"");
        if (definition.at("selections").entries().size() < 2) throw pages.error(Code.REFERENCE, "needs a report with at least two selections");
    }

    private void page(Cursor page, PackageScope scope, Checker place) throws SpecException {
        if (page.node().isTextual() && !parts.pages.contains(page.text())) throw page.unknown("page");
        place.expression(page, scope, ValueType.TEXT);
    }

    private static void group(Cursor group, PackageScope scope, boolean needsRow) throws SpecException {
        if (group.text() == null || !scope.isGroup(group.text())) throw group.unknown("repeating group");
        if (needsRow && !group.text().equals(scope.group())) throw group.error(Code.REFERENCE, "The command needs a row of \"" + group.text() + '"');
    }

    private void rows(Cursor step, PackageScope scope) throws SpecException {
        String action = step.text("action", "");
        boolean fill = action.equals("fill");
        group(step.at("group"), scope, !fill && !action.equals("add"));
        if (fill != step.at("from").exists()) throw step.error(Code.SCHEMA, "\"from\" belongs to the action \"fill\"");
        if (step.at("assign").exists() && !fill && !action.equals("add")) throw step.at("assign").error(Code.SCHEMA, "belongs to the actions \"fill\" and \"add\"");
        var values = fill ? scope.with("row", scope.rowOf(check.rows(step.at("from"), scope))) : scope;
        for (var value : step.at("assign").entries()) {
            var question = scope.names().questions().get(value.key());
            if (question == null || !step.text("group", "").equals(question.group())) throw value.error(Code.REFERENCE, "\"" + value.key() + "\" is not a question of the group");
            if (parts.locked.contains(value.key())) throw value.error(Code.REFERENCE, "\"" + value.key() + "\" is calculated and locked");
            check.answer(value, values, question);
        }
    }
}
