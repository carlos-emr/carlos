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

import io.github.carlos_emr.carlos.drools.RuleBaseFactory;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RuleBaseCreator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.InputStream;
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
import org.kie.api.KieBase;
import org.kie.api.runtime.KieSession;

/**
 * Clean-room tests verifying {@code diabetesQueensFlowsheet.xml} structure, Ontario CDM groups,
 * OMD DE16.066 neurological exam items, explicit {@code DRCO} "Drug Coverage" labeling, and
 * Drools rule compilation/evaluation in exact golden ruleset order.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 diabetesQueensFlowsheet.xml clean-room tests")
class DiabetesQueensFlowsheetCleanRoomUnitTest {

    private static final String RESOURCE_PATH =
            "/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml";

    @Test
    void shouldDefineAllOntarioCdmGroupsDrcoDrugCoverageAndExactRulesetOrder() throws Exception {
        Element root;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            assertThat(in).isNotNull();
            Document doc = XmlUtils.createSecureSAXBuilder().build(in);
            root = doc.getRootElement();
        }

        assertThat(root.getName()).isEqualTo("flowsheet");
        assertThat(root.getAttributeValue("name")).isEqualTo("diab3");
        assertThat(root.getAttributeValue("ds_rules")).isEqualTo("diab.drl");
        assertThat(root.getAttributeValue("is_universal")).isEqualTo("true");
        assertThat(root.getAttributeValue("display_name")).isEqualTo("CDM Indicators");

        Map<String, String> indicators = new LinkedHashMap<>();
        for (Element indicator : root.getChildren("indicator")) {
            indicators.put(indicator.getAttributeValue("key"), indicator.getAttributeValue("colour"));
        }
        assertThat(indicators).containsEntry("HIGH", "#800517").containsEntry("LOW", "#800517");

        List<String> headerNames = root.getChildren("header").stream()
                .map(h -> h.getAttributeValue("display_name"))
                .toList();
        assertThat(headerNames).containsExactly(
                "Glycemic Control",
                "Cardiovascular",
                "Renal",
                "Eyes",
                "Dental",
                "Neuropathy",
                "Feet",
                "Psychosocial",
                "Lifestyle");

        // Verify DRCO item in Psychosocial and matching measurement definition
        Element psychosocial = root.getChildren("header").stream()
                .filter(h -> "Psychosocial".equals(h.getAttributeValue("display_name")))
                .findFirst()
                .orElseThrow();
        Element drcoItem = psychosocial.getChildren("item").stream()
                .filter(i -> "DRCO".equals(i.getAttributeValue("measurement_type")))
                .findFirst()
                .orElseThrow();
        assertThat(drcoItem.getAttributeValue("display_name")).isEqualTo("Drug Coverage");

        Element drcoMeasurement = root.getChildren("measurement").stream()
                .filter(m -> "DRCO".equals(m.getAttributeValue("type")))
                .findFirst()
                .orElseThrow();
        assertThat(drcoMeasurement.getAttributeValue("typeDisplayName")).isEqualTo("Drug Coverage");
        assertThat(drcoMeasurement.getAttributeValue("typeDesc")).isEqualTo("Drug Coverage");

        // Verify exact ruleset order: A1C, HYPE, BMI, LDL, TCHD, ACR
        List<String> rulesetOrder = new ArrayList<>();
        Map<String, List<TargetColour>> rulesetsByType = new LinkedHashMap<>();
        for (Element item : root.getDescendants(Filters.element("item"))) {
            Element ruleset = item.getChild("ruleset");
            if (ruleset != null) {
                String type = item.getAttributeValue("measurement_type");
                rulesetOrder.add(type);
                List<TargetColour> targetColours = new ArrayList<>();
                for (Element rule : ruleset.getChildren("rule")) {
                    targetColours.add(new TargetColour(rule));
                }
                rulesetsByType.put(type, targetColours);
            }
        }
        assertThat(rulesetOrder).containsExactly("A1C", "HYPE", "BMI", "LDL", "TCHD", "ACR");

        // Compile and evaluate every ruleset through Drools
        RuleBaseFactory.flushAllCached();
        KieBase a1cBase = compileRuleset("diab3_A1C", rulesetsByType.get("A1C"));
        assertThat(fire(a1cBase, "A1C", "0.085", "M")).isEqualTo("HIGH");
        assertThat(fire(a1cBase, "A1C", "7.5", "M")).isEqualTo("HIGH");
        assertThat(fire(a1cBase, "A1C", "7.0", "M")).isNull();

        KieBase hypeBase = compileRuleset("diab3_HYPE", rulesetsByType.get("HYPE"));
        assertThat(fire(hypeBase, "HYPE", "1", "M")).isEqualTo("HIGH");
        assertThat(fire(hypeBase, "HYPE", "0", "M")).isNull();

        KieBase bmiBase = compileRuleset("diab3_BMI", rulesetsByType.get("BMI"));
        assertThat(fire(bmiBase, "BMI", "17.5", "F")).isEqualTo("LOW");
        assertThat(fire(bmiBase, "BMI", "22.0", "F")).isNull();
        assertThat(fire(bmiBase, "BMI", "26.0", "F")).isEqualTo("HIGH");

        KieBase ldlBase = compileRuleset("diab3_LDL", rulesetsByType.get("LDL"));
        assertThat(fire(ldlBase, "LDL", "2.5", "M")).isEqualTo("HIGH");
        assertThat(fire(ldlBase, "LDL", "1.9", "M")).isNull();

        KieBase tchdBase = compileRuleset("diab3_TCHD", rulesetsByType.get("TCHD"));
        assertThat(fire(tchdBase, "TCHD", "4.0", "M")).isEqualTo("HIGH");
        assertThat(fire(tchdBase, "TCHD", "3.9", "M")).isNull();

        KieBase acrBase = compileRuleset("diab3_ACR", rulesetsByType.get("ACR"));
        assertThat(fire(acrBase, "ACR", "2.0", "M")).isEqualTo("HIGH");
        assertThat(fire(acrBase, "ACR", "1.9", "M")).isNull();
        assertThat(fire(acrBase, "ACR", "2.5", "F")).isNull();
        assertThat(fire(acrBase, "ACR", "2.8", "F")).isEqualTo("HIGH");
    }

    private static KieBase compileRuleset(String name, List<TargetColour> targetColours) throws Exception {
        List<String> rules = new ArrayList<>();
        for (int i = 0; i < targetColours.size(); i++) {
            rules.add(targetColours.get(i).getRuleBaseElement("DD" + i));
        }
        return new RuleBaseCreator().getRuleBase(name, rules);
    }

    private static String fire(KieBase kieBase, String type, String value, String sex) {
        EctMeasurementsDataBean bean = new EctMeasurementsDataBean();
        bean.setDemo("1001");
        bean.setType(type);
        bean.setDataField(value);
        try (var mockedDemo = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.demographic.data.DemographicData.class,
                (mockDemo, ctx) -> {
                    org.mockito.Mockito.when(mockDemo.getDemographicSex(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                            .thenReturn(sex);
                    org.mockito.Mockito.when(mockDemo.getDemographicDOB(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                            .thenReturn(new java.util.Date());
                })) {
            MeasurementDSHelper helper = new MeasurementDSHelper(null, bean);
            KieSession session = kieBase.newKieSession();
            try {
                session.insert(helper);
                session.fireAllRules();
            } finally {
                session.dispose();
            }
        }
        return bean.getIndicationColour();
    }
}
