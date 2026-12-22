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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Catalogue with the operations that the sample packages use. Nothing in it can be carried out. */
public record SampleOperations(Map<String, FormOperation> operations) implements OperationCatalogue {
    public SampleOperations() {
        this(List.<FormOperation>of(
                new Declared("measurement.history@1", FormOperation.Kind.READ,
                        Map.of("types", new FormOperation.Port(ValueType.TEXTS, true, true), "limit", new FormOperation.Port(ValueType.DECIMAL, false, true)),
                        Map.of("date", ValueType.DATE, "value", ValueType.TEXT), true),
                new Declared("measurement.append@1", FormOperation.Kind.WRITE,
                        Map.of("type", new FormOperation.Port(ValueType.TEXT, true, true), "value", new FormOperation.Port(ValueType.TEXT, true, false),
                                "date", new FormOperation.Port(ValueType.DATE, false, false)),
                        Map.of(), false),
                new Declared("directory.provider@1", FormOperation.Kind.LOOKUP, Map.of("search", new FormOperation.Port(ValueType.TEXT, true, false)),
                        Map.of("id", ValueType.TEXT, "name", ValueType.TEXT), true))
                .stream().collect(Collectors.toMap(FormOperation::id, operation -> operation)));
    }

    private record Declared(String id, Kind kind, Map<String, Port> input, Map<String, ValueType> output, boolean rows) implements FormOperation {
        @Override
        public List<Privilege> privileges() {
            return List.of();
        }

        @Override
        public OperationResult execute(OperationContext context, Map<String, Object> input) {
            throw new UnsupportedOperationException();
        }
    }

    @Override
    public Optional<FormOperation> find(String id) {
        return Optional.ofNullable(operations.get(id));
    }

    @Override
    public Set<String> ids() {
        return operations.keySet();
    }

    @Override
    public Map<String, FormOperation.Port> link(String target) {
        return target.equals("billing.new") ? Map.of("date", new FormOperation.Port(ValueType.DATE, false, false)) : null;
    }

    @Override
    public Optional<String> url(String target, Map<String, Object> parameters, OperationContext context) {
        throw new UnsupportedOperationException();
    }
}
