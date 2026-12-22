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

import java.io.Serial;

/** An operation refused or could not finish. The message is shown to the clinician and has no patient data. */
public final class OperationFailure extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    private final String input;

    public OperationFailure(String message) {
        super(message);
        input = null;
    }

    private OperationFailure(String message, String input) {
        super(message);
        this.input = input;
    }

    /** The package gives this input, but its question has no answer or its fact no value. */
    static OperationFailure unanswered(String input) {
        return new OperationFailure("Not available: " + input + " has no value.", input);
    }

    /** Name of the input that has no value, or null when that is not the reason. */
    public String input() {
        return input;
    }
}
