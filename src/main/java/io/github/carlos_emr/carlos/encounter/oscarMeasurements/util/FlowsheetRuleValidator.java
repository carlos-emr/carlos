/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.util.ArrayList;

/**
 * Checks submitted flowsheet rules using the same rendering path as stored rules.
 *
 * @since 2026-12-04
 */
public final class FlowsheetRuleValidator {
    private static final String VALIDATION_RULE = "ValidationRule";

    private FlowsheetRuleValidator() {
    }

    public static void validate(TargetColour colour) {
        if (colour.getIndicationColor() == null || colour.getIndicationColor().isBlank()) {
            throw new InvalidRuleDefinitionException("Missing target colour");
        }
        ArrayList<DSCondition> conditions = new ArrayList<>();
        for (TargetCondition condition : colour.getTargetConditions()) {
            int count = conditions.size();
            condition.getRuleBaseElement(conditions);
            if (count == conditions.size()) {
                throw new InvalidRuleDefinitionException("Target condition does not constrain the rule");
            }
        }
        colour.getRuleBaseElement(VALIDATION_RULE);
    }

    public static void validate(Recommendation recommendation, String measurement) {
        recommendation.getRuleBaseElement(VALIDATION_RULE, measurement);
    }
}
