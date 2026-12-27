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

import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContracts;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Catalogue with the operations that the sample packages use. Nothing in it can be carried out. */
public record SampleOperations(Map<String, OperationContract> operations) implements OperationContracts {
    public SampleOperations() {
        this(List.<OperationContract>of(
                new Declared("measurement.history@1", OperationContract.Kind.READ,
                        Map.of("types", new OperationContract.Port(ValueType.TEXTS, true, true), "instructions", new OperationContract.Port(ValueType.TEXTS, false, true),
                                "limit", new OperationContract.Port(ValueType.DECIMAL, false, true)),
                        Map.of("date", ValueType.DATE, "value", ValueType.TEXT), true),
                new Declared("measurement.append@1", OperationContract.Kind.WRITE,
                        Map.of("type", new OperationContract.Port(ValueType.TEXT, true, true), "value", new OperationContract.Port(ValueType.TEXT, true, false),
                                "instruction", new OperationContract.Port(ValueType.TEXT, false, false), "date", new OperationContract.Port(ValueType.DATE, false, false)),
                        Map.of(), false),
                new Declared("directory.provider@1", OperationContract.Kind.LOOKUP, Map.of("query", new OperationContract.Port(ValueType.TEXT, false, false)),
                        Map.of("number", ValueType.TEXT, "formattedName", ValueType.TEXT), true),
                new Declared("medication.list@1", OperationContract.Kind.READ, Map.of(), Map.of("name", ValueType.TEXT, "atc", ValueType.TEXT), true),
                new Declared("episode.list@1", OperationContract.Kind.READ, Map.of("type", new OperationContract.Port(ValueType.TEXT, true, true)),
                        Map.of("id", ValueType.TEXT, "state", ValueType.TEXT, "dueDate", ValueType.DATE), true),
                new Declared("episode.advance@1", OperationContract.Kind.WRITE,
                        Map.of("type", new OperationContract.Port(ValueType.TEXT, true, true), "states", new OperationContract.Port(ValueType.TEXTS, true, true),
                                "state", new OperationContract.Port(ValueType.TEXT, true, false), "id", new OperationContract.Port(ValueType.TEXT, false, false),
                                "dueDate", new OperationContract.Port(ValueType.DATE, false, false)),
                        Map.of("id", ValueType.TEXT), false),
                new Declared("prevention.list@1", OperationContract.Kind.READ,
                        Map.of("types", new OperationContract.Port(ValueType.TEXTS, false, false), "withExtension", new OperationContract.Port(ValueType.TEXT, false, true),
                                "extensionValue", new OperationContract.Port(ValueType.TEXT, false, false)),
                        Map.of("id", ValueType.TEXT, "status", ValueType.TEXT, "dateText", ValueType.TEXT), true),
                new Declared("prevention.append@1", OperationContract.Kind.WRITE,
                        Map.of("type", new OperationContract.Port(ValueType.TEXT, true, true), "status", new OperationContract.Port(ValueType.TEXT, true, false),
                                "provider", new OperationContract.Port(ValueType.TEXT, true, false), "date", new OperationContract.Port(ValueType.DATE, true, false),
                                "never", new OperationContract.Port(ValueType.BOOLEAN, false, false), "extension.*", new OperationContract.Port(ValueType.TEXT, false, false),
                                "unlisted", new OperationContract.Port(ValueType.BOOLEAN, false, true), "withExtension", new OperationContract.Port(ValueType.TEXT, false, true),
                                "episodeType", new OperationContract.Port(ValueType.TEXT, false, true)),
                        Map.of("id", ValueType.TEXT), false),
                new Declared("document.linked@1", OperationContract.Kind.READ,
                        Map.of("kind", new OperationContract.Port(ValueType.TEXT, true, true), "linkedOnly", new OperationContract.Port(ValueType.BOOLEAN, false, true)),
                        Map.of("id", ValueType.TEXT, "linked", ValueType.BOOLEAN), true),
                new Declared("requisition.link@1", OperationContract.Kind.WRITE, Map.of("report", new OperationContract.Port(ValueType.TEXT, true, false)),
                        Map.of("id", ValueType.TEXT), false))
                .stream().collect(Collectors.toMap(OperationContract::id, operation -> operation)));
    }

    private record Declared(String id, Kind kind, Map<String, Port> input, Map<String, ValueType> output, boolean rows) implements OperationContract {
        /** As the operation of the same name in the application has them. */
        @Override
        public Set<String> numbers() {
            return id.startsWith("directory.") ? Set.of("number") : id.startsWith("medication.") ? Set.of("atc") : Set.of();
        }

        @Override
        public boolean needsRecord() {
            return id.startsWith("requisition.");
        }

        @Override
        public List<Privilege> privileges() {
            return List.of();
        }
    }

    @Override
    public Optional<OperationContract> find(String id) {
        return Optional.ofNullable(operations.get(id));
    }

    @Override
    public Set<String> ids() {
        return operations.keySet();
    }

    @Override
    public Map<String, OperationContract.Port> link(String target) {
        return target.equals("billing.new")
                ? Map.of("date", new OperationContract.Port(ValueType.DATE, false, false), "claimReport", new OperationContract.Port(ValueType.TEXT, false, false)) : null;
    }
}
