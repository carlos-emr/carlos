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
import java.util.List;
import java.util.Map;

/**
 * A reusable clinical operation. Spring collects all implementations; the id with its version is what packages name.
 * An implementation must not know any form.
 */
public interface FormOperation {
    /** For example {@code measurement.latest@1}. */
    String id();

    Kind kind();

    Map<String, Port> input();

    /** Output fields of a row, or of the single result. A name ending in {@code .*} accepts any suffix. */
    Map<String, ValueType> output();

    /** Whether the result is a list of rows. */
    boolean rows();

    /** Checked on every call in addition to {@code _form} and {@code _demographic}. */
    List<Privilege> privileges();

    /**
     * @throws OperationFailure with a message for the clinician that contains no patient data
     */
    OperationResult execute(OperationContext context, Map<String, Object> input) throws OperationFailure;

    /** Effect class. */
    enum Kind { READ, LOOKUP, WRITE }

    /** {@code fixed}: written in the package as plain JSON, not as an expression. */
    record Port(ValueType type, boolean required, boolean fixed) { }

    record Privilege(String object, String right) { }
}
