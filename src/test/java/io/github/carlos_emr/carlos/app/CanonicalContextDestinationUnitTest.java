/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Date;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;

import io.github.carlos_emr.carlos.login.Login2Action;
import io.github.carlos_emr.carlos.login.Logout2Action;
import io.github.carlos_emr.carlos.login.OAuthData;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.login.gate.BaseLoginPageView2Action;
import io.github.carlos_emr.carlos.login.gate.SelectFacility2Action;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.sec.UnauthenticatedRejectionResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.UserActivityFilter;
import io.github.carlos_emr.carlos.webserv.oauth.AuthorizeResource;
import io.github.carlos_emr.carlos.webserv.oauth.RequestToken;

/**
 * Verifies canonical context-path handling and safe local destination resolution across
 * {@link ContainerRequestPath} and the 9 context-derived destination components:
 * {@link UnauthenticatedRejectionResolver}, {@link LoginFilter}, {@link UserActivityFilter},
 * {@link Login2Action}, {@link BaseLoginPageView2Action}, {@link SelectFacility2Action},
 * {@link AuthorizeResource}, {@link LogoutBroadcastFilter}, and {@link Logout2Action}.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@DisplayName("Canonical context-path destinations")
class CanonicalContextDestinationUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"//evil.example", "/carlos;x=1", "/%63arlos", "/../evil", "/carlos/", "/a\\b", "/a\r\nb"})
    @DisplayName("should reject non-canonical request context paths and never produce scheme-relative redirects")
    void shouldRejectNonCanonicalContextPath_whenResolvingLocalDestinations(String taintedContext) {
        assertThat(ContainerRequestPath.isCanonicalContextPath(taintedContext)).isFalse();
        assertThat(ContainerRequestPath.normalizeContextPath(taintedContext)).isEmpty();

        MockServletContext configuredSc = new MockServletContext();
        configuredSc.setContextPath("/carlos");
        MockHttpServletRequest nonRootRequest = new MockHttpServletRequest(configuredSc, "GET", "/carlos/admin");
        nonRootRequest.setContextPath(taintedContext);

        assertThat(ContainerRequestPath.contextPath(nonRootRequest)).isEqualTo("/carlos");
        assertThat(ContainerRequestPath.localPath(nonRootRequest, "/logoutPage")).isEqualTo("/carlos/logoutPage");

        MockServletContext rootSc = new MockServletContext();
        rootSc.setContextPath("");
        MockHttpServletRequest rootRequest = new MockHttpServletRequest(rootSc, "GET", "/admin");
        rootRequest.setContextPath(taintedContext);

        assertThat(ContainerRequestPath.contextPath(rootRequest)).isEmpty();
        assertThat(ContainerRequestPath.localPath(rootRequest, "/logoutPage")).isEqualTo("/logoutPage");
    }

    @Test
    @DisplayName("should reject unsafe target paths in ContainerRequestPath.localPath")
    void shouldThrowIllegalArgument_whenLocalPathTargetIsUnsafe() {
        assertThatThrownBy(() -> ContainerRequestPath.localPath("/carlos", "//evil.example"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContainerRequestPath.localPath("", "/\\evil.example"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContainerRequestPath.localPath("/carlos", "relative"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContainerRequestPath.localPath("/carlos", "/ok\r\nX-Injected: 1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContainerRequestPath.localPath("/carlos", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContainerRequestPath.localPath("/carlos", "/ok\u007f"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should handle null, root, segment-boundary, and path-parameter edge cases in ContainerRequestPath")
    void shouldHandleEdgeCases_inContainerRequestPathHelpers() throws Exception {
        assertThat(ContainerRequestPath.of(null)).isEmpty();
        assertThat(ContainerRequestPath.contextPath(null)).isEmpty();
        assertThat(ContainerRequestPath.configuredContextPath(null)).isNull();
        assertThat(ContainerRequestPath.isCanonicalContextPath(null)).isFalse();
        assertThat(ContainerRequestPath.isCanonicalContextPath("")).isTrue();
        assertThat(ContainerRequestPath.isCanonicalContextPath("no-leading-slash")).isFalse();
        assertThat(ContainerRequestPath.isCanonicalContextPath("/a/./b")).isFalse();
        assertThat(ContainerRequestPath.isCanonicalContextPath("/a?b")).isFalse();
        assertThat(ContainerRequestPath.isCanonicalContextPath("/a#b")).isFalse();
        assertThat(ContainerRequestPath.isCanonicalContextPath("/a\u007fb")).isFalse();
        assertThat(ContainerRequestPath.normalizeContextPath("/")).isEmpty();
        assertThat(ContainerRequestPath.normalizeContextPath(null)).isEmpty();
        assertThat(ContainerRequestPath.stripContextPathAtSegmentBoundary(null, "/carlos")).isNull();
        assertThat(ContainerRequestPath.stripContextPathAtSegmentBoundary("relative", "")).isNull();
        assertThat(ContainerRequestPath.stripPathParameters(null)).isNull();
        assertThat(ContainerRequestPath.stripPathParameters("/a;x=1/b;y=2")).isEqualTo("/a/b");

        // Cover null FilterConfig branches on filters
        new LoginFilter().init(null);
        new UserActivityFilter().init(null);
        new LogoutBroadcastFilter().init(null);
    }

    @Test
    @DisplayName("should redirect unauthenticated browser requests to configured context logoutPage")
    void shouldUseConfiguredContext_inUnauthenticatedRejectionResolver() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/admin/page");
        request.setContextPath("//evil.example");
        MockHttpServletResponse response = new MockHttpServletResponse();

        UnauthenticatedRejectionResolver.rejectUnauthenticatedRequest(request, response);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
    }

    @Test
    @DisplayName("should use configured ServletContext context path for LoginFilter redirects")
    void shouldUseConfiguredContext_inLoginFilter() throws Exception {
        io.github.carlos_emr.carlos.security.AccountLivenessResolver liveness =
                mock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class);
        when(liveness.isLoginLive(42)).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class, liveness);

        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        LoginFilter filter = new LoginFilter();
        filter.init(new MockFilterConfig(sc));

        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/provider/providercontrol");
        request.setContextPath("//evil.example");
        request.setServletPath("/provider/providercontrol");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setAttribute(io.github.carlos_emr.carlos.managers.UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        session.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, Boolean.TRUE);
        session.setAttribute("last_request_time", new Date());
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, mock(FilterChain.class));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/select_facility");
    }

    @Test
    @DisplayName("should use configured ServletContext context path for UserActivityFilter inactivity redirects")
    void shouldUseConfiguredContext_inUserActivityFilter() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        UserActivityFilter filter = new UserActivityFilter();
        filter.init(new MockFilterConfig(sc));

        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/tickler/index");
        request.setContextPath("//evil.example");
        request.setServletPath("/tickler/index");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setMaxInactiveInterval(60);
        session.setAttribute("LAST_USER_ACTIVITY", System.currentTimeMillis() - 120_000L);
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, mock(FilterChain.class));

        assertThat(response.getRedirectedUrl())
                .startsWith("/carlos/logoutPage?autoLogout=true");
    }

    @Test
    @DisplayName("should use canonical context path in Login2Action loginFailedRedirectUrl")
    void shouldUseConfiguredContext_inLogin2Action() {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        MockHttpServletRequest request = new MockHttpServletRequest(sc, "POST", "/carlos/login");
        request.setContextPath("//evil.example");

        assertThat(Login2Action.loginFailedRedirectUrl(request, "Invalid"))
                .isEqualTo("/carlos/loginfailed?errormsg=Invalid");
    }

    @Test
    @DisplayName("should use canonical context path in BaseLoginPageView2Action and SelectFacility2Action")
    void shouldUseConfiguredContext_inLoginGateActions() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/select_facility");
        request.setContextPath("//evil.example");
        MockHttpServletResponse response = new MockHttpServletResponse();

        BaseLoginPageView2Action gate = new BaseLoginPageView2Action() {
            @Override
            protected String requiredSessionAttribute() {
                return "user";
            }
        };

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            assertThat(gate.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");

            MockHttpServletRequest postReq = new MockHttpServletRequest(sc, "POST", "/carlos/select_facility");
            postReq.setContextPath("//evil.example");
            MockHttpServletResponse postResp = new MockHttpServletResponse();
            struts.when(ServletActionContext::getRequest).thenReturn(postReq);
            struts.when(ServletActionContext::getResponse).thenReturn(postResp);

            registerMock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class,
                    mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class));
            registerMock(io.github.carlos_emr.carlos.commn.dao.FacilityDao.class,
                    mock(io.github.carlos_emr.carlos.commn.dao.FacilityDao.class));
            registerMock(io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao.class,
                    mock(io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao.class));
            SelectFacility2Action selectAction = new SelectFacility2Action();
            assertThat(selectAction.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(postResp.getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
        }
    }

    @Test
    @DisplayName("should use canonical context path in AuthorizeResource replyTo destination")
    void shouldUseConfiguredContext_inAuthorizeResource() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/ws/oauth/authorize") {
            @Override
            public RequestDispatcher getRequestDispatcher(String path) {
                return mock(RequestDispatcher.class);
            }
        };
        request.setContextPath("//evil.example");
        MockHttpServletResponse response = new MockHttpServletResponse();
        OscarOAuthDataProvider provider = mock(OscarOAuthDataProvider.class);
        RequestToken token = mock(RequestToken.class);
        when(provider.getRequestToken("tok-1")).thenReturn(token);

        AuthorizeResource resource = new AuthorizeResource();
        setField(resource, "request", request);
        setField(resource, "response", response);
        setField(resource, "provider", provider);

        resource.showConsent("tok-1");

        OAuthData data = (OAuthData) request.getAttribute("oauthData");
        assertThat(data).isNotNull();
        assertThat(data.getReplyTo()).isEqualTo("/carlos/ws/oauth/authorize");
    }

    @Test
    @DisplayName("should use configured ServletContext context path in LogoutBroadcastFilter injected script")
    void shouldUseConfiguredContext_inLogoutBroadcastFilter() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        LogoutBroadcastFilter filter = new LogoutBroadcastFilter();
        filter.init(new MockFilterConfig(sc));

        MockHttpServletRequest request = new MockHttpServletRequest(sc, "GET", "/carlos/provider/providercontrol");
        request.setContextPath("//evil.example");
        request.setServletPath("/provider/providercontrol");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, resp) -> {
            HttpServletResponse httpResp = (HttpServletResponse) resp;
            httpResp.setContentType("text/html;charset=UTF-8");
            httpResp.getWriter().write("<html><body>ok</body></html>");
        });

        String html = response.getContentAsString();
        assertThat(html)
                .contains("src=\"/carlos/share/javascript/logoutBroadcast.js\"", "data-context-path=\"/carlos\"",
                        "integrity=\"sha384-")
                .doesNotContain("evil.example");

        // Cover segment-mismatch URI and root context stripping in LogoutBroadcastFilter
        MockHttpServletRequest mismatchReq = new MockHttpServletRequest(sc, "GET", "/carlos2/index");
        mismatchReq.setServletPath("");
        mismatchReq.setSession(session);
        MockHttpServletResponse mismatchResp = new MockHttpServletResponse();
        filter.doFilter(mismatchReq, mismatchResp, (req, resp) -> {
            HttpServletResponse httpResp = (HttpServletResponse) resp;
            httpResp.setContentType("text/html;charset=UTF-8");
            httpResp.getWriter().write("<html><body>ok</body></html>");
        });
        assertThat(mismatchResp.getContentAsString())
                .contains("src=\"/carlos/share/javascript/logoutBroadcast.js\"", "data-context-path=\"/carlos\"");
    }

    @Test
    @DisplayName("should use canonical context path for cookie deletion in Logout2Action")
    void shouldUseConfiguredContext_inLogout2Action() throws Exception {
        MockServletContext sc = new MockServletContext();
        sc.setContextPath("/carlos");
        MockHttpServletRequest request = new MockHttpServletRequest(sc, "POST", "/carlos/logout");
        request.setContextPath("//evil.example");
        request.setCookies(new Cookie("JSESSIONID", "abc"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(request);
            struts.when(ServletActionContext::getResponse).thenReturn(response);

            Logout2Action action = new Logout2Action();
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

            List<String> paths = java.util.Arrays.stream(response.getCookies())
                    .map(Cookie::getPath)
                    .toList();
            assertThat(paths).containsExactly("/carlos", "/");
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
