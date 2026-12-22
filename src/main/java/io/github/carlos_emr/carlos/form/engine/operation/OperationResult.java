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

import java.util.List;
import java.util.Map;

/** Rows of an operation. An operation with a single result has exactly one row. */
public record OperationResult(State state, List<Map<String, Object>> rows, String message) {
    public OperationResult {
        rows = List.copyOf(rows);
    }

    /** Whether the rows can be relied on. */
    public enum State { OK, DENIED, FAILED }

    public static OperationResult ok(List<Map<String, Object>> rows) {
        return new OperationResult(State.OK, rows, null);
    }

    @Override
    public String toString() {
        return "OperationResult[" + state + ", " + rows.size() + " rows]";
    }
}
