/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.flowsheet;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMostOnce;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Direct-response contract tests for {@link FlowsheetController}.
 *
 * <p>Every method that streams JSON to the servlet response must end with an
 * explicit {@code return NONE} rather than a bare {@code null}. The controller
 * declares no page, so any other outcome would be an error after the JSON body
 * is already written. These tests pin a representative read path, a simple list
 * path, and a mutator-style success path so that contract cannot silently regress.
 *
 * @since 2026-06-16
 */
@DisplayName("FlowsheetController - direct-response NONE contract")
@Tag("integration")
@Tag("clinical")
class FlowsheetControllerTest extends CarlosWebTestBase {

    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";

    @Mock
    private FlowSheetUserCreatedDao mockFlowSheetUserCreatedDao;
    @Mock
    private ValidationsDao mockValidationsDao;

    @BeforeEach
    void setUpAction() {
        replaceSpringUtilsBean(FlowSheetUserCreatedDao.class, mockFlowSheetUserCreatedDao);
        replaceSpringUtilsBean(ValidationsDao.class, mockValidationsDao);
        mockRequest.setMethod("POST");
        denyPrivilege("_admin", "r");
        denyPrivilege("_admin", "w");
        allowPrivilege("_admin.flowsheet", "r");
        allowPrivilege("_admin.flowsheet", "w");
    }

    static Stream<String> writes() {
        return FlowsheetController.MUTATING_METHODS.stream().sorted();
    }

    @Test
    void shouldSendDiagnosisTriggersAsSeparateTextLabels_inTheClinicList() throws Exception {
        var icd = mock(Icd9Dao.class);
        replaceSpringUtilsBean(Icd9Dao.class, icd);
        var first = new Icd9();
        first.setDescription("Diagnosis A");
        var second = new Icd9();
        second.setDescription("Diagnosis B");
        when(icd.findByCode("111")).thenReturn(first);
        when(icd.findByCode("222")).thenReturn(second);
        var clinic = new FlowSheetUserCreated();
        clinic.setCreatedDate(new Date());
        clinic.setDxcodeTriggers("icd9:111,icd9:222,icd9:333,icd10:F44,unclassified");
        var withoutTriggers = new FlowSheetUserCreated();
        withoutTriggers.setCreatedDate(new Date());
        when(mockFlowSheetUserCreatedDao.findActiveByScope("clinic")).thenReturn(List.of(clinic, withoutTriggers));
        addRequestParameters(Map.of("method", "list", "scope", "clinic"));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);

        var results = new ObjectMapper().readTree(mockResponse.getContentAsString()).get("results");
        assertThat(results.get(0).get("triggers").toString()).isEqualTo(
                "[\"Diagnosis A(icd9:111)\",\"Diagnosis B(icd9:222)\",\"icd9:333\",\"icd10:F44\",\"unclassified\"]");
        assertThat(results.get(1).get("triggers").isEmpty()).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "FAKE99"})
    void shouldShowAndListAFlowsheet_whenItsCreatorIsNotKnown(String creator) throws Exception {
        replaceSpringUtilsBean(ProviderDao.class, mock(ProviderDao.class));
        var stored = new FlowSheetUserCreated();
        stored.setName("ab12");
        stored.setDxcodeTriggers("unclassified");
        stored.setCreatedDate(new Date());
        stored.setCreatedBy(creator);
        when(mockFlowSheetUserCreatedDao.find(7)).thenReturn(stored);
        when(mockFlowSheetUserCreatedDao.findActiveByScope("clinic")).thenReturn(List.of(stored));

        addRequestParameters(Map.of("method", "getFlowsheet", "id", "7"));
        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        var shown = new ObjectMapper().readTree(mockResponse.getContentAsString());
        assertThat(shown.get("name").asText()).isEqualTo("ab12");
        assertThat(shown.get("createdBy").asText()).isEmpty();

        mockResponse.reset();
        addRequestParameters(Map.of("method", "list", "scope", "clinic"));
        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        var listed = new ObjectMapper().readTree(mockResponse.getContentAsString()).get("results");
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).get("createdBy").asText()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("writes")
    void shouldDenyWrite_whenOnlyReadPrivilegeIsGranted(String method) {
        denyPrivilege("_admin.flowsheet", "w");
        addRequestParameter("method", method);

        assertThatThrownBy(() -> executeAction(newController(FlowsheetController.class)))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin or _admin.flowsheet)");
        verifyNoInteractions(mockFlowSheetUserCreatedDao);
    }

    @Test
    void shouldPersistExactMessage_whenAdminSavesAWarning() throws Exception {
        var flowsheet = new FlowSheetUserCreated();
        flowsheet.setXmlContent("""
                <flowsheet xmlns="flowsheets.oscarehr.org" name="synthetic">
                  <header display_name="General"><item measurement_type="WT"/></header>
                </flowsheet>
                """);
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(flowsheet);
        String message = "Patient's weight: \"review\" — C:\\clinical";
        addRequestParameters(Map.of("method", "saveFlowsheetItemWarning", "flowsheetId", "1", "measurementType", "WT",
                "strength", "warning", "condition", "monthrange", "value", "3 - 6", "message", message));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(mockFlowSheetUserCreatedDao).merge(flowsheet);
        var root = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(flowsheet.getXmlContent())).getRootElement();
        var namespace = root.getNamespace();
        assertThat(root.getChild("header", namespace).getChild("item", namespace)
                .getChild("rules", namespace).getChild("recommendation", namespace).getAttributeValue("message"))
                .isEqualTo(message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"isMale", "isFemale"})
    void shouldExtendTheExistingTarget_whenAnAdminAddsAConditionWithoutAValue(String type) throws Exception {
        var flowsheet = new FlowSheetUserCreated();
        flowsheet.setXmlContent("""
                <flowsheet xmlns="flowsheets.oscarehr.org" name="synthetic">
                  <header display_name="General">
                    <item measurement_type="WT">
                      <ruleset><rule indicationColor="HIGH"><condition type="getDataAsDouble" value="&gt;75"/></rule></ruleset>
                    </item>
                  </header>
                </flowsheet>
                """);
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(flowsheet);
        addRequestParameters(Map.of("method", "saveFlowsheetItemTarget", "flowsheetId", "1", "measurementType", "WT",
                "indicator", "HIGH", "type", type, "value", ""));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        verify(mockFlowSheetUserCreatedDao).merge(flowsheet);
        var root = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(flowsheet.getXmlContent())).getRootElement();
        var namespace = root.getNamespace();
        var targets = root.getChild("header", namespace).getChild("item", namespace)
                .getChild("ruleset", namespace).getChildren("rule", namespace);
        assertThat(targets).hasSize(1);
        var reloaded = new TargetColour(targets.getFirst());
        assertThat(reloaded.getIndicationColor()).isEqualTo("HIGH");
        assertThat(reloaded.getTargetConditions()).satisfiesExactly(
                threshold -> {
                    assertThat(threshold.getType()).isEqualTo("getDataAsDouble");
                    assertThat(threshold.getValue()).isEqualTo(">75");
                },
                condition -> {
                    assertThat(condition.getType()).isEqualTo(type);
                    assertThat(condition.getValue()).isNull();
                });
    }

    @Test
    void shouldRejectANumericTargetWithoutAThreshold() throws Exception {
        addRequestParameters(Map.of("method", "saveFlowsheetItemTarget", "flowsheetId", "1", "measurementType", "WT",
                "indicator", "HIGH", "type", "getDataAsDouble", "value", ""));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains("Invalid rule definition");
        verifyNoInteractions(mockFlowSheetUserCreatedDao);
    }

    @Test
    void shouldDenyRead_whenOnlyDemographicPrivilegeIsGranted() {
        denyPrivilege("_admin.flowsheet", "r");
        mockRequest.setMethod("GET");
        addRequestParameter("method", "list");

        assertThatThrownBy(() -> executeAction(newController(FlowsheetController.class)))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockFlowSheetUserCreatedDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveFlowsheetItemWarning", "saveFlowsheetItemTarget"})
    void shouldRefuseInvalidRule_beforeLoadingTheStoredDefinition(String method) throws Exception {
        addRequestParameters(Map.of("method", method, "flowsheetId", "1", "measurementType", "WT",
                "strength", "warning", "condition", "monthrange", "value", "invalid range",
                "type", "unknown", "indicator", "HIGH"));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentAsString()).contains("Invalid rule definition");
        verifyNoInteractions(mockFlowSheetUserCreatedDao);
    }

    static Stream<Arguments> staleEditorDefinitions() {
        return Stream.of(
                Arguments.of(false, null, 404, "Flowsheet not found"),
                Arguments.of(true, null, 400, "Unable to read flowsheet definition"),
                Arguments.of(true, "<preferences/>", 400, "Unable to read flowsheet definition"),
                Arguments.of(true, "<flowsheet><header><item measurement_type=\"HT\"/></header></flowsheet>",
                        404, "Flowsheet item not found"));
    }

    @ParameterizedTest
    @MethodSource("staleEditorDefinitions")
    void shouldReportAStaleSave_whenTheStoredFlowsheetOrItemIsUnavailable(
            boolean recordPresent, String definition, int status, String error) throws Exception {
        FlowSheetUserCreated stored = null;
        if (recordPresent) {
            stored = new FlowSheetUserCreated();
            stored.setXmlContent(definition);
        }
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(stored);
        addRequestParameters(Map.of("method", "saveFlowsheetItemWarning", "flowsheetId", "1",
                "measurementType", "WT", "strength", "warning", "condition", "monthrange",
                "value", "3 - 6", "message", "Review weight at the next visit"));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(status);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains(error);
        verify(mockFlowSheetUserCreatedDao).find(1);
        verifyNoMoreInteractions(mockFlowSheetUserCreatedDao);
        if (stored != null) {
            assertThat(stored.getXmlContent()).isEqualTo(definition);
        }
    }

    @Test
    void shouldLeaveTheTargetUnchanged_whenTheMeasurementSelectionIsMissing() throws Exception {
        String definition = "<flowsheet><header><item measurement_type=\"WT\"/></header></flowsheet>";
        var stored = new FlowSheetUserCreated();
        stored.setXmlContent(definition);
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(stored);
        addRequestParameters(Map.of("method", "saveFlowsheetItemTarget", "flowsheetId", "1",
                "indicator", "HIGH", "type", "isFemale", "value", ""));

        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);

        assertThat(mockResponse.getStatus()).isEqualTo(404);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains("Flowsheet item not found");
        verify(mockFlowSheetUserCreatedDao).find(1);
        verifyNoMoreInteractions(mockFlowSheetUserCreatedDao);
        assertThat(stored.getXmlContent()).isEqualTo(definition);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should return NONE after writing JSON when listing flowsheets")
    void shouldReturnNone_whenListWritesJsonResponse(boolean selectListExplicitly) throws Exception {
        when(mockFlowSheetUserCreatedDao.getAllUserCreatedFlowSheets())
                .thenReturn(Collections.emptyList());
        mockRequest.setMethod("GET");
        if (selectListExplicitly) {
            addRequestParameter("method", "list");
        }

        String result = executeAction(newController(FlowsheetController.class));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains("results");
    }

    @Test
    @DisplayName("should return NONE after writing JSON when fetching validations")
    void shouldReturnNone_whenGetValidationsWritesJsonResponse() throws Exception {
        when(mockValidationsDao.findAll()).thenReturn(Collections.emptyList());
        addRequestParameter("method", "getValidations");

        String result = executeAction(newController(FlowsheetController.class));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains("results");
    }

    @Test
    @DisplayName("should return NONE after writing success JSON when removing an item")
    void shouldReturnNone_whenRemoveItemWritesSuccessJson() throws Exception {
        // find() returning null skips the XML rewrite branch and writes the
        // {"success":true} response, exercising the mutator-style direct-response path.
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(null);
        addRequestParameter("method", "removeItem");
        addRequestParameter("flowsheetId", "1");
        addRequestParameter("id", "weight");

        String result = executeAction(newController(FlowsheetController.class));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).isEqualTo(JSON_CONTENT_TYPE);
        assertThat(mockResponse.getContentAsString()).contains("success");
    }

    @Test
    void shouldCopyEachIndependentBound_whenOnlyOneLimitIsConfigured() {
        var rules = LegacyXmlBeans.newInstance(FlowsheetDocument.class, FlowsheetDocument.type)
                .addNewFlowsheet().addNewMeasurement().addNewValidationRule();
        var source = new Validations();
        source.setMinValue(2.5);
        FlowsheetController.applyBounds(rules, source);
        assertThat(rules.getMinValue()).isEqualTo("2.5");
        assertThat(rules.getMaxValue()).isEmpty();
        source.setMinValue(null);
        source.setMaxValue(8.0);
        FlowsheetController.applyBounds(rules, source);
        assertThat(rules.getMinValue()).isEmpty();
        assertThat(rules.getMaxValue()).isEqualTo("8.0");
    }


    static Stream<Path> shippedTemplates() throws Exception {
        try (var files = Files.list(Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets"))) {
            return files.filter(file -> file.toString().endsWith(".xml")).sorted().toList().stream();
        }
    }

    @ParameterizedTest
    @MethodSource("shippedTemplates")
    void shouldCopyEveryItemAndRule_fromTheChosenTemplate(Path template) throws Exception {
        XmlElement original = XmlUtils.createSecureXmlTreeParser()
                .parse(new StringReader(Files.readString(template, StandardCharsets.UTF_8))).getRootElement();

        String stored = addFromTemplate(Map.of("FAKE template", template.toFile()), null).getXmlContent();

        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
        assertThat(stored).as("the lookups by scope remove exactly this namespace")
                .contains("<flowsheet xmlns=\"flowsheets.oscarehr.org\" ");
        XmlElement copy = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(
                stored.replace(" xmlns=\"flowsheets.oscarehr.org\"", ""))).getRootElement();
        assertThat(elements(copy, "item")).isEqualTo(elements(original, "item"));
        assertThat(elements(copy, "measurement")).isEqualTo(elements(original, "measurement"));
        assertThat(elements(copy, "indicator")).isEqualTo(elements(original, "indicator"));
        assertThat(copy.getAttributeValue("ds_rules")).isEqualTo(original.getAttributeValue("ds_rules"));
        assertThat(copy.getAttributeValue("display_name")).isEqualTo("FAKE custom sheet");
        assertThat(copy.getAttributeValue("dxcode_triggers")).isEqualTo("icd9:250");
        assertThat(copy.getAttributeValue("is_universal")).isNull();
        // The item editor reads the first header only.
        var editor = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(stored)).getFlowsheet();
        assertThat(editor.getHeaderArray().length).isEqualTo(1);
        assertThat(editor.getHeaderArray(0).getItemArray()).hasSameSizeAs(elements(original, "item"));
        assertThat(editor.getMeasurementArray()).hasSameSizeAs(elements(original, "measurement"));
    }

    @Test
    void shouldCopyFlowsheetThatIsNotAFile_fromItsLoadedDefinition() throws Exception {
        // Uploaded flowsheets and the clinic's own ones are in the template list too.
        XmlElement definition = XmlUtils.createSecureXmlTreeParser().parse(new StringReader(
                "<flowsheet name=\"uploaded\" display_name=\"Uploaded\" ds_rules=\"diab.drl\"><item measurement_type=\"WT\"/></flowsheet>"))
                .getRootElement();

        String stored = addFromTemplate(Map.of(), definition).getXmlContent();

        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
        assertThat(stored).contains("measurement_type=\"WT\"").contains("ds_rules=\"diab.drl\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<flowsheet", "<other/>"})
    void shouldRefuseToSave_whenTheTemplateCannotBeCopied(String content) throws Exception {
        File unreadable = Files.writeString(tempFile(), content).toFile();

        assertThat(addFromTemplate(content.isEmpty() ? Map.of() : Map.of("FAKE template", unreadable), null)).isNull();

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentAsString()).contains("\"success\":false");
    }

    @Test
    void shouldStillAllowAnEmptyFlowsheet_whenNoTemplateIsChosen() throws Exception {
        addRequestParameter("template", "");

        assertThat(addFromTemplate(Map.of(), null).getXmlContent()).isNull();

        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
    }

    @ParameterizedTest
    @ValueSource(strings = {"addNewFlowsheet", "deleteFlowsheet"})
    void shouldReportTheCommittedWrite_whenRefreshingCustomFlowsheetsFails(String method) throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameters(Map.of("method", method, "id", "123", "name", "FAKE custom sheet",
                "template", "", "scope", "clinic"));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        org.mockito.Mockito.doThrow(new org.springframework.dao.QueryTimeoutException("FAKE import timeout"))
                .when(config).reloadFlowsheets();
        try (var lookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            lookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        }
        verify(config).reloadFlowsheets();
        assertThat(mockResponse.getContentAsString()).contains("\"success\":true", "\"refreshPending\":true");
        if ("addNewFlowsheet".equals(method)) {
            verify(mockFlowSheetUserCreatedDao).persist(org.mockito.ArgumentMatchers.any(FlowSheetUserCreated.class));
        } else {
            verify(mockFlowSheetUserCreatedDao).remove(123);
            verify(config).evictDeletedCustomFlowsheet(123);
        }
    }

    /** Posts the Add New Custom Flowsheet form; the row stored, or {@code null} when none was. */
    private FlowSheetUserCreated addFromTemplate(Map<String, File> files, XmlElement loaded) throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        if (mockRequest.getParameter("template") == null) {
            addRequestParameter("template", "FAKE template");
        }
        addRequestParameters(Map.of("method", "addNewFlowsheet", "name", "FAKE custom sheet", "scope", "clinic",
                "triggers", "icd9:250", "recommendationColour", "yellow", "warningColour", "#E00000"));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFileMap()).thenReturn(new Hashtable<>(files));
        if (loaded != null) {
            var sheet = mock(MeasurementFlowSheet.class);
            when(config.getFlowSheet("FAKE template")).thenReturn(sheet);
            when(config.getExportFlowsheet(sheet)).thenReturn(loaded);
        }
        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
        }
        var saved = ArgumentCaptor.forClass(FlowSheetUserCreated.class);
        verify(mockFlowSheetUserCreatedDao, atMostOnce()).persist(saved.capture());
        if (saved.getAllValues().isEmpty()) {
            verify(config, never()).reloadFlowsheets();
            return null;
        }
        verify(config).reloadFlowsheets();
        return saved.getValue();
    }

    private static List<String> elements(XmlElement root, String name) {
        return root.getDescendants(name).stream().map(element -> element.toXml(XmlFormat.raw())).toList();
    }

    private static Path tempFile() throws Exception {
        Path file = Files.createTempFile("flowsheet", ".xml");
        file.toFile().deleteOnExit();
        return file;
    }

    private static final String WEIGHT_RULE = "<validationRule name=\"Numeric Value: 0 to 300\" maxValue=\"300.0\""
            + " minValue=\"0.0\" isDate=\"\" isNumeric=\"1\" regularExp=\"\" maxLength=\"\" minLength=\"\"/>";

    @Test
    void shouldStoreTheWholeValidation_whenAnotherOneIsChosen() throws Exception {
        when(mockValidationsDao.find(2)).thenReturn(zeroToTen());

        String stored = saveItem(WEIGHT_RULE, "2");

        assertZeroToTen(stored);
    }

    @Test
    void shouldAddTheValidationRule_whenTheItemHasNone() throws Exception {
        when(mockValidationsDao.find(2)).thenReturn(zeroToTen());

        String stored = saveItem("", "2");

        assertZeroToTen(stored);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "FAKE"})
    void shouldKeepTheValidation_whenNoneIsChosen(String chosen) throws Exception {
        String stored = saveItem(WEIGHT_RULE, chosen);

        assertThat(mockResponse.getStatus()).isEqualTo(200);
        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
        assertThat(stored).contains("display_name=\"FAKE weight\"").contains("name=\"Numeric Value: 0 to 300\"")
                .contains("maxValue=\"300.0\"").contains("isNumeric=\"1\"");
    }

    @Test
    void shouldSaveTheItem_whenItsMeasurementIsNotDescribed() throws Exception {
        // A flowsheet copied from a template can name an item its measurement list leaves out.
        String stored = saveItem(null, "");

        assertThat(mockResponse.getContentAsString()).contains("\"success\":true");
        assertThat(stored).contains("display_name=\"FAKE weight\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing flowsheet", "no content", "unreadable", "other item"})
    void shouldReportTheFailure_whenTheItemCannotBeSaved(String fault) throws Exception {
        var flowsheet = new FlowSheetUserCreated();
        flowsheet.setXmlContent(switch (fault) {
            case "no content" -> null;
            case "unreadable" -> "<flowsheet";
            default -> "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"synthetic\"><header display_name=\"General\">"
                    + "<item measurement_type=\"BP\"/></header></flowsheet>";
        });
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn("missing flowsheet".equals(fault) ? null : flowsheet);

        postItem("");

        assertThat(mockResponse.getStatus()).isIn(400, 404);
        assertThat(mockResponse.getContentAsString()).contains("\"success\":false");
        verify(mockFlowSheetUserCreatedDao, never()).merge(any());
    }

    /** Saves the weight item of a stored flowsheet; {@code rule} null leaves its measurement out. */
    private String saveItem(String rule, String validations) throws Exception {
        var flowsheet = new FlowSheetUserCreated();
        flowsheet.setXmlContent("<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"synthetic\">"
                + "<header display_name=\"General\"><item measurement_type=\"WT\" display_name=\"Weight\"/></header>"
                + (rule == null ? "" : "<measurement type=\"WT\" measuringInstrc=\"in kg\">" + rule + "</measurement>")
                + "</flowsheet>");
        when(mockFlowSheetUserCreatedDao.find(1)).thenReturn(flowsheet);
        postItem(validations);
        verify(mockFlowSheetUserCreatedDao).merge(flowsheet);
        return flowsheet.getXmlContent();
    }

    private void postItem(String validations) throws Exception {
        addRequestParameters(Map.of("method", "saveFlowsheetItem", "flowsheetId", "1", "measurementType", "WT",
                "displayName", "FAKE weight", "guideline", "", "graphable", "yes", "measuringInstruction", "in kg"));
        if (validations != null) {
            addRequestParameter("validations", validations);
        }
        assertThat(executeAction(newController(FlowsheetController.class))).isEqualTo(PageSupport.NONE);
    }

    private static Validations zeroToTen() {
        var validation = new Validations();
        validation.setName("Numeric Value: 0 to 10");
        validation.setMinValue(0.0);
        validation.setMaxValue(10.0);
        // The table holds no length limit for it; a new object starts with 0.
        validation.setMaxLength(null);
        validation.setNumeric(true);
        return validation;
    }

    private static void assertZeroToTen(String stored) throws Exception {
        var rule = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, new StringReader(stored))
                .getFlowsheet().getMeasurementArray(0).getValidationRule();
        assertThat(rule.getName()).isEqualTo("Numeric Value: 0 to 10");
        assertThat(rule.getMinValue()).isEqualTo("0.0");
        assertThat(rule.getMaxValue()).isEqualTo("10.0");
        assertThat(rule.getIsNumeric()).isEqualTo("1");
        assertThat(rule.getIsDate()).isEmpty();
        assertThat(rule.getRegularExp()).isEmpty();
        assertThat(rule.getMaxLength()).isEmpty();
        assertThat(rule.getMinLength()).isEmpty();
    }

    @Test
    void shouldEnableMissingExternalTemplate_whenTheAdminEnablesIt() throws Exception {
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class, dao);
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        var configuration = org.mockito.Mockito.spy(constructor.newInstance());
        org.mockito.Mockito.doNothing().when(configuration).reloadFlowsheets();
        configuration.enableFlowsheet("test-template");
        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.Flowsheet.class);
        verify(dao).persist(saved.capture());
        assertThat(saved.getValue().isEnabled()).isTrue();
        assertThat(saved.getValue().getName()).isEqualTo("test-template");
        verify(configuration).reloadFlowsheets();
    }
}
