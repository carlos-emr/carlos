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
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
        var asked = new LinkedHashMap<String, Map<String, Object>>();
        var uses = context.known().plan().behaviour().operations();
        uses.values().stream().filter(Behaviour.OperationUse::onOpen).forEach(use -> load(use, context, call, results, asked, new ArrayList<>()));
        return asked;
    }

    private void load(Behaviour.OperationUse use, FormContext context, OperationContext call, Map<String, OperationResult> results,
                      Map<String, Map<String, Object>> asked, List<String> waiting) {
        if (results.containsKey(use.name()) || waiting.contains(use.name())) return;
        waiting.add(use.name());
        // An operation can use the result of another one, also through a derived value.
        var needed = new HashSet<String>();
        use.input().values().forEach(bound -> collectResults(bound, context, needed));
        collectResults(use.when(), context, needed);
        for (String name : needed) {
            var other = context.known().plan().behaviour().operations().get(name);
            if (other != null && other.onOpen()) load(other, context, call, results, asked, waiting);
        }
        Missing unknown = context.unavailable(use.when());
        if (unknown == null && use.when() != null && !Boolean.TRUE.equals(use.when().evaluate(context))) return;
        Answered answered = unknown == null ? read(use, context, Map.of(), call) : new Answered(Map.of(), unavailable(unknown, use, context));
        results.put(use.name(), answered.result());
        asked.put(use.name(), answered.input());
        context.forgetDerived();
    }

    private static void collectResults(Object bound, FormContext context, Set<String> names) {
        if (bound instanceof Map<?, ?> nested) nested.values().forEach(value -> collectResults(value, context, names));
        if (!(bound instanceof Expression expression)) return;
        for (var reference : expression.references()) {
            if (reference.kind() == Expression.Reference.Kind.RESULT) names.add(reference.name());
            if (reference.kind() == Expression.Reference.Kind.DERIVED) collectResults(context.known().plan().behaviour().derived().get(reference.name()), context, names);
        }
    }

    /** @param input what the operation was asked; empty when it could not be asked at all */
    record Answered(Map<String, Object> input, OperationResult result) { }

    /** A read or lookup. {@code arguments} are values from a command of the package and replace the bound ones. */
    Answered read(Behaviour.OperationUse use, FormContext context, Map<String, Object> arguments, OperationContext call) {
        var input = new LinkedHashMap<String, Object>();
        return new Answered(input, read(use, context, arguments, call, input));
    }

    private OperationResult read(Behaviour.OperationUse use, FormContext context, Map<String, Object> arguments, OperationContext call, Map<String, Object> input) {
        String language = context.known().language();
        try {
            FormOperation operation = find(use.operation(), language);
            // An operation that needs the result of another one says the same as that one. It has not found nothing.
            Missing unknown = unavailable(use.input(), arguments.keySet(), context);
            if (unknown != null) return unavailable(unknown, use, context);
            input.putAll(input(operation, use.input(), context, arguments));
            // Nothing was looked up, so this is not the same as an empty chart.
            if (missing(operation, input) != null) throw new OperationFailure(messages.engine(language, "operation.unanswered"));
            if (!isAllowed(operation, call.user(), call.demographicNo(), call.right())) return unavailable(Missing.DENIED, use, context);
            OperationResult result = operation.execute(call, input);
            // The words of the package for a refusal are not said here: they may name the form that the user may not see.
            if (result.remark() != null && isDrawn(use, context)) return remarked(result, language);
            if (result.state() == OperationResult.State.OK || result.message() != null && use.unavailable() == null) return result;
            return unavailable(Missing.of(result.state()), use, context);
        } catch (OperationFailure failure) {
            return use.unavailable() == null ? new OperationResult(OperationResult.State.FAILED, List.of(),
                    failure.input() == null ? failure.getMessage() : messages.engine(language, "operation.unanswered"))
                    : unavailable(Missing.FAILED, use, context);
        } catch (SecurityException _) {
            return unavailable(Missing.DENIED, use, context);
        } catch (RuntimeException failure) {
            // The message of a database error can quote chart data.
            MiscUtils.getLogger().error("Form operation {} failed: {}", use.operation(), failure.getClass().getName());
            return unavailable(Missing.FAILED, use, context);
        }
    }

    /**
     * A clinical write. The caller has an open transaction and rolls it back on every exception.
     *
     * @return with a text for the user when the operation did something else than the form asked
     * @throws FormRefusal when the user has no right to write, or the operation refuses
     */
    OperationResult write(String id, Map<String, Object> bound, FormContext context, EvaluationContext scope,
                          Map<String, Object> arguments, OperationContext call) throws FormRefusal {
        String language = context.known().language();
        try {
            FormOperation operation = find(id, language);
            if (!isAllowed(operation, call.user(), call.demographicNo(), call.right())) {
                throw new FormRefusal(FormRefusal.Code.DENIED, messages.engine(language, "operation.writeDenied"));
            }
            for (var each : bound.entrySet()) {
                if (unavailable(Map.of(each.getKey(), each.getValue()), arguments.keySet(), context) != null) {
                    throw new OperationFailure(messages.engine(language, "operation.incomplete", each.getKey()));
                }
            }
            var input = input(operation, bound, scope, arguments);
            String missing = missing(operation, input);
            if (missing != null) throw new OperationFailure(messages.engine(language, "operation.incomplete", missing));
            OperationResult result = operation.execute(call, input);
            // Nothing may look as if it were in the chart when it is not.
            if (result.state() != OperationResult.State.OK) {
                throw new OperationFailure(result.message() == null ? messages.engine(language, "operation.failed") : result.message());
            }
            return result.remark() == null ? result : remarked(result, language);
        } catch (SecurityException _) {
            throw new FormRefusal(FormRefusal.Code.DENIED, messages.engine(language, "operation.writeDenied"));
        } catch (OperationFailure failure) {
            throw new FormRefusal(FormRefusal.Code.CHECK,
                    failure.input() == null ? failure.getMessage() : messages.engine(language, "operation.incomplete", failure.input()));
        }
    }

    private OperationResult remarked(OperationResult result, String language) {
        OperationResult.Remark remark = result.remark();
        return new OperationResult(result.state(), result.rows(), messages.engine(language, "operation." + remark.key(), remark.arguments().toArray()), remark);
    }

    /** Whether a plot of the package shows values of this operation. */
    private static boolean isDrawn(Behaviour.OperationUse use, FormContext context) {
        Reports reports = context.known().plan().reports();
        if (reports == null) return false;
        var drawn = new HashSet<String>();
        reports.expressions().forEach((pointer, expression) -> { if (pointer.startsWith(Reports.PLOTS)) collectResults(expression, context, drawn); });
        return drawn.contains(use.name());
    }

    FormOperation find(String id, String language) throws OperationFailure {
        return catalogue.find(id).orElseThrow(() -> new OperationFailure(messages.engine(language, "operation.failed")));
    }

    /** Names of the writes for which this user lacks a privilege. */
    Set<String> denied(FormPlan plan, LoggedInInfo user, int demographicNo) {
        return plan.behaviour().operations().values().stream().filter(use -> catalogue.find(use.operation())
                        .filter(operation -> operation.kind() == FormOperation.Kind.WRITE && !isAllowed(operation, user, demographicNo, plan.right())).isPresent())
                .map(Behaviour.OperationUse::name).collect(Collectors.toUnmodifiableSet());
    }

    private boolean isAllowed(FormOperation operation, LoggedInInfo user, int demographicNo, String right) {
        return operation.privileges(right).stream().allMatch(needed -> security.hasPrivilege(user, needed.object(), needed.right(), demographicNo));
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
        return operation.input().entrySet().stream().filter(port -> port.getValue().required() && input.get(port.getKey()) == null)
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
