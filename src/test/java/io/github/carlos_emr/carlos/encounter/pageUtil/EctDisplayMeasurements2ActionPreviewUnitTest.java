/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.CarlosProperties;
import org.apache.struts2.ServletActionContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The eChart Measurements box preview of a reading, including long free-text values such as
 * OCR'd ECG and echocardiogram reports.
 */
@DisplayName("EctDisplayMeasurements2Action preview")
@Tag("unit")
@Tag("encounter")
@Tag("measurement")
class EctDisplayMeasurements2ActionPreviewUnitTest extends CarlosUnitTestBase {

    private static final String ECG_REPORT = "FAKE sinus rhythm, rate 72 bpm.\nPR 160 ms, QRS 90 ms.\n"
            + "No acute ST changes. " + "Interpretation continues. ".repeat(15);

    @Test
    @DisplayName("should show a short value whole")
    void shouldShowShortValueWhole_forNumericReading() {
        assertThat(EctDisplayMeasurements2Action.preview("128/82")).isEqualTo("128/82");
        assertThat(EctDisplayMeasurements2Action.preview("Sinus rhythm")).isEqualTo("Sinus rhythm");
    }

    @Test
    @DisplayName("should cut a long text value to the preview length with an ellipsis")
    void shouldCutLongTextValue_toPreviewLength() {
        assertThat(EctDisplayMeasurements2Action.preview(ECG_REPORT)).isEqualTo("FAKE sinus...");
    }

    @Test
    @DisplayName("should flatten line breaks and repeated spaces into single spaces")
    void shouldFlattenLineBreaks_inMultiLineValue() {
        assertThat(EctDisplayMeasurements2Action.preview("  NSR\n\n  72  ")).isEqualTo("NSR 72");
    }

    @Test
    @DisplayName("should preview a missing value as empty")
    void shouldPreviewEmpty_forNullValue() {
        assertThat(EctDisplayMeasurements2Action.preview(null)).isEmpty();
    }

    @Test
    @DisplayName("should keep the type name when sized against the preview of a long value")
    void shouldKeepTypeName_whenValueIsLongText() {
        createAndRegisterMock(SecurityInfoManager.class);
        registerMock(FlowsheetDao.class, mock(FlowsheetDao.class));
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(new MockHttpServletRequest());
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            EctDisplayMeasurements2Action action = new EctDisplayMeasurements2Action();

            // Sized against the whole report, the name used to be replaced by ".".
            assertThat(action.padd("ECG Report", ECG_REPORT)).isEqualTo(".");
            assertThat(action.padd("ECG Report", EctDisplayMeasurements2Action.preview(ECG_REPORT)))
                    .isEqualTo("ECG Report");
        }
    }

    @Test
    void shouldPreserveLegacySettings_whenUsingDefaultBatchLookup() {
        var dao = mock(FlowsheetDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        var on = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        on.setEnabled(true);
        org.mockito.Mockito.when(dao.findByName("on")).thenReturn(on);
        org.mockito.Mockito.when(dao.findByName("off"))
                .thenReturn(new io.github.carlos_emr.carlos.commn.model.Flowsheet());
        assertThat(dao.findSettingIds(java.util.List.of("on", "off", "missing"))).containsOnlyKeys("on", "off");
        assertThat(dao.findDisabledNames(java.util.List.of("on", "off", "missing"))).containsExactly("off");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should use catalogue keys and honour disabled flowsheets with or without Health Tracker")
    void shouldUseCatalogueKeys_whenStoredCodesDiffer(boolean trackerEnabled) {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var privileges = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        var refusedRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        refusedRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_flowsheet.U9"));
        refusedRow.setPrivilege("o");
        org.mockito.Mockito.when(privileges.findByObjectNames(java.util.List.of("_flowsheet.U9")))
                .thenReturn(java.util.List.of(refusedRow));
        var user = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        org.mockito.Mockito.when(user.getLoggedInProviderNo()).thenReturn("999998");
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.eq(user),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.eq(user),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.eq("101"))).thenReturn(true);
        org.mockito.Mockito.when(security.hasPrivilege(user, "_flowsheet.U9", "r", "101")).thenReturn(false);

        var flowsheetDao = mock(FlowsheetDao.class);
        org.mockito.Mockito.when(flowsheetDao.findDisabledNames(java.util.List.of(
                "hypertension", "copd", "diab", "dx_off", "prog_off", "prog_on")))
                .thenReturn(java.util.Set.of("hypertension", "dx_off", "prog_off"));

        var measurementDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var storedBp = new io.github.carlos_emr.carlos.commn.model.Measurement();
        storedBp.setType("bp");
        storedBp.setDataField("122/78");
        storedBp.setCreateDate(new java.util.Date(5_000L));
        org.mockito.Mockito.when(measurementDao.findLatestByDemographicId(101))
                .thenReturn(java.util.Map.of("BP", storedBp));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class, measurementDao);

        var groupStyleDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class);
        org.mockito.Mockito.when(groupStyleDao.findAll()).thenReturn(java.util.List.of());
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class, groupStyleDao);

        var admissionDao = mock(io.github.carlos_emr.carlos.commn.dao.AdmissionDao.class);
        var admission = new io.github.carlos_emr.carlos.commn.model.Admission();
        admission.setProgramId(37);
        org.mockito.Mockito.when(admissionDao.getCurrentAdmissions(101)).thenReturn(java.util.List.of(admission));
        registerMock(io.github.carlos_emr.carlos.commn.dao.AdmissionDao.class, admissionDao);

        var request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        io.github.carlos_emr.carlos.utility.LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        var bean = mock(EctSessionBean.class);
        bean.demographicNo = "101";
        org.mockito.Mockito.when(bean.getDemographicNo()).thenReturn("101");

        var bpType = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean();
        bpType.setType("BP");
        bpType.setTypeDisplayName("BP");
        var missingType = new io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean();
        missingType.setType("WT");
        missingType.setTypeDisplayName("WT");

        var flowsheetConfig = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
        org.mockito.Mockito.when(flowsheetConfig.getUniveralFlowsheets())
                .thenReturn(new java.util.ArrayList<>(java.util.List.of("hypertension", "copd")));
        org.mockito.Mockito.when(flowsheetConfig.getFlowsheetsFromDxCodes(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new java.util.ArrayList<>(java.util.List.of("diab", "dx_off")));
        org.mockito.Mockito.when(flowsheetConfig.getFlowsheetsFromPrograms(java.util.List.of("37")))
                .thenReturn(new java.util.ArrayList<>(java.util.List.of("prog_off", "prog_on")));
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("copd")).thenReturn("COPD");
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("diab")).thenReturn("Diabetes");
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("prog_on")).thenReturn("Program Flowsheet");
        var ownSheet = scopedFlowsheet("U7", "Own Sheet", true);
        var untriggered = scopedFlowsheet("U8", "Not For This Diagnosis", false);
        var refused = scopedFlowsheet("U9", "Refused Sheet", true);
        org.mockito.Mockito.when(flowsheetConfig.getScopedFlowsheets("999998", 101,
                java.util.Set.of("copd", "diab", "prog_on")))
                .thenReturn(java.util.List.of(ownSheet, untriggered, refused));

        var panel = new NavBarDisplayDAO();
        var properties = org.mockito.Mockito.spy(CarlosProperties.getInstance());
        org.mockito.Mockito.doReturn(trackerEnabled).when(properties).getBooleanProperty("health_tracker", "true");

        try (var settings = mockStatic(CarlosProperties.class);
             var servlet = mockStatic(ServletActionContext.class);
             var flowsheets = mockStatic(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
             var dx = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler.class,
                     (handler, ctx) -> org.mockito.Mockito.when(handler.getActiveCodeListWithCodingSystem())
                             .thenReturn(new java.util.Vector<>()));
             var handlerMock = org.mockito.Mockito.mockConstruction(
                     io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.class,
                     (handler, ctx) -> org.mockito.Mockito.when(handler.getMeasurementsDataVector())
                             .thenReturn(new java.util.Vector<>(java.util.List.of(bpType, missingType))))) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            flowsheets.when(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig::getInstance)
                    .thenReturn(flowsheetConfig);
            var action = org.mockito.Mockito.spy(new EctDisplayMeasurements2Action(security, flowsheetDao));
            org.mockito.Mockito.doAnswer(call -> "encounter.LeftNavBar.Tracker".equals(call.getArgument(0))
                    ? "Health Tracker" : "Measurements").when(action).getText(org.mockito.ArgumentMatchers.anyString());
            assertThat(action.getInfo(bean, request, panel)).isTrue();
            org.mockito.Mockito.verify(security, org.mockito.Mockito.atLeastOnce())
                    .hasPrivilege(user, "_measurement", "r", "101");
            org.mockito.Mockito.verify(security, org.mockito.Mockito.never())
                    .hasPrivilege(user, "_measurement", "r", null);
            if (trackerEnabled) {
                assertThat(panel.getItem(0).getURL())
                        .contains("ViewHealthTracker?demographic_no=101&template=tracker&appointmentNo=0'");
                // Use the checked chart visit, including 0 when the navbar dropped a foreign visit.
                request.setParameter("appointmentNo", "999");
                for (String visit : java.util.List.of("0", "501", "502")) {
                    bean.appointmentNo = visit;
                    var chart = new NavBarDisplayDAO();
                    assertThat(action.getInfo(bean, request, chart)).isTrue();
                    assertThat(chart.getItem(0).getURL())
                            .contains("'viewTracker101_" + visit + "'",
                                    "ViewHealthTracker?demographic_no=101&template=tracker&appointmentNo=" + visit + "'");
                }
            }

            // The same clinician still has general access when switching to a restricted chart.
            bean.demographicNo = "102";
            org.mockito.Mockito.when(bean.getDemographicNo()).thenReturn("102");
            var restricted = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, restricted)).isTrue();
            org.mockito.Mockito.verify(security).hasPrivilege(user, "_measurement", "r", "102");
            assertThat(restricted.numItems()).isZero();
        }

        org.mockito.Mockito.verify(flowsheetDao, org.mockito.Mockito.never()).findAll();
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (int i = 0; i < panel.numItems(); i++) {
            titles.add(panel.getItem(i).getLinkTitle());
        }
        if (trackerEnabled) {
            assertThat(titles).startsWith("Health Tracker");
            titles.remove(0);
        }
        assertThat(titles).hasSize(5).startsWith("COPD", "Diabetes", "Program Flowsheet", "Own Sheet");
        assertThat(titles.get(4)).startsWith("BP 122/78 ");
    }

    private static io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet scopedFlowsheet(
            String name, String title, boolean triggered) {
        var sheet = mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet.class);
        org.mockito.Mockito.when(sheet.getName()).thenReturn(name);
        org.mockito.Mockito.when(sheet.getDisplayName()).thenReturn(title);
        org.mockito.Mockito.when(sheet.isTriggeredBy(org.mockito.ArgumentMatchers.any())).thenReturn(triggered);
        return sheet;
    }
}
