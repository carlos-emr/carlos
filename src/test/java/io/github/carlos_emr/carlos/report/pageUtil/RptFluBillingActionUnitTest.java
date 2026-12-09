/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The flu billing report gate ({@link RptFluBilling2Action}, route {@code oscarReport/FluBilling}): it only checks
 * {@code _report} read and hands the posted request id to its page as the {@code reqId} request attribute. No
 * test named it. The action reads the request while it is constructed, so the servlet context is mocked before
 * each {@code new}. All values are made up.
 */
@Tag("unit")
@Tag("report")
class RptFluBillingActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/oscarReport/FluBilling");
        request.setContextPath("/carlos");

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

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

    @Test
    void shouldRefuseTheFluBillingPage_withoutReportRead() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(false);
        RptFluBilling2Action action = new RptFluBilling2Action();
        action.setRequestId("FAKE-request-1");

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_report)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_report", "r", null);
        assertThat(request.getAttribute("reqId")).isNull();
    }

    @Test
    void shouldPublishTheRequestId_whenTheFluBillingPageIsAllowed() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)).thenReturn(true);
        RptFluBilling2Action action = new RptFluBilling2Action();
        action.setRequestId("FAKE-request-1");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("reqId")).isEqualTo("FAKE-request-1");
    }
}
