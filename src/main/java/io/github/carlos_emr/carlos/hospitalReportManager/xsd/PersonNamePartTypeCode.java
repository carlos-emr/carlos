/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Whether a name part is a family name ({@code FAMC}) or a given name ({@code GIV}).
 */
@XmlType(name = "personNamePartTypeCode")
@XmlEnum
public enum PersonNamePartTypeCode {

    FAMC,
    GIV;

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
    public static PersonNamePartTypeCode fromValue(String v) {
        return valueOf(v);
    }

}
