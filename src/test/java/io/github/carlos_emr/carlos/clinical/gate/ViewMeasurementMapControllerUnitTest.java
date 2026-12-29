/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.clinical.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ViewMeasurementMapController}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("gate")
@DisplayName("ViewMeasurementMapController admin gate")
class ViewMeasurementMapControllerUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<CurrentRequest> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ViewMeasurementMapController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest("GET", "/encounter/oscarMeasurements/ViewViewMeasurementMap");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenReturn(false);
        action = newController(ViewMeasurementMapController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoStatic != null) loggedInInfoStatic.close();
        if (servletActionContext != null) servletActionContext.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldReturnSuccess_whenAdminPrivilegeGranted() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull())).thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldReturnSuccess_whenAdminMeasurementsPrivilegeGranted() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.measurements"), eq("r"), isNull()))
                .thenReturn(true);
        request.setMethod("HEAD");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldThrowSecurityException_whenOnlyClinicalPrivilegePresent() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_eChart"), eq("r"), isNull())).thenReturn(true);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.measurements)");
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.measurements)");
    }

    @Test
    void shouldReturn405_whenMethodIsPostAndAuthorized() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        request.setMethod("POST");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }

    @Test
    void shouldThrowSecurityException_whenUnauthenticatedPostSubmitted() {
        request.setMethod("POST");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.measurements)");
    }

    @Test
    void shouldSupportExplicitConstructorInjection_whenSecurityManagerProvided() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.measurements"), eq("r"), isNull()))
                .thenReturn(true);
        ViewMeasurementMapController injected = new ViewMeasurementMapController(securityInfoManager);

        assertThat(injected.execute()).isEqualTo(PageSupport.SUCCESS);
    }
}
