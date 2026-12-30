/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.billing.web;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@DisplayName("Generic billing form mutation method boundaries")
class BillingFormMutationMethodUnitTest extends CarlosUnitTestBase {
    private static final String MANAGE_FORM = "/billing/CA/ON/ManageBillingform";

    private MockHttpServletRequest addForm() {
        var request = new MockHttpServletRequest("POST", "/billing/DbManageBillingformAdd");
        request.setParameter("typeid", "Z01");
        request.setParameter("type", "A&B #1");
        request.setParameter("group1", "One");
        request.setParameter("group2", "Two");
        request.setParameter("group3", "Three");
        request.setParameter("billtype", "no");
        return request;
    }

    private String submit(MockHttpServletRequest request) throws Exception {
        authorizeEndpoint("w", "_admin.billing");
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class); var login = mockStatic(LoggedInInfo.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            var loggedInInfo = mock(LoggedInInfo.class);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);
            assertThat(new DbManageBillingformAdd2Action().execute()).isEqualTo(ActionSupport.NONE);
        }
        return response.getRedirectedUrl();
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("typeid", ""),
                Arguments.of("typeid", "A&B"),
                Arguments.of("typeid", "ABCD"),
                Arguments.of("type", " "),
                Arguments.of("type", "x".repeat(151)),
                Arguments.of("group1", ""),
                Arguments.of("group2", " "),
                Arguments.of("group3", ""),
                Arguments.of("group1", "x".repeat(31)),
                Arguments.of("group2", "a\nb"),
                Arguments.of("group3", "x".repeat(31)),
                Arguments.of("billtype", ""),
                Arguments.of("billtype", "pat"),
                Arguments.of("billtype", "bogus"));
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void shouldRejectInvalidAddFields_beforeAnyWrite(String field, String value) throws Exception {
        var services = createAndRegisterMock(CtlBillingServiceDao.class);
        var diagnoses = createAndRegisterMock(CtlDiagCodeDao.class);
        var request = addForm();
        request.setParameter(field, value);

        assertThat(submit(request)).startsWith(MANAGE_FORM + "?errorMessage=").contains("&billingform=000");
        verifyNoInteractions(services, diagnoses);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no", "ODP", "WCB", "NOT", "IFH", "PAT", "OCF", "ODS", "CPP", "STD"})
    void shouldPersistThreeGroupsAndSeed_whenAddFieldsAreAtTheirLimits(String billType) throws Exception {
        var services = createAndRegisterMock(CtlBillingServiceDao.class);
        var diagnoses = createAndRegisterMock(CtlDiagCodeDao.class);
        var request = addForm();
        request.setParameter("type", "x".repeat(150));
        request.setParameter("group1", "y".repeat(30));
        request.setParameter("billtype", billType);

        assertThat(submit(request)).isEqualTo(MANAGE_FORM);
        verify(services, times(3)).persist(any(CtlBillingService.class));
        verify(diagnoses).persist(any(CtlDiagCode.class));
    }

    static Stream<Arguments> rejectedMethods() {
        return Stream.of(DbManageBillingformAdd2Action.class, DbManageBillingformDelete2Action.class,
                DbManageBillingformDx2Action.class, DbManageBillingformPremium2Action.class,
                DbManageBillingformPremiumDelete2Action.class, DbManageBillingformService2Action.class)
                .flatMap(action -> Stream.of("GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE",
                        "post", "PoSt", "POſT").map(method -> Arguments.of(action, method)));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("rejectedMethods")
    @DisplayName("should reject every non-POST billing form mutation before service or DAO access")
    void shouldRejectNonPost_beforeMutation(Class<? extends ActionSupport> type, String method) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var services = createAndRegisterMock(CtlBillingServiceDao.class);
        var diagnoses = createAndRegisterMock(CtlDiagCodeDao.class);
        var premiums = createAndRegisterMock(CtlBillingServicePremiumDao.class);
        var configuration = createAndRegisterMock(BillingFormConfigurationService.class);
        var request = new MockHttpServletRequest(method, "/billing/mutation");
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(type.getConstructor().newInstance().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(security, services, diagnoses, premiums, configuration);
        }
    }
}
