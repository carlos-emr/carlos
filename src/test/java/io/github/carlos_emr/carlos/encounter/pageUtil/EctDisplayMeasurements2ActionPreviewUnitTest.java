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
    @DisplayName("should normalize lookup keys with MariaDB case-insensitive PAD SPACE semantics")
    void shouldNormalizeLookupKeys_forCaseAndTrailingSpaces() {
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey(null)).isNull();
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey("")).isEmpty();
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey("   ")).isEmpty();
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey("BP")).isEqualTo("bp");
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey("bp   ")).isEqualTo("bp");
        assertThat(EctDisplayMeasurements2Action.normalizeLookupKey("Diab3 ")).isEqualTo("diab3");
    }

    @Test
    @DisplayName("should index flowsheets case-insensitively while preserving first-row precedence")
    void shouldIndexFlowsheets_preservingFirstRowAndCaseInsensitiveKeys() {
        assertThat(EctDisplayMeasurements2Action.indexFlowsheets(null)).isEmpty();
        assertThat(EctDisplayMeasurements2Action.indexFlowsheets(java.util.List.of())).isEmpty();

        var first = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        first.setName("DIAB3 ");
        first.setEnabled(false);

        var duplicate = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        duplicate.setName("diab3");
        duplicate.setEnabled(true);

        var nameless = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        nameless.setName(null);

        java.util.List<io.github.carlos_emr.carlos.commn.model.Flowsheet> rows = new java.util.ArrayList<>();
        rows.add(null);
        rows.add(nameless);
        rows.add(first);
        rows.add(duplicate);

        var indexed = EctDisplayMeasurements2Action.indexFlowsheets(rows);
        assertThat(indexed).containsOnlyKeys("diab3");
        assertThat(indexed.get("diab3")).isSameAs(first);
    }

    @Test
    @DisplayName("should resolve case and trailing-space measurement collisions using chart recency")
    void shouldIndexLatestMeasurements_resolvingCaseAndTrailingSpaceCollisions() {
        assertThat(EctDisplayMeasurements2Action.indexLatestMeasurements(null)).isEmpty();
        assertThat(EctDisplayMeasurements2Action.indexLatestMeasurements(java.util.Map.of())).isEmpty();

        var older = new io.github.carlos_emr.carlos.commn.model.Measurement();
        older.setType("bp ");
        older.setDataField("130/85");
        older.setDateObserved(new java.util.Date(1_000L));

        var newer = new io.github.carlos_emr.carlos.commn.model.Measurement();
        newer.setType("BP");
        newer.setDataField("118/76");
        newer.setDateObserved(new java.util.Date(2_000L));

        var raw = new java.util.LinkedHashMap<String, io.github.carlos_emr.carlos.commn.model.Measurement>();
        raw.put(null, older);
        raw.put("WT", null);
        raw.put("bp ", older);
        raw.put("BP", newer);
        raw.put("Bp  ", older);

        var indexed = EctDisplayMeasurements2Action.indexLatestMeasurements(raw);
        assertThat(indexed).containsOnlyKeys("bp");
        assertThat(indexed.get("bp")).isSameAs(newer);
    }

    @Test
    @DisplayName("should match mixed-case and trailing-space measurement types and flowsheets in the encounter panel")
    void shouldDisplayMeasurementsAndFlowsheets_whenStoredCaseOrTrailingSpacesDiffer() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        var user = mock(io.github.carlos_emr.carlos.utility.LoggedInInfo.class);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.eq(user),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        org.mockito.Mockito.when(security.hasPrivilege(org.mockito.ArgumentMatchers.eq(user),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.eq("101"))).thenReturn(true);

        var disabledUniversal = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        disabledUniversal.setName("HYPERTENSION ");
        disabledUniversal.setEnabled(false);

        var enabledUniversal = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        enabledUniversal.setName("COPD ");
        enabledUniversal.setEnabled(true);

        var enabledDx = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        enabledDx.setName("DIAB ");
        enabledDx.setEnabled(true);

        var disabledDx = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        disabledDx.setName("DX_OFF ");
        disabledDx.setEnabled(false);

        var disabledProgram = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        disabledProgram.setName("PROG_OFF ");
        disabledProgram.setEnabled(false);

        var enabledProgram = new io.github.carlos_emr.carlos.commn.model.Flowsheet();
        enabledProgram.setName("PROG_ON ");
        enabledProgram.setEnabled(true);

        var flowsheetDao = mock(FlowsheetDao.class);
        org.mockito.Mockito.when(flowsheetDao.findAll())
                .thenReturn(java.util.List.of(disabledUniversal, enabledUniversal, enabledDx, disabledDx, disabledProgram, enabledProgram));

        var measurementDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var storedBp = new io.github.carlos_emr.carlos.commn.model.Measurement();
        storedBp.setType("bp ");
        storedBp.setDataField("122/78");
        storedBp.setCreateDate(new java.util.Date(5_000L));
        org.mockito.Mockito.when(measurementDao.findLatestByDemographicId(101))
                .thenReturn(java.util.Map.of("bp ", storedBp));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class, measurementDao);

        var groupStyleDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class);
        org.mockito.Mockito.when(groupStyleDao.findAll()).thenReturn(java.util.List.of());
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class, groupStyleDao);

        var admissionDao = mock(io.github.carlos_emr.carlos.commn.dao.AdmissionDao.class);
        org.mockito.Mockito.when(admissionDao.getCurrentAdmissions(101)).thenReturn(java.util.List.of());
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
        org.mockito.Mockito.when(flowsheetConfig.getFlowsheetsFromPrograms(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new java.util.ArrayList<>(java.util.List.of("prog_off", "prog_on")));
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("copd")).thenReturn("COPD");
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("diab")).thenReturn("Diabetes");
        org.mockito.Mockito.when(flowsheetConfig.getDisplayName("prog_on")).thenReturn("Program Flowsheet");

        var panel = new NavBarDisplayDAO();

        try (var servlet = mockStatic(ServletActionContext.class);
             var flowsheets = mockStatic(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
             var dx = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler.class,
                     (handler, ctx) -> org.mockito.Mockito.when(handler.getActiveCodeListWithCodingSystem())
                             .thenReturn(new java.util.Vector<>()));
             var handlerMock = org.mockito.Mockito.mockConstruction(
                     io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.class,
                     (handler, ctx) -> org.mockito.Mockito.when(handler.getMeasurementsDataVector())
                             .thenReturn(new java.util.Vector<>(java.util.List.of(bpType, missingType))))) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            flowsheets.when(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig::getInstance)
                    .thenReturn(flowsheetConfig);
            var action = org.mockito.Mockito.spy(new EctDisplayMeasurements2Action(security, flowsheetDao));
            org.mockito.Mockito.doReturn("Measurements").when(action).getText(org.mockito.ArgumentMatchers.anyString());
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        // Disabled universal/dx/program flowsheets are omitted via case+trailing-space match; enabled flowsheets and BP remain.
        java.util.List<String> titles = new java.util.ArrayList<>();
        for (int i = 0; i < panel.numItems(); i++) {
            titles.add(panel.getItem(i).getLinkTitle());
        }
        assertThat(titles).contains("COPD", "Diabetes", "Program Flowsheet")
                .doesNotContain("hypertension", "dx_off", "prog_off")
                .anyMatch(t -> t.startsWith("BP 122/78 "));
    }
}
