/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.Serial;

/**
 * A fax that is not prepared or sent. The message is for the user and never names a patient, a file or a path.
 *
 * @since 2026-12-31
 */
public class FaxRefusedException extends SecurityException {

    @Serial
    private static final long serialVersionUID = 1L;

    public FaxRefusedException(String reason) {
        super(reason);
    }
}
