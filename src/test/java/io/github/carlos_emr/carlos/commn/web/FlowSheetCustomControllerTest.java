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
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.CascadeCheckResult;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Hashtable;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * HTTP method and privilege contract tests for flowsheet customization writes.
 *
 * @since 2026-05-05
 */
@DisplayName("FlowSheetCustomController - HTTP method and privilege contract tests")
@Tag("integration")
@Tag("clinical")
class FlowSheetCustomControllerTest extends CarlosWebTestBase {

    @Mock
    private FlowSheetCustomizationService mockFlowSheetCustomizationService;
    @Mock
    private FlowSheetCustomizationDao mockFlowSheetCustomizationDao;
    @Mock
    private FlowSheetUserCreatedDao mockFlowSheetUserCreatedDao;
    private MockedConstruction<EctMeasurementTypeBeanHandler> measurementTypes;

    @BeforeEach
    void setUpAction() {
        // The clinic's measurement type table: weight is the only type it defines.
        measurementTypes = mockConstruction(EctMeasurementTypeBeanHandler.class, (types, context) ->
                when(types.getMeasurementType("WT"))
                        .thenReturn(new EctMeasurementTypesBean(1, "WT", "Weight", "Weight", "in kg", "1")));
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(false);
        replaceSpringUtilsBean(FlowSheetCustomizationService.class, mockFlowSheetCustomizationService);
        replaceSpringUtilsBean(FlowSheetCustomizationDao.class, mockFlowSheetCustomizationDao);
        replaceSpringUtilsBean(FlowSheetUserCreatedDao.class, mockFlowSheetUserCreatedDao);
        mockRequest.setMethod("POST");
        mockSession.setAttribute("user", "999998");
        when(mockFlowSheetCustomizationService.checkCascadingBlocked(
                anyString(), anyString(), anyString(), nullable(String.class), anyString()))
                .thenReturn(CascadeCheckResult.allowed());
    }

    @AfterEach
    void closeMeasurementTypes() {
        measurementTypes.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "FAKE_REMOVED"})
    void shouldRefuseMeasurement_whenItsTypeDoesNotExist(String measurement) throws Exception {
        // "0" was the value of the "choose" entry in the editor's own list.
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameters(Map.of("method", "save", "flowsheet", "synthetic", "measurement", measurement,
                "display_name", "", "guideline", "", "graphable", "yes", "value_name", ""));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("synthetic"), any(), any())).thenReturn(new MeasurementFlowSheet());
        when(config.getItemFromObject(any())).thenCallRealMethod();

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.ERROR);
        }

        assertThat(mockRequest.getAttribute("errorMessage"))
                .isEqualTo("Choose a measurement from the list to add it to the flowsheet.");
        verify(mockFlowSheetCustomizationDao, never()).persist(any());
    }

    @Test
    void shouldAddMeasurement_toFlowsheetKnownOnlyToThePatientsChart() throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), any()))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        addRequestParameters(Map.of("method", "save", "flowsheet", "fpat", "measurement", "WT", "count", "1",
                "display_name", "Weight", "guideline", "", "graphable", "yes", "value_name", "", "demographic", "42"));
        var sheet = new MeasurementFlowSheet();
        for (String type : new String[]{"BP", "HR"}) {
            sheet.addListItem(new FlowSheetItem(new Hashtable<>(Map.of("measurement_type", type, "display_name", type))));
        }
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet("fpat", "999998", 42)).thenReturn(sheet);
        when(config.getItemFromObject(any())).thenCallRealMethod();

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.SUCCESS);
        }

        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(mockFlowSheetCustomizationDao).persist(saved.capture());
        assertThat(saved.getValue().getMeasurement()).as("the row it goes after").isEqualTo("HR");
        assertThat(saved.getValue().getDemographicNo()).isEqualTo("42");
    }

    @Test
    void shouldCheckTheStoredChartBeforeArchivingAPatientCustomization() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        addRequestParameters(Map.of("method", "archiveMod", "flowsheet", "synthetic", "id", "7",
                "scope", "patient", "demographic", "42"));
        var row = new FlowSheetCustomization();
        row.setFlowsheet("synthetic");
        row.setProviderNo("999998");
        row.setDemographicNo("42");
        when(mockFlowSheetCustomizationDao.getFlowSheetCustomization(7)).thenReturn(row);
        when(mockFlowSheetCustomizationService.checkCanArchive(row, "patient", "999998", "42"))
                .thenReturn(CascadeCheckResult.allowed());
        when(mockFlowSheetCustomizationService.getScopeLevelName(row)).thenReturn("patient");
        var action = newController(FlowSheetCustomController.class);
        org.junit.jupiter.api.Assertions.assertThrows(SecurityException.class, () -> action.archiveMod(mockRequest));
        verify(mockFlowSheetCustomizationDao, never()).merge(any());
        org.junit.jupiter.api.Assertions.assertThrows(SecurityException.class, () -> action.revertUpdate(mockRequest));
        verify(mockFlowSheetCustomizationDao, never()).getPatientLevelCustomizations("synthetic", "42");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).thenReturn(true);
        assertThat(action.archiveMod(mockRequest)).isEqualTo(PageSupport.SUCCESS);
        verify(mockFlowSheetCustomizationDao).merge(row);
    }

    @ParameterizedTest
    @CsvSource({"save,monthrange,invalid range", "update,target,invalid range", "update,target,''", "update,recommendation,''"})
    void shouldRefuseInvalidRule_beforeStoringCustomization(String method, String rule, String value) throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        String measurementParam = "save".equals(method) ? "measurement" : "measurement_type";
        addRequestParameters(Map.of("method", method, "flowsheet", "synthetic", measurementParam, "WT",
                "display_name", "Weight", "guideline", "", "graphable", "yes", "value_name", "Weight"));
        switch (rule) {
            case "monthrange" -> addRequestParameters(Map.of("monthrange1", value, "strength1", "warning", "text1", "Review weight"));
            case "target" -> addRequestParameters(Map.of("updater", "1", "col1", "HIGH", "targettype1c1", "getDataAsDouble",
                    "targetvalue1c1", value));
            case "recommendation" -> addRequestParameters(Map.of("updater", "1", "strength1", "warning", "text1", "Review weight",
                    "type1c1", "monthrange", "param1c1", "WT", "value1c1", value));
            default -> throw new AssertionError(rule);
        }

        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("synthetic"), any(), any())).thenReturn(new MeasurementFlowSheet());
        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.ERROR);
        }

        assertThat(mockRequest.getAttribute("errorMessage")).isEqualTo("Invalid rule definition.");
        verify(mockFlowSheetCustomizationDao, never()).persist(any());
    }

    @Test
    void shouldKeepValueFreeConditions_whenOtherEditorRowsAreBlank() throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameters(Map.of("method", "update", "updater", "1", "flowsheet", "synthetic",
                "measurement_type", "WT", "display_name", "Weight", "guideline", "", "graphable", "yes",
                "value_name", "Weight"));
        addRequestParameters(Map.of("strength1", "warning", "text1", "Review weight",
                "type1c1", "monthrange", "param1c1", "", "value1c1", "",
                "type1c2", "monthrange", "param1c2", "WT", "value1c2", "3 - 6"));
        addRequestParameters(Map.of("type1c3", "lastValueAsInt", "type1c4", "isMale",
                "col1", "HIGH", "targettype1c1", "isMale", "targetvalue1c1", "",
                "col2", "LOW", "targettype2c1", "isFemale"));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("synthetic"), any(), any())).thenReturn(new MeasurementFlowSheet());
        when(config.getItemFromObject(any())).thenCallRealMethod();
        when(config.getItemFromString(anyString())).thenCallRealMethod();

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.SUCCESS);
        }

        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(mockFlowSheetCustomizationDao).persist(saved.capture());
        assertThat(saved.getValue().getAction()).isEqualTo(FlowSheetCustomization.UPDATE);
        var reloaded = config.getItemFromString(saved.getValue().getPayload());
        assertThat(reloaded.getRecommendations()).singleElement().satisfies(rule -> {
            assertThat(rule.getText()).isEqualTo("Review weight");
            assertThat(rule.getRecommendationCondition()).satisfiesExactly(
                    condition -> {
                        assertThat(condition.getType()).isEqualTo("monthrange");
                        assertThat(condition.getParam()).isEqualTo("WT");
                        assertThat(condition.getValue()).isEqualTo("3 - 6");
                    }, condition -> assertThat(condition.getType()).isEqualTo("isMale"));
        });
        assertThat(reloaded.getTargetColour()).flatExtracting(target -> target.getTargetConditions())
                .satisfiesExactlyInAnyOrder(condition -> {
                    assertThat(condition.getType()).isEqualTo("isMale");
                    assertThat(condition.getValue()).isNull();
                }, condition -> {
                    assertThat(condition.getType()).isEqualTo("isFemale");
                    assertThat(condition.getValue()).isNull();
                });
    }

    @Test
    void shouldPersistARecommendation_whenAddingAMeasurement() throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameters(Map.of("method", "save", "flowsheet", "synthetic", "measurement", "WT",
                "display_name", "Weight", "guideline", "", "graphable", "yes", "value_name", "Weight",
                "monthrange1", "3 - 6", "strength1", "warning", "text1", "Review weight"));
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("synthetic"), any(), any())).thenReturn(new MeasurementFlowSheet());
        when(config.getItemFromObject(any())).thenCallRealMethod();
        when(config.getItemFromString(anyString())).thenCallRealMethod();

        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.SUCCESS);
        }

        var saved = ArgumentCaptor.forClass(FlowSheetCustomization.class);
        verify(mockFlowSheetCustomizationDao).persist(saved.capture());
        assertThat(saved.getValue().getAction()).isEqualTo(FlowSheetCustomization.ADD);
        var reloaded = config.getItemFromString(saved.getValue().getPayload());
        assertThat(reloaded.getItemName()).isEqualTo("WT");
        assertThat(reloaded.getRecommendations()).singleElement()
                .satisfies(rule -> assertThat(rule.getText()).isEqualTo("Review weight"));
    }

    @Test
    @DisplayName("should deny when _flowsheet write privilege is missing")
    void shouldThrowException_whenFlowsheetWriteMissing() {
        assertThatThrownBy(() -> executeAction(newController(FlowSheetCustomController.class)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_flowsheet");
    }

    @Test
    @DisplayName("should return 405 on GET before dispatching mutator methods")
    void shouldReturn405_onGetBeforePrivilegeCheck() throws Exception {
        mockRequest.setMethod("GET");
        addRequestParameter("method", "save");
        TestableFlowSheetCustomController action = new TestableFlowSheetCustomController();
        clearInvocations(mockSecurityInfoManager);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        assertThat(mockResponse.isCommitted()).isTrue();
        assertThat(action.saveCalled).isFalse();
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("should return 405 on HEAD before dispatching mutator methods")
    void shouldReturn405_onHead() throws Exception {
        mockRequest.setMethod("HEAD");
        addRequestParameter("method", "save");
        TestableFlowSheetCustomController action = new TestableFlowSheetCustomController();
        clearInvocations(mockSecurityInfoManager);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        assertThat(mockResponse.isCommitted()).isTrue();
        assertThat(action.saveCalled).isFalse();
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("should dispatch save on POST when _flowsheet w is granted")
    void shouldDispatchSave_whenFlowsheetWriteGranted() throws Exception {
        allowPrivilege("_flowsheet", "w");
        addRequestParameter("method", "save");
        TestableFlowSheetCustomController action = new TestableFlowSheetCustomController();

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(action.saveCalled).isTrue();
    }

    @Test
    @DisplayName("should return ERROR on unknown POST method without mutator dispatch")
    void shouldReturnError_onUnknownPostMethod() throws Exception {
        allowPrivilege("_flowsheet", "w");
        addRequestParameter("method", "unknownMethod");
        TestableFlowSheetCustomController action = new TestableFlowSheetCustomController();

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.ERROR);
        assertThat(action.saveCalled).isFalse();
        assertThat(mockRequest.getAttribute("errorMessage")).isEqualTo("Unknown flowsheet customization method.");
    }

    @Test
    @DisplayName("should return ERROR when POST method is missing")
    void shouldReturnError_whenPostMethodMissing() throws Exception {
        allowPrivilege("_flowsheet", "w");
        TestableFlowSheetCustomController action = new TestableFlowSheetCustomController();

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.ERROR);
        assertThat(action.saveCalled).isFalse();
        assertThat(mockRequest.getAttribute("errorMessage")).isEqualTo("Unknown flowsheet customization method.");
    }

    @Test
    @DisplayName("should reject save when measurement parameter is missing")
    void shouldReturnError_whenSaveMeasurementMissing() throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameter("method", "save");
        addRequestParameter("flowsheet", "diabetes");
        addRequestParameter("demographic", "1");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1)).thenReturn(true);

        String result = executeAction(newController(FlowSheetCustomController.class));

        assertThat(result).isEqualTo(PageSupport.ERROR);
        assertThat(mockRequest.getAttribute("errorMessage"))
                .isEqualTo("Measurement is required to save a flowsheet customization.");
        verify(mockFlowSheetCustomizationDao, never()).persist(any(FlowSheetCustomization.class));
    }

    @Test
    @DisplayName("provider-level hide should render the provider editor without demographic zero")
    void shouldRenderProviderEditorWithoutDemographicZero_whenProviderHidesMeasurement() throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameter("method", "hide");
        addRequestParameter("flowsheet", "hyptension");
        addRequestParameter("measurement", "DRPW");

        var config = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("hyptension"), any(), any()))
                .thenReturn(mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet.class));
        try (var templates = org.mockito.Mockito.mockStatic(
                io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class)) {
            templates.when(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig::getInstance)
                    .thenReturn(config);
            String result = executeAction(newController(FlowSheetCustomController.class));
            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("flowsheet")).isEqualTo("hyptension");
            assertThat(mockRequest.getAttribute("demographic")).isNull();
            verify(mockFlowSheetCustomizationDao).persist(any(FlowSheetCustomization.class));
        }
    }

    @ParameterizedTest
    @CsvSource({"hide,0,", "hide,0,clinic", "hide,'',"})
    @DisplayName("clinic and provider scope should ask the general _demographic write question, not patient 0")
    void shouldCheckDemographicWriteWithoutPatient_whenScopeIsNotPatient(String method, String demographic,
            String scope) throws Exception {
        allowPrivilege("_flowsheet", "w");
        // Mirror the unified evaluator: the placeholder "0" is not a patient and is refused, while the
        // general (null) check is granted. Before the fix the action passed "0" and was refused.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("0")))
                .thenReturn(false);
        addRequestParameter("method", method);
        addRequestParameter("flowsheet", "hyptension");
        addRequestParameter("measurement", "DRPW");
        addRequestParameter("demographic", demographic);
        if (scope != null) {
            addRequestParameter("scope", scope);
        }

        MeasurementTemplateFlowSheetConfig config = mock(MeasurementTemplateFlowSheetConfig.class);
        MeasurementFlowSheet flowSheet = mock(MeasurementFlowSheet.class);
        when(config.getFlowSheet(eq("hyptension"), any(), any())).thenReturn(flowSheet);
        try (var templates = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            templates.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);

            assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.SUCCESS);
        }

        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull());
        verify(mockSecurityInfoManager, never())
                .hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("0"));
    }

    @Test
    @DisplayName("patient scope should be refused when _demographic write is denied for that patient")
    void shouldRefusePatientCustomization_whenDemographicWriteDeniedForPatient() {
        allowPrivilege("_flowsheet", "w");
        // General _demographic write is granted, but not for this patient: the patient-scoped
        // question must be the one asked, and its refusal must stop the save.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), eq("42")))
                .thenReturn(false);
        addRequestParameter("method", "hide");
        addRequestParameter("flowsheet", "hyptension");
        addRequestParameter("measurement", "DRPW");
        addRequestParameter("demographic", "42");
        FlowSheetCustomController action = newController(FlowSheetCustomController.class);

        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("(_demographic)");
        verify(mockFlowSheetCustomizationService, never()).validateScopePermission(any(LoggedInInfo.class), any());
        verify(mockFlowSheetCustomizationDao, never()).persist(any(FlowSheetCustomization.class));
    }

    @Test
    @DisplayName("only a real patient id should scope the _demographic write check")
    void shouldKeepOnlyRealPatientIds_forDemographicCheck() {
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull("42")).isEqualTo("42");
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull("0")).isNull();
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull(" ")).isNull();
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull(null)).isNull();
        // A malformed id is not mapped away: the evaluator must still see (and refuse) it.
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull("abc")).isEqualTo("abc");
        // A padded placeholder is treated as a patient scope by parseScopeContext, so it must not
        // be mapped to the general check either.
        assertThat(FlowSheetCustomController.patientDemographicNoOrNull(" 0 ")).isEqualTo(" 0 ");
    }

    @Test
    @DisplayName("should deny createNewFlowSheet when admin flowsheet write is missing")
    void shouldDenyCreateNewFlowSheet_whenAdminFlowsheetWriteMissing() {
        allowPrivilege("_flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("demographic", "0");

        assertThatThrownBy(() -> executeAction(newController(FlowSheetCustomController.class)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("(_admin.flowsheet)");
        verify(mockFlowSheetCustomizationService, never()).validateScopePermission(any(LoggedInInfo.class), anyString());
        verify(mockFlowSheetUserCreatedDao, never()).persist(any(FlowSheetUserCreated.class));
    }

    @ParameterizedTest
    @CsvSource({"restore,''", "restore,'   '", "revertUpdate,''", "revertUpdate,'   '"})
    void shouldModifyOnlyLoggedInProviderScope_whenPatientParameterIsBlank(String method, String demographic) throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        addRequestParameter("method", method);
        addRequestParameter("flowsheet", "tracker");
        addRequestParameter("measurement", "WT");
        addRequestParameter("demographic", demographic);
        FlowSheetCustomization own = new FlowSheetCustomization();
        own.setId(7);
        own.setProviderNo("999998");
        own.setMeasurement("WT");
        own.setAction("restore".equals(method) ? FlowSheetCustomization.DELETE : FlowSheetCustomization.UPDATE);
        when(mockFlowSheetCustomizationService.checkCanArchive(own, null, "999998", "0"))
                .thenReturn(CascadeCheckResult.allowed());
        when(mockFlowSheetCustomizationDao.getProviderLevelCustomizations("tracker", "999998"))
                .thenReturn(java.util.List.of(own));

        assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.SUCCESS);

        verify(mockFlowSheetCustomizationDao).getProviderLevelCustomizations("tracker", "999998");
        verify(mockFlowSheetCustomizationDao, never()).getPatientLevelCustomizations(anyString(), anyString());
        verify(mockFlowSheetCustomizationDao, never()).getClinicLevelCustomizations(anyString());
        assertThat(mockRequest.getAttribute("demographic")).isNull();
        if ("restore".equals(method)) {
            verify(mockFlowSheetCustomizationDao).remove(7);
        } else {
            verify(mockFlowSheetCustomizationDao).merge(own);
            assertThat(own.isArchived()).isTrue();
        }
    }

    /** An undo that cannot change every matching row reports it and changes none of them. */
    @ParameterizedTest
    @CsvSource({"restore", "revertUpdate"})
    void shouldReportErrorAndChangeNothing_whenAnyMatchingRowIsNotArchivable(String method) throws Exception {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        addRequestParameters(Map.of("method", method, "flowsheet", "tracker", "measurement", "WT"));
        String action = "restore".equals(method) ? FlowSheetCustomization.DELETE : FlowSheetCustomization.UPDATE;
        FlowSheetCustomization allowed = new FlowSheetCustomization();
        allowed.setId(7);
        allowed.setProviderNo("999998");
        allowed.setMeasurement("WT");
        allowed.setAction(action);
        FlowSheetCustomization refused = new FlowSheetCustomization();
        refused.setId(8);
        refused.setProviderNo("999998");
        refused.setMeasurement("WT");
        refused.setAction(action);
        when(mockFlowSheetCustomizationDao.getProviderLevelCustomizations("tracker", "999998"))
                .thenReturn(java.util.List.of(allowed, refused));
        when(mockFlowSheetCustomizationService.checkCanArchive(allowed, null, "999998", "0"))
                .thenReturn(CascadeCheckResult.allowed());
        when(mockFlowSheetCustomizationService.checkCanArchive(refused, null, "999998", "0"))
                .thenReturn(CascadeCheckResult.blocked(FlowSheetCustomizationService.ScopeLevel.CLINIC, refused));

        assertThat(executeAction(newController(FlowSheetCustomController.class))).isEqualTo(PageSupport.ERROR);

        assertThat(mockRequest.getAttribute("errorMessage")).isNotNull();
        verify(mockFlowSheetCustomizationDao, never()).remove(any(Object.class));
        verify(mockFlowSheetCustomizationDao, never()).merge(any());
        assertThat(allowed.isArchived()).isFalse();
    }

    @Test
    @DisplayName("should deny createNewFlowSheet when caller lacks _admin or _admin.flowsheet write privilege")
    void shouldThrowSecurityException_whenCreateNewFlowSheetLacksAdminPrivilege() {
        allowPrivilege("_flowsheet", "w");
        allowPrivilege("_demographic", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("demographic", "0");
        addRequestParameter("scope", "patient");
        addRequestParameter("displayName", "Non-Admin Flow");

        assertThatThrownBy(() -> executeAction(new TestableCreateNewFlowSheetAction()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.flowsheet)");

        verify(mockFlowSheetUserCreatedDao, never()).persist(any());
    }

    @Test
    @DisplayName("should deny createNewFlowSheet when session has no logged-in info")
    void shouldThrowSecurityException_whenCreateNewFlowSheetHasNullSession() {
        mockSession.clearAttributes();
        addRequestParameter("method", "createNewFlowSheet");

        assertThatThrownBy(() -> new TestableCreateNewFlowSheetAction().createNewFlowSheet(mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.flowsheet)");

        verify(mockFlowSheetUserCreatedDao, never()).persist(any());
    }

    @Test
    @DisplayName("should allow createNewFlowSheet when caller holds _admin.flowsheet write privilege without _flowsheet")
    void shouldPersistNewFlowSheet_whenAdminFlowsheetWriteGranted() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("displayName", "Clinic Diabetes Flow");
        addRequestParameter("dxcodeTriggers", "250");
        addRequestParameter("warningColour", "yellow");
        addRequestParameter("recommendationColour", "green");

        TestableCreateNewFlowSheetAction action = new TestableCreateNewFlowSheetAction();
        String result = executeAction(action);

        assertThat(result).isEqualTo("newflowsheet");
        assertThat(mockRequest.getAttribute("createdFlowsheetName")).isEqualTo("Clinic Diabetes Flow");
        assertThat(action.registeredName).isEqualTo("clinic_diabetes_flow");
        verify(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    @DisplayName("should allow createNewFlowSheet when caller holds _admin write privilege without _flowsheet")
    void shouldPersistNewFlowSheet_whenAdminWriteGranted() throws Exception {
        allowPrivilege("_admin", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("displayName", "Admin Diabetes Flow");
        addRequestParameter("dxcodeTriggers", "250");
        addRequestParameter("warningColour", "yellow");
        addRequestParameter("recommendationColour", "green");

        TestableCreateNewFlowSheetAction action = new TestableCreateNewFlowSheetAction();
        String result = executeAction(action);

        assertThat(result).isEqualTo("newflowsheet");
        assertThat(mockRequest.getAttribute("createdFlowsheetName")).isEqualTo("Admin Diabetes Flow");
        assertThat(action.registeredName).isEqualTo("clinic_diabetes_flow");
        verify(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    @DisplayName("should not register flowsheet in runtime config when database persist fails")
    void shouldNotRegisterRuntimeFlowSheet_whenDatabasePersistFails() {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("displayName", "Failing Flow");
        addRequestParameter("dxcodeTriggers", "250");
        addRequestParameter("warningColour", "yellow");
        addRequestParameter("recommendationColour", "green");
        org.mockito.Mockito.doThrow(new RuntimeException("db failure"))
                .when(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));

        TestableCreateNewFlowSheetAction action = new TestableCreateNewFlowSheetAction();
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("db failure");

        assertThat(action.registeredName).isNull();
    }

    @Test
    @DisplayName("should reject createNewFlowSheet when dxcodeTriggers is missing or blank without writing DB or config")
    void shouldRejectCreateNewFlowSheet_whenDxCodeTriggersMissingOrBlank() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("displayName", "Missing Triggers Flow");
        addRequestParameter("warningColour", "yellow");
        addRequestParameter("recommendationColour", "green");

        TestableCreateNewFlowSheetAction missingAction = new TestableCreateNewFlowSheetAction();
        assertThat(executeAction(missingAction)).isEqualTo("newflowsheet");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockRequest.getAttribute("errorMessage")).isEqualTo(
                "Diagnosis code triggers are required to create a flowsheet.");
        assertThat(missingAction.registeredName).isNull();

        addRequestParameter("dxcodeTriggers", "   ");
        TestableCreateNewFlowSheetAction blankAction = new TestableCreateNewFlowSheetAction();
        assertThat(executeAction(blankAction)).isEqualTo("newflowsheet");
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(blankAction.registeredName).isNull();

        verify(mockFlowSheetUserCreatedDao, never()).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    void shouldRejectFlowsheetCreation_whenDisplayNameIsMissingOrBlank() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("dxcodeTriggers", "250");

        TestableCreateNewFlowSheetAction missing = new TestableCreateNewFlowSheetAction();
        assertThat(executeAction(missing)).isEqualTo("newflowsheet");
        assertThat(missing.registeredName).isNull();

        addRequestParameter("displayName", "   ");
        TestableCreateNewFlowSheetAction blank = new TestableCreateNewFlowSheetAction();
        assertThat(executeAction(blank)).isEqualTo("newflowsheet");
        assertThat(blank.registeredName).isNull();
        assertThat(mockRequest.getAttribute("errorMessage")).isEqualTo("A display name is required to create a flowsheet.");
        verify(mockFlowSheetUserCreatedDao, never()).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    @DisplayName("should skip existing generated flowsheet names and register after persist")
    void shouldAllocateUniqueFlowSheetName_whenExistingNameCollides() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        allowPrivilege("_flowsheet", "w");
        addRequestParameter("method", "createNewFlowSheet");
        addRequestParameter("displayName", "Collision Safe Flow");
        addRequestParameter("dxcodeTriggers", "icd9:250");
        addRequestParameter("warningColour", "yellow");
        addRequestParameter("recommendationColour", "green");

        var config = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
        var existingNames = new java.util.Hashtable<String, String>();
        existingNames.put("U1", "Existing 1");
        existingNames.put("U3", "Existing 3");
        when(config.getFlowsheetDisplayNames()).thenReturn(existingNames);
        org.mockito.Mockito.doAnswer(call -> {
            FlowSheetUserCreated saved = call.getArgument(0);
            org.springframework.test.util.ReflectionTestUtils.setField(saved, "id", 42);
            return null;
        }).when(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));

        try (var templates = org.mockito.Mockito.mockStatic(
                io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
             var constructed = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet.class)) {
            templates.when(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig::getInstance)
                    .thenReturn(config);

            String result = executeAction(newController(FlowSheetCustomController.class));

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("flowsheet")).isEqualTo("U4");
            verify(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));
            verify(config).addFlowsheet(any(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet.class),
                    eq(42));
            assertThat(constructed.constructed()).hasSize(1);
            verify(constructed.constructed().get(0)).setName("U4");
        }
    }

    @Test
    @DisplayName("should create one flowsheet and answer a repeat of the same form with the first one")
    void shouldCreateOneFlowSheet_whenTheSameRenderingIsSubmittedTwice() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        String token = FormSubmissionGuard.issue(mockSession, FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null);
        addRequestParameters(Map.of("method", "createNewFlowSheet", "displayName", "Clinic Diabetes Flow",
                "dxcodeTriggers", "250", "warningColour", "yellow", "recommendationColour", "green",
                FormSubmissionGuard.PARAMETER, token));

        assertThat(executeAction(new TestableCreateNewFlowSheetAction())).isEqualTo("newflowsheet");

        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowsheetDisplayNames()).thenReturn(new java.util.Hashtable<>(Map.of("clinic_diabetes_flow", "Clinic Diabetes Flow")));
        mockRequest.setParameter("displayName", "Repeat Must Not Be Shown");
        mockRequest.removeAttribute("createdFlowsheetName");
        TestableCreateNewFlowSheetAction repeat = new TestableCreateNewFlowSheetAction();
        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(repeat)).isEqualTo("newflowsheet");
        }

        assertThat(mockRequest.getAttribute("createdFlowsheetName")).isEqualTo("Clinic Diabetes Flow");
        assertThat(mockRequest.getAttribute("flowsheet")).isEqualTo("clinic_diabetes_flow");
        assertThat(repeat.registeredName).isNull();
        verify(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    @DisplayName("should refuse a repeated create when the flowsheet the first submission saved is no longer registered")
    void shouldRefuseRepeatedFlowsheetCreation_whenTheSavedFlowsheetIsNotRegistered() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        String token = FormSubmissionGuard.issue(mockSession, FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null);
        addRequestParameters(Map.of("method", "createNewFlowSheet", "displayName", "Clinic Diabetes Flow",
                "dxcodeTriggers", "250", FormSubmissionGuard.PARAMETER, token));
        assertThat(executeAction(new TestableCreateNewFlowSheetAction())).isEqualTo("newflowsheet");

        // The repeat cannot show the first save's page without its display name, and must not create another.
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowsheetDisplayNames()).thenReturn(new java.util.Hashtable<>());
        mockRequest.removeAttribute("createdFlowsheetName");
        TestableCreateNewFlowSheetAction repeat = new TestableCreateNewFlowSheetAction();
        try (var configLookup = mockStatic(MeasurementTemplateFlowSheetConfig.class)) {
            configLookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(executeAction(repeat)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        }

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(mockRequest.getAttribute("createdFlowsheetName")).isNull();
        assertThat(repeat.registeredName).isNull();
        verify(mockFlowSheetUserCreatedDao).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    @DisplayName("should refuse a create form token this session never issued without writing anything")
    void shouldRefuseFlowsheetCreation_whenTheTokenWasNotIssued() throws Exception {
        allowPrivilege("_admin.flowsheet", "w");
        addRequestParameters(Map.of("method", "createNewFlowSheet", "displayName", "Clinic Diabetes Flow",
                "dxcodeTriggers", "250", FormSubmissionGuard.PARAMETER, java.util.UUID.randomUUID().toString()));

        TestableCreateNewFlowSheetAction action = new TestableCreateNewFlowSheetAction();
        assertThat(executeAction(action)).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);

        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(action.registeredName).isNull();
        verify(mockFlowSheetUserCreatedDao, never()).persist(any(FlowSheetUserCreated.class));
    }

    private static final class TestableFlowSheetCustomController extends FlowSheetCustomController {
        TestableFlowSheetCustomController() {
            super(registered(FlowSheetCustomizationDao.class), registered(FlowSheetUserCreatedDao.class), registered(SecurityInfoManager.class), registered(FlowSheetCustomizationService.class), registered(PlatformTransactionManager.class));
        }

        private boolean saveCalled;

        @Override
        public String save(HttpServletRequest request, HttpServletResponse response) {
            saveCalled = true;
            return SUCCESS;
        }
    }

    private static final class TestableCreateNewFlowSheetAction extends FlowSheetCustomController {
        TestableCreateNewFlowSheetAction() {
            super(registered(FlowSheetCustomizationDao.class), registered(FlowSheetUserCreatedDao.class), registered(SecurityInfoManager.class), registered(FlowSheetCustomizationService.class), registered(PlatformTransactionManager.class));
        }

        private String registeredName;

        @Override
        protected String allocateNewFlowSheetName() {
            return "clinic_diabetes_flow";
        }

        @Override
        protected void registerFlowSheetInTemplateConfig(
                String name,
                String dxcodeTriggers,
                String displayName,
                String warningColour,
                String recommendationColour) {
            this.registeredName = name;
        }
    }
}
