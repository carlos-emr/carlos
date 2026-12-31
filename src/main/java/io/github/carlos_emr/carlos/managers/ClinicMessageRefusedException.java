/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

/** A clinic message is not stored because of what the user entered. */
public class ClinicMessageRefusedException extends RuntimeException {

    private final String textKey;

    /** @param textKey the sentence for the user, as a key of the {@code oscarResources} files */
    public ClinicMessageRefusedException(String textKey) {
        super(textKey);
        this.textKey = textKey;
    }

    public String textKey() {
        return textKey;
    }
}
