/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prescription")
@DisplayName("Renal dosing observation validation")
class RenalDosingInputUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldReturnNoCreatinine_whenNeitherSourceHasAnObservation() {
        var result = RenalDosingInput.selectCreatinine(List.of(), Double.NaN, null);
        assertThat(result.micromoles()).isNaN();
        assertThat(result.date()).isNull();
        assertThat(result.hasUndatedLab()).isFalse();
    }

    @Test
    void shouldKeepTheNewestLabOnATie_andFlagUndatedResults() {
        Date earlier = new Date(1000);
        Date latest = new Date(2000);
        var result = RenalDosingInput.selectCreatinine(List.of(
                Map.of("collDateDate", earlier, "result", "70", "units", "umol/L"),
                Map.of("collDateDate", latest, "result", "90", "units", "umol/L"),
                Map.of("result", "120", "units", "umol/L")), 80, latest);
        assertThat(result.micromoles()).isEqualTo(90);
        assertThat(result.date()).isEqualTo(latest);
        assertThat(result.blocksHighlighting()).isTrue();
    }

    @Test
    void shouldUseTheDatedMeasurement_whenNoLabHasADate() {
        Date date = new Date(1000);
        var result = RenalDosingInput.selectCreatinine(List.of(Map.of("result", "90", "units", "umol/L")), 80, date);
        assertThat(result.micromoles()).isEqualTo(80);
        assertThat(result.date()).isEqualTo(date);
        assertThat(result.blocksHighlighting()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"100,umol/L,100", "100,µmol/L,100", "100,μmol/L,100", "1,mg/dL,88.4", "100,in umol/L,100", "1,in mg/dL,88.4"})
    void shouldNormalizeCreatinine_whenUnitsAreExplicit(String value, String units, double expected) {
        assertThat(RenalDosingInput.creatinineMicromoles(value, units)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"80,in kg,80", "80,kg,80", "100,lb,45.359237", "100,in lbs,45.359237"})
    void shouldNormalizeWeight_whenUnitsAreExplicit(String value, String units, double expected) {
        assertThat(RenalDosingInput.weightKilograms(value, units))
                .isCloseTo(expected, org.assertj.core.data.Offset.offset(0.000000001));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown", "g", "null"})
    void shouldRefuseWeight_whenUnitsAreMissingOrUnsupported(String units) {
        assertThat(RenalDosingInput.weightKilograms("80", units)).isNaN();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"unknown", "mg/L", "null", "mmol/L"})
    void shouldRefuseCreatinine_whenUnitsAreMissingOrUnsupported(String units) {
        assertThat(RenalDosingInput.creatinineMicromoles("1", units)).isNaN();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "not-a-number", "0", "-1", "NaN", "Infinity", "-Infinity", "1e309",
            "0x1p6", "80f", "80d", "80kg", "1,000", "+", "."})
    @DisplayName("should refuse missing, malformed, nonpositive and nonfinite observations")
    void shouldRefuse_whenObservationCannotSupportCalculation(String observation) {
        assertThat(RenalDosingInput.positiveNumber(observation)).isNaN();
    }

    @ParameterizedTest
    @ValueSource(strings = {"80", " 80.0 ", "8e1"})
    @DisplayName("should accept positive finite observations including surrounding whitespace")
    void shouldParse_whenObservationIsPositiveAndFinite(String observation) {
        assertThat(RenalDosingInput.positiveNumber(observation)).isEqualTo(80.0);
    }

    @ParameterizedTest
    @CsvSource({",01,01", "1966,,01", "1966,01,", "' ',01,01", "text,01,01",
            "1966,xx,01", "1966,01,xx", "0,01,01", "99999,01,01", "2025,02,29",
            "1966,13,01", "1966,01,00", "1966,01,32"})
    @DisplayName("should refuse incomplete, malformed and impossible birth dates")
    void shouldRefuse_whenBirthDateCannotSupportAge(String year, String month, String day) {
        assertThat(RenalDosingInput.validBirthDate(year, month, day)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"1966,01,01", "2000,02,29", "2026,11,04", "2026,1,1"})
    @DisplayName("should accept complete valid birth dates including leap days")
    void shouldAccept_whenBirthDateIsValid(String year, String month, String day) {
        assertThat(RenalDosingInput.validBirthDate(year, month, day)).isTrue();
    }
    @org.junit.jupiter.api.Test
    void shouldRefuseUnqualifiedExtremesAndUnicodeLookalikes_beforeAutomaticHighlighting() {
        org.assertj.core.api.Assertions.assertThat(RenalDosingInput.supportsAutomaticHighlight(18, 20, 10)).isTrue();
        org.assertj.core.api.Assertions.assertThat(RenalDosingInput.supportsAutomaticHighlight(120, 500, 3000)).isTrue();
        for (double[] input : new double[][]{{17, 70, 100}, {121, 70, 100}, {40, 19, 100},
                {40, 501, 100}, {40, 70, 9}, {40, 70, 3001}, {40, 70, Double.NaN}}) {
            org.assertj.core.api.Assertions.assertThat(RenalDosingInput.supportsAutomaticHighlight((int)input[0], input[1], input[2])).isFalse();
        }
        org.assertj.core.api.Assertions.assertThat(RenalDosingInput.weightKilograms("70", "Kg")).isNaN();
        org.assertj.core.api.Assertions.assertThat(RenalDosingInput.creatinineMicromoles("100", "umol/ℓ")).isNaN();
    }

}
