/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * A background generation could not start in time because clinicians kept the model, or the background slot, busy
 * ({@link SummaryLaneGate}). Nothing is wrong with the work: a background worker should put it back for later, and not
 * count it as a failure. Only a caller in {@link SummaryLaneGate.Lane#BACKGROUND} gets this; a clinician gets the
 * fixed busy message as a plain {@link ClinicalSummaryGenerationException}.
 */
public final class BackgroundServerBusyException extends ClinicalSummaryGenerationException {
    public BackgroundServerBusyException() {
        super("The model was busy with clinicians' requests, so the background summary was not started. It can be done again later.");
    }

    /**
     * The refusal for a call that found no free slot in time: this type in the background lane, otherwise the
     * clinician's {@code clinicianMessage}.
     */
    static ClinicalSummaryGenerationException forCurrentLane(String clinicianMessage) {
        return SummaryLaneGate.currentLane() == SummaryLaneGate.Lane.BACKGROUND
                ? new BackgroundServerBusyException()
                : new ClinicalSummaryGenerationException(clinicianMessage);
    }
}
