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

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.mockito.Mockito.mock;

@DisplayName("ViewFormController Tests")
@Tag("unit")
@Tag("form")
class ViewFormControllerTest extends CarlosUnitTestBase {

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
    private ServletContext mockServletContext;
    @Mock
    private RequestDispatcher mockDispatcher;
    @Mock
    private RemovedForms removedForms;
    @Mock
    private RehabStudyFormService questionnaires;
    @Mock
    private ClinicalFormService clinicalForms;

    private ViewFormController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(RemovedForms.class, removedForms);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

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

        action = newController(ViewFormController.class,
                new FormViewVersionValidator(questionnaires, mock(Growth0To36FormService.class), clinicalForms));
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
        PageRequests.clear();
    }

    private void openedAt(String address) {
        when(mockRequest.getServletPath()).thenReturn(address);
    }

    /** The request of an include keeps the address of the page around it. */
    private void includedAs(String address) {
        openedAt("/WEB-INF/jsp/encounter/FAKE.jsp");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.INCLUDE);
        when(mockRequest.getAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH)).thenReturn(address);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"formbcarpg1namepopup", "formRourke2006intro",
            "formlatelifedisabilityvisualAid1", "formlatelifedisabilityvisualAid2",
            "formlatelifefunctionvisualAid1", "formlatelifefunctionvisualAid2"})
    void shouldRequireGeneralFormReadOnlyForPatientFreeViews_withoutPatientParameters(String view) throws Exception {
        openedAt("/form/" + view);
        String path = "/WEB-INF/jsp/form/" + view + ".jsp";
        when(mockServletContext.getResourceAsStream(path)).thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher(path)).thenReturn(mockDispatcher);
        when(mockRequest.getParameter("demographic_no")).thenReturn(null);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_form", "r", null)).thenReturn(true);
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        when(mockRequest.getParameter("demographicNo")).thenReturn("124");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_form", "r", "124");
    }

    @Test
    void shouldRefusePatientFormWithoutPatient() throws Exception {
        openedAt("/form/formannual");
        when(mockRequest.getParameter("demographic_no")).thenReturn(null);
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        verify(mockResponse).sendError(400);
    }

    @Test
    void shouldForwardResolvedView() throws Exception {
        openedAt("/form/formannual");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldIncludeResolvedViewWhenCalledFromInclude() throws Exception {
        includedAs("/form/formannual");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).include(mockRequest, mockResponse);
    }

    @Test
    void shouldReturn404WhenViewDoesNotExist() throws Exception {
        openedAt("/form/doesNotExist");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldExplainInsteadOf404_whenTheOriginalPageOfAKnownFormWasRemoved() throws Exception {
        openedAt("/form/formchf");
        when(removedForms.explainPage(mockRequest, mockResponse, "/form/formchf", true)).thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);

        verify(mockResponse, never()).sendError(anyInt());
    }

    @Test
    void shouldCheckTheAccess_beforeExplainingARemovedPage() throws Exception {
        openedAt("/form/formchf");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verifyNoInteractions(removedForms);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "FAKE"})
    void shouldReturn404WithoutAnExplanation_whenARemovedPageNamesNoPatient(String patient) throws Exception {
        openedAt("/form/formchf");
        when(mockRequest.getParameter("demographic_no")).thenReturn(patient);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);

        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldReturn404WhenActionNameIsOutsideAllowlist() throws Exception {
        openedAt("/form/eCARES/sections/info");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldHandTheRefusalToTheSecurityMapping_whenTheForwardedFormRefusesTheRecord() throws Exception {
        openedAt("/form/formannual");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        SecurityException refusal = new SecurityException("missing required sec object (_form)");
        // Jasper wraps an exception a page throws while rendering.
        doThrow(new ServletException(new RuntimeException(refusal))).when(mockDispatcher).forward(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(refusal);
        verify(mockResponse).resetBuffer();
    }

    @Test
    void shouldKeepTheOriginalFailure_whenTheRefusalArrivesAfterTheResponseWasCommitted() throws Exception {
        openedAt("/form/formannual");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockResponse.isCommitted()).thenReturn(true);
        ServletException failure = new ServletException(new SecurityException("missing required sec object (_form)"));
        doThrow(failure).when(mockDispatcher).forward(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(failure);
        verify(mockResponse, never()).resetBuffer();
    }

    @Test
    void shouldKeepOtherForwardFailures_unchanged() throws Exception {
        openedAt("/form/formannual");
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
        assertThat(ViewFormController.securityRefusal(first)).isNull();

        // Sixteen wrappers put the refusal one level past the bounded walk; fifteen leave it in reach.
        Throwable deep = new SecurityException("missing required sec object (_form)");
        for (int level = 0; level < 16; level++) {
            deep = new RuntimeException(deep);
        }
        assertThat(ViewFormController.securityRefusal(deep)).isNull();
        assertThat(ViewFormController.securityRefusal(deep.getCause())).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldKeepTheIncludeFailure_whenAnIncludedFormRefusesTheRecord() throws Exception {
        includedAs("/form/formannual");
        ServletException failure = new ServletException(new SecurityException("missing required sec object (_form)"));
        doThrow(failure).when(mockDispatcher).include(mockRequest, mockResponse);

        assertThatThrownBy(() -> action.execute()).isSameAs(failure);
    }

    @Test
    void shouldRefuseBeforeRendering_whenATypedFormPageNamesAnotherPatientsVersion() throws Exception {
        openedAt("/form/formSF36");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockRequest.getParameter("formId")).thenReturn("44");
        when(mockServletContext.getResourceAsStream("/WEB-INF/jsp/form/formSF36.jsp"))
                .thenReturn(new ByteArrayInputStream(new byte[0]));
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp")).thenReturn(mockDispatcher);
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
        openedAt("/form/formannual");
        when(mockRequest.getParameter("formId")).thenReturn(record);
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);

        verify(removedForms).explainUninstalled(mockRequest, mockResponse, "/form/formannual");
        if ("0".equals(record)) {
            verify(clinicalForms).requireReadable(mockLoggedInInfo, ClinicalForms.forView("formannual").orElseThrow(), 123, 0);
        } else {
            verifyNoInteractions(clinicalForms);
        }
        verifyNoInteractions(mockDispatcher);
    }

    @Test
    void shouldStillShowASavedRecordInItsOriginalPage_afterTheInstalledFormWasRemoved() throws Exception {
        openedAt("/form/formannual");
        when(mockRequest.getDispatcherType()).thenReturn(DispatcherType.REQUEST);
        when(mockRequest.getParameter("formId")).thenReturn("44");
        when(removedForms.explainUninstalled(mockRequest, mockResponse, "/form/formannual")).thenReturn(true);

        action.execute();

        verify(clinicalForms).requireReadable(mockLoggedInInfo, ClinicalForms.forView("formannual").orElseThrow(), 123, 44);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldThrowWhenFormReadPrivilegeDenied() {
        openedAt("/form/formannual");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123")))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_form");
    }
}
