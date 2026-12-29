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
package io.github.carlos_emr.carlos.documentManager.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mockStatic;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewDocumentReadController Tests")
@Tag("unit")
@Tag("documentManager")
class ViewDocumentReadControllerTest extends CarlosUnitTestBase {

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

    private ViewDocumentReadController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(true);

        action = newController(ViewDocumentReadController.class);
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

    /** The gate has no address of its own: each page behind it declares the right. */
    @ParameterizedTest
    @ValueSource(classes = {ViewDocumentBrowserReadController.class, ViewDocumentReportReadController.class,
            ViewIncomingDocumentsController.class, ViewStoredDocumentReadController.class})
    void shouldThrowSecurityException_whenEdocReadPrivilegeMissing(Class<? extends PageSupport> page) throws Exception {
        PageSupport controller = page.getConstructor().newInstance();
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(controller, mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
    }

    @ParameterizedTest
    @ValueSource(classes = {ViewDocumentBrowserReadController.class, ViewDocumentReportReadController.class,
            ViewIncomingDocumentsController.class, ViewStoredDocumentReadController.class})
    void shouldThrowSecurityException_whenLoggedInInfoNull(Class<? extends PageSupport> page) throws Exception {
        PageSupport controller = page.getConstructor().newInstance();
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(controller, mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
    }

    @Test
    void shouldForwardToView_whenEdocReadPrivilegeGranted() throws Exception {
        // The base gate enforces only _edoc r; it never runs report-specific
        // validation, so even a bad function parameter forwards to the JSP.
        when(mockRequest.getParameter("function")).thenReturn("bad-module");

        String result = action.execute(mockRequest, mockResponse);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockResponse, never()).sendError(any(Integer.class), any(String.class));
    }
}
