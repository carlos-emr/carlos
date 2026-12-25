/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.hl7;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;

/**
 * The person who starts an OLIS query, for the audit trail of Ontario Health ({@code ZSH} segment).
 *
 * @param localIdentifier String identifier of the user at this site; it must stay with one person
 * @param fullName        String full name with the given names first
 * @since 2026-12-25
 */
public record OlisHl7InitiatingPerson(String localIdentifier, String fullName) {

    /** Trims both values; OLIS requires that neither is empty. */
    public OlisHl7InitiatingPerson {
        localIdentifier = localIdentifier == null ? "" : localIdentifier.trim();
        fullName = fullName == null ? "" : fullName.trim();
        if (localIdentifier.isEmpty() || fullName.isEmpty()) {
            throw new OlisValidationException("OLIS needs the user name and the full name of the person who asks");
        }
    }
}
