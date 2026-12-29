/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link EctSetupDisplayHistoryController}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("EctSetupDisplayHistoryController measurement type validation")
class EctSetupDisplayHistoryControllerUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<CurrentRequest> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private MeasurementTypeDao measurementTypeDao;
    @Mock
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(MeasurementTypeDao.class, measurementTypeDao);
        request = new MockHttpServletRequest("GET", "/encounter/oscarMeasurements/SetupDisplayHistory");
        request.setParameter("demographicNo", "42");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_measurement"), eq("r"), eq("42")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(loggedInInfo), anyInt())).thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoStatic != null) loggedInInfoStatic.close();
        if (servletActionContext != null) servletActionContext.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldReturn400_whenTypeIsUnknownOrContainsPayload() throws Exception {
        request.setParameter("type", "\"><script>alert(1)</script>");
        when(measurementTypeDao.findByType("\"><script>alert(1)</script>")).thenReturn(Collections.emptyList());

        EctSetupDisplayHistoryController action = newController(EctSetupDisplayHistoryController.class);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute("type")).isNull();
    }

    @Test
    void shouldReturn400_whenTypeIsBlank() throws Exception {
        request.setParameter("type", "   ");

        EctSetupDisplayHistoryController action = newController(EctSetupDisplayHistoryController.class);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"-1", "bad", "2147483647"})
    void shouldReturn400_whenHistoryPageIsInvalidOrOverflows(String page) throws Exception {
        request.setParameter("type", "BP");
        when(measurementTypeDao.findByType("BP")).thenReturn(List.of(new MeasurementType()));
        request.setParameter("historyPage", page);
        assertThat(newController(EctSetupDisplayHistoryController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldProceed_whenTypeIsKnownMeasurementType() throws Exception {
        request.setParameter("type", "BP");
        MeasurementType bp = new MeasurementType();
        bp.setType("BP");
        when(measurementTypeDao.findByType("BP")).thenReturn(List.of(bp));

        try (MockedConstruction<EctMeasurementsDataBeanHandler> handler =
                mockConstruction(EctMeasurementsDataBeanHandler.class)) {
            EctSetupDisplayHistoryController action = newController(EctSetupDisplayHistoryController.class);

            assertThat(action.execute()).isEqualTo("continue");
            assertThat(request.getAttribute("type")).isEqualTo("BP");
            assertThat(action.getMeasurementsData()).isSameAs(handler.constructed().getFirst());
        }
    }

    @Test
    void shouldProceed_whenTypeIsOmitted() throws Exception {
        EctSetupDisplayHistoryController action = newController(EctSetupDisplayHistoryController.class);

        assertThat(action.execute()).isEqualTo("continue");
        assertThat(request.getAttribute("demographicNo")).isEqualTo(42);
        assertThat(request.getAttribute("type")).isNull();
    }

    @Test
    void shouldReturn400_whenDemographicNoIsInvalid() throws Exception {
        request.setParameter("demographicNo", "not-a-number");

        EctSetupDisplayHistoryController action = newController(EctSetupDisplayHistoryController.class);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldSupportExplicitConstructorInjection_whenCollaboratorsProvided() throws Exception {
        EctSetupDisplayHistoryController action = new EctSetupDisplayHistoryController(securityInfoManager, measurementTypeDao);

        assertThat(action.execute()).isEqualTo("continue");
        assertThat(request.getAttribute("demographicNo")).isEqualTo(42);
    }
}
