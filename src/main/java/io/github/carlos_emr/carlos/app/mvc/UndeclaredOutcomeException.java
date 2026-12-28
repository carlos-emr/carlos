/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.ServletException;

/**
 * A handler returned a name it does not declare. The name itself is left out of the message: some
 * older handlers build it from request text.
 *
 * @since 2026-12-28
 */
final class UndeclaredOutcomeException extends ServletException {

    private static final long serialVersionUID = 1L;

    UndeclaredOutcomeException(String handler) {
        super(handler + " returned an outcome it does not declare");
    }
}
