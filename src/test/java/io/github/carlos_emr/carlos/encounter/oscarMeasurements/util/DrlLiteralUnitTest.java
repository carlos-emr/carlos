/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
    @ValueSource(strings = {"not numeric", "3 to 6", "NaN", "Infinity", "1e999", "8mg", "18.5 24.9"})
    void shouldRejectNumber_whenOutsideNumericGrammar(String number) {
        assertThatThrownBy(() -> DrlLiteral.number(number))
                .isInstanceOf(InvalidRuleDefinitionException.class).hasMessage("Invalid rule number");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<0.0001", "18.5-24.9", "3 - 6", "-1", ">-2.0", "1e-12", "-3--1", ">=7"})
    void shouldRenderNumericThreshold_forSupportedInput(String input) {
        TargetCondition target = new TargetCondition();
        target.setType("getDataAsDouble");
        target.setValue(input);
        ArrayList<DSCondition> conditions = new ArrayList<>();
        target.getRuleBaseElement(conditions);
        assertThat(conditions).isNotEmpty().allSatisfy(condition -> {
            assertThat(condition.getType()).isEqualTo("getDataAsDouble()");
            assertThat(DrlLiteral.number(condition.getValue())).isEqualTo(condition.getValue());
        });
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
