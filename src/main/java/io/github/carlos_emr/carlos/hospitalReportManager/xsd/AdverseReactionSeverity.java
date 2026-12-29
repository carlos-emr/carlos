/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * How severe an adverse reaction was, from {@code NO} (no reaction) through {@code MI} (mild) and
 * {@code MO} (moderate) to {@code LT} (life-threatening).
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlType(name = "adverseReactionSeverity")
@XmlEnum
public enum AdverseReactionSeverity {

    NO,
    MI,
    MO,
    LT;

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
    public static AdverseReactionSeverity fromValue(String v) {
        return valueOf(v);
    }

}
