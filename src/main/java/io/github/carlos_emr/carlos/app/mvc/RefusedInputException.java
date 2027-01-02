/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

/**
 * What the user sent cannot be used, so the handler does not run. Not a fault, and not logged.
 *
 * @since 2026-12-28
 */
final class RefusedInputException extends Exception {

    private static final long serialVersionUID = 1L;

    private final transient OutcomeView answer;

    RefusedInputException(OutcomeView answer) {
        super("The form was refused");
        this.answer = answer;
    }

    OutcomeView answer() {
        return answer;
    }
}
