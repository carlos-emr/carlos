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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Strict, typed subset of JSON Logic for a package's completion policy.
 * Validate every branch before evaluation. No coercion, truthiness, nested object lookup,
 * author-defined functions, reflection or access to the request, patient or database.
 */
public final class NativeFormRules {
    private record Scope(String action, LegacyFormValues values) {}
    private record Expression(boolean logical, Function<Scope, Object> read) {
        boolean test(Scope scope) { return Boolean.TRUE.equals(read.apply(scope)); }
    }

    private final Expression root;

    private NativeFormRules(Expression root) {
        require(root.logical());
        this.root = root;
    }

    public static NativeFormRules compile(JsonNode rules, FormBindings bindings) {
        require(rules != null && rules.isObject() && rules.size() == 3 && rules.path("format").isInt()
                && rules.get("format").intValue() == 1 && "json-logic".equals(rules.path("language").textValue())
                && rules.has("completionWhen"));
        var flags = new HashMap<String, Boolean>();
        for (var field : bindings.fields()) flags.put(field.key(), field.kind().flag());
        return compile(rules.get("completionWhen"), flags);
    }

    static NativeFormRules compile(JsonNode expression, Map<String, Boolean> flags) {
        return new NativeFormRules(new Compiler(flags).node(expression, 1));
    }

    public boolean applies(String action, LegacyFormValues values) {
        require("save".equals(action) || "saveExit".equals(action) || "nextPage".equals(action));
        return root.test(new Scope(action, values));
    }

    private static final class Compiler {
        private final Map<String, Boolean> fields;
        private int nodes;

        Compiler(Map<String, Boolean> fields) { this.fields = fields; }

        Expression node(JsonNode n, int depth) {
            require(depth <= 12 && ++nodes <= 128);
            if (n.isBoolean()) return new Expression(true, _ -> n.booleanValue());
            if (n.isTextual()) {
                require(n.textValue().length() <= 256);
                return new Expression(false, _ -> n.textValue());
            }
            require(n.isObject() && n.size() == 1);
            var entry = n.properties().iterator().next();
            String op = entry.getKey();
            var args = entry.getValue();
            if ("var".equals(op)) return variable(args);
            require(args.isArray() && args.size() <= 32);
            var operands = new ArrayList<Expression>();
            for (var arg : args) operands.add(node(arg, depth + 1));
            return operator(op, operands);
        }

        private Expression variable(JsonNode args) {
            require(args.isTextual());
            String path = args.textValue();
            if ("action".equals(path)) return new Expression(false, Scope::action);
            require(path.matches("fields[.][A-Za-z0-9][A-Za-z0-9_-]{0,127}"));
            String key = path.substring(7);
            require(fields.containsKey(key));
            if (fields.get(key).booleanValue()) return new Expression(true, scope ->
                    Boolean.TRUE.equals(scope.values().flags().get(key)));
            return new Expression(false, scope -> {
                var values = scope.values();
                return Objects.toString(values.columns().containsKey(key) ? values.columns().get(key)
                        : values.extensions().get(key), "");
            });
        }

        private static Expression operator(String op, List<Expression> operands) {
            if (op.equals("===") || op.equals("!==")) {
                require(operands.size() == 2 && operands.getFirst().logical() == operands.getLast().logical());
                return new Expression(true, scope -> op.equals("===") == Objects.equals(
                        operands.getFirst().read().apply(scope), operands.getLast().read().apply(scope)));
            }
            require(operands.stream().allMatch(Expression::logical));
            return switch (op) {
                case "!" -> {
                    require(operands.size() == 1);
                    yield new Expression(true, scope -> !operands.getFirst().test(scope));
                }
                case "and", "or" -> {
                    require(operands.size() >= 2);
                    yield new Expression(true, scope -> "and".equals(op)
                            ? operands.stream().allMatch(arg -> arg.test(scope))
                            : operands.stream().anyMatch(arg -> arg.test(scope)));
                }
                case "if" -> {
                    require(operands.size() == 3);
                    yield new Expression(true, scope -> operands.get(operands.getFirst().test(scope) ? 1 : 2).test(scope));
                }
                default -> throw new IllegalArgumentException("Unsupported native rule");
            };
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid native rule");
    }
}
