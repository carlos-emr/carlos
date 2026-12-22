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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Declared shape of one operation, as listed in {@code operations.md}. It can be read without the application, but not run. */
record Contract(String id, Kind kind, Map<String, Port> input, Map<String, ValueType> output, boolean rows, List<Privilege> privileges)
        implements FormOperation {

    static Builder of(Kind kind, String id) {
        return new Builder(kind, id);
    }

    @Override
    public OperationResult execute(OperationContext context, Map<String, Object> values) {
        throw new UnsupportedOperationException(id + " runs only in the application");
    }

    /** Refuses inputs that do not have the declared names and types. Only a host mistake can cause that. */
    void check(Map<String, Object> values) throws OperationFailure {
        for (var value : values.entrySet()) {
            var port = FormOperation.named(input, value.getKey());
            if (port == null || value.getValue() != null && !port.type().accepts(value.getValue())) {
                throw new IllegalArgumentException("Input " + value.getKey() + " does not fit " + id);
            }
        }
        for (var port : input.entrySet()) {
            if (port.getValue().required() && values.get(port.getKey()) == null) {
                throw new OperationFailure("Information that this step needs is missing.");
            }
        }
    }

    static final class Builder {
        private final Kind kind;
        private final String id;
        private final Map<String, Port> input = new LinkedHashMap<>();
        private final Map<String, ValueType> output = new LinkedHashMap<>();
        private final List<Privilege> privileges = new ArrayList<>();

        private Builder(Kind kind, String id) {
            this.kind = kind;
            this.id = id;
        }

        Builder needs(String object, String right) {
            privileges.add(new Privilege(object, right));
            return this;
        }

        Builder required(ValueType type, String... names) {
            return ports(new Port(type, true, false), names);
        }

        Builder optional(ValueType type, String... names) {
            return ports(new Port(type, false, false), names);
        }

        /** Required plain JSON of the package. */
        Builder fixed(ValueType type, String... names) {
            return ports(new Port(type, true, true), names);
        }

        Builder option(ValueType type, String... names) {
            return ports(new Port(type, false, true), names);
        }

        private Builder ports(Port port, String... names) {
            for (var name : names) input.put(name, port);
            return this;
        }

        Builder gives(ValueType type, String... names) {
            for (var name : names) output.put(name, type);
            return this;
        }

        Contract rows() {
            return build(true);
        }

        Contract single() {
            return build(false);
        }

        private Contract build(boolean rows) {
            return new Contract(id, kind, Collections.unmodifiableMap(input), Collections.unmodifiableMap(output), rows, List.copyOf(privileges));
        }
    }
}
