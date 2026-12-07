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
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the gate behind {@code billing/CA/BC/ViewSettleBG}: the {@code _billing} write right that comes
 * first, then the POST-only answer that applies to one request shape only, {@code settled=false}, the
 * trigger the page uses to settle the British Columbia "BG" bills. Every other request, with or without
 * a {@code settled} value, reaches the page whatever its method.
 *
 * <p>This class pins the action as it is, FAKE data only. Behaviours a maintainer may want to change are
 * pinned too: the privilege is asked before the method, so a GET that would trigger the settling and
 * comes from a caller with no right gets the {@code SecurityException}, not a 405; the trigger is the
 * exact text {@code false} (the page compares it the same way, so {@code False} or {@code FALSE} only
 * shows the form); only the first {@code settled} value counts; and a method other than GET or POST
 * with no {@code settled=false} is let through.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("View settle BG gate: privilege first, POST only for settled=false")
class ViewSettleBG2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = spy(new MockHttpServletResponse());
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            grantOnly("_billing", "w");
        }

        /** Only the one object and right is granted; every other question is answered no. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Every object and right is granted except the one named. */
        void grantEverythingBut(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(object.equals(call.getArgument(1)) && right.equals(call.getArgument(2))));
        }

        ViewSettleBG2Action action() {
            return new ViewSettleBG2Action();
        }

        void assertAdmitted(String result) {
            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getHeader("Allow")).isNull();
            assertThat(response.isCommitted()).isFalse();
        }

        void assertRefusedWith405(String result) {
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(response.isCommitted()).isTrue();
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    // ---- privilege ----

    @Test
    @DisplayName("should refuse with the paren-form message and touch the response when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            ViewSettleBG2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getHeader("Allow")).isNull();
        }
    }

    @Test
    @DisplayName("should refuse when only the _billing read right is granted")
    void shouldRefuse_whenOnlyTheBillingReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_billing", "r");
            ViewSettleBG2Action action = scenario.action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    @DisplayName("should refuse when only _admin write is granted, because the action asks _billing")
    void shouldRefuse_whenOnlyTheAdminWriteRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            ViewSettleBG2Action action = scenario.action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    @DisplayName("should refuse when every right but _billing write is granted")
    void shouldRefuse_whenEveryRightButBillingWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingBut("_billing", "w");
            ViewSettleBG2Action action = scenario.action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    @DisplayName("should ask _billing write with the signed-in user and no patient")
    void shouldAskTheRightWithTheSignedInUser_whenItIsAdmitted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.action().execute();

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "w", null);
        }
    }

    @Test
    @DisplayName("should answer the SecurityException, not 405, to a GET that would settle when no right is granted")
    void shouldRefuseBeforeTheMethodCheck_whenTheUserLacksThePrivilege() {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly("_none", "w");
            scenario.request.setParameter("settled", "false");
            ViewSettleBG2Action action = scenario.action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getHeader("Allow")).isNull();
            assertThat(scenario.response.isCommitted()).isFalse();
        }
    }

    // ---- the settling trigger: settled=false needs POST ----

    @Test
    @DisplayName("should answer 405 with Allow: POST to a GET with settled=false")
    void shouldAnswer405_whenAGetSendsSettledFalse() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.setParameter("settled", "false");

            scenario.assertRefusedWith405(scenario.action().execute());
            assertThat(scenario.response.getErrorMessage()).isNull();
        }
    }

    @Test
    @DisplayName("should set Allow before it sends the error, because a header set after the error is dropped")
    void shouldSetTheAllowHeaderBeforeSendingTheError_whenItRefuses() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.setParameter("settled", "false");

            scenario.action().execute();

            InOrder order = inOrder(scenario.response);
            order.verify(scenario.response).setHeader("Allow", "POST");
            order.verify(scenario.response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @ParameterizedTest(name = "{0} with settled=false is refused with 405")
    @ValueSource(strings = {"HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 to every method but POST when settled=false")
    void shouldAnswer405_whenAnotherMethodSendsSettledFalse(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.request.setParameter("settled", "false");

            scenario.assertRefusedWith405(scenario.action().execute());
        }
    }

    @Test
    @DisplayName("should admit a POST with settled=false")
    void shouldAdmit_whenAPostSendsSettledFalse() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("settled", "false");

            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @ParameterizedTest(name = "method \"{0}\" with settled=false is treated as POST")
    @ValueSource(strings = {"post", "Post"})
    @DisplayName("should admit a POST written in another case when settled=false")
    void shouldAdmit_whenThePostIsWrittenInAnotherCase(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.request.setParameter("settled", "false");

            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    // ---- every other request reaches the page ----

    @Test
    @DisplayName("should admit a GET with no settled parameter")
    void shouldAdmit_whenAGetSendsNoSettled() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @Test
    @DisplayName("should admit a GET with settled=true")
    void shouldAdmit_whenAGetSendsSettledTrue() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.setParameter("settled", "true");

            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @ParameterizedTest(name = "GET with settled=\"{0}\" shows the form: only the exact text false triggers")
    @ValueSource(strings = {"False", "FALSE", " false", "false ", "", "0"})
    @DisplayName("should admit a GET whose settled value is not exactly the text false")
    void shouldAdmit_whenTheSettledValueIsNotExactlyFalse(String value) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.setParameter("settled", value);

            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @ParameterizedTest(name = "POST with settled=\"{0}\" is admitted")
    @ValueSource(strings = {"true", "False"})
    @DisplayName("should admit a POST with another settled value")
    void shouldAdmit_whenAPostSendsAnotherSettledValue(String value) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("settled", value);

            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @Test
    @DisplayName("should let a DELETE through when settled is absent: the method rule applies to settled=false only")
    void shouldAdmit_whenADeleteSendsNoSettled() throws Exception {
        try (Scenario scenario = new Scenario("DELETE")) {
            scenario.assertAdmitted(scenario.action().execute());
        }
    }

    @Test
    @DisplayName("should count only the first settled value: false then true on a GET is a refusal")
    void shouldAnswer405_whenTheFirstOfTwoSettledValuesIsFalse() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.addParameter("settled", "false");
            scenario.request.addParameter("settled", "true");

            scenario.assertRefusedWith405(scenario.action().execute());
        }
    }

    @Test
    @DisplayName("should count only the first settled value: true then false on a GET is admitted")
    void shouldAdmit_whenTheFirstOfTwoSettledValuesIsTrue() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.addParameter("settled", "true");
            scenario.request.addParameter("settled", "false");

            scenario.assertAdmitted(scenario.action().execute());
        }
    }
}
