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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.contract.Contract;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Adapts {@link DeclaredContracts} to the runtime {@link OperationCatalogue} and {@link FactSource} views for tests and
 * tools that inspect declared shapes without starting the application.
 */
public final class DeclaredOperations {
    static final List<Contract> CONTRACTS = DeclaredContracts.CONTRACTS;

    private DeclaredOperations() { }

    /** Catalogue that answers what exists. Its operations and addresses cannot be used. */
    public static OperationCatalogue catalogue() {
        var operations = new TreeMap<String, FormOperation>();
        CONTRACTS.forEach(contract -> operations.put(contract.id(), unexecutable(contract)));
        return new OperationCatalogue() {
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
                return DeclaredContracts.linkParameters(target);
            }

            @Override
            public Optional<String> url(String target, Map<String, Object> parameters, OperationContext context) {
                throw new UnsupportedOperationException("Addresses exist only in the application");
            }
        };
    }

    /** Facts that answer their type. They cannot be read. */
    public static FactSource facts() {
        return new FactSource() {
            @Override
            public ValueType type(String name) {
                return DeclaredContracts.factType(name);
            }

            @Override
            public boolean isNumber(String name) {
                return DeclaredContracts.isFactNumber(name);
            }

            @Override
            public Map<String, Object> read(OperationContext context, Set<String> names) {
                throw new UnsupportedOperationException("Facts exist only in the application");
            }
        };
    }

    private static FormOperation unexecutable(Contract contract) {
        return new FormOperation() {
            @Override
            public String id() {
                return contract.id();
            }

            @Override
            public Kind kind() {
                return contract.kind();
            }

            @Override
            public Map<String, Port> input() {
                return contract.input();
            }

            @Override
            public Map<String, ValueType> output() {
                return contract.output();
            }

            @Override
            public Set<String> numbers() {
                return contract.numbers();
            }

            @Override
            public boolean rows() {
                return contract.rows();
            }

            @Override
            public void checkFixed(Map<String, Object> fixed) {
                contract.checkFixed(fixed);
            }

            @Override
            public Map<String, String> explained(Map<String, Object> fixed) {
                return contract.explained(fixed);
            }

            @Override
            public Map<String, String> reasons(Map<String, Object> fixed) {
                return contract.reasons(fixed);
            }

            @Override
            public boolean needsRecord() {
                return contract.needsRecord();
            }

            @Override
            public Set<String> changes() {
                return contract.changes();
            }

            @Override
            public List<Privilege> privileges() {
                return contract.privileges();
            }

            @Override
            public List<Privilege> privileges(String right) {
                return contract.privileges(right);
            }

            @Override
            public List<Privilege> privileges(String right, Map<String, Object> fixed) {
                return contract.privileges(right, fixed);
            }

            @Override
            public boolean isDetail(String name) {
                return contract.isDetail(name);
            }

            @Override
            public OperationResult execute(OperationContext context, Map<String, Object> input) {
                throw new UnsupportedOperationException(contract.id() + " runs only in the application");
            }
        };
    }
}
