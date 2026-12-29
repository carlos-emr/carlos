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
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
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

@DisplayName("ViewEFormPageController Tests")
@Tag("unit")
@Tag("eform")
class ViewEFormPageControllerTest extends CarlosUnitTestBase {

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

    private ViewEFormPageController action;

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
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/efmformmanager.jsp"))
                .thenReturn(mockDispatcher);

        action = newController(ViewEFormPageController.class);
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

    @Test
    void shouldForwardResolvedView() throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanager");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
        verify(mockSecurityInfoManager)
                .hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"fieldnotereport", "fieldnotereportdetail", "fieldnoteselect"})
    void shouldRejectFieldNotes_withoutAdministrativePrivilege(String page) {
        when(mockRequest.getServletPath()).thenReturn("/eform/fieldNoteReport/" + page);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(true);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.fieldnote)");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"GET,selected_eform", "HEAD,selected_eform",
            "GET,unselect_eform", "HEAD,unselect_eform"})
    void shouldRejectFieldNoteMutation_fromReadMethods(String method, String parameter) throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/fieldNoteReport/fieldnoteselect");
        when(mockRequest.getMethod()).thenReturn(method);
        when(mockRequest.getParameter(parameter)).thenReturn("1");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        verify(mockResponse).setHeader("Allow", "POST");
        verify(mockResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        org.mockito.Mockito.verifyNoInteractions(mockDispatcher);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldExposeSelectionControl_onlyForFieldNoteWriters(boolean writable) throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/fieldNoteReport/fieldnotereport");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fieldnote"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fieldnote"), eq("w"), isNull()))
                .thenReturn(writable);
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/fieldNoteReport/fieldnotereport.jsp"))
                .thenReturn(mockDispatcher);
        action.execute();
        verify(mockRequest).setAttribute("canManageFieldNotes", writable);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldAllowFieldNoteSelection_withPostAndWritePrivilege() throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/fieldNoteReport/fieldnoteselect");
        when(mockRequest.getMethod()).thenReturn("POST");
        when(mockRequest.getParameter("selected_eform")).thenReturn("1");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fieldnote"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/fieldNoteReport/fieldnoteselect.jsp"))
                .thenReturn(mockDispatcher);
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldReturn404WhenRouteIsUnknown() throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/doesNotExist");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockResponse).sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldReturn405ForDisallowedMethod() throws Exception {
        when(mockRequest.getMethod()).thenReturn("POST");
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanager");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockResponse).setHeader("Allow", "GET, HEAD");
        verify(mockResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    void shouldAdvertisePostBridge_whenManagerEditPostIsRejected() throws Exception {
        when(mockRequest.getMethod()).thenReturn("POST");
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanageredit");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockResponse).setHeader("Allow", "GET, HEAD, POST");
        verify(mockResponse).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    void shouldForwardGeneratorBridge_whenManagerEditPostsGeneratedHtml() throws Exception {
        when(mockRequest.getMethod()).thenReturn("POST");
        when(mockRequest.getParameter("formHtmlG")).thenReturn("<html></html>");
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/efmformmanageredit.jsp"))
                .thenReturn(mockDispatcher);
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanageredit");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldRefuseLibraryPage_whenOnlyClinicalWriteHeld() {
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanager");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin.eform", "w", null))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", "w", null))
                .thenReturn(true);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.eform or _admin)");
        org.mockito.Mockito.verifyNoInteractions(mockDispatcher);
    }

    @Test
    void shouldForwardLibraryPage_whenOnlyBroadAdminWriteHeld() throws Exception {
        when(mockRequest.getServletPath()).thenReturn("/eform/efmformmanager");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin.eform", "w", null))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", "w", null))
                .thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldThrowWhenReadPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(false);
        when(mockRequest.getServletPath()).thenReturn("/eform/efmpatientformlist");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
    }

    @Test
    void shouldCheckAdminPrivilegeForAdminOnlyView() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockRequest.getRequestDispatcher("/WEB-INF/jsp/eform/eformGenerator.jsp"))
                .thenReturn(mockDispatcher);
        when(mockRequest.getServletPath()).thenReturn("/eform/eformGenerator");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(mockSecurityInfoManager)
                .hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull());
        verify(mockDispatcher).forward(mockRequest, mockResponse);
    }

    @Test
    void shouldThrowWhenAdminPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(false);
        when(mockRequest.getServletPath()).thenReturn("/eform/eformGenerator");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.eform or _admin)");
    }
}
