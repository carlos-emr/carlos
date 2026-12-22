/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Why someone is listed as a contact for the patient, for example {@code EC} for an emergency
 * contact or {@code NK} for next of kin.
 */
@XmlType(name = "contactPersonPurpose")
@XmlEnum
public enum ContactPersonPurpose {

    EC,
    NK,
    AS,
    CG,
    PA,
    IN,
    GT,
    O;

    /**
     * Returns the code as an HRM file writes it.
     */
    public String value() {
        return name();
    }

    /**
     * Returns the constant for a code as an HRM file writes it.
     *
     * @throws IllegalArgumentException if no constant has that code
     */
    public static ContactPersonPurpose fromValue(String v) {
        return valueOf(v);
    }

}
