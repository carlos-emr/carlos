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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the British Columbia third-party address write gate ({@code billing/CA/BC/OnAddEdit3rdAddr}): it
 * needs the {@code _billing} write right and a POST.
 *
 * <p>This gate asks for the privilege first and looks at the request method second. The five other
 * British Columbia billing write gates (four are tested in {@code BcBillingUpdateGateActionsUnitTest},
 * {@code BillingUpdateBilling2Action} in its own test class) answer a request that is
 * not a POST with 405 before they ask for any privilege. Here a caller without {@code _billing} write who
 * sends a GET is refused, not told 405. That order is pinned as it is.</p>
 */
@Tag("unit")
@Tag("billing")
@Tag("security")
@DisplayName("BC third-party address write gate: privilege first, then POST only")
class OnAddEdit3rdAddr2ActionUnitTest {

    /** One request, a security manager and the static mocks the gate reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request;
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request = new MockHttpServletRequest(method, "/billing/CA/BC/OnAddEdit3rdAddr");
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            var billing = io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService.class;
            springUtils.when(() -> SpringUtils.getBean(billing)).thenReturn(mock(billing));
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        /** Grants one object and one right and nothing else. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Grants every object and right except the write right on {@code _billing}. */
        void grantEverythingButBillingWrite() {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !("_billing".equals(call.getArgument(1)) && "w".equals(call.getArgument(2))));
        }

        ActionSupport newGate() {
            return new OnAddEdit3rdAddr2Action();
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    @Test
    @DisplayName("should admit a POST when only the _billing write right is granted")
    void shouldAdmitAPost_whenOnlyBillingWriteIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_billing", "w");

            String result = scenario.newGate().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "w", null);
        }
    }

    @Test
    @DisplayName("should refuse a POST naming _billing when everything but the _billing write right is granted")
    void shouldRefuseNamingBilling_whenEverythingButBillingWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingButBillingWrite();
            ActionSupport action = scenario.newGate();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
        }
    }

    @Test
    @DisplayName("should refuse a POST naming _billing when only the _billing read right is granted")
    void shouldRefuseNamingBilling_whenOnlyBillingReadIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_billing", "r");
            ActionSupport action = scenario.newGate();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
        }
    }

    @ParameterizedTest(name = "a {0} from a caller without the privilege is refused, not answered 405")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("should refuse for the missing privilege before it looks at the method")
    void shouldRefuseForThePrivilege_beforeLookingAtTheMethod(String method) {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantEverythingButBillingWrite();
            ActionSupport action = scenario.newGate();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @ParameterizedTest(name = "a {0} from a granted caller is answered 405 with Allow POST")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 with Allow POST when a granted caller sends anything but a POST")
    void shouldAnswer405WithAllowPost_whenTheMethodIsNotPost(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantOnly("_billing", "w");

            String result = scenario.newGate().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "w", null);
        }
    }

    @Test
    @DisplayName("should admit a lower-case post, because the method is compared ignoring case")
    void shouldAdmitALowerCasePost_asTheMethodIsComparedIgnoringCase() throws Exception {
        try (Scenario scenario = new Scenario("post")) {
            scenario.grantOnly("_billing", "w");

            String result = scenario.newGate().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }
    }
}
