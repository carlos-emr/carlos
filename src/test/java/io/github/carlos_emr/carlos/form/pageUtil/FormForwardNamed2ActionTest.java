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
package io.github.carlos_emr.carlos.form.pageUtil;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("FormForwardNamed2Action Tests")
@Tag("unit")
@Tag("form")
class FormForwardNamed2ActionTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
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

    private FormForwardNamed2Action action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockRequest.getParameter("form_link")).thenReturn("formannual.jsp");
        when(mockRequest.getParameter("demographic_no")).thenReturn("123");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formannual.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);

        action = new FormForwardNamed2Action();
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
    void shouldRefreshOpener_beforeRedisplayingSuccessfulSave() throws Exception {
        when(mockRequest.getParameter("saved")).thenReturn("true");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getContextPath()).thenReturn("/clinic");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSaved.jsp")).thenReturn(mockDispatcher);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockRequest).setAttribute("savedFormUrl",
                "/clinic/form/forwardname?form_link=formannual.jsp&demographic_no=123&formId=456");
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldRejectInvalidSavedRecord_beforeRefreshRedirect() throws Exception {
        when(mockRequest.getParameter("saved")).thenReturn("true");
        when(mockRequest.getParameter("formId")).thenReturn("1&saved=true");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockDispatcher, never()).forward(any(), any());
    }

    @Test
    void shouldForwardResolvedInternalFormView_throughTheCsrfInjectionDispatcher() throws Exception {
        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockResponse).setContentType("text/html;charset=UTF-8");
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockDispatcher, never()).include(any(), any());
    }

    @Test
    void shouldCheckTheSavedVersion_beforeForwardingToATypedForm() throws Exception {
        var forms = mock(RehabStudyFormService.class);
        registerMock(RehabStudyFormService.class, forms);
        when(mockRequest.getParameter("form_link")).thenReturn("formSF36.jsp");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        var order = inOrder(forms, mockDispatcher);
        order.verify(forms).requireReadable(mockLoggedInInfo, RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 456);
        order.verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldRefuseBeforeRendering_whenTheSavedVersionIsNotReadable() {
        var forms = mock(RehabStudyFormService.class);
        registerMock(RehabStudyFormService.class, forms);
        when(mockRequest.getParameter("form_link")).thenReturn("formSF36");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);
        doThrow(new SecurityException("missing required sec object (_form)")).when(forms)
                .requireReadable(mockLoggedInInfo, RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 456);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @Test
    void shouldReturn400ForInvalidFormLink() throws Exception {
        when(mockRequest.getParameter("form_link")).thenReturn("../formannual.jsp");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form link");
    }

    @Test
    void shouldThrowWhenEchartReadPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eChart");
    }
}
