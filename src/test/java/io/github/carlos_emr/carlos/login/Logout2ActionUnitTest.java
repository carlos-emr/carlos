/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.login;

import jakarta.servlet.http.Cookie;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit coverage for logout cleanup that is security-sensitive but independent of Struts views.
 */
@Tag("unit")
@Tag("security")
@DisplayName("Logout2Action")
class Logout2ActionUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/logout");
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should invalidate pending MFA cache when logging out")
    void shouldInvalidatePendingMfaCache_whenLoggingOut() {
        MockHttpSession session = (MockHttpSession) request.getSession(true);
        String token = PendingMfaChallengeCache.getInstance().store(challenge());
        session.setAttribute(PendingMfaChallenges.AUTH_ATTR, Boolean.TRUE);
        session.setAttribute(PendingMfaChallenges.PROVIDER_NO_ATTR, "999998");
        session.setAttribute(PendingMfaChallenges.TOKEN_ATTR, token);

        try {
            String result = new Logout2Action().logout();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(session.isInvalid()).isTrue();
            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNull();
        } finally {
            PendingMfaChallengeCache.getInstance().invalidate(token);
        }
    }

    @Test
    @DisplayName("should expire each cookie at the context path where the session cookie lives and at the root")
    void shouldExpireCookies_atContextPathAndRoot() {
        request.setContextPath("/carlos");
        request.setSecure(true);
        Cookie session = new Cookie("JSESSIONID", "session-id");
        session.setDomain("example.test");
        request.setCookies(session, new Cookie("drawdata", "x"));

        new Logout2Action().logout();

        assertThat(response.getCookies())
                .extracting(Cookie::getName, Cookie::getPath, Cookie::getValue, Cookie::getMaxAge)
                .containsExactlyInAnyOrder(
                        tuple("JSESSIONID", "/carlos", "", 0),
                        tuple("JSESSIONID", "/", "", 0),
                        tuple("drawdata", "/carlos", "", 0),
                        tuple("drawdata", "/", "", 0));
        assertThat(response.getCookies())
                .filteredOn(cookie -> "JSESSIONID".equals(cookie.getName()))
                .extracting(Cookie::getDomain)
                .containsExactly("example.test", "example.test");
        assertThat(response.getCookies()).allSatisfy(cookie -> {
            assertThat(cookie.getSecure()).isTrue();
            assertThat(cookie.isHttpOnly()).isTrue();
            assertThat(cookie.getAttribute("SameSite")).isEqualTo("JSESSIONID".equals(cookie.getName()) ? "Lax" : "Strict");
        });
    }

    @Test
    @DisplayName("should expire each cookie once at the root when deployed as the root context")
    void shouldExpireCookiesOnce_whenDeployedAtRootContext() {
        request.setContextPath("");
        request.setCookies(new Cookie("JSESSIONID", "session-id"));

        new Logout2Action().logout();

        assertThat(response.getCookies())
                .extracting(Cookie::getName, Cookie::getPath, Cookie::getMaxAge, Cookie::getSecure,
                        Cookie::isHttpOnly, cookie -> cookie.getAttribute("SameSite"))
                .containsExactly(tuple("JSESSIONID", "/", 0, false, true, "Lax"));
    }

    @Test
    @DisplayName("should hand both ONE ID grants to the logout service, the step-up grant first, when the session holds two")
    void shouldEndBothOneIdGrants_whenSessionHoldsDirectAndStepUpGrant() {
        OneIdLogoutService logoutService = createAndRegisterMock(OneIdLogoutService.class);
        when(logoutService.handleFullCarlosLogout(any(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdLogoutService.FullLogoutOutcome(true, null, true, "PENDING_RETRY"));
        MockHttpSession session = (MockHttpSession) request.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "direct-handle");
        session.setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, "step-up-handle");

        String result = new Logout2Action().logout();

        assertThat(result).isEqualTo("brokerLogoutDeferred");
        assertThat(session.isInvalid()).isTrue();
        verify(logoutService).handleFullCarlosLogout(
                eq("step-up-handle"), eq("direct-handle"), any(), eq(request), eq(response), any());
    }

    @Test
    @DisplayName("should hand the one ONE ID grant to the logout service when the session holds only a direct grant")
    void shouldEndOneOneIdGrant_whenSessionHoldsOnlyDirectGrant() {
        OneIdLogoutService logoutService = createAndRegisterMock(OneIdLogoutService.class);
        when(logoutService.handleFullCarlosLogout(any(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdLogoutService.FullLogoutOutcome(true, null, true, "PENDING_RETRY"));
        MockHttpSession session = (MockHttpSession) request.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "direct-handle");

        new Logout2Action().logout();

        verify(logoutService).handleFullCarlosLogout(
                eq("direct-handle"), isNull(), any(), eq(request), eq(response), any());
    }

    @Test
    @DisplayName("should leave other devices alone on logout without a SMART binding")
    void shouldPreserveRemoteSessions_whenLoggingOutWithoutSmartBinding() {
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.UserSessionManager.class);
        var smartRevocation = createAndRegisterMock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        var beanFactory = org.mockito.Mockito.mock(org.springframework.beans.factory.BeanFactory.class);
        when(beanFactory.containsBean("smartGrantRevocationCollaborator")).thenReturn(true);
        springUtilsMock.when(io.github.carlos_emr.carlos.utility.SpringUtils::getBeanFactory)
                .thenReturn(beanFactory);

        MockHttpSession session = (MockHttpSession) request.getSession(true);
        var sec = new io.github.carlos_emr.carlos.commn.model.Security();
        sec.setSecurityNo(4242);
        session.setAttribute(SessionConstants.LOGGED_IN_SECURITY, sec);
        session.setAttribute("user", "999998");

        assertThat(new Logout2Action().logout()).isEqualTo(ActionSupport.SUCCESS);
        org.mockito.Mockito.verifyNoInteractions(smartRevocation);
    }

    @Test
    @DisplayName("should show the ONE ID notice when the logout service fails")
    void shouldShowBrokerNotice_whenOneIdLogoutFails() {
        OneIdLogoutService logoutService = createAndRegisterMock(OneIdLogoutService.class);
        when(logoutService.handleFullCarlosLogout(any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE database failure"));
        MockHttpSession session = oneIdSession();

        assertThat(new Logout2Action().logout()).isEqualTo("brokerLogoutDeferred");

        assertThat(session.isInvalid()).isTrue();
        assertThat(request.getAttribute("logoutCompleted")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("oneIdBrokerLogoutDeferred")).isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("should go to the ordinary login page when ONE ID needs no further sign-out")
    void shouldReturnSuccess_whenOneIdLogoutIsNotDeferred() {
        OneIdLogoutService logoutService = createAndRegisterMock(OneIdLogoutService.class);
        when(logoutService.handleFullCarlosLogout(any(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdLogoutService.FullLogoutOutcome(true, null, false, "REVOKED"));
        oneIdSession();

        assertThat(new Logout2Action().logout()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("oneIdBrokerLogoutDeferred")).isNull();
    }

    @Test
    @DisplayName("should keep the request attributes of the ONE ID notice by forwarding to the logout page")
    void shouldForwardToLogoutPage_forDeferredBrokerLogoutResult() throws Exception {
        String struts = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/classes/struts-login.xml"));
        String logout = struts.substring(struts.indexOf("<action name=\"logout\""));
        logout = logout.substring(0, logout.indexOf("</action>"));

        // A result without a type forwards; the redirect of the ordinary logout would drop the attributes.
        assertThat(logout).contains(
                "<result name=\"success\" type=\"redirect\">/index</result>",
                "<result name=\"brokerLogoutDeferred\">/WEB-INF/jsp/login/logout.jsp</result>");
    }

    private MockHttpSession oneIdSession() {
        MockHttpSession session = (MockHttpSession) request.getSession(true);
        session.setAttribute("user", "999998");
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "direct-handle");
        return session;
    }

    private static PendingMfaChallengeCache.PendingMfaChallenge challenge() {
        return new PendingMfaChallengeCache.PendingMfaChallenge(
                12345, "999998", new String[]{"999998", "Test"}, "secret");
    }
}
