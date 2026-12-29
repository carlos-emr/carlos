/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.decisionSupport.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins that {@link DSGuidelineFactory} creates one condition per attribute of a
 * {@code <condition>} element, in the order the attributes are written (#5482). The order is
 * behaviour: it decides the order of the generated rule conditions.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("decisionsupport")
class DSGuidelineFactoryXmlOrderUnitTest extends CarlosUnitTestBase {

    private final DSGuidelineFactory factory = new DSGuidelineFactory();

    @Test
    void shouldCreateConditionsInAttributeOrder_forOneConditionElement() throws Exception {
        DSGuideline guideline = factory.createGuidelineFromXml("<guideline title=\"FAKE\"><conditions>"
                + "<condition type=\"" + DSDemographicAccess.Module.dxcodes.name()
                + "\" not=\"icd9:250\" any=\"icd9:401\" all=\"icd9:272\"/></conditions>"
                + "<consequence><warning>FAKE</warning></consequence></guideline>");

        assertThat(guideline.getConditions()).extracting(c -> c.getListOperator().name())
                .containsExactly("not", "any", "all");
    }

    @Test
    void shouldWrapParseFailure_whenGuidelineXmlIsMalformed() {
        assertThatThrownBy(() -> factory.createGuidelineFromXml("<guideline>"))
                .isInstanceOf(DecisionSupportParseException.class)
                .hasMessage("Failed to read the xml string for parsing");
    }
}
