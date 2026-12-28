/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.drools.RuleBaseFactory;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RuleBaseCreator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    /**
     * These types hold one stored Yes or No that other flowsheets share, and their definitions in the
     * {@code measurementType} table name a finding, a medication or a habit. A label that names a check
     * ("Screened", "Assessed", "Reviewed") turns a stored Yes into a completed check, and a Yes entered after a
     * normal check into a finding on the other sheets.
     */
    @ParameterizedTest(name = "{0} reads {1}, {2}: Yes")
    @CsvSource({
            "DEPR, Depression, Depressed",
            "RETI, Retinopathy, Present",
            "SUAB, Substance Use, Present",
            "FICO, Financial Concerns, Present",
            "OTCO, Other Psychosocial Concerns, Present",
            "AHGM, Anti-Hyperglycemic Medication, On Therapy",
            "EXE, Exercise, Exercise"})
    @DisplayName("should name what a stored Yes says about the patient, on the row and in the definition")
    void shouldNameTheFinding_forStoredYesOrNoAnswers(String type, String label, String answerLabel) throws Exception {
        XmlElement root;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            root = XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement();
        }
        XmlElement row = root.getDescendants("item", XmlNamespace.NONE).stream()
                .filter(item -> type.equals(item.getAttributeValue("measurement_type")))
                .findFirst()
                .orElseThrow();
        XmlElement definition = root.getChildren("measurement").stream()
                .filter(measurement -> type.equals(measurement.getAttributeValue("type")))
                .findFirst()
                .orElseThrow();

        assertThat(row.getAttributeValue("display_name")).isEqualTo(label);
        assertThat(row.getAttributeValue("value_name")).isEqualTo(answerLabel);
        assertThat(definition.getAttributeValue("typeDisplayName")).isEqualTo(label);
        assertThat(definition.getAttributeValue("typeDesc")).isEqualTo(label);
        assertThat(definition.getAttributeValue("measuringInstrc"))
                .doesNotContainPattern("(?i)review|assess|discuss");
    }

    /** The value label is the only text beside a value on the screen, on the printed sheet and in the entry form. */
    @ParameterizedTest(name = "{0} reads {1}")
    @CsvSource({"WT, Weight (kg)", "HT, Height (cm)", "WAIS, Waist (cm)"})
    @DisplayName("should name the unit beside a body measurement")
    void shouldNameTheUnit_forBodyMeasurements(String type, String valueLabel) throws Exception {
        XmlElement root;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            root = XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement();
        }

        assertThat(root.getDescendants("item", XmlNamespace.NONE).stream()
                .filter(item -> type.equals(item.getAttributeValue("measurement_type")))
                .map(item -> item.getAttributeValue("value_name")))
                .containsExactly(valueLabel);
    }

    @Test
    void shouldDefineAllOntarioCdmGroupsDrcoDrugCoverageAndExactRulesetOrder() throws Exception {
        XmlElement root;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE_PATH)) {
            assertThat(in).isNotNull();
            XmlDocument doc = XmlUtils.createSecureXmlTreeParser().parse(in);
            root = doc.getRootElement();
        }

        assertThat(root.getName()).isEqualTo("flowsheet");
        assertThat(root.getAttributeValue("name")).isEqualTo("diab3");
        assertThat(root.getAttributeValue("ds_rules")).isEqualTo("diab.drl");
        assertThat(root.getAttributeValue("is_universal")).isEqualTo("true");
        assertThat(root.getAttributeValue("display_name")).isEqualTo("CDM Indicators");

        Map<String, String> indicators = new LinkedHashMap<>();
        for (XmlElement indicator : root.getChildren("indicator")) {
            indicators.put(indicator.getAttributeValue("key"), indicator.getAttributeValue("colour"));
        }
        assertThat(indicators).containsEntry("HIGH", "#800517").containsEntry("LOW", "#800517")
                .containsEntry("HIGH 1", "#E00000");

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

        // Verify exact 39 clinical items across the 9 headers including DTYP under Glycemic Control
        Map<String, List<String>> expectedRoster = new LinkedHashMap<>();
        expectedRoster.put("Glycemic Control", List.of("A1C", "AHGM", "INSL", "SMBG", "HYPE", "HYPM", "DTYP"));
        expectedRoster.put("Cardiovascular", List.of("BP", "WT", "HT", "BMI", "WAIS", "LDL", "TCHD", "LMED"));
        expectedRoster.put("Renal", List.of("AORA", "ACR", "EGFR"));
        expectedRoster.put("Eyes", List.of("EYEE", "RETI"));
        expectedRoster.put("Dental", List.of("DESM"));
        expectedRoster.put("Neuropathy", List.of("EDGI", "PANE", "EDF"));
        expectedRoster.put("Feet", List.of("FTE", "FTLS", "NRTF"));
        expectedRoster.put("Psychosocial", List.of("DEPR", "FICO", "DRCO", "OTCO"));
        expectedRoster.put("Lifestyle", List.of("EDND", "EDDD", "EXE", "SKST", "POSK", "MCCS", "SUAB", "CGSD"));

        Map<String, XmlElement> measurementsByType = new LinkedHashMap<>();
        for (XmlElement m : root.getChildren("measurement")) {
            measurementsByType.put(m.getAttributeValue("type"), m);
        }
        assertThat(measurementsByType.size()).isGreaterThanOrEqualTo(60);

        int totalItems = 0;
        for (XmlElement header : root.getChildren("header")) {
            String hName = header.getAttributeValue("display_name");
            List<String> actualTypes = header.getChildren("item").stream()
                    .map(i -> i.getAttributeValue("measurement_type"))
                    .toList();
            assertThat(actualTypes).as("Header %s", hName).containsExactlyElementsOf(expectedRoster.get(hName));
            totalItems += actualTypes.size();
            for (String type : actualTypes) {
                XmlElement meas = measurementsByType.get(type);
                assertThat(meas).as("Measurement for %s", type).isNotNull();
                assertThat(meas.getChild("validationRule")).as("validationRule for %s", type).isNotNull();
            }
        }
        assertThat(totalItems).isEqualTo(39);

        // Verify OMD DE16.066 neurological exam items (FTLS & NRTF) and NRTF measurement
        XmlElement feet = root.getChildren("header").stream()
                .filter(h -> "Feet".equals(h.getAttributeValue("display_name")))
                .findFirst()
                .orElseThrow();
        XmlElement ftlsItem = feet.getChildren("item").stream()
                .filter(i -> "FTLS".equals(i.getAttributeValue("measurement_type")))
                .findFirst()
                .orElseThrow();
        assertThat(ftlsItem.getAttributeValue("display_name")).isEqualTo("Neurological exam: 10g monofilament");
        assertThat(ftlsItem.getAttributeValue("value_name")).isEqualTo("Normal");

        XmlElement nrtfItem = feet.getChildren("item").stream()
                .filter(i -> "NRTF".equals(i.getAttributeValue("measurement_type")))
                .findFirst()
                .orElseThrow();
        assertThat(nrtfItem.getAttributeValue("display_name")).isEqualTo("Neurological exam: 128Hz tuning fork D1");
        assertThat(nrtfItem.getAttributeValue("value_name")).isEqualTo("Normal");

        XmlElement nrtfMeasurement = measurementsByType.get("NRTF");
        assertThat(nrtfMeasurement.getAttributeValue("typeDisplayName"))
                .isEqualTo("Neurological exam: 128Hz tuning fork D1");
        assertThat(nrtfMeasurement.getChild("validationRule")).isNotNull();

        // Verify DRCO item in Psychosocial and matching measurement definition
        XmlElement psychosocial = root.getChildren("header").stream()
                .filter(h -> "Psychosocial".equals(h.getAttributeValue("display_name")))
                .findFirst()
                .orElseThrow();
        XmlElement drcoItem = psychosocial.getChildren("item").stream()
                .filter(i -> "DRCO".equals(i.getAttributeValue("measurement_type")))
                .findFirst()
                .orElseThrow();
        assertThat(drcoItem.getAttributeValue("display_name")).isEqualTo("Drug Coverage");

        XmlElement drcoMeasurement = measurementsByType.get("DRCO");
        assertThat(drcoMeasurement.getAttributeValue("typeDisplayName")).isEqualTo("Drug Coverage");
        assertThat(drcoMeasurement.getAttributeValue("typeDesc")).isEqualTo("Drug Coverage");

        // Verify exact ruleset order (A1C, HYPE, BMI, LDL, TCHD, ACR) and exact 9 total rules
        List<String> rulesetOrder = new ArrayList<>();
        Map<String, List<TargetColour>> rulesetsByType = new LinkedHashMap<>();
        int totalRules = 0;
        for (XmlElement item : root.getDescendants("item", XmlNamespace.NONE)) {
            XmlElement ruleset = item.getChild("ruleset");
            if (ruleset != null) {
                String type = item.getAttributeValue("measurement_type");
                rulesetOrder.add(type);
                List<TargetColour> targetColours = new ArrayList<>();
                for (XmlElement rule : ruleset.getChildren("rule")) {
                    targetColours.add(new TargetColour(rule));
                    totalRules++;
                }
                rulesetsByType.put(type, targetColours);
            }
        }
        assertThat(rulesetOrder).containsExactly("A1C", "HYPE", "BMI", "LDL", "TCHD", "ACR");
        assertThat(totalRules).isEqualTo(9);
        assertThat(rulesetsByType.get("A1C")).hasSize(2);
        assertThat(rulesetsByType.get("HYPE")).hasSize(1);
        assertThat(rulesetsByType.get("BMI")).hasSize(2);
        assertThat(rulesetsByType.get("LDL")).hasSize(1);
        assertThat(rulesetsByType.get("TCHD")).hasSize(1);
        assertThat(rulesetsByType.get("ACR")).hasSize(2);

        // Compile and evaluate every ruleset through Drools with strict boundary assertions
        RuleBaseFactory.flushAllCached();
        KieBase a1cBase = compileRuleset("diab3_A1C", rulesetsByType.get("A1C"));
        assertThat(fire(a1cBase, "A1C", "0.085", "M")).isEqualTo("HIGH");
        assertThat(fire(a1cBase, "A1C", "1.5", "M")).isEqualTo("HIGH");
        assertThat(fire(a1cBase, "A1C", "7.0", "M")).isNull();
        assertThat(fire(a1cBase, "A1C", "7.5", "M")).isEqualTo("HIGH");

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
        assertThat(fire(tchdBase, "TCHD", "4.0", "M")).isNull();
        assertThat(fire(tchdBase, "TCHD", "4.1", "M")).isEqualTo("HIGH");

        KieBase acrBase = compileRuleset("diab3_ACR", rulesetsByType.get("ACR"));
        assertThat(fire(acrBase, "ACR", "2.0", "M")).isNull();
        assertThat(fire(acrBase, "ACR", "2.1", "M")).isEqualTo("HIGH");
        assertThat(fire(acrBase, "ACR", "2.8", "F")).isNull();
        assertThat(fire(acrBase, "ACR", "2.9", "F")).isEqualTo("HIGH");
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
