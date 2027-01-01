/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.io.StringReader;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset.Rule;
import io.github.carlos_emr.carlos.test.xml.XmlGoldens;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;

@Tag("unit")
@Tag("clinical")
class FlowsheetRuleControllerUnitTest extends FlowsheetUnitTestBase {

    /** Its text shows what a change of a rule leaves alone: the comment, the order of the attributes, the namespace. */
    private static final String STORED = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!-- FAKE clinic flowsheet -->
            <flowsheet xmlns="flowsheets.oscarehr.org" name="FAKE1" display_name="FAKE one" zeta="1" alpha="2">
              <item measurement_type="A1C" display_name="A1C &gt;= 7" value_name="A1C" graphable="yes"><rules/></item>
              <item value_name="BP" measurement_type="BP" display_name="BP"/>
            </flowsheet>
            """;

    @BeforeEach
    void setUp() {
        open(FlowsheetRuleController.class, () -> new FlowsheetRuleController(definitions));
    }

    @Test
    void shouldListTheWarnings_alsoAnOlderOneWithoutACondition() throws Exception {
        define("<item measurement_type=\"WT\"><rules>"
                + "<recommendation strength=\"warning\"><condition type=\"monthrange\" value=\"3 - 6\"/>"
                + "</recommendation><recommendation strength=\"recommendation\" monthrange=\"&gt;6\"/></rules></item>");

        JsonNode warnings = read("FlowsheetItemWarnings", "flowsheetId", "7", "kind", "MEASUREMENT",
                "measurementType", "WT").get("rules");

        assertThat(warnings.findValuesAsText("strength")).containsExactly("warning", "recommendation");
        assertThat(warnings.at("/0/type").asText()).isEqualTo("monthrange");
        assertThat(warnings.at("/0/value").asText()).isEqualTo("3 - 6");
        assertThat(warnings.at("/1/type").isNull()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FlowsheetItemWarnings", "FlowsheetItemTargets"})
    void shouldListNothing_forAnItemWithoutRules(String address) throws Exception {
        define("<item prevention_type=\"Flu\"/>");

        assertThat(read(address, "flowsheetId", "7", "kind", "PREVENTION", "measurementType", "Flu").get("rules"))
                .isEmpty();
        assertThat(send("GET", address, "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT")
                .getStatus()).isEqualTo(404);
    }

    @Test
    void shouldOfferTheIndicators_ofTheFlowsheet() throws Exception {
        assertThat(read("FlowsheetIndicators", "flowsheetId", "7").get("indicators").findValuesAsText("key"))
                .containsExactly("HIGH_1", "HIGH", "LOW");
    }

    @Test
    void shouldKeepTheRestOfTheDefinition_whenAWarningIsSaved() throws Exception {
        flowsheet.setXmlContent(STORED);

        saveWarning("A1C", "3 - 6", "FAKE review A1C");

        XmlGoldens.assertMatches("flowsheet-warning-saved.xml", flowsheet.getXmlContent());
    }

    @Test
    void shouldAddAConditionToTheRule_whenTheIndicatorHasOne() throws Exception {
        flowsheet.setXmlContent(STORED);

        saveTarget("BP", "getDataAsDouble", ">7");
        saveTarget("BP", "isMale", "");

        XmlGoldens.assertMatches("flowsheet-target-saved-twice.xml", flowsheet.getXmlContent());
    }

    @Test
    void shouldStoreTheExactMessage_ofAWarning() throws Exception {
        define("<item measurement_type=\"WT\"/>");
        String message = "Patient's weight: \"review\" — C:\\clinical";

        saveWarning("WT", "3 - 6", message);

        assertThat(XmlUtils.createSecureXmlTreeParser().parse(new StringReader(flowsheet.getXmlContent()))
                .getRootElement().getDescendants("recommendation").getFirst().getAttributeValue("message"))
                .isEqualTo(message);
    }

    @Test
    void shouldStoreAWarning_aboutAPrevention() throws Exception {
        define("<item prevention_type=\"Flu\"/>");

        saveWarning(FlowsheetItemKind.PREVENTION, "Flu", ">12", "FAKE flu vaccine is due");

        assertThat(stored().getHeaderArray(0).getItemArray(0).getRules().getRecommendationArray()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"FlowsheetItemWarningSave,monthrange,invalid range", "FlowsheetItemWarningSave,monthrange,'1\u0001'",
            "FlowsheetItemTargetSave,unknown,5", "FlowsheetItemTargetSave,getDataAsDouble,''"})
    void shouldRefuseARule_thatNothingCanEvaluate(String address, String type, String value) throws Exception {
        define("<item measurement_type=\"WT\"/>");
        String before = flowsheet.getXmlContent();

        assertThat(send("POST", address, "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT",
                "strength", "warning", "message", "FAKE", "indicator", "HIGH", "condition", type, "type", type, "value", value).getStatus())
                .isEqualTo(400);
        verifyNothingStored();
        assertThat(flowsheet.getXmlContent()).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"8,WT", "7,BP"})
    void shouldAnswer404_whenTheFlowsheetOrTheItemIsGone(String flowsheetId, String type) throws Exception {
        define("<item measurement_type=\"WT\"/>");

        assertThat(send("POST", "FlowsheetItemWarningSave", "flowsheetId", flowsheetId, "kind", "MEASUREMENT",
                "measurementType", type,
                "strength", "warning", "message", "FAKE", "condition", "monthrange", "value", "3 - 6").getStatus())
                .isEqualTo(404);
        assertThat(send("POST", "FlowsheetItemTargetRemove", "flowsheetId", flowsheetId, "kind", "MEASUREMENT",
                "type", type, "hash", "x").getStatus()).isEqualTo(404);
        verifyNothingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FlowsheetItemWarningSave", "FlowsheetItemWarningRemove", "FlowsheetItemTargetSave",
            "FlowsheetItemTargetRemove"})
    void shouldAnswer400_whenTheStoredDefinitionCannotBeRead(String address) throws Exception {
        for (String definition : UNREADABLE) {
            flowsheet.setXmlContent(definition);

            assertThat(send("POST", address, "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT",
                    "strength", "warning", "condition", "monthrange", "indicator", "HIGH", "type", "isFemale", "value", "3", "hash", "x")
                    .getStatus()).as(definition).isEqualTo(400);
        }
        verifyNothingStored();
    }

    /** What {@code MeasurementTemplateFlowSheetConfig} makes of the text, for the chart. */
    @Test
    void shouldLoadEveryItemAndTheNewRule_whenTheSavedFlowsheetIsReadBack() throws Exception {
        flowsheet.setXmlContent(STORED);
        saveWarning("A1C", "3 - 6", "FAKE review A1C");
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        MeasurementTemplateFlowSheetConfig config = constructor.newInstance();
        config.setMeasurementTypeImportService(mock(MeasurementTypeImportService.class));
        try (var _ = mockConstruction(EctMeasurementTypeBeanHandler.class)) {

            // The loader removes exactly this text, because it reads a definition without a namespace only.
            MeasurementFlowSheet loaded = config.validateFlowsheet(
                    flowsheet.getXmlContent().replace("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet"));

            assertThat(loaded.getMeasurementList()).containsExactly("A1C", "BP");
            assertThat(loaded.getDSElements("A1C")).hasSize(1);
        }
    }

    @ParameterizedTest
    @CsvSource({"true,MEASUREMENT", "false,MEASUREMENT", "true,PREVENTION", "false,PREVENTION"})
    void shouldAddTheRulesToTheItemOfTheRow_whenBothKindsHaveTheSameName(boolean measurementFirst,
                                                                         FlowsheetItemKind kind) throws Exception {
        definePsaTwice(measurementFirst, "");

        saveWarning(kind, "PSA", ">12", "FAKE review PSA");
        saveTarget(kind, "PSA", "getDataAsDouble", ">4");

        assertThat(FlowsheetDefinitionService.items(definitions.definition(7)))
                .filteredOn(item -> item.isSetRules() || item.isSetRuleset())
                .extracting(FlowsheetItemKind::of, Item::isSetRules, Item::isSetRuleset)
                .containsExactly(tuple(kind, true, true));
    }

    @ParameterizedTest
    @CsvSource({"true,MEASUREMENT", "false,MEASUREMENT", "true,PREVENTION", "false,PREVENTION"})
    void shouldRemoveTheRulesOfTheRowOnly_whenBothKindsHaveTheSameRule(boolean measurementFirst,
                                                                       FlowsheetItemKind kind) throws Exception {
        definePsaTwice(measurementFirst, "<rules><recommendation strength=\"warning\">"
                + "<condition type=\"monthrange\" value=\"3\"/></recommendation></rules>"
                + "<ruleset>" + rule("<condition type=\"isMale\" value=\"true\"/>") + "</ruleset>");
        String[] item = {"flowsheetId", "7", "kind", kind.name(), "measurementType", "PSA"};
        String warning = read("FlowsheetItemWarnings", item).at("/rules/0/hash").asText();
        String target = read("FlowsheetItemTargets", item).at("/rules/0/hash").asText();

        change("FlowsheetItemWarningRemove", "flowsheetId", "7", "kind", kind.name(), "type", "PSA", "hash", warning);
        change("FlowsheetItemTargetRemove", "flowsheetId", "7", "kind", kind.name(), "type", "PSA", "hash", target);

        assertThat(read("FlowsheetItemWarnings", item).get("rules").isEmpty()).isTrue();
        assertThat(read("FlowsheetItemTargets", item).get("rules").isEmpty()).isTrue();
        String other = kind == FlowsheetItemKind.MEASUREMENT ? "PREVENTION" : "MEASUREMENT";
        assertThat(read("FlowsheetItemWarnings", "flowsheetId", "7", "kind", other, "measurementType", "PSA")
                .get("rules")).hasSize(1);
        assertThat(read("FlowsheetItemTargets", "flowsheetId", "7", "kind", other, "measurementType", "PSA")
                .get("rules")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FlowsheetItemWarningSave", "FlowsheetItemTargetSave"})
    void shouldStoreNothing_whenTheFormNamesNoItem(String address) throws Exception {
        define("<item measurement_type=\"WT\"/>");

        assertThat(send("POST", address, "flowsheetId", "7", "kind", "MEASUREMENT", "strength", "warning",
                "condition", "monthrange",
                "indicator", "HIGH", "type", "isFemale", "value", "3").getStatus()).isEqualTo(404);
        verifyNothingStored();
    }

    @Test
    void shouldRemoveOneWarning_namedByItsHash() throws Exception {
        define("<item measurement_type=\"WT\"><rules>"
                + "<recommendation strength=\"warning\"><condition type=\"monthrange\" value=\"3\"/></recommendation>"
                + "<recommendation strength=\"warning\"><condition type=\"monthrange\" value=\"6\"/></recommendation>"
                + "</rules></item>");
        String second = read("FlowsheetItemWarnings", "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT")
                .at("/rules/1/hash").asText();

        change("FlowsheetItemWarningRemove", "flowsheetId", "7", "kind", "MEASUREMENT", "type", "WT", "hash", second);

        var kept = stored().getHeaderArray(0).getItemArray(0).getRules().getRecommendationArray();
        assertThat(kept).hasSize(1);
        assertThat(kept[0].getCondition().getValue()).isEqualTo("3");
    }

    @Test
    void shouldRemoveEveryEqualCondition_andTheRulesLeftWithoutOne() throws Exception {
        String male = "<condition type=\"isMale\" value=\"true\"/>";
        String above = "<condition type=\"getDataAsDouble\" value=\"&gt;5\"/>";
        define("<item measurement_type=\"WT\"><ruleset>" + rule(male + male) + rule(male) + rule(above + male)
                + "</ruleset></item>");
        String hash = read("FlowsheetItemTargets", "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT")
                .at("/rules/0/hash").asText();

        change("FlowsheetItemTargetRemove", "flowsheetId", "7", "kind", "MEASUREMENT", "type", "WT", "hash", hash);

        assertThat(conditions(stored().getHeaderArray(0).getItemArray(0).getRuleset()))
                .containsExactly(List.of("getDataAsDouble"));
    }

    private void saveWarning(String type, String months, String message) throws Exception {
        saveWarning(FlowsheetItemKind.MEASUREMENT, type, months, message);
    }

    private void saveWarning(FlowsheetItemKind kind, String type, String months, String message) throws Exception {
        change("FlowsheetItemWarningSave", "flowsheetId", "7", "kind", kind.name(), "measurementType", type,
                "strength", "warning", "condition", "monthrange", "value", months, "message", message);
    }

    private void saveTarget(String measurement, String type, String value) throws Exception {
        saveTarget(FlowsheetItemKind.MEASUREMENT, measurement, type, value);
    }

    private void saveTarget(FlowsheetItemKind kind, String item, String type, String value) throws Exception {
        change("FlowsheetItemTargetSave", "flowsheetId", "7", "kind", kind.name(), "measurementType", item,
                "indicator", "HIGH", "type", type, "value", value);
    }

    private static String rule(String conditions) {
        return "<rule indicationColor=\"HIGH\">" + conditions + "</rule>";
    }

    private static List<List<String>> conditions(Ruleset rules) {
        return Arrays.stream(rules.getRuleArray())
                .map(rule -> Arrays.stream(rule.getConditionArray()).map(Rule.Condition::getType).toList()).toList();
    }
}
