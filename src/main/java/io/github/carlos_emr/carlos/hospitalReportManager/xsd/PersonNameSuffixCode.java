/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlEnumValue;
import jakarta.xml.bind.annotation.XmlType;


/**
 * A suffix after a name: {@code Jr}, {@code Sr}, {@code II}, {@code III} or {@code IV}.
 */
@XmlType(name = "personNameSuffixCode")
@XmlEnum
public enum PersonNameSuffixCode {

    @XmlEnumValue("Jr")
    JR("Jr"),
    @XmlEnumValue("Sr")
    SR("Sr"),
    II("II"),
    III("III"),
    IV("IV");
    private final String value;

    PersonNameSuffixCode(String v) {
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
    public static PersonNameSuffixCode fromValue(String v) {
        for (PersonNameSuffixCode c: PersonNameSuffixCode.values()) {
            if (c.value.equals(v)) {
                return c;
            }
        }
        throw new IllegalArgumentException(v);
    }

}
