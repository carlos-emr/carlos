/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

/** Only constant, public error codes may cross the protocol boundary. */
final class MobileError extends RuntimeException {
    final int status;
    final String code;

    MobileError(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }
}
