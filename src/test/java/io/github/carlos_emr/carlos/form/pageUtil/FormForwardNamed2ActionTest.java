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

import java.io.IOException;
import java.net.URI;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.structured.WalkFixture;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    @Mock
    private ServletContext servletContext;
    @Mock
    private RemovedForms removedForms;

    private FormForwardNamed2Action action;
    private final NativeFormLedger ledger = mock(NativeFormLedger.class);

    @BeforeEach
    void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(NativeFormLedger.class, ledger);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        when(mockRequest.getParameter("form_link")).thenReturn("formannual.jsp");
        when(mockRequest.getParameter("demographic_no")).thenReturn("123");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formannual.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);

        when(mockRequest.getServletContext()).thenReturn(servletContext);
        when(servletContext.getResource("/WEB-INF/jsp/form/formannual.jsp")).thenReturn(URI.create("file:/FAKE/formannual.jsp").toURL());
        when(servletContext.getResource("/WEB-INF/jsp/form/formSF36.jsp")).thenReturn(URI.create("file:/FAKE/formSF36.jsp").toURL());
        registerMock(RemovedForms.class, removedForms);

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

    /** A new and a saved record, a page that has a package in CARLOS and one that has none, and the answer to a save. */
    @ParameterizedTest
    @CsvSource({"formannual.jsp,0,", "formannual.jsp,456,", "formBCAR2020pg1.jsp,0,", "formBCAR2020pg1.jsp,456,", "formannual.jsp,456,true"})
    void shouldRefuseAChartThatIsClosedForThisClinician_beforeAnythingIsRead(String link, String record, String saved) throws Exception {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(false);
        when(mockRequest.getParameter("form_link")).thenReturn(link);
        when(mockRequest.getParameter("formId")).thenReturn(record);
        when(mockRequest.getParameter("saved")).thenReturn(saved);
        try (var opened = mockStatic(NativeFormController.class)) {
            assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
            opened.verifyNoInteractions();
        }
        verify(mockRequest, never()).getRequestDispatcher(any());
        verifyNoInteractions(ledger, removedForms);
    }

    /** An error of the server stays one when no form was removed. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldExplainARecordWhoseFormWasRemoved_insteadOfAnError(boolean removed) throws Exception {
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(removed);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.resolve("formannual", 123, 456)).thenThrow(new IOException("FAKE missing package"));

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }
        if (removed) verify(mockResponse, never()).sendError(anyInt());
        else verify(mockResponse).sendError(503);
        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @Test
    void shouldRefuseAForm_withoutTheRightToReadForms() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");

        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "007", "+7", "7 ", "2147483648", "x"})
    void shouldRejectAnAmbiguousPatientNumber_beforeAnythingIsRead(String patient) throws Exception {
        when(mockRequest.getParameter("demographic_no")).thenReturn(patient);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
        verify(mockRequest, never()).getRequestDispatcher(any());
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
    void shouldExplainARemovedPage_insteadOfForwardingToIt() throws Exception {
        when(servletContext.getResource("/WEB-INF/jsp/form/formannual.jsp")).thenReturn(null);
        when(removedForms.explainPage(mockRequest, mockResponse, "/form/formannual", true)).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockDispatcher, never()).forward(any(), any());
        verify(mockResponse, never()).sendError(anyInt());
    }

    @Test
    void shouldAnswerNotFound_forAPageThatNeverExisted() throws Exception {
        when(mockRequest.getParameter("form_link")).thenReturn("FAKEpage.jsp");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(removedForms).explainPage(mockRequest, mockResponse, "/form/FAKEpage", false);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void postSaveRedisplayUsesTheSameInstalledFormAndANewEditor() throws Exception {
        var forms = mock(RehabStudyFormService.class);
        registerMock(RehabStudyFormService.class, forms);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", "w", "123")).thenReturn(true);
        var definition = WalkFixture.definition();
        when(ledger.provenance(mockLoggedInInfo, definition.table(), 123, 456)).thenReturn(java.util.Optional.empty());
        var account = new io.github.carlos_emr.carlos.commn.model.Security();
        account.setSecurityNo(97);
        when(mockLoggedInInfo.getLoggedInSecurity()).thenReturn(account);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(mockRequest.getSession(false)).thenReturn(new org.springframework.mock.web.MockHttpSession());
        when(mockRequest.getParameter("form_link")).thenReturn("form2minwalk.jsp");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getRequestDispatcher(NativeFormController.VIEW)).thenReturn(mockDispatcher);
        when(forms.openStructured(mockLoggedInInfo, definition, 123, 456)).thenReturn(WalkFixture.display(123, 456));
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.resolve("form2minwalk", 123, 456)).thenReturn(java.util.Optional.of(definition));
            registry.when(() -> NativeFormRegistry.historical(definition, java.util.Optional.empty()))
                    .thenReturn(definition);
            registry.when(() -> NativeFormRegistry.initialView(mockLoggedInInfo, definition, 123, 456))
                    .thenReturn(definition);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }
        var page = org.mockito.ArgumentCaptor.forClass(NativeFormPage.class);
        var order = inOrder(forms, ledger, mockRequest, mockResponse, mockDispatcher);
        order.verify(forms).requireReadable(mockLoggedInInfo, RehabStudyForms.forView("form2minwalk").orElseThrow(), 123, 456);
        order.verify(ledger).provenance(mockLoggedInInfo, definition.table(), 123, 456);
        order.verify(forms).openStructured(mockLoggedInInfo, definition, 123, 456);
        order.verify(mockRequest).setAttribute(eq("structuredForm"), page.capture());
        assertThat(page.getValue().source()).isEqualTo(456);
        assertThat(page.getValue().editor()).isNotBlank();
        order.verify(mockResponse).addHeader("Content-Security-Policy", "script-src 'self'; script-src-attr 'none'");
        order.verify(mockResponse).setHeader("Cache-Control", "no-store");
        order.verify(mockDispatcher).forward(mockRequest, mockResponse);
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
