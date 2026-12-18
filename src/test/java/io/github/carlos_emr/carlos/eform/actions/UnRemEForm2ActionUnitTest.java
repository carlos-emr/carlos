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
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The action validates the request and delegates patient checks and restoration to the service. */
@Tag("unit")
@Tag("security")
@DisplayName("eForm restore action: privilege, method, restore and redirect")
class UnRemEForm2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final EFormInstanceService service = mock(EFormInstanceService.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(EFormInstanceService.class)).thenReturn(service);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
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

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    // ---- privilege ----

    @Test
    @DisplayName("should refuse naming _eform and touch no form when nothing is granted")
    void shouldRefuseNamingEform_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            scenario.request.setParameter("fdid", "5");
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform)");
            verifyNoInteractions(scenario.service);
        }
    }

    @Test
    @DisplayName("should refuse when only the _eform read right is granted")
    void shouldRefuse_whenOnlyTheEformReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "r");
            scenario.request.setParameter("fdid", "5");
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform)");
            verifyNoInteractions(scenario.service);
        }
    }

    @Test
    @DisplayName("should refuse when every right but _eform write is granted")
    void shouldRefuse_whenEveryRightButEformWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingBut("_eform", "w");
            scenario.request.setParameter("fdid", "5");
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform)");
            verifyNoInteractions(scenario.service);
        }
    }

    @Test
    @DisplayName("should restore when only _eform write is granted, asking it with the signed-in user and no patient")
    void shouldRestore_whenOnlyEformWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", "5");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_eform", "w", null);
        }
    }

    @ParameterizedTest(name = "a {0} without the right is refused, not answered 405")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should ask the privilege before the method")
    void shouldRefuseBeforeTheMethod_whenANonPostHasNoRight(String method) {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantOnly("_none", "w");
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getHeader("Allow")).isNull();
        }
    }

    // ---- method ----

    @ParameterizedTest(name = "{0} with the right is answered 405 with Allow: POST")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS", "post", "Post"})
    @DisplayName("should answer 405 and touch no form when the method is not exactly POST")
    void shouldAnswer405_whenTheMethodIsNotExactlyPost(String method) {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", "5");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            // sendError, not setStatus: the answer is committed.
            assertThat(scenario.response.isCommitted()).isTrue();
            verifyNoInteractions(scenario.service);
        }
    }

    @Test
    @DisplayName("should still return NONE when the 405 cannot be sent")
    void shouldReturnNone_whenTheErrorCannotBeSent() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantOnly("_eform", "w");
            HttpServletResponse failing = mock(HttpServletResponse.class);
            doThrow(new IOException("closed")).when(failing).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            scenario.servletContext.when(ServletActionContext::getResponse).thenReturn(failing);

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            verify(failing).setHeader("Allow", "POST");
            verifyNoInteractions(scenario.service);
        }
    }

    @ParameterizedTest
    @CsvSource({"7,7", "+7,7", "007,7"})
    void shouldDelegateToPatientScopedService_whenIdIsValid(String fdid, int id) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", fdid);
            scenario.request.setParameter("demographic_no", "999");
            assertThat(new UnRemEForm2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.service).restore(scenario.loggedInInfo, id);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "abc", " 7", "7 ", "1.5", "99999999999", "0", "-1"})
    void shouldReturnBadRequest_whenFormIdIsMissingOrInvalid(String fdid) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            if (fdid != null) scenario.request.setParameter("fdid", fdid);
            assertThat(new UnRemEForm2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(scenario.service);
        }
    }

    @Test
    void shouldReturnConflict_whenTheStoredInstanceIsUnavailable() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", "404");
            doThrow(new EFormInstanceService.EFormInstanceException(
                    EFormInstanceService.EFormInstanceException.Reason.NOT_FOUND))
                    .when(scenario.service).restore(scenario.loggedInInfo, 404);
            assertThat(new UnRemEForm2Action().execute()).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        }
    }

    @Test
    void shouldUseTheFirstValue_whenTheFormIdIsPostedTwice() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", new String[]{"5", "6"});
            assertThat(new UnRemEForm2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.service).restore(scenario.loggedInInfo, 5);
            org.mockito.Mockito.verifyNoMoreInteractions(scenario.service);
        }
    }

    // ---- redirect target ----

    @Test
    @DisplayName("should send the independent list's restore back to the independent deleted list with its sort")
    void shouldTargetTheIndependentDeletedList_whenCalledFromIt() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("callpage", "independent");
            scenario.request.setParameter("orderby", "form_name");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmmanageindependentdeleted?orderby=form_name");
        }
    }

    @Test
    @DisplayName("should send the bare independent deleted list route when no sort is posted")
    void shouldTargetTheBareIndependentRoute_whenNoSortIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("callpage", "independent");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmmanageindependentdeleted");
        }
    }

    @Test
    @DisplayName("should not carry the patient parameters into the independent deleted list")
    void shouldNotCarryPatientParameters_toTheIndependentList() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("callpage", "independent");
            scenario.request.setParameter("demographic_no", "12");
            scenario.request.setParameter("parentAjaxId", "pop1");
            scenario.request.setParameter("appointment", "30");
            scenario.request.setParameter("orderby", "form_date");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmmanageindependentdeleted?orderby=form_date");
        }
    }

    @ParameterizedTest(name = "callpage=\"{0}\" goes to the patient's deleted list")
    @ValueSource(strings = {"", "Independent", "INDEPENDENT", " independent", "single", "other"})
    @DisplayName("should send any other callpage value to the patient's deleted list")
    void shouldTargetThePatientDeletedList_whenCallpageIsNotExactlyIndependent(String callpage) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("callpage", callpage);

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmpatientformlistdeleted");
        }
    }

    @Test
    @DisplayName("should send a restore with no callpage to the patient's deleted list")
    void shouldTargetThePatientDeletedList_whenNoCallpageIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmpatientformlistdeleted");
        }
    }

    @Test
    @DisplayName("should carry the patient, popup, appointment and sort into the patient's deleted list, in that order")
    void shouldCarryTheListContext_intoThePatientDeletedList() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("orderby", "form_date");
            scenario.request.setParameter("appointment", "30");
            scenario.request.setParameter("parentAjaxId", "pop1");
            scenario.request.setParameter("demographic_no", "12");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmpatientformlistdeleted"
                            + "?demographic_no=12&parentAjaxId=pop1&appointment=30&orderby=form_date");
        }
    }

    @Test
    @DisplayName("should skip empty context values and echo no other parameter")
    void shouldSkipEmptyValuesAndEchoNothingElse_inThePatientDeletedList() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("demographic_no", "12");
            scenario.request.setParameter("parentAjaxId", "");
            scenario.request.setParameter("appointment", "");
            scenario.request.setParameter("orderby", "form_name");
            scenario.request.setParameter("fdid", "5");
            scenario.request.setParameter("group_view", "Intake");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmpatientformlistdeleted?demographic_no=12&orderby=form_name");
        }
    }

    @Test
    @DisplayName("should URL-encode the carried values so request data cannot reshape the target")
    void shouldEncodeTheCarriedValues_inThePatientDeletedList() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("parentAjaxId", "${1+1}&x=/evil?y#z");

            assertThat(new UnRemEForm2Action().getRedirectTarget())
                    .isEqualTo("/eform/efmpatientformlistdeleted?parentAjaxId=%24%7B1%2B1%7D%26x%3D%2Fevil%3Fy%23z");
        }
    }
}
