/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockConstruction;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.filter.Filters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * Clean-room unit tests for Batch 8b2 Cluster 4 ({@code diabetesQueensFlowsheet.xml}):
 * OMD DE16.066 neurological exam items, target-color ruleset ordering and Drools DRL generation,
 * spelling/attribute hygiene, and {@link MeasurementTemplateFlowSheetConfig} parsing.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 Diabetes Queens Flowsheet Clean-Room Tests")
class DiabetesQueensFlowsheetCleanRoomUnitTest extends CarlosUnitTestBase {

    private static final String RESOURCE_PATH =
            "/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml";

    @Test
    void shouldValidateFlowsheetAndGenerateValidDroolsRulesInExactClinicalOrder() throws Exception {
        String xml;
        Element root;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            assertThat(in).isNotNull();
            xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        assertThat(xml)
                .contains("SPDX-License-Identifier: GPL-2.0-or-later")
                .doesNotContain("typeDesck", "Anit-hypoglycemic", "Compeleted");

        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            Document doc = XmlUtils.createSecureSAXBuilder().build(in);
            root = doc.getRootElement();
        }

        assertThat(root.getAttributeValue("name")).isEqualTo("diab3");
        assertThat(root.getAttributeValue("ds_rules")).isEqualTo("diab.drl");
        assertThat(root.getAttributeValue("is_universal")).isEqualTo("true");
        assertThat(root.getAttributeValue("display_name")).isEqualTo("CDM Indicators");

        Map<String, String> indicators = new LinkedHashMap<>();
        for (Element indicator : root.getChildren("indicator")) {
            indicators.put(indicator.getAttributeValue("key"), indicator.getAttributeValue("colour"));
        }
        assertThat(indicators).containsEntry("HIGH", "#800517").containsEntry("LOW", "#800517");

        List<String> rulesetItemsInOrder = new ArrayList<>();
        Element bpItem = null;
        for (Element item : root.getDescendants(Filters.element("item"))) {
            String type = item.getAttributeValue("measurement_type");
            if ("BP".equals(type)) {
                bpItem = item;
            }
            Element ruleset = item.getChild("ruleset");
            if (ruleset != null) {
                rulesetItemsInOrder.add(type);
                int ruleIdx = 0;
                for (Element rule : ruleset.getChildren("rule")) {
                    TargetColour colour = new TargetColour(rule);
                    FlowsheetRuleValidator.validate(colour);
                    String drl = colour.getRuleBaseElement(type + "_" + (++ruleIdx));
                    assertThat(drl).contains("rule \"" + type + "_" + ruleIdx + "\"");
                }
            }
        }

        assertThat(rulesetItemsInOrder).containsExactly("A1C", "HYPE", "BMI", "LDL", "TCHD", "ACR");
        assertThat(bpItem).isNotNull();
        assertThat(bpItem.getAttributeValue("guideline")).contains("< 130/80");
        assertThat(bpItem.getAttributeValue("ds_rules")).isEqualTo("diab-BP.drl");

        var ctor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig config = ctor.newInstance();
        try (var ignored = mockConstruction(ImportMeasurementTypes.class)) {
            MeasurementFlowSheet parsed = config.validateFlowsheet(xml);
            assertThat(parsed).isNotNull();
            assertThat(parsed.getName()).isEqualTo("diab3");
            assertThat(parsed.getDisplayName()).isEqualTo("CDM Indicators");
        }
    }
}
