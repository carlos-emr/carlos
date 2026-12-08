/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Map;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;
import io.github.carlos_emr.carlos.utility.IsoDates;

/**
 * Validates measurement report inputs before any patient evaluation.
 *
 * @since 2026-12-04
 */
final class ClinicalReportOperands {
    static final String NUMERIC = "getDataAsDouble";
    static final String EXACT = "isDataEqualTo";

    private ClinicalReportOperands() {
    }

    static TargetCondition threshold(Map<?, ?> values, String type) {
        TargetCondition condition = new TargetCondition();
        condition.setType(type);
        condition.setValue((String) values.get("value"));
        return condition;
    }

    static void validate(Map<?, ?> values, String type, boolean hasDateRange) {
        if (values == null || !(values.get("measurements") instanceof String measurement) || measurement.isBlank()) {
            throw new InvalidRuleDefinitionException("Missing report measurement");
        }
        if (hasDateRange) {
            Date start = dateBound(values.get("startDate"));
            Date end = dateBound(values.get("endDate"));
            if (start != null && end != null && !start.before(end)) {
                throw new InvalidRuleDefinitionException("Invalid report date range");
            }
        }
        if (type != null) {
            threshold(values, type).getRuleBaseElement(new ArrayList<>());
        }
    }

    private static Date dateBound(Object value) {
        if (!(value instanceof String date)) {
            throw new InvalidRuleDefinitionException("Missing report date operand");
        }
        if (date.isEmpty()) {
            return null; // An explicitly empty form field represents an open bound.
        }
        try {
            return IsoDates.parseStrictDate(date);
        } catch (ParseException e) {
            throw new InvalidRuleDefinitionException("Invalid report date");
        }
    }
}
