/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.report.ClinicalReports;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;

/** Checks the operands shared by the four measurement reports.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("report")
class ClinicalReportOperandsUnitTest {
    @Test
    void shouldRejectMissingOperands_beforeEvaluatingPatients() {
        assertThatThrownBy(() -> ClinicalReportOperands.validate(Map.of("value", "80"), ClinicalReportOperands.NUMERIC, false))
                .isInstanceOf(InvalidRuleDefinitionException.class);
        var values = Map.of("measurements", "WT", "startDate", "2026-08-01");
        assertThatThrownBy(() -> ClinicalReportOperands.validate(values, null, true))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @Test
    void shouldUseSharedValidation_forEachMeasurementReport() {
        var reports = List.of(new DroolsNumerator2(), new DroolsNumerator3(), new DroolsNumerator4(), new DroolsNumerator5());
        for (Numerator report : reports) {
            report.setReplaceableValues(new Hashtable<>(Map.of("measurements", "WT", "value", "80",
                    "startDate", "2026-08-01", "endDate", "2026-08-10")));
            assertThatCode(report::validateReplaceableValues).doesNotThrowAnyException();
            report.setReplaceableValues(new Hashtable<>());
            assertThatThrownBy(report::validateReplaceableValues).isInstanceOf(InvalidRuleDefinitionException.class);
        }
        assertThatCode(new SQLNumerator()::validateReplaceableValues).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({"2026-02-30,2026-03-01", "2026-08-05,2026-08-03", "2026-08-03,2026-08-03"})
    void shouldRejectBadDates_forDateFilteredReports(String start, String end) {
        Map<String, String> values = Map.of("measurements", "WT", "startDate", start, "endDate", end);
        assertThatThrownBy(() -> ClinicalReportOperands.validate(values, null, true))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @Test
    void shouldKeepOpenDateBounds_whenTheFormExplicitlyLeavesThemBlank() {
        Map<String, String> values = new HashMap<>(Map.of("measurements", "WT", "startDate", "", "endDate", "2026-08-10"));
        assertThatCode(() -> ClinicalReportOperands.validate(values, null, true)).doesNotThrowAnyException();
        values.put("startDate", "2026-08-01");
        values.put("endDate", "");
        assertThatCode(() -> ClinicalReportOperands.validate(values, null, true)).doesNotThrowAnyException();
    }
}
