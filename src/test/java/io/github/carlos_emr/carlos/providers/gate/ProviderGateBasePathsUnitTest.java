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
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Drives the three paths of {@link BaseProviderViewGate2Action} that no other test reaches, through
 * a gate that is declared here: a session that holds no user, a refusal hook that returns nothing,
 * and the way the POST rule compares the request method and when it runs.
 *
 * <p>{@code ProviderLandingViewGateUnitTest} already drives the request with no session (an
 * invalidated session), the refusal hook returning the view result or a refusal page, and a GET to
 * a POST-only gate with a session; the request-check hooks of {@code ViewStoreApptInSession2Action},
 * {@code ViewTabAlertsRefresh2Action} and {@code ViewProviderUpdatePassword2Action} are driven by
 * their own tests. The gates' declarations are pinned by the three declaration test classes.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Provider view gate base class: session, request check and refusal paths")
class ProviderGateBasePathsUnitTest {

    /** A gate whose POST rule and refusal hook the test sets. */
    private static final class FakeGate extends BaseProviderViewGate2Action {
        boolean postOnly;
        boolean hookReturnsNull;

        FakeGate(SecurityInfoManager securityInfoManager) {
            super(securityInfoManager);
        }

        @Override
        protected String getSecurityObject() {
            return "_fake";
        }

        @Override
        protected String getAccessRight() {
            return "r";
        }

        @Override
        protected boolean requirePost() {
            return postOnly;
        }

        @Override
        protected String renderPrivilegeDenied(HttpServletRequest request, HttpServletResponse response,
                                               LoggedInInfo loggedInInfo) {
            return hookReturnsNull ? null : super.renderPrivilegeDenied(request, response, loggedInInfo);
        }
    }

    /** One request, one mocked privilege manager and the static mocks the base class reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final FakeGate gate = new FakeGate(securityInfoManager);

        Scenario(String method, boolean signedIn) {
            request.setMethod(method);
            if (signedIn) {
                request.getSession(true).setAttribute("user", "999998");
            }
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        void grant() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_fake", "r", null)).thenReturn(true);
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            servletContext.close();
        }
    }

    @Test
    @DisplayName("should redirect and ask for nothing when the session holds no user")
    void shouldRedirectAndAskNothing_whenTheSessionHoldsNoUser() throws Exception {
        try (Scenario scenario = new Scenario("GET", false)) {
            // A session exists (it carries other attributes) but no "user" in it.
            scenario.request.getSession(true).setAttribute("other", "x");
            scenario.grant();

            String result = scenario.gate.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getRedirectedUrl()).isEqualTo("/logoutPage");
            verifyNoInteractions(scenario.securityInfoManager);
        }
    }

    @Test
    @DisplayName("should answer 405 before it looks at the session when a POST-only gate gets a GET")
    void shouldAnswer405BeforeTheSession_whenAPostOnlyGateGetsAGet() throws Exception {
        try (Scenario scenario = new Scenario("GET", false)) {
            scenario.gate.postOnly = true;

            String result = scenario.gate.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getRedirectedUrl()).isNull();
        }
    }

    @Test
    @DisplayName("should refuse when the refusal hook returns nothing")
    void shouldRefuse_whenTheRefusalHookReturnsNothing() {
        try (Scenario scenario = new Scenario("GET", true)) {
            scenario.gate.hookReturnsNull = true;

            assertThatThrownBy(scenario.gate::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_fake)");
        }
    }

    @Test
    @DisplayName("should let a lower-case post through a POST-only gate as the base class compares the method without case")
    void shouldLetALowerCasePostThrough_whenTheGateIsPostOnly() throws Exception {
        // Pins the base class as it is: it compares the method with equalsIgnoreCase, unlike the
        // fax-number and colour actions, which compare with equals.
        try (Scenario scenario = new Scenario("post", true)) {
            scenario.gate.postOnly = true;
            scenario.grant();

            String result = scenario.gate.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }
}
