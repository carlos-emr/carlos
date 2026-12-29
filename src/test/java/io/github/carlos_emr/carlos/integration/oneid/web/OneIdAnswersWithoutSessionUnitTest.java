/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

import io.github.carlos_emr.carlos.app.CarlosCsrfGuardFilter;
import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.app.LegacyPageRedirectFilter;
import io.github.carlos_emr.carlos.app.LogoutBroadcastFilter;
import io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContextFilter;
import io.github.carlos_emr.carlos.commn.printing.PrivacyStatementAppendingFilter;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdGrantEnforcementFilter;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.filter.SessionCreationForbiddenRequestWrapper;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.CallbackOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.BackchannelLogoutOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.LogoutReturnState;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInUserFilter;
import io.github.carlos_emr.carlos.utility.UserActivityFilter;
import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The three ONE ID requests that are answered without a session although the browser may belong to somebody who is
 * signed in: the posted answer of the broker, its logout notice, and the page after a logout. Each goes through the
 * filters that web.xml puts behind {@link OneIdProtocolBoundaryFilter}, in that order, to its handler.
 * {@link SessionCreationForbiddenRequestWrapper} throws at whoever asks for a session, so an answer means that nobody did.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("security")
@Tag("oneid")
@DisplayName("ONE ID requests that are answered without a session")
class OneIdAnswersWithoutSessionUnitTest {

    private final OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);
    private final OneIdLogoutService logout = mock(OneIdLogoutService.class);
    private final OneIdProfileRuntimeLoader profiles = mock(OneIdProfileRuntimeLoader.class);

    // At the root: CSRFGuard reads the exempt addresses of its settings that way when no container has started it.
    private final MockServletContext application = new MockServletContext();
    private final PageDispatcherServlet servlet = new PageDispatcherServlet();
    private CsrfGuardFixture csrfGuard;
    private GenericWebApplicationContext pages;

    @BeforeEach
    void start() throws Exception {
        csrfGuard = CsrfGuardFixture.loadShippedConfiguration();
        Map<Class<?>, Supplier<?>> handlers = Map.of(
                OneIdCallbackController.class,
                () -> new OneIdCallbackController(OneIdActionScenario.ontario(), providerOf(flow)),
                OneIdBackchannelLogoutController.class,
                () -> new OneIdBackchannelLogoutController(OneIdActionScenario.ontario(), providerOf(logout)),
                OneIdLogoutReturnController.class,
                () -> new OneIdLogoutReturnController(OneIdActionScenario.ontario(), providerOf(logout), providerOf(profiles)));
        pages = PageServletFixture.createContext(application, (ApplicationContext) null, handlers);
        PageServletFixture.install(application, pages);
        servlet.init(new MockServletConfig(application, PageDispatcherServlet.NAME));
    }

    @AfterEach
    void stop() {
        servlet.destroy();
        if (pages != null) {
            pages.close();
        }
        if (csrfGuard != null) {
            csrfGuard.close();
        }
    }

    @ParameterizedTest(name = "signed in: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should send the browser on when the broker posts its answer")
    void shouldContinueSignIn_forThePostedAnswerOfTheBroker(boolean signedIn) throws Exception {
        when(flow.handleCallback(any(), any(), any()))
                .thenReturn(new CallbackOutcome(true, "/oneId/callbackContinue?ct=FAKE", null, null));

        MockHttpServletResponse response = answer(post("/oneId/callback", "code=FAKE&state=FAKE"), signedIn);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/oneId/callbackContinue?ct=FAKE");
    }

    @ParameterizedTest(name = "signed in: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should take the logout notice of the broker")
    void shouldTakeLogoutNotice_fromTheBroker(boolean signedIn) throws Exception {
        when(logout.handleBackchannelLogout(eq("FAKE"), any())).thenReturn(new BackchannelLogoutOutcome(200, null));

        MockHttpServletResponse response = answer(post("/oneId/backchannelLogout", "logout_token=FAKE"), signedIn);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"status\":\"ok\"}");
    }

    @ParameterizedTest(name = "signed in: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should show the page after a logout")
    void shouldShowPage_afterLogout(boolean signedIn) throws Exception {
        when(profiles.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(null, null)));
        when(logout.inspectLogoutReturn("FAKE")).thenReturn(new LogoutReturnState(true, "FAKE", "FAKE", true));
        MockHttpServletRequest request = request("GET", "/oneId/logoutReturn");
        request.setParameter("state", "FAKE");

        MockHttpServletResponse response = answer(request, signedIn);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/login/oneIdLogoutReturn.jsp");
    }

    private MockHttpServletResponse answer(MockHttpServletRequest request, boolean signedIn) throws Exception {
        MockHttpSession session = signedIn ? new MockHttpSession(application) : null;
        if (signedIn) {
            PageServletFixture.signIn(session);
            request.setSession(session);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();

        new MockFilterChain(servlet, filters()).doFilter(request, response);

        assertThat(response.getCookies()).as("a cookie here would replace the one of the session").isEmpty();
        assertThat(request.getSession(false)).as("the session of the browser, or none").isSameAs(session);
        return response;
    }

    /** The filters that these requests meet, in the order of web.xml. */
    private Filter[] filters() throws ServletException {
        List<Filter> filters = List.of(
                new OneIdProtocolBoundaryFilter(),
                new CarlosCsrfGuardFilter(),
                new LogoutBroadcastFilter(),
                new HttpMethodGuardFilter(),
                new LoginFilter(mock(AccountLivenessResolver.class)),
                new CdsImportMaintenanceFilter(mock(CdsImportMaintenanceService.class)),
                new OneIdGrantEnforcementFilter(providerOf(mock(OneIdGrantEnforcementService.class))),
                new UserActivityFilter(),
                new LegacyPageRedirectFilter(),
                new LoggedInUserFilter(),
                new ChartProgramContextFilter(),
                new PrivacyStatementAppendingFilter());
        for (Filter filter : filters) {
            filter.init(new MockFilterConfig(application));
        }
        return filters.toArray(Filter[]::new);
    }

    private MockHttpServletRequest post(String address, String form) {
        MockHttpServletRequest request = request("POST", address);
        request.setContentType("application/x-www-form-urlencoded");
        request.setContent(form.getBytes(StandardCharsets.US_ASCII));
        return request;
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = new MockHttpServletRequest(application, method, address);
        request.setServletPath(address);
        return request;
    }
}
