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

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the eForm restore action ({@code eform/unRemoveEForm}), which the two deleted-eForm list
 * pages post: the {@code _eform} write check that comes first, the POST-only answer that comes
 * second, the restore itself (find the form by {@code fdid}, mark it current, merge it) and the
 * redirect back to the list page the restore link lived on.
 *
 * <p>This class pins the action as it is, FAKE data only. Three behaviours are pinned that a
 * maintainer may want to change: the action checks the privilege before the method (its sibling
 * {@code RemEForm2Action} checks the method first); a missing or non-numeric form id and an unknown
 * form id end in an exception out of {@code execute()} (or in doing nothing); and the form is
 * restored whichever patient the posted {@code demographic_no} names, because the action never
 * compares it with the form's own patient. The route's GET/HEAD refusal in front of the action is
 * covered by {@code HttpMethodGuardFilterUnitTest}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("eForm restore action: privilege, method, restore and redirect")
class UnRemEForm2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final EFormDataDao eFormDataDao = mock(EFormDataDao.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(EFormDataDao.class)).thenReturn(eFormDataDao);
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

        EFormData storedForm(int id, boolean current) {
            EFormData form = new EFormData();
            form.setCurrent(current);
            when(eFormDataDao.find(id)).thenReturn(form);
            return form;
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
            verifyNoInteractions(scenario.eFormDataDao);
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
            verifyNoInteractions(scenario.eFormDataDao);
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
            verifyNoInteractions(scenario.eFormDataDao);
        }
    }

    @Test
    @DisplayName("should restore when only _eform write is granted, asking it with the signed-in user and no patient")
    void shouldRestore_whenOnlyEformWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.storedForm(5, false);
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
            verifyNoInteractions(scenario.eFormDataDao);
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
            verifyNoInteractions(scenario.eFormDataDao);
        }
    }

    // ---- restore ----

    @Test
    @DisplayName("should mark the form current and merge it once, in that order, when the id is posted")
    void shouldMarkTheFormCurrentThenMerge_whenTheIdIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            EFormData form = scenario.storedForm(5, false);
            AtomicReference<Boolean> currentWhenMerged = new AtomicReference<>();
            doAnswer(call -> {
                currentWhenMerged.set(call.<EFormData>getArgument(0).isCurrent());
                return call.getArgument(0);
            }).when(scenario.eFormDataDao).merge(any(EFormData.class));
            scenario.request.setParameter("fdid", "5");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(form.isCurrent()).isTrue();
            assertThat(currentWhenMerged.get()).isTrue();
            verify(scenario.eFormDataDao).find(5);
            verify(scenario.eFormDataDao).merge(form);
        }
    }

    @Test
    @DisplayName("should keep an already current form current and still merge it")
    void shouldKeepTheFormCurrentAndMerge_whenItIsAlreadyCurrent() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            EFormData form = scenario.storedForm(5, true);
            scenario.request.setParameter("fdid", "5");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(form.isCurrent()).isTrue();
            verify(scenario.eFormDataDao).merge(form);
        }
    }

    @Test
    @DisplayName("should do nothing and succeed when no form id is posted")
    void shouldDoNothingAndSucceed_whenNoFormIdIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verifyNoInteractions(scenario.eFormDataDao);
        }
    }

    @ParameterizedTest(name = "fdid=\"{0}\" is not a number: the exception leaves execute and nothing is saved")
    @ValueSource(strings = {"", "abc", " 7", "7 ", "1.5", "99999999999"})
    @DisplayName("should throw a number format exception and merge nothing when the id is not an integer")
    void shouldThrowNumberFormat_whenTheFormIdIsNotAnInteger(String fdid) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            scenario.request.setParameter("fdid", fdid);
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute).isInstanceOf(NumberFormatException.class);
            verify(scenario.eFormDataDao, never()).find(anyInt());
            verify(scenario.eFormDataDao, never()).merge(any(EFormData.class));
        }
    }

    @ParameterizedTest(name = "fdid=\"{0}\" restores form {1}")
    @CsvSource({"+7,7", "007,7"})
    @DisplayName("should read the id the way Integer.parseInt does")
    void shouldReadTheIdLikeParseInt_whenTheSpellingIsUnusual(String fdid, int id) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            EFormData form = scenario.storedForm(id, false);
            scenario.request.setParameter("fdid", fdid);

            new UnRemEForm2Action().execute();

            assertThat(form.isCurrent()).isTrue();
            verify(scenario.eFormDataDao).merge(form);
        }
    }

    @Test
    @DisplayName("should throw a null pointer exception and merge nothing when no form has the id")
    void shouldThrowNullPointer_whenNoFormHasTheId() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            when(scenario.eFormDataDao.find(404)).thenReturn(null);
            scenario.request.setParameter("fdid", "404");
            UnRemEForm2Action action = new UnRemEForm2Action();

            assertThatThrownBy(action::execute).isInstanceOf(NullPointerException.class);
            verify(scenario.eFormDataDao, never()).merge(any(EFormData.class));
        }
    }

    @Test
    @DisplayName("should restore the form whichever patient the posted demographic_no names")
    void shouldRestoreTheForm_whenThePostedPatientIsNotTheFormsOwn() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            EFormData form = scenario.storedForm(5, false);
            form.setDemographicId(1);
            scenario.request.setParameter("fdid", "5");
            scenario.request.setParameter("demographic_no", "999");

            String result = new UnRemEForm2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(form.isCurrent()).isTrue();
            assertThat(form.getDemographicId()).isEqualTo(1);
            verify(scenario.eFormDataDao).merge(form);
        }
    }

    @Test
    @DisplayName("should use the first value when the form id is posted twice")
    void shouldUseTheFirstValue_whenTheFormIdIsPostedTwice() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_eform", "w");
            EFormData first = scenario.storedForm(5, false);
            EFormData second = scenario.storedForm(6, false);
            scenario.request.addParameter("fdid", "5");
            scenario.request.addParameter("fdid", "6");

            new UnRemEForm2Action().execute();

            assertThat(first.isCurrent()).isTrue();
            assertThat(second.isCurrent()).isFalse();
            verify(scenario.eFormDataDao, never()).find(6);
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
