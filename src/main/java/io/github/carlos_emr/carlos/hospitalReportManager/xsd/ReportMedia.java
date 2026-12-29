/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * The medium a report came through: email, download, portable media or hard copy.
 */
@XmlType(name = "reportMedia")
@XmlEnum
public enum ReportMedia {

    @XmlEnumValue("Email")
    EMAIL("Email"),
    @XmlEnumValue("Download")
    DOWNLOAD("Download"),
    @XmlEnumValue("Portable Media")
    PORTABLE_MEDIA("Portable Media"),
    @XmlEnumValue("Hardcopy")
    HARDCOPY("Hardcopy");
    private final String value;

    ReportMedia(String v) {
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
    public static ReportMedia fromValue(String v) {
        for (ReportMedia c: ReportMedia.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}
