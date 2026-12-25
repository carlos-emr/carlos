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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation.Kind;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation.Port;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation.Privilege;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Declared shape of one operation, as listed in {@code operations.md}. It can be read without the application, but not run.
 *
 * @param details inputs that can be without a value. In a list each entry can be missing, but not the list
 * @param changes for a write, the reads and lookups that can give another result after it
 * @param extraPrivileges privileges added according to fixed inputs
 * @param servesForm whether it needs {@code _form} only because it serves the open form, so that the right of that form counts instead
 * @param agreement refuses fixed inputs that do not fit together, see {@link FormOperation#checkFixed}
 * @param explanations see {@link FormOperation#explained}
 * @param reasons see {@link FormOperation#reasons}
 */
record Contract(String id, Kind kind, Map<String, Port> input, Set<String> details, Map<String, ValueType> output, Set<String> numbers, boolean rows, Set<String> changes,
                List<Privilege> privileges, List<Function<Map<String, Object>, List<Privilege>>> extraPrivileges, boolean servesForm,
                Consumer<Map<String, Object>> agreement, Function<Map<String, Object>, Map<String, String>> explanations,
                Function<Map<String, Object>, Map<String, String>> reasons) implements FormOperation {

    static Builder of(Kind kind, String id) {
        return new Builder(kind, id);
    }

    @Override
    public void checkFixed(Map<String, Object> fixed) {
        agreement.accept(fixed);
    }

    @Override
    public Map<String, String> explained(Map<String, Object> fixed) {
        return explanations.apply(fixed);
    }

    @Override
    public Map<String, String> reasons(Map<String, Object> fixed) {
        return reasons.apply(fixed);
    }

    @Override
    public List<Privilege> privileges(String right) {
        return servesForm ? inPlaceOfForm(privileges, right) : privileges;
    }

    @Override
    public List<Privilege> privileges(String right, Map<String, Object> fixed) {
        var base = privileges(right);
        if (extraPrivileges.isEmpty() || fixed == null || fixed.isEmpty()) return base;
        var all = new LinkedHashSet<>(base);
        for (var rule : extraPrivileges) {
            var more = rule.apply(fixed);
            if (more != null) all.addAll(servesForm ? inPlaceOfForm(more, right) : more);
        }
        return List.copyOf(all);
    }

    static List<Privilege> inPlaceOfForm(List<Privilege> needs, String right) {
        return needs.stream().map(needed -> needed.object().equals(Registration.FORM) ? new Privilege(right, needed.right()) : needed).toList();
    }

    @Override
    public OperationResult execute(OperationContext context, Map<String, Object> values) {
        throw new UnsupportedOperationException(id + " runs only in the application");
    }

    /**
     * Refuses inputs that do not have the declared names and types, which only a host mistake can cause, and inputs that have
     * no value although the result depends on them.
     */
    void check(Map<String, Object> values) throws OperationFailure {
        for (var value : values.entrySet()) {
            var port = FormOperation.named(input, value.getKey());
            if (port == null || value.getValue() != null && !port.type().accepts(value.getValue())) {
                throw new IllegalArgumentException("Input " + value.getKey() + " does not fit " + id);
            }
            if (isDetail(value.getKey()) ? value.getValue() == null && port.type().isList() : isUnanswered(value.getValue())) throw OperationFailure.unanswered(value.getKey());
        }
        for (var port : input.entrySet()) {
            if (port.getValue().required() && !values.containsKey(port.getKey())) throw OperationFailure.unanswered(port.getKey());
        }
        agreement.accept(values);
    }

    @Override
    public boolean isDetail(String name) {
        return details.contains(name) || details.stream().anyMatch(detail -> detail.endsWith(".*") && name.startsWith(detail.substring(0, detail.length() - 1)));
    }

    /** An empty list is a value: it asks for nothing. A list with a gap would ask for less than the package means. */
    private static boolean isUnanswered(Object value) {
        return value == null || value instanceof String text && text.isBlank() || value instanceof List<?> list && list.stream().anyMatch(Objects::isNull);
    }

    static final class Builder {
        private final Kind kind;
        private final String id;
        private final Map<String, Port> input = new LinkedHashMap<>();
        private final Set<String> details = new HashSet<>();
        private final Map<String, ValueType> output = new LinkedHashMap<>();
        private final Set<String> numbers = new HashSet<>();
        private final Set<String> changes = new HashSet<>();
        private final List<Privilege> privileges = new ArrayList<>();
        private final List<Function<Map<String, Object>, List<Privilege>>> extraPrivileges = new ArrayList<>();
        private boolean servesForm;
        private Consumer<Map<String, Object>> agreement = _ -> { };
        private Function<Map<String, Object>, Map<String, String>> explanations = _ -> Map.of();
        private Function<Map<String, Object>, Map<String, String>> reasons = _ -> Map.of();

        private Builder(Kind kind, String id) {
            this.kind = kind;
            this.id = id;
        }

        Builder needs(String object, String right) {
            privileges.add(new Privilege(object, right));
            return this;
        }

        /** Additional privileges required when the fixed inputs of a call match. */
        Builder needsWhen(Function<Map<String, Object>, List<Privilege>> additional) {
            extraPrivileges.add(Objects.requireNonNull(additional, "additional"));
            return this;
        }

        /** Whoever may open the calling form may use it, also a form that is opened with another right than {@code _form}. */
        Builder needsOpenForm(String right) {
            servesForm = true;
            return needs(Registration.FORM, right);
        }

        Builder required(ValueType type, String... names) {
            return ports(new Port(type, true, false), names);
        }

        Builder optional(ValueType type, String... names) {
            return ports(new Port(type, false, false), names);
        }

        /** Optional, and also harmless when the package gives it and it has no value. */
        Builder detail(ValueType type, String... names) {
            details.addAll(List.of(names));
            return optional(type, names);
        }

        /** The package has to say it, and an empty one says something too. */
        Builder stated(ValueType type, String... names) {
            details.addAll(List.of(names));
            return required(type, names);
        }

        /** Required plain JSON of the package. */
        Builder fixed(ValueType type, String... names) {
            return ports(new Port(type, true, true), names);
        }

        Builder option(ValueType type, String... names) {
            return ports(new Port(type, false, true), names);
        }

        /** An option that says nothing without another one. */
        Builder together(String option, String needed) {
            return agreeing(values -> {
                if (values.containsKey(option) && !values.containsKey(needed)) throw new IllegalArgumentException(option + " needs " + needed);
            });
        }

        Builder agreeing(Consumer<Map<String, Object>> check) {
            agreement = agreement.andThen(check);
            return this;
        }

        Builder explaining(Function<Map<String, Object>, Map<String, String>> fields) {
            explanations = fields;
            return this;
        }

        Builder reasoning(Function<Map<String, Object>, Map<String, String>> fields) {
            reasons = fields;
            return this;
        }

        private Builder ports(Port port, String... names) {
            for (var name : names) input.put(name, port);
            return this;
        }

        Builder gives(ValueType type, String... names) {
            for (var name : names) output.put(name, type);
            return this;
        }

        /** Texts that are the number of a person, a practice, a claim or a telephone, a code of a list, or whose content nobody knows here. */
        Builder givesNumber(ValueType type, String... names) {
            numbers.addAll(List.of(names));
            return gives(type, names);
        }

        /** @param ids see {@link FormOperation#changes} */
        Builder changes(String... ids) {
            changes.addAll(List.of(ids));
            return this;
        }

        Contract rows() {
            return build(true);
        }

        Contract single() {
            return build(false);
        }

        private Contract build(boolean rows) {
            return new Contract(id, kind, Collections.unmodifiableMap(input), Set.copyOf(details), Collections.unmodifiableMap(output), Set.copyOf(numbers), rows, Set.copyOf(changes),
                    List.copyOf(privileges), List.copyOf(extraPrivileges), servesForm, agreement, explanations, reasons);
        }
    }
}
