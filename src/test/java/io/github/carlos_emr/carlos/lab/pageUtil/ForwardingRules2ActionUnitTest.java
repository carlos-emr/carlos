/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Lab forwarding rules ({@code oscarMDS/ForwardingRules}, {@code admin/ForwardingRules}) pick their
 * write from the {@code operation} parameter, so neither the route name nor {@code method} tells
 * {@code HttpMethodGuardFilter} that a GET writes. The action must refuse a GET or HEAD carrying
 * {@code operation} itself, and still open the page for a GET without it (issue #3059, finding 107).
 */
@Tag("unit")
@Tag("lab")
@DisplayName("ForwardingRules2Action method guard")
class ForwardingRules2ActionUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final IncomingLabRulesDao dao = mock(IncomingLabRulesDao.class);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;

    @BeforeEach
    void setUpAction() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                .thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(IncomingLabRulesDao.class, dao);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request))
                .thenReturn(mock(LoggedInInfo.class));
        request.setParameter("providerNo", "999998");
    }

    @AfterEach
    void closeStatics() {
        if (sessions != null) {
            sessions.close();
        }
        if (servlet != null) {
            servlet.close();
        }
    }

    @ParameterizedTest(name = "{0} operation={1}")
    @CsvSource({"GET, update", "GET, clear", "GET, remove", "HEAD, update", "HEAD, clear",
            "HEAD, remove", "GET, ''"})
    @DisplayName("should answer 405 and touch no rule when a GET or HEAD names an operation")
    void shouldRefuseWithoutWriting_whenUnsafeMethodCarriesOperation(String httpMethod,
            String operation) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("operation", operation);
        request.setParameter("providerNums", "999997");
        request.setParameter("status", "F");
        request.setParameter("remProviderNum", "999997");

        String result = new ForwardingRules2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("should open the rules page when a GET carries no operation")
    void shouldOpenRulesPage_whenGetCarriesNoOperation() throws Exception {
        request.setMethod("GET");

        String result = new ForwardingRules2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verifyNoInteractions(dao);
    }

    @Test
    @DisplayName("should archive the provider's rules when Clear is posted")
    void shouldArchiveRules_whenClearIsPosted() throws Exception {
        IncomingLabRules rule = new IncomingLabRules();
        rule.setArchive("0");
        when(dao.findByProviderNo("999998")).thenReturn(List.of(rule));
        request.setMethod("POST");
        request.setParameter("operation", "clear");

        String result = new ForwardingRules2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(rule.getArchive()).isEqualTo("1");
        verify(dao).merge(rule);
    }
}
