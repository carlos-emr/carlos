/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Whether a report's body is text ({@code Text}) or a file ({@code Binary}).
 */
@XmlType(name = "reportFormat")
@XmlEnum
public enum ReportFormat {

    @XmlEnumValue("Text")
    TEXT("Text"),
    @XmlEnumValue("Binary")
    BINARY("Binary");
    private final String value;

    ReportFormat(String v) {
        value = v;
    }

    /**
     * Returns the code as an HRM file writes it.
     */
    public String value() {
        return value;
    }

    /**
     * Returns the constant for a code as an HRM file writes it.
     *
     * @throws IllegalArgumentException if no constant has that code
     */
    public static ReportFormat fromValue(String v) {
        for (ReportFormat c: ReportFormat.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}
