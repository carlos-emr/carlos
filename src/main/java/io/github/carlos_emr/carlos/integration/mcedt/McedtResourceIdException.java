/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

/**
 * Refuses a posted MCEDT {@code resourceId} that is not a whole number written in ASCII digits.
 *
 * <p>Every MCEDT handler reads the selected ids through {@link ActionUtils#getResourceIds} before it
 * calls the EDT service, so a malformed id (a stale page, a hand-built request) ends the request
 * before any service call or response byte. {@link McedtFailures} answers it with HTTP 400.</p>
 *
 * <p>The message is fixed and never repeats the submitted value.</p>
 *
 * @since 2026-12-10
 */
public class McedtResourceIdException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the refusal with its fixed message.
     */
    public McedtResourceIdException() {
        super("MCEDT resource id must be a whole number");
    }
}
