/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.math.BigDecimal;
import java.util.List;

/**
 * Parses the numeric condition forms used in flowsheet thresholds.
 *
 * @since 2026-12-04
 */
final class RuleThreshold {
    private RuleThreshold() {
    }

    static void addConditions(List<DSCondition> conditions, String method, List<?> arguments,
            String value, boolean integerSingleValue, boolean legacyLessThan, boolean allowNotEqual) {
        String input = value == null ? "" : value.trim().replace("&gt;", ">").replace("&lt;", "<");
        var range = DrlLiteral.range(input);
        if (range.matches()) {
            // Legacy ranges accepted decimal bounds, including split measurements.
            String lower = DrlLiteral.number(range.group(1));
            String upper = DrlLiteral.number(range.group(2));
            if (new BigDecimal(lower).compareTo(new BigDecimal(upper)) > 0) {
                throw new InvalidRuleDefinitionException("Reversed rule threshold range");
            }
            conditions.add(DSCondition.withArguments(method, arguments, ">=", lower));
            conditions.add(DSCondition.withArguments(method, arguments, "<=", upper));
            return;
        }

        String operator = "==";
        if (input.startsWith(">=") || input.startsWith("<=")) {
            operator = input.substring(0, 2);
            input = input.substring(2);
        } else if (input.startsWith(">") || input.startsWith("<")) {
            operator = input.startsWith("<") && legacyLessThan ? "<=" : input.substring(0, 1);
            input = input.substring(1);
        } else if (allowNotEqual && input.startsWith("!=")) {
            operator = "!=";
            input = input.substring(2);
        }

        String number = DrlLiteral.number(input);
        if (integerSingleValue) {
            try {
                number = Integer.toString(Integer.parseInt(number));
            } catch (NumberFormatException ignored) {
                throw new InvalidRuleDefinitionException("Invalid integer rule threshold");
            }
        } else {
            number = Double.toString(Double.parseDouble(number));
        }
        conditions.add(DSCondition.withArguments(method, arguments, operator, number));
    }
}
