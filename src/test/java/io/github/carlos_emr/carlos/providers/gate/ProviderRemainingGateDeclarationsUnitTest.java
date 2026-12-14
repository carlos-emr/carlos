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
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins what four more provider gates declare: the security object, the access right and whether
 * only a POST may pass. They are the ones left once {@code ProviderGateDeclarationsUnitTest} and
 * {@code ProviderViewGateDeclarationsUnitTest} have taken theirs: no test asserted their own object
 * or right ({@code ViewProviderControl2Action} is left out because it renders its own refusal page
 * and {@code ProviderLandingViewGateUnitTest} already pins that).
 *
 * <p>{@link BaseProviderViewGate2Action} holds the logic; {@code ProviderGateBasePathsUnitTest}
 * drives its paths. What no test covered is each of these subclasses' own declarations.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Provider gate declarations, third set: object, right and POST-only")
class ProviderRemainingGateDeclarationsUnitTest {

    /** The write gates that accept nothing but a POST. */
    private static final boolean POST_ONLY = true;
    private static final boolean ANY_METHOD = false;

    /** Gate class, security object, access right, POST-only. */
    static Stream<Arguments> gates() {
        return Stream.of(
                // The schedule's script; its only page, the day sheet, asks _appointment r as well.
                Arguments.of(ViewSchedulePageJs2Action.class, "_appointment", "r", ANY_METHOD),
                // Reads the two ProviderAppointmentReadGate constants, so this row pins them too.
                Arguments.of(ViewAppointmentAdminDay2Action.class, "_appointment", "r", ANY_METHOD),
                Arguments.of(ViewFormALPHAprint12Action.class, "_appointment", "r", ANY_METHOD),
                Arguments.of(SaveMyGroup2Action.class, "_admin", "w", POST_ONLY));
    }

    static Stream<Arguments> postOnlyGates() {
        return gates().filter(row -> (boolean) row.get()[3]);
    }

    @ParameterizedTest(name = "{0} forwards when only {1} {2} is granted")
    @MethodSource("gates")
    @DisplayName("should forward to the view when only the declared object and right are granted")
    void shouldForwardToView_whenOnlyTheDeclaredObjectAndRightAreGranted(
            Class<? extends BaseProviderViewGate2Action> gate, String object, String right,
            boolean postOnly) throws Exception {
        try (Scenario scenario = new Scenario(postOnly ? "POST" : "GET")) {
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
            Class<? extends BaseProviderViewGate2Action> gate, String object, String right,
            boolean postOnly) throws Exception {
        try (Scenario scenario = new Scenario(postOnly ? "POST" : "GET")) {
            scenario.grantEverythingBut(object, right);
            BaseProviderViewGate2Action action = scenario.newGate(gate);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
        }
    }

    @ParameterizedTest(name = "{0} answers 405 with Allow POST to anything but a POST")
    @MethodSource("postOnlyGates")
    @DisplayName("should answer 405 with Allow POST and ask for no privilege when a write gate gets another method")
    void shouldAnswer405AndAskNothing_whenAWriteGateReceivesAnotherMethod(
            Class<? extends BaseProviderViewGate2Action> gate, String object, String right,
            boolean postOnly) throws Exception {
        for (String method : new String[] {"GET", "HEAD", "PUT", "DELETE"}) {
            try (Scenario scenario = new Scenario(method)) {
                // Everything is granted, so only the method check can stop the request.
                scenario.grantEverythingBut("none", "none");
                BaseProviderViewGate2Action action = scenario.newGate(gate);

                String result = action.execute();

                assertThat(result).as(method).isEqualTo(ActionSupport.NONE);
                assertThat(scenario.response.getStatus()).as(method)
                        .isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                assertThat(scenario.response.getHeader("Allow")).as(method).isEqualTo("POST");
                verifyNoInteractions(scenario.securityInfoManager);
            }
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
