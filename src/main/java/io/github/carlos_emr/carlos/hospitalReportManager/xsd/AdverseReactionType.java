/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import jakarta.xml.bind.annotation.XmlEnum;
import jakarta.xml.bind.annotation.XmlType;


/**
 * Whether a reaction is an allergy ({@code AL}) or another adverse reaction ({@code AR}).
 *
 * <p>An HRM file never contains this type: xjc generates it because the shared data-type schema
 * declares it.
 */
@XmlType(name = "adverseReactionType")
@XmlEnum
public enum AdverseReactionType {

    AL,
    AR;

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
    public static AdverseReactionType fromValue(String v) {
        return valueOf(v);
    }

}
