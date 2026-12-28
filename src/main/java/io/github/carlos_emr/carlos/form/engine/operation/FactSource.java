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

import io.github.carlos_emr.carlos.form.engine.contract.FactSchema;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.Map;
import java.util.Set;

/** Chart facts by name, as listed in the specification. */
public interface FactSource {
    /** Type of a fact, or null when it does not exist. */
    ValueType type(String name);

    /** Whether the fact is, or can be, a number of somebody or a code. See {@link FormOperation#numbers()}. */
    boolean isNumber(String name);

    /** Whether the fact is a setting of the site or the user. A package needs the approval of the site for each of them. */
    static boolean isSetting(String name) {
        return FactSchema.isSetting(name);
    }

    /** Values of the requested facts. A missing value has no entry. */
    Map<String, Object> read(OperationContext context, Set<String> names);
}
