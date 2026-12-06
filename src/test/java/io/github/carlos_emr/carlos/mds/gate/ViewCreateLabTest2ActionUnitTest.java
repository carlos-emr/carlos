/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewCreateLabTest2Action}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("gate")
@DisplayName("ViewCreateLabTest2Action privilege and id validation")
class ViewCreateLabTest2ActionUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ViewCreateLabTest2Action action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        request = new MockHttpServletRequest("GET", "/oscarMDS/ViewCreateLabTest");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        action = new ViewCreateLabTest2Action();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoStatic != null) loggedInInfoStatic.close();
        if (servletActionContext != null) servletActionContext.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldThrowSecurityException_whenLabWritePrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("w"), isNull())).thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
    }

    @Test
    void shouldReturnSuccess_whenIdIsValidInteger() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        request.setParameter("id", "3");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    void shouldReturnSuccess_whenIdIsOmitted() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("w"), isNull())).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1);alert(1);//", "-5", "1234567890"})
    void shouldReturn400_whenIdIsNotValidInteger(String invalidId) throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        request.setParameter("id", invalidId);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }
}
