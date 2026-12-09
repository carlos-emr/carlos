/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

/**
 * A growth graph cannot be drawn for this request, for a reason the clinician can be told: the
 * form did not name a graph CARLOS draws, the patient is not on file, or the patient's record has
 * no complete date of birth to measure age from.
 *
 * <p>Each used to end in a {@code NullPointerException} and a 500. The message carries no patient
 * data: it names the kind of gap, not the patient.</p>
 *
 * @since 2026-12-09
 */
public class GrowthGraphUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int status;
    private final String messageKey;
    private final String adviceKey;

    /**
     * @param status     int the HTTP status to answer with
     * @param messageKey String resource key of the sentence that says why no graph was drawn
     * @param adviceKey  String resource key of the sentence that says what to do, or {@code null}
     */
    public GrowthGraphUnavailableException(int status, String messageKey, String adviceKey) {
        super("growth graph unavailable: " + messageKey);
        this.status = status;
        this.messageKey = messageKey;
        this.adviceKey = adviceKey;
    }

    /** @return int the HTTP status to answer with */
    public int getStatus() {
        return status;
    }

    /** @return String resource key of the sentence that says why no graph was drawn */
    public String getMessageKey() {
        return messageKey;
    }

    /** @return String resource key of the sentence that says what to do, or {@code null} */
    public String getAdviceKey() {
        return adviceKey;
    }
}
