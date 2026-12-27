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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Binds the operations of a package to the host's operations and checks the privileges of each call. */
@Service
public class OperationRunner {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final OperationCatalogue catalogue;
    private final SecurityInfoManager security;
    private final MessageComposer messages;

    public OperationRunner(OperationCatalogue catalogue, SecurityInfoManager security, MessageComposer messages) {
        this.catalogue = catalogue;
        this.security = security;
        this.messages = messages;
    }

    /**
     * Runs every operation that is loaded with the record and adds its result to {@code results}, which {@code context}
     * reads. A failure stays with its operation and never prevents that the form opens.
     *
     * @return what each operation was asked
     */
    Map<String, Map<String, Object>> load(FormContext context, OperationContext call, Map<String, OperationResult> results) {
        return load(PlanIndex.of(context.known().plan()).loaded().keySet(), context, results, use -> read(use, context, Map.of(), call));
    }

    /**
     * Reads again what the entries of a save have changed, in the transaction of that save. The next save of the window decides
     * with it, so it must not find there that somebody else had made them.
     *
     * An operation that refuses, or a right that is missing, leaves a result without rows in the place of the earlier one, and
     * the next save asks the clinician. Every other failure passes, because the database can have ended the transaction with it.
     *
     * @param effects those that were carried out
     * @param results the earlier results, which {@code context} reads. What is read now takes their place
     * @return what each operation was asked that was read
     */
    Map<String, Map<String, Object>> loadAgain(Set<String> effects, FormContext context, OperationContext call, Map<String, OperationResult> results) {
        FormPlan plan = context.known().plan();
        Set<String> changed = plan.behaviour().effects().stream().filter(effect -> effects.contains(effect.id())).flatMap(effect -> catalogue.find(effect.operation()).stream())
                .flatMap(operation -> operation.changes().stream()).collect(Collectors.toSet());
        return load(PlanIndex.of(plan).decidingWith(plan, changed), context, results, use -> {
            var input = new LinkedHashMap<String, Object>();
            return new Answered(input, ask(use, context, Map.of(), call, input));
        });
    }

    private Map<String, Map<String, Object>> load(Set<String> names, FormContext context, Map<String, OperationResult> results, Function<Behaviour.OperationUse, Answered> reader) {
        var asked = new LinkedHashMap<String, Map<String, Object>>();
        var open = new LinkedHashSet<>(names);
        names.forEach(name -> load(name, open, context, results, asked, reader));
        return asked;
    }

    private void load(String name, Set<String> open, FormContext context, Map<String, OperationResult> results, Map<String, Map<String, Object>> asked,
                      Function<Behaviour.OperationUse, Answered> reader) {
        if (!open.remove(name)) return;
        // An operation can use the result of another one, also through a derived value.
        PlanIndex.of(context.known().plan()).loaded().get(name).forEach(needed -> load(needed, open, context, results, asked, reader));
        Behaviour.OperationUse use = context.known().plan().behaviour().operations().get(name);
        Missing unknown = context.unavailable(use.when());
        if (unknown == null && use.when() != null && !Boolean.TRUE.equals(use.when().evaluate(context))) return;
        Answered answered = unknown == null ? reader.apply(use) : new Answered(Map.of(), unavailable(unknown, use, context));
        results.put(name, answered.result());
        asked.put(name, answered.input());
        context.forgetDerived();
    }

    /** @param input what the operation was asked; empty when it could not be asked at all */
    record Answered(Map<String, Object> input, OperationResult result) { }

    /** A read or lookup. {@code arguments} are values from a command of the package and replace the bound ones. */
    Answered read(Behaviour.OperationUse use, FormContext context, Map<String, Object> arguments, OperationContext call) {
        var input = new LinkedHashMap<String, Object>();
        try {
            return new Answered(input, ask(use, context, arguments, call, input));
        } catch (RuntimeException failure) {
            // The message of a database error can quote chart data.
            MiscUtils.getLogger().error("Form operation {} failed: {}", use.operation(), failure.getClass().getName());
            return new Answered(input, unavailable(Missing.FAILED, use, context));
        }
    }

    private OperationResult ask(Behaviour.OperationUse use, FormContext context, Map<String, Object> arguments, OperationContext call, Map<String, Object> input) {
        String language = context.known().language();
        try {
            FormOperation operation = find(use.operation());
            // An operation that needs the result of another one says the same as that one. It has not found nothing.
            Missing unknown = unavailable(use.input(), arguments.keySet(), context);
            if (unknown != null) return unavailable(unknown, use, context);
            input.putAll(input(operation, use.input(), context, arguments));
            // Nothing was looked up, so this is not the same as an empty chart.
            if (missing(operation, input) != null) return unanswered(use, context);
            if (!isAllowed(operation, call.user(), call.demographicNo(), call.right(), input)) return unavailable(Missing.DENIED, use, context);
            OperationResult result = operation.execute(call, input);
            var rows = worded(result.rows(), language);
            // The words of the package for a refusal are not said here: they may name the form that the user may not see.
            if (result.incomplete() != null && PlanIndex.of(context.known().plan()).drawn().contains(use.name())) {
                return new OperationResult(result.state(), rows, messages.remark(language, result.incomplete(), null), result.incomplete());
            }
            return result.state() == OperationResult.State.OK ? new OperationResult(result.state(), rows, text(result.remarks(), null, language))
                    : unavailable(Missing.of(result.state()), use, context);
        } catch (OperationFailure failure) {
            if (failure.input() != null) return unanswered(use, context);
            // The package says what is missing on this form, the operation what is wrong in the chart.
            String reason = messages.remark(language, failure.reason(), null);
            String text = use.unavailable() == null ? reason : unavailable(Missing.FAILED, use, context).message() + ' ' + reason;
            return new OperationResult(OperationResult.State.FAILED, List.of(), text);
        } catch (SecurityException _) {
            return unavailable(Missing.DENIED, use, context);
        }
    }

    /**
     * Questions behind the contents of a write whose stored answers nobody can read.
     *
     * @param needed without these the entry would be wrong: the operation needs that input, or a text of it would silently lack a part
     * @param details these are only missing in the entry
     */
    record Unreadable(Set<String> needed, Set<String> details) { }

    /** @param replaced inputs for which a command gives a value of its own */
    Unreadable unreadable(String id, Map<String, Object> bound, Set<String> replaced, FormContext scope) {
        var found = new Unreadable(new LinkedHashSet<>(), new LinkedHashSet<>());
        Map<String, FormOperation.Port> ports = catalogue.find(id).map(FormOperation::input).orElse(Map.of());
        bound.forEach((name, value) -> {
            if (!replaced.contains(name)) unreadable(ports, name, value, scope, found);
        });
        return found;
    }

    private static void unreadable(Map<String, FormOperation.Port> ports, String name, Object bound, FormContext scope, Unreadable found) {
        if (bound instanceof Map<?, ?> nested) nested.forEach((key, value) -> unreadable(ports, name + '.' + key, value, scope, found));
        if (!(bound instanceof Expression expression)) return;
        Set<String> questions = scope.unreadable(expression);
        if (questions.isEmpty()) return;
        FormOperation.Port port = port(ports, name);
        boolean isDetail = port != null && !port.required() && expression.evaluate(scope) == null;
        (isDetail ? found.details() : found.needed()).addAll(questions);
    }

    /**
     * A clinical write. The caller has an open transaction and rolls it back on every exception.
     *
     * @param label what the package calls the entry, or null
     * @return with a text for the user when the operation did something else than the form asked, or could not be told everything
     * @throws FormRefusal when the user has no right to write, or the operation refuses
     */
    OperationResult write(String id, Map<String, Object> bound, Message label, FormContext context, FormContext scope,
                          Map<String, Object> arguments, OperationContext call) throws FormRefusal {
        String language = context.known().language();
        try {
            FormOperation operation = find(id);
            if (!isAllowed(operation, call.user(), call.demographicNo(), call.right(), fixed(operation, bound))) {
                throw new FormRefusal(FormRefusal.Code.DENIED, messages.engine(language, "operation.writeDenied"));
            }
            for (var each : bound.entrySet()) {
                if (unavailable(Map.of(each.getKey(), each.getValue()), arguments.keySet(), context) != null) {
                    throw refusal(incomplete(each.getKey(), bound, context));
                }
            }
            Unreadable unreadable = unreadable(id, bound, arguments.keySet(), scope);
            if (!unreadable.needed().isEmpty()) {
                throw refusal(messages.engine(language, "operation.unreadable", messages.entry(context.known().plan(), language, unreadable.needed())));
            }
            var input = input(operation, bound, scope, arguments);
            String missing = missing(operation, input);
            if (missing != null) throw refusal(incomplete(missing, bound, context));
            OperationResult result = operation.execute(call, input);
            // Nothing may look as if it were in the chart when it is not.
            if (result.state() != OperationResult.State.OK) throw new OperationFailure("failed");
            String told = text(result.remarks(), name(label, context), language);
            String lacks = unreadable.details().isEmpty() ? null
                    : messages.engine(language, "operation.lacks", messages.entry(context.known().plan(), language, unreadable.details()));
            return new OperationResult(result.state(), worded(result.rows(), language), joined(Stream.of(told, lacks)));
        } catch (SecurityException _) {
            // Otherwise the clinician would have been asked before the save, and only the entry would be left out.
            MiscUtils.getLogger().warn("Form operation {} needs a right that it does not state", id);
            throw new FormRefusal(FormRefusal.Code.DENIED, messages.engine(language, "operation.writeDenied"));
        } catch (OperationFailure failure) {
            throw refusal(failure.input() == null ? messages.remark(language, failure.reason(), name(label, context))
                    : sentenceAbout(failure.reason().key(), failure.input(), bound, context));
        }
    }

    /**
     * What the clinician has to know about the entry that this effect has made for earlier answers. Without a right to the
     * operation nothing is said about the chart.
     *
     * @param now null when the save makes no entry in its place
     */
    String leftBehind(Behaviour.Effect effect, FormContext before, FormContext now, OperationContext call) {
        FormOperation operation = catalogue.find(effect.operation()).orElse(null);
        if (operation == null || !isAllowed(operation, call.user(), call.demographicNo(), call.right(), fixed(operation, effect.input()))) return null;
        var earlier = input(operation, effect.input(), before, Map.of());
        if (missing(operation, earlier) != null) return null;
        OperationResult.Remark remark = operation.leftBehind(call, earlier, now == null ? null : input(operation, effect.input(), now, Map.of()));
        return remark == null ? null : messages.remark(before.known().language(), remark, name(effect.label(), before));
    }

    private String name(Message label, FormContext context) {
        return messages.text(context.known().plan(), context.known().language(), label, context);
    }

    /** What an operation says in a row, beside a value. From here on it is a text like the others. */
    private List<Map<String, Object>> worded(List<Map<String, Object>> rows, String language) {
        return rows.stream().map(row -> {
            if (row.values().stream().noneMatch(OperationResult.Remark.class::isInstance)) return row;
            var words = new LinkedHashMap<>(row);
            words.replaceAll((_, value) -> value instanceof OperationResult.Remark remark ? messages.remark(language, remark, null) : value);
            return Collections.unmodifiableMap(words);
        }).toList();
    }

    private String text(List<OperationResult.Remark> remarks, String entry, String language) {
        return joined(remarks.stream().map(remark -> messages.remark(language, remark, entry)));
    }

    /** Null when there is nothing to tell. */
    private static String joined(Stream<String> sentences) {
        String text = sentences.filter(Objects::nonNull).collect(Collectors.joining(" "));
        return text.isEmpty() ? null : text;
    }

    private static FormRefusal refusal(String text) {
        return new FormRefusal(FormRefusal.Code.CHECK, text);
    }

    private String incomplete(String input, Map<String, Object> bound, FormContext context) {
        return sentenceAbout("incomplete", input, bound, context);
    }

    /** Names the questions behind an input of a write. The name of the input itself says nothing to a clinician. */
    private String sentenceAbout(String key, String input, Map<String, Object> bound, FormContext context) {
        FormPlan plan = context.known().plan();
        String language = context.known().language();
        return messages.engine(language, "operation." + key,
                messages.entry(plan, language, bound(bound, input) instanceof Expression value ? PlanEvaluator.named(plan, List.of(), value) : List.of()));
    }

    /** The package can also write the inputs {@code field.*} as one object. */
    private static Object bound(Map<String, Object> bound, String input) {
        int dot = input.indexOf('.');
        return !bound.containsKey(input) && dot > 0 && bound.get(input.substring(0, dot)) instanceof Map<?, ?> nested ? nested.get(input.substring(dot + 1)) : bound.get(input);
    }

    FormOperation find(String id) throws OperationFailure {
        return catalogue.find(id).orElseThrow(() -> new OperationFailure("failed"));
    }

    /** Names of the writes for which this user lacks a privilege. */
    Set<String> denied(FormPlan plan, LoggedInInfo user, int demographicNo) {
        return plan.behaviour().operations().values().stream().filter(use -> catalogue.find(use.operation())
                        .filter(operation -> operation.kind() == FormOperation.Kind.WRITE
                                && !isAllowed(operation, user, demographicNo, plan.right(), fixed(operation, use.input()))).isPresent())
                .map(Behaviour.OperationUse::name).collect(Collectors.toUnmodifiableSet());
    }

    /** An operation that does not exist is not a matter of rights. It fails when it is carried out. */
    boolean mayWrite(String id, Map<String, Object> bound, LoggedInInfo user, FormPlan plan, int demographicNo) {
        return catalogue.find(id).map(operation -> isAllowed(operation, user, demographicNo, plan.right(), fixed(operation, bound))).orElse(true);
    }

    private boolean isAllowed(FormOperation operation, LoggedInInfo user, int demographicNo, String right, Map<String, Object> fixed) {
        return operation.privileges(right, fixed).stream().allMatch(needed -> security.hasPrivilege(user, needed.object(), needed.right(), demographicNo));
    }

    /** Plain fixed values from a package binding, converted to their Java types for privilege checks. */
    private static Map<String, Object> fixed(FormOperation operation, Map<String, Object> bound) {
        if (bound == null || bound.isEmpty()) return Map.of();
        var plain = new LinkedHashMap<String, Object>();
        bound.forEach((name, value) -> {
            if (value instanceof Expression) return;
            FormOperation.Port port = port(operation.input(), name);
            plain.put(name, convert(port == null ? null : port.type(), value instanceof JsonNode json ? JSON.convertValue(json, Object.class) : value));
        });
        return plain;
    }

    /** Why the result of another operation is missing that is an input here, null when every input is known. */
    private static Missing unavailable(Map<String, Object> bound, Set<String> replaced, FormContext context) {
        return Missing.worst(bound.entrySet().stream().filter(each -> !replaced.contains(each.getKey())).map(each -> switch (each.getValue()) {
            case Expression expression -> context.unavailable(expression);
            case Map<?, ?> nested -> unavailable(texts(nested), Set.of(), context);
            case null, default -> null;
        }));
    }

    private static Map<String, Object> texts(Map<?, ?> nested) {
        var plain = new LinkedHashMap<String, Object>();
        nested.forEach((key, value) -> plain.put(String.valueOf(key), value));
        return plain;
    }

    private OperationResult unavailable(Missing reason, Behaviour.OperationUse use, FormContext context) {
        String language = context.known().language();
        String text = use.unavailable() == null ? messages.engine(language, reason == Missing.DENIED ? "operation.denied" : "operation.failed") : messages.text(context.known().plan(), language, use.unavailable(), context);
        return new OperationResult(reason.state(), List.of(), text);
    }

    private OperationResult unanswered(Behaviour.OperationUse use, FormContext context) {
        return use.unavailable() != null ? unavailable(Missing.FAILED, use, context)
                : new OperationResult(OperationResult.State.FAILED, List.of(), messages.engine(context.known().language(), "operation.unanswered"));
    }

    private static Map<String, Object> input(FormOperation operation, Map<String, Object> bound, EvaluationContext context, Map<String, Object> arguments) {
        var input = new LinkedHashMap<String, Object>();
        bound.forEach((name, value) -> bind(operation, name, value, context, input));
        for (var argument : arguments.entrySet()) {
            FormOperation.Port port = port(operation.input(), argument.getKey());
            // The browser only fills ports that take an expression. A fixed one belongs to the package.
            if (port == null || port.fixed()) throw new IllegalArgumentException("Operation " + operation.id() + " has no such input");
            input.put(argument.getKey(), argument.getValue() instanceof String text && text.isEmpty() ? null : convert(port.type(), argument.getValue()));
        }
        return input;
    }

    private static void bind(FormOperation operation, String name, Object bound, EvaluationContext context, Map<String, Object> input) {
        FormOperation.Port port = port(operation.input(), name);
        if (port == null && bound instanceof Map<?, ?> nested) {
            nested.forEach((key, value) -> bind(operation, name + '.' + key, value, context, input));
            return;
        }
        // An input without a value stays in the map. It is not the same as one that the package does not give.
        input.put(name, bound instanceof Expression expression ? expression.evaluate(context)
                : convert(port == null ? null : port.type(), bound instanceof JsonNode json ? JSON.convertValue(json, Object.class) : bound));
    }

    private static FormOperation.Port port(Map<String, FormOperation.Port> ports, String name) {
        FormOperation.Port exact = ports.get(name);
        for (int dot = name.lastIndexOf('.'); exact == null && dot > 0; dot = name.lastIndexOf('.', dot - 1)) exact = ports.get(name.substring(0, dot) + ".*");
        return exact;
    }

    private static String missing(FormOperation operation, Map<String, Object> input) {
        return operation.input().entrySet().stream().filter(port -> port.getValue().required()
                        && (operation.isDetail(port.getKey()) && !port.getValue().type().isList()
                        ? !input.containsKey(port.getKey()) : input.get(port.getKey()) == null))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /** A fixed value of the package or a value of a command as the Java type of the port. What does not fit is missing. */
    private static Object convert(ValueType type, Object plain) {
        if (plain == null || type == null) return plain;
        if (type == ValueType.ROWS) return plain instanceof List<?> ? plain : null;
        if (type.isList()) return plain instanceof List<?> list ? list.stream().map(each -> convert(type.element(), each)).toList() : null;
        String text = plain instanceof String string ? string : null;
        return switch (type) {
            case TEXT -> text == null ? Values.text(plain) : text;
            case DECIMAL -> plain instanceof Number number ? new BigDecimal(number.toString()) : text == null ? null : Values.number(text);
            case BOOLEAN -> plain instanceof Boolean ? plain : null;
            case DATE -> plain instanceof LocalDate ? plain : text == null ? null : Values.date(text, "year-first");
            default -> null;
        };
    }
}
