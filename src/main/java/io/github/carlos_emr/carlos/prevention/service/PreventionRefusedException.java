/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.service;

/** The type, the patient or the record of a request does not exist or does not fit. Nothing was stored. */
public class PreventionRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    PreventionRefusedException(String reason) {
        super(reason);
    }
}
