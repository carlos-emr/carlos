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
package io.github.carlos_emr.carlos.eform.gate;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewEFormShowDataController Tests")
@Tag("unit")
@Tag("eform")
class ViewEFormShowDataControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private LoggedInInfo mockLoggedInInfo;
    @Mock
    private HttpServletRequest mockRequest;
    @Mock
    private HttpServletResponse mockResponse;
    @Mock
    private RequestDispatcher mockDispatcher;

    private ViewEFormShowDataController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockRequest.getMethod()).thenReturn("GET");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/efmshowform_data.jsp"))
                .thenReturn(mockDispatcher);

        when(mockRequest.getParameter("demographic_no")).thenReturn("123");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", "r", "123")).thenReturn(true);
        var forms = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.EFormDataDao.class);
        var form = new io.github.carlos_emr.carlos.commn.model.EFormData();
        form.setDemographicId(123);
        when(forms.find(12)).thenReturn(form);
        when(mockRequest.getParameter("fdid")).thenReturn("12");
        action = newController(ViewEFormShowDataController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    void shouldForwardSavedFormRenderer() throws Exception {
        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockSecurityInfoManager)
                .hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull());
    }

    @Test
    void shouldThrowWhenReadPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
    }

    @Test
    void shouldRejectSavedForm_whenRequestedChartDiffers() {
        when(mockRequest.getParameter("demographic_no")).thenReturn("124");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(mockDispatcher);
    }

    @Test
    void shouldRejectForm_whenPatientIsRestricted() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(false);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verifyNoInteractions(mockDispatcher);
    }
}
