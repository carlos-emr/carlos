/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Whether audit information is carried as text or as a file.
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlType(name = "auditFormat")
@XmlEnum
public enum AuditFormat {

    @XmlEnumValue("Text")
    TEXT("Text"),
    @XmlEnumValue("File")
    FILE("File");
    private final String value;

    AuditFormat(String v) {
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
    public static AuditFormat fromValue(String v) {
        for (AuditFormat c: AuditFormat.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}
