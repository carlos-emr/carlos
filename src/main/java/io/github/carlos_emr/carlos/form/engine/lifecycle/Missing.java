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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import java.util.stream.Stream;

/** Why an expression has no known value. Of several reasons the last one here counts, because trying again can help. */
enum Missing {
    /** A stored answer that its question cannot express. In an expression it would look like an empty one. */
    UNREADABLE,
    DENIED,
    FAILED;

    /** Null for a result that can be relied on. */
    static Missing of(OperationResult.State state) {
        return switch (state) {
            case OK -> null;
            case DENIED -> DENIED;
            case FAILED -> FAILED;
        };
    }

    static Missing worst(Stream<Missing> reasons) {
        return reasons.filter(reason -> reason != null).max(Missing::compareTo).orElse(null);
    }

    /** What an operation answers that needed it. */
    OperationResult.State state() {
        return this == DENIED ? OperationResult.State.DENIED : OperationResult.State.FAILED;
    }
}
