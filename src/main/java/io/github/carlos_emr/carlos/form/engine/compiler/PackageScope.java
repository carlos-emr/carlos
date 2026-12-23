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
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionScope;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Group;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Names in reach of an expression: those of the package, and at one place also a row and the values of a command.
 *
 * @param group repeating group whose row is current, or null
 */
record PackageScope(Names names, String group, Map<String, Variable> variables) implements ExpressionScope {

    /** Before the name of a derived value where it stands beside link ids. */
    static final String DERIVED = "derived:";

    /**
     * Names that the whole package can use.
     *
     * @param operations operations of {@code behaviour.operations} by the name that the package gave them
     * @param numberFacts whether a fact is a number of somebody or a code
     * @param numbers questions and derived values that hold such a number
     * @param read what the package takes from its operations. It is entered while its expressions and commands are compiled
     * @param release release of the package
     */
    record Names(Map<String, Question> questions, Map<String, Group> groups, Function<String, ValueType> facts, Predicate<String> numberFacts,
                 Map<String, ValueType> derived, Numbers numbers, Map<String, FormOperation> operations, Reads read,
                 Map<String, ValueType> parameters, String release) { }

    /**
     * Questions, by link id, and derived values that hold a number of somebody or a code, because something gives them one.
     * A rule can read a question before that is known. Its presentation is then compiled a second time.
     */
    static final class Numbers {
        private final Set<String> known = new HashSet<>();
        private final Set<String> denied = new HashSet<>();

        void add(String name) {
            known.add(name);
        }

        boolean contains(String name) {
            if (!known.contains(name)) denied.add(name);
            return known.contains(name);
        }

        /** Whether an answer since the last call was wrong. */
        boolean wereUnknown() {
            boolean wrong = !Collections.disjoint(denied, known);
            denied.clear();
            return wrong;
        }
    }

    /** Output fields of operations that expressions read, by the name that the package gave the operation. One that only runs has none. */
    static final class Reads {
        private final Map<String, Set<String>> all = new HashMap<>();
        private final Map<String, Set<String>> inCommand = new HashMap<>();

        private void add(String operation, String field) {
            for (var read : List.of(all, inCommand)) read.computeIfAbsent(operation, _ -> new HashSet<>()).add(field);
        }

        void use(String operation) {
            all.computeIfAbsent(operation, _ -> new HashSet<>());
        }

        /** Every operation that something uses. */
        Set<String> operations() {
            return all.keySet();
        }

        void startCommand() {
            inCommand.clear();
        }

        /** Whether the package reads {@code field} without ever reading {@code other}. */
        boolean lacks(String operation, String field, String other) {
            return lacks(all, operation, field, other);
        }

        /** The same for what was read since the command started. */
        boolean commandLacks(String operation, String field, String other) {
            return lacks(inCommand, operation, field, other);
        }

        private static boolean lacks(Map<String, Set<String>> read, String operation, String field, String other) {
            var fields = read.getOrDefault(operation, Set.of());
            return fields.contains(field) && !fields.contains(other);
        }
    }

    /**
     * A command argument, a step result or a row.
     *
     * @param type type of the whole value, null when only its fields can be read
     * @param numbers whether a field, or for null the whole value, is a number of somebody or a code
     * @param question what an argument of type {@code item} names, otherwise null
     */
    record Variable(ValueType type, Function<String, ValueType> fields, Predicate<String> numbers, Question question) {
        static Variable of(ValueType type, boolean isNumber) {
            return new Variable(type, _ -> null, _ -> isNumber, null);
        }

        static Variable of(Question question) {
            return new Variable(question.valueType(), _ -> null, _ -> false, question);
        }

        static Variable row(Function<String, ValueType> fields, Predicate<String> numbers) {
            return new Variable(null, fields, numbers, null);
        }

        static Variable row(FormOperation operation) {
            return row(field -> FormOperation.named(operation.output(), field), field -> field != null && operation.isNumber(field));
        }

        Variable asRows() {
            return new Variable(ValueType.ROWS, fields, numbers, null);
        }
    }

    /** What a step of a command gets from an operation. */
    Variable resultOf(String operation) {
        names.read.use(operation);
        return rowOf(operation).asRows();
    }

    private Variable rowOf(String operation) {
        return Variable.row(field -> result(operation, field), Variable.row(names.operations.get(operation)).numbers());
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
                case RESULT -> { return rowOf(reference.name()); }
                case VARIABLE -> {
                    var rowsOfStep = variables.get(reference.name());
                    return Variable.row(rowsOfStep.fields(), rowsOfStep.numbers());
                }
                case GROUP -> {
                    var row = inside(reference.name());
                    return Variable.row(field -> column(field) == null ? null : row.item(field), names.numbers::contains);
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
        names.read.use(operation);
        if (field == null) return ValueType.ROWS;
        names.read.add(operation, field);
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
    public boolean isNumber(Reference reference) {
        var name = reference.name();
        return switch (reference.kind()) {
            case FACT -> names.numberFacts.test(name);
            case RESULT -> reference.field() != null && names.operations.get(name).isNumber(reference.field());
            case ITEM, COLUMN, WRITTEN, STORED -> names.numbers.contains(name);
            case DERIVED -> names.numbers.contains(DERIVED + name);
            case VARIABLE -> {
                var variable = variables.get(name);
                yield variable.question == null ? variable.numbers.test(reference.field()) : names.numbers.contains(variable.question.linkId());
            }
            case PARAMETER, RECORD, SUBMISSION, GROUP -> false;
        };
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
    public String groupOf(String linkId) {
        var question = names.questions.get(linkId);
        return question == null ? null : question.group();
    }

    @Override
    public String release() {
        return names.release;
    }
}
