/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Qualifies a name part as a birth name ({@code BR}), a spouse's name ({@code SP}), a preferred
 * name ({@code CL}) or an initial ({@code IN}).
 */
@XmlType(name = "personNamePartQualifierCode")
@XmlEnum
public enum PersonNamePartQualifierCode {

    BR,
    SP,
    CL,
    IN;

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
    public static PersonNamePartQualifierCode fromValue(String v) {
        return valueOf(v);
    }

}
