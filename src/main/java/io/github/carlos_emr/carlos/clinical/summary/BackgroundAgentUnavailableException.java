/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.net.SocketException;
import java.net.SocketTimeoutException;

/**
 * A background generation could not reach the agent: the connection was refused or reset, or it timed out. Nothing is
 * known to be wrong with the document, so a background worker puts the job back and waits longer each time, instead of
 * marking it failed for the day (an AI machine that is down at the start of the day would otherwise fail every planned
 * document within minutes). Only a caller in {@link SummaryLaneGate.Lane#BACKGROUND} gets this; a clinician gets the
 * same fixed message as before, as a plain {@link ClinicalSummaryGenerationException}.
 *
 * <p>An answer that came back but was refused, unreadable or out of contract is not this: it stays a failure.
 *
 * @since 2026-12-04
 */
public final class BackgroundAgentUnavailableException extends ClinicalSummaryGenerationException {
    public BackgroundAgentUnavailableException() {
        super("The AI agent could not be reached, so the background summary was not made. It can be done again later.");
    }

    /** Whether {@code failure} is the transport failing (refused, reset, timed out) rather than the answer. */
    static boolean isTransport(Exception failure) {
        return failure instanceof SocketException || failure instanceof SocketTimeoutException;
    }

    /** This type in the background lane; otherwise the clinician's {@code clinicianMessage}. */
    static ClinicalSummaryGenerationException forCurrentLane(String clinicianMessage) {
        return SummaryLaneGate.currentLane() == SummaryLaneGate.Lane.BACKGROUND
                ? new BackgroundAgentUnavailableException()
                : new ClinicalSummaryGenerationException(clinicianMessage);
    }
}
