/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.SQLTransientConnectionException;

/**
 * Every report session was in use: the queue was full, or no slot came free in time. Nothing is wrong with
 * the report itself, so its user is told to try again. When the wait used up a deadline, this is the cause
 * of the {@link java.sql.SQLTimeoutException} that ends the report.
 *
 * @since 2026-12-29
 */
public final class ReportCapacityException extends SQLTransientConnectionException {
    private static final long serialVersionUID = 1L;

    /** Carries no SQL, patient or connection detail. */
    public ReportCapacityException() {
        super("Report capacity exhausted");
    }
}
