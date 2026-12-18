/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying GET/HEAD method rejection, Allow header emission,
 * privilege enforcement, and authorized POST paths across Report by Template
 * group actions.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("fast")
class RbtGroupActionsMethodGuardUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private RBTGroupManager rbtGroupManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        rbtGroupManager = createAndRegisterMock(RBTGroupManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/oscarReport/reportByTemplate/actions");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectNonPostRequests_withMethodNotAllowedBeforePrivilegeOrDao(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        List<ActionSupport> actions = List.of(
                new RBTAddGroup2Action(),
                new RBTAddToGroup2Action(),
                new RBTRemoveFromGroup2Action(),
                new RBTDeleteGroup2Action());

        for (ActionSupport action : actions) {
            response.reset();
            assertThat(action.getClass().getMethod("execute").invoke(action)).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(securityInfoManager, rbtGroupManager);
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksReportReadPrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(false);

        for (ActionSupport action : List.of(
                new RBTAddGroup2Action(),
                new RBTAddToGroup2Action(),
                new RBTRemoveFromGroup2Action(),
                new RBTDeleteGroup2Action())) {
            assertThatThrownBy(() -> action.getClass().getMethod("execute").invoke(action))
                    .hasCauseInstanceOf(SecurityException.class);
        }
        verifyNoInteractions(rbtGroupManager);
    }

    @Test
    void shouldMutateGroups_whenAuthorizedPostSubmitted() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(true);
        request.setParameter("groupName", "FAKE-RBT-GROUP");
        request.setParameter("tid", "15");

        assertThat(new RBTAddGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(rbtGroupManager).addTemplateToGroup(loggedInInfo, "FAKE-RBT-GROUP", 0);

        assertThat(new RBTAddToGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(rbtGroupManager).addTemplateToGroup(loggedInInfo, "FAKE-RBT-GROUP", 15);

        assertThat(new RBTRemoveFromGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(rbtGroupManager).remTemplateFromGroup(loggedInInfo, "FAKE-RBT-GROUP", 15);

        assertThat(new RBTDeleteGroup2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(rbtGroupManager).delTemplateGroup(loggedInInfo, "FAKE-RBT-GROUP");
    }
}
