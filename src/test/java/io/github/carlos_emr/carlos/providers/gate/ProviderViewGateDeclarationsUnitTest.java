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

import io.github.carlos_emr.carlos.billings.ca.on.web.ViewBillingOBECEA2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;

import java.util.stream.Stream;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
 * Pins what six more provider view gates without a test of their own declare: the security
 * object and the access right.
 *
 * <p>{@link BaseProviderViewGate2Action} holds the logic and {@code ProviderLandingViewGateUnitTest}
 * covers it through other subclasses; {@code ProviderGateDeclarationsUnitTest} pins seventeen
 * more gates' declarations. None of these six asks for a POST, so there is no method rule here.
 * The month view of the appointment schedule and the two password forms ask {@code _appointment}
 * read, the two group pages ask {@code _admin} (read to list, write to create), and the Ontario
 * OBEC response report page asks {@code _admin.billing} write.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Provider gate declarations, second set: object and right")
class ProviderViewGateDeclarationsUnitTest {

    /** Gate class, security object, access right. One row per gate without a test of its own. */
    static Stream<Arguments> gates() {
        return Stream.of(
                Arguments.of(ViewAppointmentAdminMonth2Action.class, "_appointment", "r"),
                // The two password forms ask _appointment r; roles without it cannot open the form.
                // Not verified whether any user signs in with such a role.
                Arguments.of(ViewChangePassword2Action.class, "_appointment", "r"),
                Arguments.of(ViewProviderChangePassword2Action.class, "_appointment", "r"),
                Arguments.of(ViewProviderDisplayMyGroup2Action.class, "_admin", "r"),
                Arguments.of(ViewProviderNewGroup2Action.class, "_admin", "w"),
                // The gate asks _admin.billing w; the action the page's form posts to asks _billing w
                // (its "outside" chain target asks _admin.billing w). This row pins the gate as it is.
                Arguments.of(ViewBillingOBECEA2Action.class, "_admin.billing", "w"));
    }

    @ParameterizedTest(name = "{0} forwards when only {1} {2} is granted")
    @MethodSource("gates")
    @DisplayName("should forward to the view when only the declared object and right are granted")
    void shouldForwardToView_whenOnlyTheDeclaredObjectAndRightAreGranted(
            Class<? extends BaseProviderViewGate2Action> gate, String object, String right) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly(object, right);

            String result = scenario.newGate(gate).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager)
                    .hasPrivilege(scenario.loggedInInfo, object, right, null);
        }
    }

    @ParameterizedTest(name = "{0} refuses naming {1} when everything but {1} {2} is granted")
    @MethodSource("gates")
    @DisplayName("should refuse naming the declared object when any other object or right is granted")
    void shouldRefuseNamingTheObject_whenEveryOtherObjectAndRightIsGranted(
            Class<? extends BaseProviderViewGate2Action> gate, String object, String right) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantEverythingBut(object, right);
            BaseProviderViewGate2Action action = scenario.newGate(gate);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
        }
    }

    /** One request, one mocked privilege manager and the static mocks the gates read. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            request.getSession(true).setAttribute("user", "999998");
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class))
                    .thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        /** Grants exactly one object and right and nothing else. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Grants every object and right except one. */
        void grantEverythingBut(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
        }

        BaseProviderViewGate2Action newGate(Class<? extends BaseProviderViewGate2Action> gate)
                throws ReflectiveOperationException {
            return gate.getDeclaredConstructor().newInstance();
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }
}
