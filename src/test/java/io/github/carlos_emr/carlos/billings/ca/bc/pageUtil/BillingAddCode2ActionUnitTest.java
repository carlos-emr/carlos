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

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.lang.reflect.Method;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pins the action that adds a BC billing code ({@code billing/CA/BC/billingAddCode}): the
 * {@code _billing} write right that comes first, the POST-only answer that comes second, the
 * signed-in-session check, the lookup by code, and the three outcomes of the add (stored, code already
 * in use, and the private-code variant that prefixes the code with {@code A}).
 *
 * <p>This class pins the action as it is, FAKE data only. Behaviours a maintainer may want to change are
 * pinned too: the privilege is asked before the method (other actions in this area ask the method
 * first, so the order differs from action to action), so a GET from a caller with no right gets the
 * {@code SecurityException}, not a 405; a lower-case {@code post} is a
 * POST; any non-empty {@code whereTo} selects the private result pages but only the exact text
 * {@code private} prefixes the code; and a private add with no code looks up and stores {@code Anull}.
 * The route's GET/HEAD refusal is also driven by {@code MutatorActionGetRejectionContractUnitTest}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("BC billing add-code action: privilege, method, session and add outcomes")
class BillingAddCode2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        /** What the code lookup answers; read when the action builds its {@link BillingCodeData}. */
        List<Object> existing = List.of();
        final MockedConstruction<BillingCodeData> codeData = mockConstruction(BillingCodeData.class,
                (mock, context) -> when(mock.findBillingCodesByCode(any(), anyInt())).thenReturn((List) existing));

        Scenario(String method) {
            request.setMethod(method);
            request.getSession().setAttribute("user", "fake-user");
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

        BillingAddCode2Action action(String code, String desc, String value, String whereTo) {
            BillingAddCode2Action action = new BillingAddCode2Action();
            action.setCode(code);
            action.setDesc(desc);
            action.setValue(value);
            action.setWhereTo(whereTo);
            return action;
        }

        BillingCodeData data() {
            assertThat(codeData.constructed()).hasSize(1);
            return codeData.constructed().get(0);
        }

        @Override
        public void close() {
            codeData.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    // ---- privilege ----

    @Test
    @DisplayName("should refuse with the paren-form message and add nothing when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", null);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            assertThat(scenario.codeData.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when only the _billing read right is granted")
    void shouldRefuse_whenOnlyTheBillingReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_billing", "r");
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", null);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.codeData.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when only _admin.billing write is granted, because the action asks _billing")
    void shouldRefuse_whenOnlyTheAdminBillingWriteRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.billing", "w");
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", null);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.codeData.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when every right but _billing write is granted")
    void shouldRefuse_whenEveryRightButBillingWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingBut("_billing", "w");
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", null);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.codeData.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should ask _billing write with the signed-in user and no patient")
    void shouldAskTheRightWithTheSignedInUser_whenItIsAdmitted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.action("B1", "FAKE desc", "10.00", null).execute();

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "w", null);
        }
    }

    // ---- method ----

    @ParameterizedTest(name = "{0} is answered 405 with Allow: POST and adds nothing")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS"})
    @DisplayName("should answer 405 with an Allow header and add nothing when the method is not a POST")
    void shouldAnswer405_whenTheMethodIsNotPost(String method) {
        try (Scenario scenario = new Scenario(method)) {
            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            assertThat(scenario.response.isCommitted()).isTrue();
            assertThat(scenario.codeData.constructed()).isEmpty();
            assertThat(scenario.request.getAttribute("returnMessage")).isNull();
        }
    }

    @ParameterizedTest(name = "{0} is accepted as a POST")
    @ValueSource(strings = {"post", "Post"})
    @DisplayName("should accept a POST whatever the case of the method")
    void shouldAcceptThePost_whenTheMethodIsPostInAnyCase(String method) {
        try (Scenario scenario = new Scenario(method)) {
            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @Test
    @DisplayName("should ask the right before the method, so a GET with nothing granted is a SecurityException")
    void shouldRefuseBeforeTheMethodCheck_whenAGetComesWithNothingGranted() {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly("_none", "w");
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", null);

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getHeader("Allow")).isNull();
        }
    }

    // ---- session ----

    @Test
    @DisplayName("should return Logout and add nothing when the session has no user")
    void shouldReturnLogout_whenTheSessionHasNoUser() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.getSession().removeAttribute("user");

            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo("Logout");
            assertThat(scenario.codeData.constructed()).isEmpty();
            assertThat(scenario.request.getAttribute("returnMessage")).isNull();
        }
    }

    @Test
    @DisplayName("should refuse the method before it looks at the session")
    void shouldAnswer405BeforeTheSessionCheck_whenAGetHasNoUser() {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.request.getSession().removeAttribute("user");

            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    // ---- ordinary add ----

    @Test
    @DisplayName("should look the code up in order 1, add it with its description and value, and succeed")
    void shouldAddTheCode_whenItIsNotInUse() {
        try (Scenario scenario = new Scenario("POST")) {
            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.data()).findBillingCodesByCode("B1", 1);
            verify(scenario.data()).addBillingCode("B1", "FAKE desc", "10.00");
            assertThat(scenario.request.getAttribute("returnMessage")).isEqualTo("Code Added Successfully");
            assertThat(scenario.request.getAttribute("code")).isNull();
            assertThat(scenario.request.getAttribute("desc")).isNull();
            assertThat(scenario.request.getAttribute("value")).isNull();
        }
    }

    @Test
    @DisplayName("should succeed too when whereTo is the empty text")
    void shouldAddTheCode_whenWhereToIsEmpty() {
        try (Scenario scenario = new Scenario("POST")) {
            String result = scenario.action("B1", "FAKE desc", "10.00", "").execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.data()).addBillingCode("B1", "FAKE desc", "10.00");
        }
    }

    @ParameterizedTest(name = "{0} codes in use all count as in use")
    @ValueSource(ints = {1, 2})
    @DisplayName("should refuse the add and echo the entry back when the code is already in use")
    void shouldRefuseTheAdd_whenTheCodeIsAlreadyInUse(int count) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.existing = count == 1 ? List.of(new Object()) : List.of(new Object(), new Object());

            String result = scenario.action("B1", "FAKE desc", "10.00", null).execute();

            assertThat(result).isEqualTo("normalCodeError");
            verify(scenario.data(), never()).addBillingCode(any(), any(), any());
            assertThat(scenario.request.getAttribute("returnMessage")).isEqualTo("Code Already in use");
            assertThat(scenario.request.getAttribute("code")).isEqualTo("B1");
            assertThat(scenario.request.getAttribute("desc")).isEqualTo("FAKE desc");
            assertThat(scenario.request.getAttribute("value")).isEqualTo("10.00");
        }
    }

    @Test
    @DisplayName("should pass the code, description and value exactly as posted, without trimming")
    void shouldPassTheValuesUntrimmed_whenTheyHaveSpaces() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.action(" B1 ", " FAKE desc ", " 10.00 ", null).execute();

            verify(scenario.data()).findBillingCodesByCode(" B1 ", 1);
            verify(scenario.data()).addBillingCode(" B1 ", " FAKE desc ", " 10.00 ");
        }
    }

    @Test
    @DisplayName("should look up and add a null code as it is when none is posted")
    void shouldPassTheNullCode_whenNoCodeIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            String result = scenario.action(null, null, null, null).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.data()).findBillingCodesByCode(null, 1);
            verify(scenario.data()).addBillingCode(null, null, null);
        }
    }

    // ---- private add ----

    @Test
    @DisplayName("should prefix the code with A, add it and return private when whereTo is private")
    void shouldAddThePrefixedCode_whenWhereToIsPrivate() {
        try (Scenario scenario = new Scenario("POST")) {
            String result = scenario.action("123", "FAKE desc", "10.00", "private").execute();

            assertThat(result).isEqualTo("private");
            verify(scenario.data()).findBillingCodesByCode("A123", 1);
            verify(scenario.data()).addBillingCode("A123", "FAKE desc", "10.00");
            assertThat(scenario.request.getAttribute("returnMessage")).isEqualTo("Code Added Successfully");
        }
    }

    @Test
    @DisplayName("should echo the code without its A prefix when a private code is already in use")
    void shouldEchoTheUnprefixedCode_whenAPrivateCodeIsAlreadyInUse() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.existing = List.of(new Object());

            String result = scenario.action("123", "FAKE desc", "10.00", "private").execute();

            assertThat(result).isEqualTo("privateCodeError");
            verify(scenario.data()).findBillingCodesByCode("A123", 1);
            verify(scenario.data(), never()).addBillingCode(any(), any(), any());
            assertThat(scenario.request.getAttribute("returnMessage")).isEqualTo("Code Already in use");
            assertThat(scenario.request.getAttribute("code")).isEqualTo("123");
            assertThat(scenario.request.getAttribute("desc")).isEqualTo("FAKE desc");
            assertThat(scenario.request.getAttribute("value")).isEqualTo("10.00");
        }
    }

    @ParameterizedTest(name = "whereTo=\"{0}\" is not the exact text private: no prefix, but private pages")
    @ValueSource(strings = {"Private", "PRIVATE", " private", "public", "x"})
    @DisplayName("should not prefix the code for any whereTo but the exact text private, yet use the private results")
    void shouldNotPrefixTheCode_whenWhereToIsAnyOtherText(String whereTo) {
        try (Scenario scenario = new Scenario("POST")) {
            String added = scenario.action("123", "FAKE desc", "10.00", whereTo).execute();

            assertThat(added).isEqualTo("private");
            verify(scenario.data()).findBillingCodesByCode("123", 1);
            verify(scenario.data()).addBillingCode("123", "FAKE desc", "10.00");
        }
    }

    @Test
    @DisplayName("should answer privateCodeError for any other whereTo text when the code is in use")
    void shouldAnswerPrivateCodeError_whenWhereToIsOtherTextAndTheCodeIsInUse() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.existing = List.of(new Object());

            String result = scenario.action("123", "FAKE desc", "10.00", "public").execute();

            assertThat(result).isEqualTo("privateCodeError");
            verify(scenario.data()).findBillingCodesByCode("123", 1);
        }
    }

    @Test
    @DisplayName("should look up and store Anull when a private add has no code")
    void shouldPrefixTheNullCode_whenAPrivateAddHasNoCode() {
        try (Scenario scenario = new Scenario("POST")) {
            String result = scenario.action(null, "FAKE desc", "10.00", "private").execute();

            assertThat(result).isEqualTo("private");
            verify(scenario.data()).findBillingCodesByCode("Anull", 1);
            verify(scenario.data()).addBillingCode("Anull", "FAKE desc", "10.00");
        }
    }

    // ---- binding ----

    @ParameterizedTest(name = "{0} carries @StrutsParameter")
    @ValueSource(strings = {"setCode", "setDesc", "setValue", "setWhereTo", "setCodeId"})
    @DisplayName("should let Struts bind each posted field because its setter carries @StrutsParameter")
    void shouldBindTheField_becauseTheSetterIsAnnotated(String setterName) throws Exception {
        Method setter = BillingAddCode2Action.class.getMethod(setterName, String.class);

        assertThat(setter.isAnnotationPresent(StrutsParameter.class)).isTrue();
    }

    @Test
    @DisplayName("should hand back each value that was set")
    void shouldReturnTheValues_thatWereSet() {
        try (Scenario scenario = new Scenario("POST")) {
            BillingAddCode2Action action = scenario.action("B1", "FAKE desc", "10.00", "private");
            action.setCodeId("7");

            assertThat(action.getCode()).isEqualTo("B1");
            assertThat(action.getDesc()).isEqualTo("FAKE desc");
            assertThat(action.getValue()).isEqualTo("10.00");
            assertThat(action.getWhereTo()).isEqualTo("private");
            assertThat(action.getCodeId()).isEqualTo("7");
        }
    }

    @Test
    @DisplayName("should leave the A prefix on the action's own code property after a private add")
    void shouldLeaveThePrefixOnTheCodeProperty_afterAPrivateAdd() {
        try (Scenario scenario = new Scenario("POST")) {
            BillingAddCode2Action action = scenario.action("123", "FAKE desc", "10.00", "private");

            action.execute();

            assertThat(action.getCode()).isEqualTo("A123");
        }
    }
}
