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
package io.github.carlos_emr.carlos.form.gate;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.structured.WalkFixture;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("ViewForm2Action Tests")
@Tag("unit")
@Tag("form")
class ViewForm2ActionTest extends CarlosUnitTestBase {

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
    private ServletContext mockServletContext;
    @Mock
    private RequestDispatcher mockDispatcher;
    @Mock
    private RemovedForms removedForms;

    private ViewForm2Action action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        createAndRegisterMock(io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.class);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(RemovedForms.class, removedForms);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockRequest.getServletContext()).thenReturn(mockServletContext);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
        when(mockRequest.getParameter("demographic_no")).thenReturn("123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123")))
                .thenReturn(true);
        when(mockServletContext.getResourceAsStream("/WEB-INF/jsp/form/formannual.jsp"))
                .thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formannual.jsp"))
                .thenReturn(mockDispatcher);

        action = new ViewForm2Action();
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
        ActionContext.clear();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"formbcarpg1namepopup", "formRourke2006intro",
            "formlatelifedisabilityvisualAid1", "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1", "formlatelifefunctionvisualAid2"})
    void shouldRequireGeneralFormReadOnlyForPatientFreeViews_withoutPatientParameters(String view) throws Exception {
        ActionContext.of().withActionName("form/" + view).bind();
        String path = "/WEB-INF/jsp/form/" + view + ".jsp";
        when(mockServletContext.getResourceAsStream(path)).thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher(path)).thenReturn(mockDispatcher);
        when(mockRequest.getParameter("demographic_no")).thenReturn(null);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", "r", null)).thenReturn(true);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        when(mockRequest.getParameter("demographicNo")).thenReturn("124");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_form", "r", "124");
    }

    @Test
    void shouldRefusePatientFormWithoutPatient() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getParameter("demographic_no")).thenReturn(null);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(mockResponse).sendError(400);
    }

    @Test
    void shouldForwardResolvedView() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void installedNativeViewAddsItsScriptPolicyOnlyAfterThePatientAndVersionChecks() throws Exception {
        ActionContext.of().withActionName("form/form2minwalk").bind();
        var service = mock(RehabStudyFormService.class);
        registerMock(RehabStudyFormService.class, service);
        var definition = WalkFixture.definition();
        when(mockRequest.getParameter("formId")).thenReturn("0");
        when(mockRequest.getParameter("view")).thenReturn("1");
        when(mockServletContext.getResourceAsStream("/WEB-INF/jsp/form/form2minwalk.jsp"))
                .thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher(NativeFormController.VIEW)).thenReturn(mockDispatcher);
        var snapshot = WalkFixture.display(123, 0);
        when(service.openStructured(mockLoggedInInfo, definition, 123, 0)).thenReturn(snapshot);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.resolve("form2minwalk", 123, 0)).thenReturn(java.util.Optional.of(definition));
            registry.when(() -> NativeFormRegistry.initialView(mockLoggedInInfo, definition, 123, 0))
                    .thenReturn(definition);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }
        var order = org.mockito.Mockito.inOrder(service, mockRequest, mockResponse, mockDispatcher);
        order.verify(service).requireReadable(mockLoggedInInfo, RehabStudyForms.forView("form2minwalk").orElseThrow(), 123, 0);
        order.verify(service).openStructured(mockLoggedInInfo, definition, 123, 0);
        order.verify(mockRequest).setAttribute(eq("structuredForm"), any(NativeFormPage.class));
        order.verify(mockResponse).addHeader("Content-Security-Policy", "script-src 'self'; script-src-attr 'none'");
        order.verify(mockResponse).setHeader("Cache-Control", "no-store");
        order.verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockRequest, never()).getSession(false);
    }

    @Test
    void chartReaderNeverReceivesAnEditorOrAutosaveEvenWhenViewFlagIsNotSet() throws Exception {
        ActionContext.of().withActionName("form/form2minwalk").bind();
        var service = mock(RehabStudyFormService.class);
        registerMock(RehabStudyFormService.class, service);
        var definition = WalkFixture.definition();
        when(mockRequest.getParameter("formId")).thenReturn("0");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", "w", "123")).thenReturn(false);
        when(mockServletContext.getResourceAsStream("/WEB-INF/jsp/form/form2minwalk.jsp"))
                .thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher(NativeFormController.VIEW)).thenReturn(mockDispatcher);
        var snapshot = WalkFixture.display(123, 0);
        when(service.openStructured(mockLoggedInInfo, definition, 123, 0)).thenReturn(snapshot);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.resolve("form2minwalk", 123, 0)).thenReturn(java.util.Optional.of(definition));
            registry.when(() -> NativeFormRegistry.initialView(mockLoggedInInfo, definition, 123, 0))
                    .thenReturn(definition);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }
        var order = org.mockito.Mockito.inOrder(service, mockRequest, mockResponse, mockDispatcher);
        order.verify(service).requireReadable(mockLoggedInInfo, RehabStudyForms.forView("form2minwalk").orElseThrow(), 123, 0);
        order.verify(service).openStructured(mockLoggedInInfo, definition, 123, 0);
        order.verify(mockRequest).setAttribute(eq("structuredForm"), any(NativeFormPage.class));
        order.verify(mockResponse).addHeader("Content-Security-Policy", "script-src 'self'; script-src-attr 'none'");
        order.verify(mockResponse).setHeader("Cache-Control", "no-store");
        order.verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockRequest, never()).getSession(false);
    }

    @Test
    void shouldIncludeResolvedViewWhenCalledFromInclude() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.INCLUDE);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockDispatcher).include(mockRequest, mockResponse);
    }

    @Test
    void shouldReturn404WhenViewDoesNotExist() throws Exception {
        ActionContext.of().withActionName("form/doesNotExist").bind();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldExplainInsteadOf404_whenTheOriginalPageOfAKnownFormWasRemoved() throws Exception {
        ActionContext.of().withActionName("form/formchf").bind();
        when(removedForms.explainPage(mockRequest, mockResponse, "/form/formchf", true)).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockResponse, never()).sendError(anyInt());
    }

    @Test
    void shouldCheckTheAccess_beforeExplainingARemovedPage() throws Exception {
        ActionContext.of().withActionName("form/formchf").bind();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verifyNoInteractions(removedForms);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "FAKE"})
    void shouldReturn404WithoutAnExplanation_whenARemovedPageNamesNoPatient(String patient) throws Exception {
        ActionContext.of().withActionName("form/formchf").bind();
        when(mockRequest.getParameter("demographic_no")).thenReturn(patient);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldReturn404WhenActionNameIsOutsideAllowlist() throws Exception {
        ActionContext.of().withActionName("form/eCARES/sections/info").bind();

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldHandTheRefusalToTheSecurityMapping_whenTheForwardedFormRefusesTheRecord() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        SecurityException refusal = new SecurityException("missing required sec object (_form)");
        // Jasper wraps an exception a page throws while rendering.
        doThrow(new ServletException(new RuntimeException(refusal))).when(mockDispatcher).forward(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(refusal);
        verify(mockResponse).resetBuffer();
    }

    @Test
    void shouldKeepTheOriginalFailure_whenTheRefusalArrivesAfterTheResponseWasCommitted() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockResponse.isCommitted()).thenReturn(true);
        ServletException failure = new ServletException(new SecurityException("missing required sec object (_form)"));
        doThrow(failure).when(mockDispatcher).forward(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(failure);
        verify(mockResponse, never()).resetBuffer();
    }

    @Test
    void shouldKeepOtherForwardFailures_unchanged() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        ServletException failure = new ServletException(new IllegalStateException("render failure"));
        doThrow(failure).when(mockDispatcher).forward(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(failure);
        verify(mockResponse, never()).resetBuffer();
    }

    @Test
    void shouldStopLookingForARefusal_atACyclicOrTooDeepCauseChain() {
        IllegalStateException first = new IllegalStateException("render failure");
        IllegalStateException second = new IllegalStateException("render failure", first);
        first.initCause(second);
        assertThat(ViewForm2Action.securityRefusal(first)).isNull();

        // Sixteen wrappers put the refusal one level past the bounded walk; fifteen leave it in reach.
        Throwable deep = new SecurityException("missing required sec object (_form)");
        for (int level = 0; level < 16; level++) {
            deep = new RuntimeException(deep);
        }
        assertThat(ViewForm2Action.securityRefusal(deep)).isNull();
        assertThat(ViewForm2Action.securityRefusal(deep.getCause())).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldKeepTheIncludeFailure_whenAnIncludedFormRefusesTheRecord() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.INCLUDE);
        ServletException failure = new ServletException(new SecurityException("missing required sec object (_form)"));
        doThrow(failure).when(mockDispatcher).include(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(failure);
    }

    @Test
    void shouldRefuseBeforeRendering_whenATypedFormPageNamesAnotherPatientsVersion() throws Exception {
        ActionContext.of().withActionName("form/formSF36").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockRequest.getParameter("formId")).thenReturn("44");
        when(mockServletContext.getResourceAsStream("/WEB-INF/jsp/form/formSF36.jsp"))
                .thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp")).thenReturn(mockDispatcher);
        RehabStudyFormService questionnaires = createAndRegisterMock(RehabStudyFormService.class);
        SecurityException refusal = new SecurityException("missing required sec object (_form)");
        doThrow(refusal).when(questionnaires).requireReadable(mockLoggedInInfo,
                RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 44);

        assertThatThrownBy(() -> action.execute()).isSameAs(refusal);
        verify(mockDispatcher, never()).forward(any(), any());
    }

    /** The original writer would refuse the answers, so an empty page must not ask for them. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", " 0 "})
    void shouldNotOfferAnEmptyOriginalPage_afterItsInstalledFormWasRemoved(String record) throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getParameter("formId")).thenReturn(record);
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verifyNoInteractions(mockDispatcher);
    }

    @Test
    void shouldStillShowASavedRecordInItsOriginalPage_afterTheInstalledFormWasRemoved() throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockRequest.getParameter("formId")).thenReturn("44");
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(true);

        action.execute();

        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verifyNoInteractions(removedForms);
    }

    /** An error of the server stays one when no form was removed. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldExplainARecordWhoseFormWasRemoved_insteadOfAnError(boolean removed) throws Exception {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockRequest.getParameter("formId")).thenReturn("44");
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(removed);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.resolve("formannual", 123, 44)).thenThrow(new IOException("FAKE missing package"));

            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        }
        if (removed) verify(mockResponse, never()).sendError(anyInt());
        else verify(mockResponse).sendError(503);
        verifyNoInteractions(mockDispatcher);
    }

    @Test
    void shouldThrowWhenFormReadPrivilegeDenied() {
        ActionContext.of().withActionName("form/formannual").bind();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123")))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");
    }
}
