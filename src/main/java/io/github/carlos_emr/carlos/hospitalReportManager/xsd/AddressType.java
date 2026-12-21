/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Whether an {@link Address} is a mailing ({@code M}) or residential ({@code R}) address.
 */
@XmlType(name = "addressType")
@XmlEnum
public enum AddressType {

    M,
    R;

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
    public static AddressType fromValue(String v) {
        return valueOf(v);
    }

}
