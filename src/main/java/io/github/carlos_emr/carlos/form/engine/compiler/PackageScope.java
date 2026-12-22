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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionScope;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Group;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Names in reach of an expression: those of the package, and at one place also a row and the values of a command.
 *
 * @param group repeating group whose row is current, or null
 */
record PackageScope(Names names, String group, Map<String, Variable> variables) implements ExpressionScope {

    /**
     * Names that the whole package can use.
     *
     * @param operations operations of {@code behaviour.operations} by the name that the package gave them
     * @param read output fields that the package reads, by the name of the operation. They are entered while its expressions are compiled
     * @param release release of the package
     */
    record Names(Map<String, Question> questions, Map<String, Group> groups, Function<String, ValueType> facts, Map<String, ValueType> derived,
                 Map<String, FormOperation> operations, Map<String, Set<String>> read, Map<String, ValueType> parameters, String release) { }

    /**
     * A command argument, a step result or a row.
     *
     * @param type type of the whole value, null when only its fields can be read
     * @param question what an argument of type {@code item} names, otherwise null
     */
    record Variable(ValueType type, Function<String, ValueType> fields, Question question) {
        static Variable of(ValueType type) {
            return new Variable(type, _ -> null, null);
        }

        static Variable of(Question question) {
            return new Variable(question.valueType(), _ -> null, question);
        }

        static Variable row(Function<String, ValueType> fields) {
            return new Variable(null, fields, null);
        }

    }

    /** What a step of a command gets from an operation. */
    Variable resultOf(String operation) {
        return new Variable(ValueType.ROWS, field -> result(operation, field), null);
    }

    PackageScope with(String name, Variable variable) {
        var extended = new HashMap<>(variables);
        extended.put(name, variable);
        return new PackageScope(names, group, extended);
    }

    /** One row of an expression of type {@link ValueType#ROWS}. */
    Variable rowOf(Expression rows) {
        for (var reference : rows.references()) {
            switch (reference.kind()) {
                case RESULT -> { return Variable.row(field -> result(reference.name(), field)); }
                case VARIABLE -> { return Variable.row(variables.get(reference.name()).fields()); }
                case GROUP -> {
                    var row = inside(reference.name());
                    return Variable.row(field -> column(field) == null ? null : row.item(field));
                }
                default -> { }
            }
        }
        throw new IllegalStateException("Rows without a source");
    }

    @Override
    public ValueType item(String linkId) {
        var question = names.questions.get(linkId);
        return question == null || question.group() != null && !question.group().equals(group) ? null : question.valueType();
    }

    @Override
    public ValueType column(String linkId) {
        var question = names.questions.get(linkId);
        return question == null || question.group() == null ? null : question.valueType().list();
    }

    @Override
    public ValueType fact(String name) {
        return names.facts.apply(name);
    }

    @Override
    public ValueType derived(String name) {
        return names.derived.get(name);
    }

    @Override
    public ValueType result(String operation, String field) {
        var used = names.operations.get(operation);
        if (used == null) return null;
        if (field == null) return ValueType.ROWS;
        names.read.computeIfAbsent(operation, _ -> new HashSet<>()).add(field);
        return FormOperation.named(used.output(), field);
    }

    @Override
    public ValueType parameter(String name) {
        return names.parameters.get(name);
    }

    @Override
    public ValueType variable(String name, String field) {
        var variable = variables.get(name);
        if (variable == null) return null;
        return field == null ? variable.type : variable.fields.apply(field);
    }

    @Override
    public PackageScope inside(String linkId) {
        return new PackageScope(names, linkId, variables);
    }

    @Override
    public boolean isGroup(String linkId) {
        return names.groups.containsKey(linkId);
    }

    @Override
    public String release() {
        return names.release;
    }
}
