/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

/**
 * Tells which field positions the OLIS {@code Z} segments of an HL7 v2 message use.
 *
 * <p>OLIS itself always sends HL7 2.3.1 with the positions of its interface specification. CARLOS
 * writes its own copy of a FHIR report as HL7 2.5.1, because that copy needs the {@code CWE} value
 * type. Copies stored before CARLOS adopted the published positions used other ones, and they have
 * to be read as they were written: in them {@code ZPD-3} means "override applied", which in the
 * published layout means "blocked by the patient".</p>
 */
public enum OlisHl7Layout {
    /** The positions of the OLIS interface specification, as OLIS sends them. */
    PUBLISHED,
    /**
     * A copy written by CARLOS in the published positions. What only CARLOS knows, whether a result
     * was withheld here and whether an audited override released it, is in {@link #CONSENT_STATE_SEGMENT}.
     */
    CARLOS_COPY,
    /** A copy written by CARLOS before it used the published positions. */
    EARLIER_CARLOS_COPY;

    /** Value of {@code MSH-21} (message profile identifier) in a copy that uses the published positions. */
    public static final String COPY_PROFILE = "OLIS_COPY^CARLOS";

    /**
     * CARLOS-only segment {@code ZCO|set id|withheld Y/N|override applied Y/N}. It belongs to the
     * patient, test request or result segment before it. OLIS has no segment of this name.
     */
    public static final String CONSENT_STATE_SEGMENT = "ZCO";

    private static final String COPY_VERSION = "2.5.1";

    /**
     * Determines the layout from the message header.
     *
     * @param messageType String {@code MSH-9} message type
     * @param version     String {@code MSH-12} HL7 version
     * @param profile     String {@code MSH-21} message profile identifier
     * @return OlisHl7Layout the layout of the message's {@code Z} segments
     */
    public static OlisHl7Layout of(String messageType, String version, String profile) {
        if (COPY_PROFILE.equals(profile.trim())) {
            return CARLOS_COPY;
        }
        // ERP is the reply of the published OLIS query; CARLOS never wrote one.
        return COPY_VERSION.equals(version.trim()) && !messageType.trim().startsWith("ERP")
                ? EARLIER_CARLOS_COPY : PUBLISHED;
    }
}
