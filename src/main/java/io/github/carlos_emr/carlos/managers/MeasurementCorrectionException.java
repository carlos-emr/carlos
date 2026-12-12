/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

/** Expected correction refusals. No patient identifiers or clinical text in the exception. */
public class MeasurementCorrectionException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public enum Reason { NOT_FOUND, ARCHIVED, TYPE_CHANGED, SOURCE_LINKED }

    private final Reason reason;

    public MeasurementCorrectionException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
