/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService;
import io.github.carlos_emr.carlos.commn.service.FlowSheetCustomizationService.CascadeCheckResult;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("clinical")
class FlowSheetCustomTemplateUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"absent", "0"})
    void shouldRejectUnknownTemplate_beforePersistingAnyCustomization(String count) throws Exception {
        save(count, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "0"})
    void shouldKeepSavingCustomizations_forAnExistingTemplate(String count) throws Exception {
        save(count, true);
    }

    @Test
    void shouldRejectMissingTemplate_beforePersistingAnyCustomization() throws Exception {
        save("absent", false, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "hide"})
    void shouldRejectUnknownTemplate_forOtherCustomizationWrites(String method) throws Exception {
        customize(method, "0", false, "Synthetic template");
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "hide"})
    void shouldRejectMissingTemplate_forOtherCustomizationWrites(String method) throws Exception {
        customize(method, "0", false, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "hide"})
    void shouldPreserveOtherCustomizationWrites_forExistingTemplates(String method) throws Exception {
        customize(method, "0", true, "Synthetic template");
    }

    private void save(String count, boolean exists) throws Exception {
        save(count, exists, "Synthetic template");
    }

    private void save(String count, boolean exists, String flowsheet) throws Exception {
        customize("save", count, exists, flowsheet);
    }

    private void customize(String method, String count, boolean exists, String flowsheet) throws Exception {
        var dao = createAndRegisterMock(FlowSheetCustomizationDao.class);
        createAndRegisterMock(FlowSheetUserCreatedDao.class);
        var customization = createAndRegisterMock(FlowSheetCustomizationService.class);
        when(customization.checkCascadingBlocked(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(CascadeCheckResult.allowed());
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("method", method);
        request.setParameter("measurement_type", "BP");
        if ("update".equals(method)) request.setParameter("updater", "true");
        if (flowsheet != null) request.setParameter("flowsheet", flowsheet);
        request.setParameter("measurement", "BP");
        request.setParameter("display_name", "Blood pressure");
        request.setParameter("guideline", "");
        request.setParameter("graphable", "yes");
        request.setParameter("value_name", "mmHg");
        if (!"absent".equals(count)) request.setParameter("count", count);
        var response = new MockHttpServletResponse();
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getFlowSheet(eq("Synthetic template"), any(), any())).thenReturn(exists ? mock(MeasurementFlowSheet.class) : null);
        when(config.getItemFromObject(any())).thenReturn(new XmlElement("measurement"));
        try (var servlet = mockStatic(CurrentRequest.class);
             var templates = mockStatic(MeasurementTemplateFlowSheetConfig.class);
             var types = mockConstruction(EctMeasurementTypeBeanHandler.class, (known, context) ->
                     when(known.getMeasurementType("BP")).thenReturn(mock(EctMeasurementTypesBean.class)))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            templates.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            String result = newController(FlowSheetCustomController.class).execute();
            if (exists) {
                assertThat(result).isEqualTo(PageSupport.SUCCESS);
                assertThat(response.getStatus()).isEqualTo(200);
                verify(dao).persist(argThat((FlowSheetCustomization value) ->
                        "Synthetic template".equals(value.getFlowsheet()) && "999998".equals(value.getProviderNo())));
            } else {
                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(404);
                verifyNoInteractions(dao);
            }
        }
    }
}
