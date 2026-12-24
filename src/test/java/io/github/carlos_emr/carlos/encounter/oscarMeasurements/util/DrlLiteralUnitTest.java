/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;

/** Exercises generated rules with literals containing ordinary clinical punctuation.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("drools")
@Tag("security")
class DrlLiteralUnitTest {
    @Test
    void shouldEscapeClinicalText_intoOneStringLiteral() {
        assertThat(DrlLiteral.string("A \"quote\"\tC:\\results\r\n≥")).isEqualTo("\"A \\\"quote\\\"\\tC:\\\\results\\r\\n≥\"");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not numeric", "3 to 6", "NaN", "Infinity", "1e999", "1e-999", "8mg",
        "18.5 24.9", "+1", ".5", "1.", "1e", "1e+", "1e0000", "١"})
    void shouldRejectNumber_whenOutsideNumericGrammar(String number) {
        assertThatThrownBy(() -> DrlLiteral.number(number))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"001.00E+003", "-0", "0e-999", "4.9e-324", "-1.25e-3"})
    void shouldKeepNumericSpelling_whenTokenRepresentsAValidNumber(String number) {
        assertThat(DrlLiteral.number(" \t" + number + " \n")).isEqualTo(number);
    }

    @Test
    void shouldReadBothBounds_whenNegativeExponentsAndWhitespaceSurroundTheRangeSeparator() {
        assertThat(DrlLiteral.range("-1.25E-3 \t\n\013\f\r- \t-2e-4"))
                .isEqualTo(new DrlLiteral.Range("-1.25E-3", "-2e-4"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "1-", "1e--2", "1.-2", "1-+2", "1-2.3-", "1 -2"})
    void shouldRefuseRange_whenEitherBoundOrSeparatorIsInvalid(String range) {
        assertThat(DrlLiteral.range(range)).isNull();
    }

    @Test
    void shouldPreserveQualifiedClassNames_whenAnIdentifierExceedsTheMethodNameLimit() {
        String identifier = "A".repeat(64);
        assertThat(DrlLiteral.identifier(identifier)).isEqualTo(identifier);
        assertThatThrownBy(() -> DrlLiteral.identifier(identifier + "A"))
                .isInstanceOf(InvalidRuleDefinitionException.class);
        String qualifiedName = "a0._package." + identifier + "_9";
        assertThat(DrlLiteral.className(qualifiedName)).isEqualTo(qualifiedName);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"A.", ".A", "p..A", "p.9A", "p.A-B", "p.É", "p.Alpha$Nested", "p.q "})
    void shouldRefuseQualifiedClassName_whenAComponentIsInvalid(String className) {
        assertThatThrownBy(() -> DrlLiteral.className(className))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1a", "a.b"})
    void shouldRejectMethodIdentifier_whenAnAsciiIdentifierIsRequired(String identifier) {
        assertThatThrownBy(() -> DrlLiteral.identifier(identifier))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            <0.0001  | < 1.0E-4
            18.5-24.9 | >= 18.5,<= 24.9
            3 - 6   | >= 3,<= 6
            -1      | == -1.0
            >-2.0   | > -2.0
            1e-12   | == 1.0E-12
            1e+3    | == 1000.0
            -3--1   | >= -3,<= -1
            >=7     | >= 7.0
            """)
    void shouldRenderNumericThreshold_forSupportedInput(String input, String comparisons) {
        TargetCondition target = new TargetCondition();
        target.setType("getDataAsDouble");
        target.setValue(input);
        ArrayList<DSCondition> conditions = new ArrayList<>();
        target.getRuleBaseElement(conditions);

        assertThat(conditions).allSatisfy(condition -> assertThat(condition.getType()).isEqualTo("getDataAsDouble()"));
        assertThat(conditions).extracting(condition -> condition.getComparision() + " " + condition.getValue())
                .containsExactly(comparisons.split(","));
    }

    @Test
    void shouldKeepTheNotEqualOperator_whenTheRecommendationComparesWholeYears() {
        RecommendationCondition condition = new RecommendationCondition();
        condition.setType("patientAge");
        condition.setValue("!= 18");
        ArrayList<DSCondition> conditions = new ArrayList<>();
        condition.getRuleBaseElement(conditions, "WT");

        assertThat(conditions).singleElement().satisfies(comparison -> {
            assertThat(comparison.getType()).isEqualTo("getAge()");
            assertThat(comparison.getComparision()).isEqualTo("!=");
            assertThat(comparison.getValue()).isEqualTo("18");
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"18.5", "2147483648"})
    void shouldRefuseAgeComparison_whenTheThresholdIsNotAnInteger(String age) {
        RecommendationCondition condition = new RecommendationCondition();
        condition.setType("patientAge");
        condition.setValue(age);

        assertThatThrownBy(() -> condition.getRuleBaseElement(new ArrayList<>(), "WT"))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @Test
    void shouldRefuseInvalidRule_whenConditionsWouldBeMissingOrNeverMatch() {
        TargetCondition range = new TargetCondition();
        range.setType("getDataAsDouble");
        range.setValue("20-10");
        assertThatThrownBy(() -> range.getRuleBaseElement(new ArrayList<>()))
                .isInstanceOf(InvalidRuleDefinitionException.class);

        TargetCondition gender = new TargetCondition();
        gender.setType("isMale");
        gender.setValue("false");
        assertThatThrownBy(() -> gender.getRuleBaseElement(new ArrayList<>()))
                .isInstanceOf(InvalidRuleDefinitionException.class);

        Recommendation recommendation = new Recommendation();
        recommendation.setStrength("warning");
        assertThatThrownBy(() -> FlowsheetRuleValidator.validate(recommendation, "WT"))
                .isInstanceOf(InvalidRuleDefinitionException.class);

        TargetColour colour = new TargetColour();
        colour.setIndicationColor("HIGH");
        assertThatThrownBy(() -> FlowsheetRuleValidator.validate(colour))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @Test
    void shouldRejectCondition_whenSourceFragmentsAreOutsideTheGrammar() {
        assertThatThrownBy(() -> new DSCondition("method with spaces", "", "", ""))
                .isInstanceOf(InvalidRuleDefinitionException.class);
        assertThatThrownBy(() -> new DSCondition("getAge", "", "approximately", "1"))
                .isInstanceOf(InvalidRuleDefinitionException.class);
        assertThatThrownBy(() -> DSCondition.withArguments("getAge", List.of(1.5), "==", "1"))
                .isInstanceOf(InvalidRuleDefinitionException.class);
        assertThatThrownBy(() -> new RuleBaseCreator().getRule("safe", "Not a class", List.of(), ""))
                .isInstanceOf(InvalidRuleDefinitionException.class);
    }

    @Test
    void shouldCompileAndMatchExactText_whenInputContainsQuotesAndBackslashes() throws Exception {
        String clinicalValue = "Status \"A\" \\ clinical archive";
        String colour = "HIGH \"review\" \\ clinical archive";
        TargetCondition condition = new TargetCondition();
        condition.setType("isDataEqualTo");
        condition.setValue(clinicalValue);
        TargetColour target = new TargetColour();
        target.setTargetConditions(List.of(condition));
        target.setIndicationColor(colour);

        var creator = new RuleBaseCreator();
        String rule = target.getRuleBaseElement("Clinic \"exact\" match");
        var base = creator.getRuleBase("exactMeasurement", List.of(rule));
        EctMeasurementsDataBean measurement = new EctMeasurementsDataBean();
        measurement.setDataField(clinicalValue);
        MeasurementDSHelper fact = new MeasurementDSHelper();
        fact.mdb = measurement;
        try (var session = base.newKieSession()) {
            session.insert(fact);
            assertThat(session.fireAllRules()).isEqualTo(1);
        }
        assertThat(measurement.getIndicationColour()).isEqualTo(colour);
    }
}
