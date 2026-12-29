/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.gate;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewLabForwardingRulesController Unit Tests")
@Tag("unit")
@Tag("admin")
@Tag("gate")
class ViewLabForwardingRulesControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ViewLabForwardingRulesController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("GET");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        action = newController(ViewLabForwardingRulesController.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.misc"})
    void shouldReturnSuccess_whenLabAndAdminWritePrivilegesAreGranted(String adminObject) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, adminObject, "w", null)).thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_lab", "w", null);
    }

    @Test
    void shouldRefuseAllProviderRules_whenOnlyLabWriteAndAdminReadAreGranted() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.misc", "r", null)).thenReturn(true);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin");
    }

    @Test
    @DisplayName("should reject when lab write privilege is missing")
    void shouldReject_whenLabWritePrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_lab");
    }

    @Test
    @DisplayName("should send 405 when route receives POST")
    void shouldSend405_whenRouteReceivesPost() throws Exception {
        request.setMethod("POST");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }
}
