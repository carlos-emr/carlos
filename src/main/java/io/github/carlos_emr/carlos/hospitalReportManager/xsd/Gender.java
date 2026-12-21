/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * The patient's gender code: {@code M}, {@code F}, {@code O} or {@code U}.
 */
@XmlType(name = "gender")
@XmlEnum
public enum Gender {

    M,
    F,
    O,
    U;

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
    public static Gender fromValue(String v) {
        return valueOf(v);
    }

}
