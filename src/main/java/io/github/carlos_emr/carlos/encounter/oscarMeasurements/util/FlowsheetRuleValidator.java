/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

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
        colour.getRuleBaseElement(VALIDATION_RULE);
    }

    public static void validate(Recommendation recommendation, String measurement) {
        if (recommendation.getRecommendationCondition().isEmpty()) {
            throw new InvalidRuleDefinitionException("Missing recommendation conditions");
        }
        recommendation.getRuleBaseElement(VALIDATION_RULE, measurement);
    }
}
