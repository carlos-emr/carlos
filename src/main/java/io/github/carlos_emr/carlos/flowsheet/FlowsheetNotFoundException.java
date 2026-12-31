/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The clinic has no such flowsheet, or the flowsheet has no such item. */
public final class FlowsheetNotFoundException extends ResponseStatusException {

    FlowsheetNotFoundException(String reason) {
        super(HttpStatus.NOT_FOUND, reason);
    }
}
