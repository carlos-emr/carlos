/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

/** A rule definition contains data that cannot be rendered as DRL.
 *
 * @since 2026-12-04
 */
public class InvalidRuleDefinitionException extends IllegalArgumentException {
    public InvalidRuleDefinitionException(String message) {
        super(message);
    }
}
