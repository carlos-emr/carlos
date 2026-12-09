/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * A background generation stopped because a clinician needed the model ({@link SummaryLaneGate}): the work is not
 * refused and nothing is wrong with the document, so a background worker should do it again later and count it as
 * cancelled for a clinician, not as a failure. Only a call in {@link SummaryLaneGate.Lane#BACKGROUND} can end this
 * way; a clinician's own call is never cancelled, so this is never shown to one.
 */
public final class BackgroundCallCancelledException extends ClinicalSummaryGenerationException {
    public BackgroundCallCancelledException() {
        super("The background summary was stopped so a clinician's request could run. It can be done again later.");
    }
}
