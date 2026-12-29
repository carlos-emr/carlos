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

import java.io.Serial;

/**
 * An operation refused or could not finish. The clinician reads the sentence of the reason in the language of the form. The
 * message of the exception is only its key: a log can hold it, and an argument can come from the chart.
 */
public final class OperationFailure extends Exception {
    @Serial
    private static final long serialVersionUID = 2L;

    private final transient OperationResult.Remark reason;
    private final String input;

    /** @param key of the sentence, see {@link OperationResult.Remark} */
    public OperationFailure(String key, Object... arguments) {
        this(OperationResult.Remark.of(key, arguments), null);
    }

    OperationFailure(OperationResult.Remark reason) {
        this(reason, null);
    }

    private OperationFailure(OperationResult.Remark reason, String input) {
        super(input == null ? reason.key() : reason.key() + ": " + input);
        this.reason = reason;
        this.input = input;
    }

    /** The package gives this input, but its question has no answer or its fact no value. */
    static OperationFailure unanswered(String input) {
        return about(input, "incomplete");
    }

    /** The sentence names the questions behind the input as {0}: the clinician does not know the name of the input. */
    static OperationFailure about(String input, String key) {
        return new OperationFailure(OperationResult.Remark.of(key), input);
    }

    public OperationResult.Remark reason() {
        return reason;
    }

    /** Name of the input that has no usable value, or null when that is not the reason. */
    public String input() {
        return input;
    }
}
