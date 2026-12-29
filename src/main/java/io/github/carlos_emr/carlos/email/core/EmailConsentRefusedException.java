/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.core;

/**
 * Thrown by {@code EmailManager.sendEmail} when the patient's chart says that the patient refused
 * email. Nothing has been stored or sent. Only a change of the recorded consent lifts it.
 */
public class EmailConsentRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EmailConsentRefusedException() {
        super("The patient refused email");
    }
}
