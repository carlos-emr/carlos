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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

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
 * Unit tests for {@link EctConShowAllInstitutionsController}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("consultation")
@DisplayName("EctConShowAllInstitutionsController admin privilege and id validation")
class EctConShowAllInstitutionsControllerUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<CurrentRequest> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private EctConShowAllInstitutionsController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest("GET", "/encounter/ShowAllInstitutions");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenReturn(false);
        action = newController(EctConShowAllInstitutionsController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoStatic != null) loggedInInfoStatic.close();
        if (servletActionContext != null) servletActionContext.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldThrowSecurityException_whenOnlyConPrivilegePresent() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_con"), eq("r"), isNull())).thenReturn(true);
        action.setId("12");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.consult)");
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        action.setId("12");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.consult)");
    }

    @Test
    void shouldReturnSuccess_whenAdminConsultPrivilegeAndNumericIdProvided() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.consult"), eq("r"), isNull()))
                .thenReturn(true);
        action.setId("12");
        action.setName("General Hospital");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("id")).isEqualTo("12");
        assertThat(request.getAttribute("name")).isEqualTo("General Hospital");
        assertThat(action.getId()).isEqualTo("12");
        assertThat(action.getName()).isEqualTo("General Hospital");
    }

    @Test
    void shouldReturnSuccess_whenAdminPrivilegeAndNumericIdProvided() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        action.setId("5");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1\"><script>alert(1)</script>", "-1", "1234567890"})
    void shouldReturn400_whenIdIsNotValidNumericIdentifier(String badId) throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        action.setId(badId);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturn400_whenIdIsNull() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }
}
