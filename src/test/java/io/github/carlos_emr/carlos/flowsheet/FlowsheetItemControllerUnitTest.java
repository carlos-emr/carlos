/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Measurement.ValidationRule;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("clinical")
class FlowsheetItemControllerUnitTest extends FlowsheetUnitTestBase {

    private static final String WEIGHT = "<item measurement_type=\"WT\" display_name=\"Weight\" graphable=\"no\"/>";
    private static final String FLU = "<item prevention_type=\"Inf\" display_name=\"Flu vaccine\" graphable=\"no\"/>";
    private static final String WEIGHT_RULE = "<validationRule name=\"Numeric Value: 0 to 300\" maxValue=\"300.0\""
            + " minValue=\"0.0\" isDate=\"\" isNumeric=\"1\" regularExp=\"\" maxLength=\"\" minLength=\"\"/>";

    private final MeasurementTypeDao measurementTypes = mock(MeasurementTypeDao.class);
    private final ValidationsDao validations = mock(ValidationsDao.class);

    @BeforeEach
    void setUp() {
        // The catalogue of preventions fetches these when it is used first, which may be here.
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, mock(CanadianVaccineCatalogueManager.class));
        open(FlowsheetItemController.class,
                () -> new FlowsheetItemController(definitions, measurementTypes, validations));
        Validations zeroToTen = zeroToTen();
        when(validations.find(2)).thenReturn(zeroToTen);
        when(validations.findByName("Numeric Value: 0 to 10")).thenReturn(List.of(zeroToTen));
        MeasurementType weight = weight();
        when(measurementTypes.find(31)).thenReturn(weight);
        when(measurementTypes.findAll()).thenReturn(List.of(weight));
        MeasurementType psa = new MeasurementType();
        psa.setType("PSA");
        when(measurementTypes.find(32)).thenReturn(psa);
        when(validations.findAll()).thenReturn(List.of(zeroToTen));
    }

    @Test
    void shouldOfferWhatAFlowsheetCanShow_forTheLists() throws Exception {
        assertThat(read("FlowsheetMeasurementTypes").at("/results/0/displayName").asText()).isEqualTo("Weight");
        assertThat(read("FlowsheetValidations").at("/results/0/displayName").asText())
                .isEqualTo("Numeric Value: 0 to 10");
        assertThat(read("FlowsheetPreventionTypes").get("results").findValuesAsText("id")).contains("Inf");
    }

    @Test
    void shouldShowTheItemWithItsMeasurement_forTheItemEditor() throws Exception {
        define(WEIGHT, "<measurement type=\"WT\" measuringInstrc=\"in kg\">"
                + WEIGHT_RULE.replace("0 to 300", "0 to 10") + "</measurement>");

        JsonNode item = read("FlowsheetItemDetails", "flowsheetId", "7", "kind", "MEASUREMENT",
                "measurementType", "WT");

        assertThat(item.get("displayName").asText()).isEqualTo("Weight");
        assertThat(item.get("graphable").asText()).isEqualTo("no");
        assertThat(item.get("measuringInstruction").asText()).isEqualTo("in kg");
        assertThat(item.has("validationId")).isTrue();
    }

    @Test
    void shouldShowAPrevention_whichHasNoMeasurement() throws Exception {
        define(WEIGHT + FLU);

        JsonNode item = read("FlowsheetItemDetails", "flowsheetId", "7", "kind", "PREVENTION",
                "measurementType", "Inf");

        assertThat(item.get("displayName").asText()).isEqualTo("Flu vaccine");
        assertThat(item.get("measuringInstruction").isNull()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"8,WT", "7,BP"})
    void shouldAnswer404_whenTheFlowsheetOrTheItemIsUnknown(String flowsheetId, String type) throws Exception {
        define(WEIGHT);

        assertThat(send("GET", "FlowsheetItemDetails", "flowsheetId", flowsheetId, "kind", "MEASUREMENT",
                "measurementType", type)
                .getStatus()).isEqualTo(404);
        assertThat(send("POST", "FlowsheetItemSave", "flowsheetId", flowsheetId, "kind", "MEASUREMENT",
                "measurementType", type)
                .getStatus()).isEqualTo(404);
        verifyNothingStored();
    }

    @Test
    void shouldAddAMeasurement_withItsDescriptionAndValidation() throws Exception {
        define(FLU);

        change("FlowsheetAddMeasurement", "flowsheetId", "7", "measurementTypeId", "31");

        assertThat(types(stored())).containsExactly("Inf", "WT");
        assertThat(stored().getMeasurementArray(0).getMeasuringInstrc()).isEqualTo("in kg");
        assertZeroToTen(stored());
    }

    @Test
    void shouldStartTheDefinition_whenTheFlowsheetHasNone() throws Exception {
        flowsheet.setWarningColour("#112233");

        change("FlowsheetAddMeasurement", "flowsheetId", "7", "measurementTypeId", "31");

        assertThat(types(stored())).containsExactly("WT");
        assertThat(stored().getIndicatorArray()).hasSize(3);
        assertThat(stored().getWarningColour()).isEqualTo("#112233");
        assertThat(stored().getRecommendationColour()).isEqualTo("yellow");
    }

    /** An uploaded definition need not have a heading, and the items stand below the first one. */
    @ParameterizedTest
    @CsvSource({"FlowsheetAddMeasurement,measurementTypeId,31,WT", "FlowsheetAddPrevention,preventionType,Inf,Inf"})
    void shouldAddTheHeading_whenTheDefinitionHasNone(String address, String field, String value, String type)
            throws Exception {
        flowsheet.setXmlContent("<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE\"/>");

        change(address, "flowsheetId", "7", field, value);

        assertThat(types(stored())).containsExactly(type);
    }

    @Test
    void shouldKnowNoItem_whenTheDefinitionHasNoHeading() throws Exception {
        flowsheet.setXmlContent("<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE\"/>");

        assertThat(FlowsheetDefinitionService.items(definitions.definition(7))).isEmpty();
        assertThat(send("GET", "FlowsheetItemDetails", "flowsheetId", "7", "kind", "MEASUREMENT",
                "measurementType", "WT").getStatus()).isEqualTo(404);
        change("FlowsheetItemRemove", "flowsheetId", "7", "kind", "MEASUREMENT", "id", "WT");
    }

    @Test
    void shouldKeepOneDescription_whenAMeasurementIsRemovedAndAddedAgain() throws Exception {
        define(FLU, "<measurement type=\"WT\" measuringInstrc=\"in lb\"/>");

        change("FlowsheetAddMeasurement", "flowsheetId", "7", "measurementTypeId", "31");

        assertThat(stored().getMeasurementArray()).hasSize(1);
        assertThat(stored().getMeasurementArray(0).getMeasuringInstrc()).isEqualTo("in lb");
    }

    @Test
    void shouldAddAPrevention_whichIsNotGraphable() throws Exception {
        define(WEIGHT);

        change("FlowsheetAddPrevention", "flowsheetId", "7", "preventionType", "Inf");

        assertThat(types(stored())).containsExactly("WT", "Inf");
        assertThat(stored().getHeaderArray(0).getItemArray(1).getGraphable()).isEqualTo("no");
    }

    @ParameterizedTest
    @CsvSource({"FlowsheetAddMeasurement,measurementTypeId,31", "FlowsheetAddPrevention,preventionType,Inf"})
    void shouldKeepOneItem_whenTheTypeIsThereAlready(String address, String field, String type) throws Exception {
        define(WEIGHT + FLU);

        change(address, "flowsheetId", "7", field, type);

        assertThat(types(stored())).containsExactly("WT", "Inf");
    }

    /** The lists offer PSA both as a measurement and as a prevention. */
    @ParameterizedTest
    @CsvSource({"prevention_type,FlowsheetAddMeasurement,measurementTypeId,32",
            "measurement_type,FlowsheetAddPrevention,preventionType,PSA"})
    void shouldHoldBoth_whenAMeasurementAndAPreventionHaveTheSameName(String present, String address, String field,
                                                                     String type) throws Exception {
        define("<item " + present + "=\"PSA\"/>");

        change(address, "flowsheetId", "7", field, type);

        assertThat(FlowsheetDefinitionService.items(stored())).hasSize(2)
                .anyMatch(item -> "PSA".equals(item.getMeasurementType()))
                .anyMatch(item -> "PSA".equals(item.getPreventionType()));
    }

    @ParameterizedTest
    @CsvSource({"true,MEASUREMENT", "false,MEASUREMENT", "true,PREVENTION", "false,PREVENTION"})
    void shouldShowAndChangeTheItemOfTheRow_whenBothKindsHaveTheSameName(boolean measurementFirst,
                                                                         FlowsheetItemKind kind) throws Exception {
        definePsaTwice(measurementFirst, "");
        boolean isMeasurement = kind == FlowsheetItemKind.MEASUREMENT;

        JsonNode shown = read("FlowsheetItemDetails", "flowsheetId", "7", "kind", kind.name(), "measurementType", "PSA");
        change("FlowsheetItemSave", "flowsheetId", "7", "kind", kind.name(), "measurementType", "PSA",
                "displayName", "FAKE after", "measuringInstruction", "FAKE unit");

        assertThat(shown.get("displayName").asText()).isEqualTo(isMeasurement ? "FAKE result" : "FAKE screening");
        assertThat(shown.get("measuringInstruction").asText(null)).isEqualTo(isMeasurement ? "in ug/L" : null);
        assertThat(FlowsheetDefinitionService.items(stored())).extracting(FlowsheetItemKind::of, Item::getDisplayName)
                .containsExactlyInAnyOrder(
                        tuple(FlowsheetItemKind.MEASUREMENT, isMeasurement ? "FAKE after" : "FAKE result"),
                        tuple(FlowsheetItemKind.PREVENTION, isMeasurement ? "FAKE screening" : "FAKE after"));
        assertThat(stored().getMeasurementArray(0).getMeasuringInstrc())
                .isEqualTo(isMeasurement ? "FAKE unit" : "in ug/L");
    }

    @ParameterizedTest
    @CsvSource({"true,MEASUREMENT,PREVENTION", "false,MEASUREMENT,PREVENTION", "true,PREVENTION,MEASUREMENT",
            "false,PREVENTION,MEASUREMENT"})
    void shouldRemoveTheItemOfTheRow_whenBothKindsHaveTheSameName(boolean measurementFirst, FlowsheetItemKind removed,
                                                                  FlowsheetItemKind kept) throws Exception {
        definePsaTwice(measurementFirst, "");

        change("FlowsheetItemRemove", "flowsheetId", "7", "kind", removed.name(), "id", "PSA");

        assertThat(FlowsheetDefinitionService.items(stored())).extracting(FlowsheetItemKind::of).containsExactly(kept);
    }

    /** Without the kind, the wrong one of two items could be changed or removed. */
    @ParameterizedTest
    @CsvSource({"FlowsheetItemSave,measurementType,", "FlowsheetItemRemove,id,", "FlowsheetItemRemove,id,FAKE"})
    void shouldAnswer400_whenTheKindOfTheItemIsNotNamed(String address, String field, String kind) throws Exception {
        define(WEIGHT);

        assertThat(send("POST", address, "flowsheetId", "7", "kind", Objects.toString(kind, ""), field, "WT")
                .getStatus()).isEqualTo(400);
        verifyNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"FlowsheetItemSave,measurementType,WT", "FlowsheetAddMeasurement,measurementTypeId,31",
            "FlowsheetAddPrevention,preventionType,Inf", "FlowsheetItemRemove,id,WT"})
    void shouldAnswer400_whenTheStoredDefinitionCannotBeRead(String address, String field, String type) throws Exception {
        for (String definition : UNREADABLE) {
            flowsheet.setXmlContent(definition);

            assertThat(send("POST", address, "flowsheetId", "7", "kind", "MEASUREMENT", field, type).getStatus())
                    .as(definition).isEqualTo(400);
        }
        verifyNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"FlowsheetAddMeasurement,measurementTypeId", "FlowsheetAddPrevention,preventionType"})
    void shouldAnswer404_forATypeThatNoListOffers(String address, String field) throws Exception {
        define(WEIGHT);

        assertThat(send("POST", address, "flowsheetId", "7", field, "0").getStatus()).isEqualTo(404);
        verifyNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"MEASUREMENT,WT", "PREVENTION,Inf"})
    void shouldRemoveEveryItemOfTheType_andKeepTheOthers(String kind, String type) throws Exception {
        define(WEIGHT + FLU + WEIGHT + FLU + "<item measurement_type=\"BP\"/>");

        change("FlowsheetItemRemove", "flowsheetId", "7", "kind", kind, "id", type);

        assertThat(types(stored())).hasSize(3).contains("BP").doesNotContain(type);
    }

    @Test
    void shouldStoreTheWholeValidation_whenAnotherOneIsChosen() throws Exception {
        define(WEIGHT, "<measurement type=\"WT\">" + WEIGHT_RULE + "</measurement>");

        saveWeight("2");

        assertZeroToTen(stored());
    }

    @Test
    void shouldAddTheValidationRule_whenTheItemHasNone() throws Exception {
        define(WEIGHT, "<measurement type=\"WT\"/>");

        saveWeight("2");

        assertZeroToTen(stored());
    }

    @Test
    void shouldKeepTheValidation_whenNoneIsChosen() throws Exception {
        define(WEIGHT, "<measurement type=\"WT\">" + WEIGHT_RULE + "</measurement>");

        saveWeight("");

        Item item = stored().getHeaderArray(0).getItemArray(0);
        assertThat(item.getDisplayName()).isEqualTo("FAKE weight");
        assertThat(item.getGraphable()).isEqualTo("yes");
        assertThat(stored().getMeasurementArray(0).getMeasuringInstrc()).isEqualTo("in g");
        assertThat(stored().getMeasurementArray(0).getValidationRule().getName()).isEqualTo("Numeric Value: 0 to 300");
        assertThat(stored().getMeasurementArray(0).getValidationRule().getMaxValue()).isEqualTo("300.0");
    }

    @Test
    void shouldSaveTheItem_whenItsMeasurementIsNotDescribed() throws Exception {
        // A flowsheet copied from a template can name an item its measurement list leaves out.
        define(WEIGHT);

        saveWeight("2");

        assertThat(stored().getHeaderArray(0).getItemArray(0).getDisplayName()).isEqualTo("FAKE weight");
        assertThat(stored().getMeasurementArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.5,", ",8.0"})
    void shouldCopyEachIndependentBound_whenOnlyOneLimitIsConfigured(String limits) throws Exception {
        String[] bounds = limits.split(",", 2);
        Validations oneBound = new Validations();
        oneBound.setMinValue(bounds[0].isEmpty() ? null : Double.valueOf(bounds[0]));
        oneBound.setMaxValue(bounds[1].isEmpty() ? null : Double.valueOf(bounds[1]));
        when(validations.find(3)).thenReturn(oneBound);
        define(WEIGHT, "<measurement type=\"WT\">" + WEIGHT_RULE + "</measurement>");

        saveWeight("3");

        ValidationRule rule = stored().getMeasurementArray(0).getValidationRule();
        assertThat(rule.getMinValue() + "," + rule.getMaxValue()).isEqualTo(limits);
    }

    private void saveWeight(String validation) throws Exception {
        change("FlowsheetItemSave", "flowsheetId", "7", "kind", "MEASUREMENT", "measurementType", "WT",
                "displayName", "FAKE weight", "guideline", "", "graphable", "yes", "measuringInstruction", "in g", "validations", validation);
    }

    private static List<String> types(Flowsheet flowsheet) {
        return FlowsheetDefinitionService.items(flowsheet).map(FlowsheetDefinitionService::typeOf).toList();
    }

    private static MeasurementType weight() {
        MeasurementType weight = new MeasurementType();
        weight.setType("WT");
        weight.setTypeDisplayName("Weight");
        weight.setTypeDescription("Weight");
        weight.setMeasuringInstruction("in kg");
        weight.setValidation("2");
        return weight;
    }

    private static Validations zeroToTen() {
        Validations validation = new Validations();
        validation.setName("Numeric Value: 0 to 10");
        validation.setMinValue(0.0);
        validation.setMaxValue(10.0);
        // The table holds no length limit for it; a new object starts with 0.
        validation.setMaxLength(null);
        validation.setNumeric(true);
        return validation;
    }

    private static void assertZeroToTen(Flowsheet flowsheet) {
        ValidationRule rule = flowsheet.getMeasurementArray(0).getValidationRule();
        assertThat(rule.getName()).isEqualTo("Numeric Value: 0 to 10");
        assertThat(rule.getMinValue()).isEqualTo("0.0");
        assertThat(rule.getMaxValue()).isEqualTo("10.0");
        assertThat(rule.getIsNumeric()).isEqualTo("1");
        assertThat(rule.getIsDate()).isEmpty();
        assertThat(rule.getRegularExp()).isEmpty();
        assertThat(rule.getMaxLength()).isEmpty();
        assertThat(rule.getMinLength()).isEmpty();
    }
}
