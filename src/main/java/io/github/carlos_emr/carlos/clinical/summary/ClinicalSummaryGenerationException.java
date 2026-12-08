/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * Safe, fixed user-facing failure text. Never attach model responses or chart text. Not final only for
 * {@link BackgroundCallCancelledException}, which a background worker must tell apart from a failure.
 */
public class ClinicalSummaryGenerationException extends Exception {
    public ClinicalSummaryGenerationException(String message) {
        super(message);
    }
}
