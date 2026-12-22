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
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
     */
    void load(FormContext context, OperationContext call, Map<String, OperationResult> results) {
        var uses = context.known().plan().behaviour().operations();
        uses.values().stream().filter(Behaviour.OperationUse::onOpen).forEach(use -> load(use, context, call, results, new ArrayList<>()));
    }

    private void load(Behaviour.OperationUse use, FormContext context, OperationContext call, Map<String, OperationResult> results, List<String> waiting) {
        if (results.containsKey(use.name()) || waiting.contains(use.name())) return;
        waiting.add(use.name());
        // An operation can use the result of another one.
        for (Object bound : use.input().values()) {
            if (!(bound instanceof Expression expression)) continue;
            for (var reference : expression.references()) {
                var other = context.known().plan().behaviour().operations().get(reference.name());
                if (reference.kind() == Expression.Reference.Kind.RESULT && other != null && other.onOpen()) load(other, context, call, results, waiting);
            }
        }
        if (use.when() != null && !Boolean.TRUE.equals(use.when().evaluate(context))) return;
        results.put(use.name(), read(use, context, Map.of(), call));
    }

    /** A read or lookup. {@code arguments} are values from a command of the package and replace the bound ones. */
    OperationResult read(Behaviour.OperationUse use, FormContext context, Map<String, Object> arguments, OperationContext call) {
        String language = context.known().language();
        try {
            FormOperation operation = find(use.operation(), language);
            var input = input(operation, use.input(), context, arguments);
            // Without what it needs there is nothing to look up. That is an empty result and not a failure.
            if (missing(operation, input) != null) return OperationResult.ok(List.of());
            if (!isAllowed(operation, call.user(), call.demographicNo())) return unavailable(OperationResult.State.DENIED, use, context, "operation.denied");
            return operation.execute(call, input);
        } catch (OperationFailure failure) {
            return use.unavailable() == null ? new OperationResult(OperationResult.State.FAILED, List.of(), failure.getMessage())
                    : unavailable(OperationResult.State.FAILED, use, context, null);
        } catch (SecurityException _) {
            return unavailable(OperationResult.State.DENIED, use, context, "operation.denied");
        } catch (RuntimeException failure) {
            // The message of a database error can quote chart data.
            MiscUtils.getLogger().error("Form operation {} failed: {}", use.operation(), failure.getClass().getName());
            return unavailable(OperationResult.State.FAILED, use, context, "operation.failed");
        }
    }

    /**
     * A clinical write. The caller has an open transaction and rolls it back on every exception.
     *
     * @throws FormRefusal when the user has no right to write, or the operation refuses
     */
    OperationResult write(String id, Map<String, Object> bound, FormContext context, io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext scope,
                          Map<String, Object> arguments, OperationContext call) throws FormRefusal {
        String language = context.known().language();
        try {
            FormOperation operation = find(id, language);
            if (!isAllowed(operation, call.user(), call.demographicNo())) {
                throw new FormRefusal(FormRefusal.Code.DENIED, messages.engine(language, "operation.denied"));
            }
            var input = input(operation, bound, scope, arguments);
            String missing = missing(operation, input);
            if (missing != null) throw new OperationFailure(messages.engine(language, "operation.incomplete", missing));
            return operation.execute(call, input);
        } catch (OperationFailure failure) {
            throw new FormRefusal(FormRefusal.Code.CHECK, failure.getMessage());
        }
    }

    FormOperation find(String id, String language) throws OperationFailure {
        return catalogue.find(id).orElseThrow(() -> new OperationFailure(messages.engine(language, "operation.failed")));
    }

    private boolean isAllowed(FormOperation operation, LoggedInInfo user, int demographicNo) {
        return operation.privileges().stream().allMatch(needed -> security.hasPrivilege(user, needed.object(), needed.right(), demographicNo));
    }

    private OperationResult unavailable(OperationResult.State state, Behaviour.OperationUse use, FormContext context, String key) {
        String language = context.known().language();
        String text = use.unavailable() == null ? messages.engine(language, key) : messages.text(context.known().plan(), language, use.unavailable(), context);
        return new OperationResult(state, List.of(), text);
    }

    private static Map<String, Object> input(FormOperation operation, Map<String, Object> bound,
                                             io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext context,
                                             Map<String, Object> arguments) throws OperationFailure {
        var input = new LinkedHashMap<String, Object>();
        bound.forEach((name, value) -> {
            Object evaluated = value(value, context);
            if (evaluated != null) input.put(name, evaluated);
        });
        for (var argument : arguments.entrySet()) {
            FormOperation.Port port = port(operation.input(), argument.getKey());
            // The browser only fills ports that the operation evaluates; fixed ports belong to the package.
            if (port == null || port.fixed()) throw new OperationFailure("Unknown input " + argument.getKey());
            Object value = convert(port.type(), argument.getValue());
            if (value == null) input.remove(argument.getKey());
            else input.put(argument.getKey(), value);
        }
        return input;
    }

    private static Object value(Object bound, io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext context) {
        return switch (bound) {
            case null -> null;
            case Expression expression -> expression.evaluate(context);
            case JsonNode fixed -> JSON.convertValue(fixed, Object.class);
            case Map<?, ?> nested -> {
                var values = new HashMap<String, Object>();
                nested.forEach((name, value) -> {
                    Object evaluated = value(value, context);
                    if (evaluated != null) values.put(String.valueOf(name), evaluated);
                });
                yield values;
            }
            default -> bound;
        };
    }

    private static FormOperation.Port port(Map<String, FormOperation.Port> ports, String name) {
        FormOperation.Port exact = ports.get(name);
        if (exact != null) return exact;
        int dot = name.indexOf('.');
        return dot < 0 ? null : ports.get(name.substring(0, dot) + ".*");
    }

    private static String missing(FormOperation operation, Map<String, Object> input) {
        return operation.input().entrySet().stream().filter(port -> port.getValue().required() && input.get(port.getKey()) == null)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    /** JSON value of a command to the type of the port. A value that does not fit is missing. */
    private static Object convert(ValueType type, Object sent) {
        if (sent == null) return null;
        if (type.isList() && type != ValueType.ROWS) {
            if (!(sent instanceof List<?> list)) return null;
            var values = new ArrayList<>();
            for (Object each : list) values.add(convert(type.element(), each));
            return values;
        }
        return switch (type) {
            case TEXT -> sent instanceof String text ? text.isEmpty() ? null : text : Values.text(sent);
            case DECIMAL -> sent instanceof BigDecimal || !(sent instanceof String text) ? sent instanceof BigDecimal ? sent : null : Values.number(text);
            case BOOLEAN -> sent instanceof Boolean ? sent : null;
            case DATE -> sent instanceof String text ? Values.date(text, "year-first") : null;
            case ROWS -> sent instanceof List<?> ? sent : null;
            default -> null;
        };
    }
}
