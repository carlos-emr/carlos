/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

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
    private MockedStatic<CurrentRequest> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        rbtGroupManager = createAndRegisterMock(RBTGroupManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/carlos/oscarReport/reportByTemplate/actions");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletContextMock.when(CurrentRequest::getResponse).thenReturn(response);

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
        List<PageSupport> actions = List.of(
                newController(RBTAddGroupController.class),
                newController(RBTAddToGroupController.class),
                newController(RBTRemoveFromGroupController.class),
                newController(RBTDeleteGroupController.class));

        for (PageSupport action : actions) {
            response.reset();
            assertThat(action.getClass().getMethod("execute").invoke(action)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(securityInfoManager, rbtGroupManager);
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksReportReadPrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(false);

        for (PageSupport action : List.of(
                newController(RBTAddGroupController.class),
                newController(RBTAddToGroupController.class),
                newController(RBTRemoveFromGroupController.class),
                newController(RBTDeleteGroupController.class))) {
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

        assertThat(newController(RBTAddGroupController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        verify(rbtGroupManager).addTemplateToGroup(loggedInInfo, "FAKE-RBT-GROUP", 0);

        assertThat(newController(RBTAddToGroupController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        verify(rbtGroupManager).addTemplateToGroup(loggedInInfo, "FAKE-RBT-GROUP", 15);

        assertThat(newController(RBTRemoveFromGroupController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        verify(rbtGroupManager).remTemplateFromGroup(loggedInInfo, "FAKE-RBT-GROUP", 15);

        assertThat(newController(RBTDeleteGroupController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        verify(rbtGroupManager).delTemplateGroup(loggedInInfo, "FAKE-RBT-GROUP");
    }
}
