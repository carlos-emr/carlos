/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

/**
 * A controller declares something the pages cannot serve, found while the application starts. The
 * message names the class and member, so the start-up log says what to correct.
 *
 * @since 2026-12-28
 */
public final class InvalidPageException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public InvalidPageException(String where, String mistake) {
        super(where + ": " + mistake);
    }
}
