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

import java.net.URI;
import java.util.Optional;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.FormViewVersionValidator;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.FormPageViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("FormForwardNamedController Tests")
@Tag("unit")
@Tag("form")
class FormForwardNamedControllerTest extends CarlosUnitTestBase {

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
    @Mock
    private RehabStudyFormService forms;
    @Mock
    private FormPageViewModelAssembler pages;

    private FormForwardNamedController action;

    @BeforeEach
    void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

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
        registerMock(FormPageViewModelAssembler.class, pages);

        action = newController(FormForwardNamedController.class,
                new FormViewVersionValidator(forms, mock(Growth0To36FormService.class), mock(ClinicalFormService.class)),
                pages);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    void shouldRefreshOpener_beforeRedisplayingSuccessfulSave() throws Exception {
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getContextPath()).thenReturn("/clinic");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSaved.jsp")).thenReturn(mockDispatcher);

        assertThat(action.formSaved(mockRequest, mockResponse)).isNull();

        verify(mockRequest).setAttribute("savedDemographicNo", "123");
        verify(mockRequest).setAttribute("savedFormUrl",
                "/clinic/form/forwardname?form_link=formannual.jsp&demographic_no=123&formId=456");
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @ParameterizedTest
    @CsvSource({"21,&appointmentNo=21", "0,''", "abc,''"})
    void shouldIncludeOnlyValidAppointmentNo_inSavedFormUrl(String appointmentNo, String expectedSuffix) throws Exception {
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getParameter("appointmentNo")).thenReturn(appointmentNo);
        when(mockRequest.getContextPath()).thenReturn("/clinic");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSaved.jsp")).thenReturn(mockDispatcher);

        assertThat(action.formSaved(mockRequest, mockResponse)).isNull();

        verify(mockRequest).setAttribute("savedDemographicNo", "123");
        verify(mockRequest).setAttribute("savedFormUrl",
                "/clinic/form/forwardname?form_link=formannual.jsp&demographic_no=123&formId=456" + expectedSuffix);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldRedisplayFormEvenWhenSavedParamPresent_onForwardName() throws Exception {
        when(mockRequest.getParameter("saved")).thenReturn("true");

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockRequest, never()).setAttribute(eq("savedFormUrl"), any());
    }

    /** A new and a saved record, a page that has a package in CARLOS and one that has none, and the answer to a save. */
    @ParameterizedTest
    @CsvSource({"formannual.jsp,0,false", "formannual.jsp,456,false", "formBCAR2020pg1.jsp,0,false",
            "formBCAR2020pg1.jsp,456,false", "formannual.jsp,456,true"})
    void shouldRefuseAChartThatIsClosedForThisClinician_beforeAnythingIsRead(
            String link, String record, boolean savedEndpoint) throws Exception {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(false);
        when(mockRequest.getParameter("form_link")).thenReturn(link);
        when(mockRequest.getParameter("formId")).thenReturn(record);
        assertThatThrownBy(() -> {
            if (savedEndpoint) {
                action.formSaved(mockRequest, mockResponse);
            } else {
                action.redisplay(mockRequest, mockResponse);
            }
        }).isInstanceOf(SecurityException.class);
        verify(mockRequest, never()).getRequestDispatcher(any());
        verifyNoInteractions(removedForms);
    }

    @Test
    void shouldRefuseAForm_withoutTheRightToReadForms() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), eq("123"))).thenReturn(false);

        assertThatThrownBy(() -> action.redisplay(mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");

        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "007", "+7", "7 ", "2147483648", "x"})
    void shouldRejectAnAmbiguousPatientNumber_beforeAnythingIsRead(String patient) throws Exception {
        when(mockRequest.getParameter("demographic_no")).thenReturn(patient);

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @Test
    void shouldRejectInvalidSavedRecord_beforeRefreshRedirect() throws Exception {
        when(mockRequest.getParameter("formId")).thenReturn("1&saved=true");

        assertThat(action.formSaved(mockRequest, mockResponse)).isNull();

        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockDispatcher, never()).forward(any(), any());
    }

    @Test
    void shouldForwardResolvedInternalFormView_throughTheCsrfInjectionDispatcher() throws Exception {
        String result = action.redisplay(mockRequest, mockResponse);

        assertThat(result).isNull();
        verify(mockResponse).setContentType("text/html;charset=UTF-8");
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockDispatcher, never()).include(any(), any());
    }

    @Test
    void shouldForwardToDispatchedViewAndBindPageModel_whenAssemblerResolvesTargetView() throws Exception {
        Object fakeModel = new Object();
        when(pages.resolve(any(), any()))
                .thenReturn(Optional.of(FormPageResolution.ofView("form/formannualfemale", fakeModel)));
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formannualfemale.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        verify(mockRequest).setAttribute("page", fakeModel);
        verify(mockRequest, never()).getRequestDispatcher("/WEB-INF/jsp/form/formannual.jsp?demographic_no=123");
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldExplainARemovedPage_insteadOfForwardingToIt() throws Exception {
        when(servletContext.getResource("/WEB-INF/jsp/form/formannual.jsp")).thenReturn(null);
        when(removedForms.explainPage(mockRequest, mockResponse, "/form/formannual", true)).thenReturn(true);

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        verify(mockDispatcher, never()).forward(any(), any());
        verify(mockResponse, never()).sendError(anyInt());
    }

    @Test
    void shouldAnswerNotFound_forAPageThatNeverExisted() throws Exception {
        when(mockRequest.getParameter("form_link")).thenReturn("FAKEpage.jsp");

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        verify(removedForms).explainPage(mockRequest, mockResponse, "/form/FAKEpage", false);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldCheckTheSavedVersion_beforeForwardingToATypedForm() throws Exception {
        when(mockRequest.getParameter("form_link")).thenReturn("formSF36.jsp");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);

        assertThat(action.redisplay(mockRequest, mockResponse)).isNull();

        var order = inOrder(forms, mockDispatcher);
        order.verify(forms).requireReadable(mockLoggedInInfo, RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 456);
        order.verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldRefuseBeforeRendering_whenTheSavedVersionIsNotReadable() {
        when(mockRequest.getParameter("form_link")).thenReturn("formSF36");
        when(mockRequest.getParameter("formId")).thenReturn("456");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/form/formSF36.jsp?demographic_no=123"))
                .thenReturn(mockDispatcher);
        doThrow(new SecurityException("missing required sec object (_form)")).when(forms)
                .requireReadable(mockLoggedInInfo, RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 456);

        assertThatThrownBy(() -> action.redisplay(mockRequest, mockResponse)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        verify(mockRequest, never()).getRequestDispatcher(any());
    }

    @Test
    void shouldReturn400ForInvalidFormLink() throws Exception {
        when(mockRequest.getParameter("form_link")).thenReturn("../formannual.jsp");

        String result = action.redisplay(mockRequest, mockResponse);

        assertThat(result).isNull();
        verify(mockResponse).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form link");
    }

    @ParameterizedTest
    @ValueSource(strings = {"redisplay", "formSaved"})
    void shouldThrowWhenEchartReadPrivilegeDenied(String handler) {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eChart"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(action, handler, mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eChart");
    }
}
