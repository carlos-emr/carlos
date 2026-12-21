/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * What a set of names is for, such as the legal name ({@code L}) or an alias ({@code AL}).
 */
@XmlType(name = "personNamePurposeCode")
@XmlEnum
public enum PersonNamePurposeCode {

    HC,
    L,
    AL,
    C;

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
    public static PersonNamePurposeCode fromValue(String v) {
        return valueOf(v);
    }

}
