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
 * The {@code parameter} and condition {@code param} children of a guideline definition.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("decisionsupport")
class DSGuidelineFactoryParameterUnitTest extends CarlosUnitTestBase {

    private static final String CONSEQUENCE = "<consequence><warning>FAKE</warning></consequence>";

    private final DSGuidelineFactory factory = new DSGuidelineFactory();

    @Test
    void shouldReadParameters_whenGuidelineDeclaresThem() throws Exception {
        DSGuideline guideline = factory.createGuidelineFromXml("<guideline title=\"FAKE\">"
                + "<parameter identifier=\"a\"><class>java.util.ArrayList</class></parameter>"
                + "<parameter identifier=\"b\"><class>java.util.HashMap</class></parameter>"
                + "<conditions/>" + CONSEQUENCE + "</guideline>");

        assertThat(guideline.getParameters()).extracting(DSParameter::getStrAlias, DSParameter::getStrClass)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("a", "java.util.ArrayList"),
                        org.assertj.core.groups.Tuple.tuple("b", "java.util.HashMap"));
    }

    @Test
    void shouldReadNoParameters_whenGuidelineDeclaresNone() throws Exception {
        DSGuideline guideline = factory.createGuidelineFromXml(
                "<guideline title=\"FAKE\"><conditions/>" + CONSEQUENCE + "</guideline>");

        assertThat(guideline.getParameters()).isEmpty();
    }

    @Test
    void shouldRefuseGuideline_whenParameterHasNoIdentifier() {
        assertThatThrownBy(() -> factory.createGuidelineFromXml("<guideline title=\"FAKE title\">"
                        + "<parameter><class>java.util.ArrayList</class></parameter>"
                        + "<conditions/>" + CONSEQUENCE + "</guideline>"))
                .isInstanceOf(DecisionSupportParseException.class)
                .hasMessage("Error parsing decision support guideline titled 'FAKE title'.  "
                        + "Parameter identifier attribute is mandatory");
    }

    @Test
    void shouldKeepConditionParams_whenConditionDeclaresThem() throws Exception {
        DSGuideline guideline = factory.createGuidelineFromXml("<guideline title=\"FAKE\"><conditions>"
                + "<condition type=\"" + DSDemographicAccess.Module.dxcodes.name() + "\" any=\"icd9:401\">"
                + "<param key=\"k1\" value=\"v1\"/><param key=\"k2\" value=\"v2\"/></condition>"
                + "<condition type=\"" + DSDemographicAccess.Module.dxcodes.name() + "\" all=\"icd9:272\"/>"
                + "</conditions>" + CONSEQUENCE + "</guideline>");

        assertThat(guideline.getConditions()).hasSize(2);
        assertThat(guideline.getConditions().get(0).getParam()).isEqualTo(java.util.Map.of("k1", "v1", "k2", "v2"));
        assertThat(guideline.getConditions().get(1).getParam()).isNull();
    }
}
