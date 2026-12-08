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
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.dao.UserDSMessagePrefsDao;
import io.github.carlos_emr.carlos.commn.model.UserDSMessagePrefs;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the action behind {@code notification/create}: the {@code _pref} write right that comes first,
 * and then the write itself, which archives the signed-in provider's current decision-support
 * notification preferences for the posted resource, stores a new unarchived one with the current time,
 * and writes {@code {"id":..,"status":"success"}} to the response.
 *
 * <p>This class pins the action as it is, FAKE data only. Behaviours a maintainer may want to change are
 * pinned too: the action has no request-method rule of its own, so every method reaches the writes
 * (the route name carries the only guard, in {@code HttpMethodGuardFilter}, which this class does not
 * drive); a missing {@code id} or {@code type} is stored as null; no content type is set on the JSON
 * answer; and when the response cannot give an output stream the new preference is already stored and
 * the {@code finally} block's {@code close()} on a writer that was never opened replaces the failure
 * with a {@link NullPointerException}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Provider notification action: privilege, archive and store, JSON answer")
class ProviderNotification2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = spy(new MockHttpServletResponse());
        final HttpServletResponse servletResponse;
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final UserDSMessagePrefsDao prefsDao = mock(UserDSMessagePrefsDao.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            this(method, false);
        }

        Scenario(String method, boolean failingOutput) {
            request.setMethod(method);
            if (failingOutput) {
                HttpServletResponse failing = mock(HttpServletResponse.class);
                try {
                    when(failing.getOutputStream()).thenThrow(new IOException("fake output failure"));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                servletResponse = failing;
            } else {
                servletResponse = response;
            }
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(servletResponse);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(UserDSMessagePrefsDao.class)).thenReturn(prefsDao);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            grantOnly("_pref", "w");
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

        /** Storing a new preference gives it the database id named. */
        void storingGivesId(int id) {
            doAnswer(call -> {
                ((UserDSMessagePrefs) call.getArgument(0)).setId(id);
                return null;
            }).when(prefsDao).persist(any(UserDSMessagePrefs.class));
        }

        UserDSMessagePrefs stored(int id, boolean archived) {
            UserDSMessagePrefs pref = new UserDSMessagePrefs();
            pref.setId(id);
            pref.setArchived(archived);
            return pref;
        }

        UserDSMessagePrefs persisted() {
            ArgumentCaptor<UserDSMessagePrefs> captor = ArgumentCaptor.forClass(UserDSMessagePrefs.class);
            verify(prefsDao).persist(captor.capture());
            return captor.getValue();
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
    @DisplayName("should refuse with the paren-form message and touch nothing when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            scenario.request.setParameter("id", "42");
            ProviderNotification2Action action = new ProviderNotification2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_pref)");
            verifyNoInteractions(scenario.prefsDao);
            assertThat(scenario.response.getContentAsString()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when only the _pref read right is granted")
    void shouldRefuse_whenOnlyThePrefReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_pref", "r");
            ProviderNotification2Action action = new ProviderNotification2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(scenario.prefsDao);
        }
    }

    @Test
    @DisplayName("should refuse when only _admin write is granted, because the action asks _pref")
    void shouldRefuse_whenOnlyTheAdminWriteRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            ProviderNotification2Action action = new ProviderNotification2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(scenario.prefsDao);
        }
    }

    @Test
    @DisplayName("should refuse when every right but _pref write is granted")
    void shouldRefuse_whenEveryRightButPrefWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingBut("_pref", "w");
            ProviderNotification2Action action = new ProviderNotification2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(scenario.prefsDao);
        }
    }

    @Test
    @DisplayName("should ask _pref write with the signed-in user and no patient")
    void shouldAskTheRightWithTheSignedInUser_whenItIsAdmitted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            new ProviderNotification2Action().execute();

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_pref", "w", null);
        }
    }

    // ---- method ----

    @ParameterizedTest(name = "{0} reaches the writes: the action has no method rule of its own")
    @ValueSource(strings = {"GET", "HEAD", "POST", "PUT", "DELETE"})
    @DisplayName("should archive and store whatever the request method is")
    void shouldStoreWhateverTheMethodIs_becauseTheActionHasNoMethodRule(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");

            new ProviderNotification2Action().execute();

            verify(scenario.prefsDao).persist(any(UserDSMessagePrefs.class));
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    // ---- archive ----

    @Test
    @DisplayName("should look the current preferences up by provider, type and id with archived false")
    void shouldLookUpTheUnarchivedPreferences_byProviderTypeAndId() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");

            new ProviderNotification2Action().execute();

            verify(scenario.prefsDao).findMessages("999998", "medispan", "42", false);
        }
    }

    @Test
    @DisplayName("should archive and merge every current preference it finds, and persist none of them again")
    void shouldArchiveEveryFoundPreference_whenSeveralAreFound() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            UserDSMessagePrefs first = scenario.stored(3, false);
            UserDSMessagePrefs second = scenario.stored(5, false);
            when(scenario.prefsDao.findMessages("999998", "medispan", "42", false)).thenReturn(List.of(first, second));
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");

            new ProviderNotification2Action().execute();

            assertThat(first.isArchived()).isTrue();
            assertThat(second.isArchived()).isTrue();
            verify(scenario.prefsDao).merge(first);
            verify(scenario.prefsDao).merge(second);
            verify(scenario.prefsDao, times(1)).persist(any(UserDSMessagePrefs.class));
        }
    }

    @Test
    @DisplayName("should archive the old preferences before it stores the new one")
    void shouldArchiveBeforeItStores_whenBothHappen() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            UserDSMessagePrefs old = scenario.stored(3, false);
            when(scenario.prefsDao.findMessages("999998", "medispan", "42", false)).thenReturn(List.of(old));
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");

            new ProviderNotification2Action().execute();

            InOrder order = inOrder(scenario.prefsDao);
            order.verify(scenario.prefsDao).merge(old);
            order.verify(scenario.prefsDao).persist(any(UserDSMessagePrefs.class));
        }
    }

    @Test
    @DisplayName("should merge nothing when there is no current preference")
    void shouldMergeNothing_whenNoPreferenceIsFound() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");

            new ProviderNotification2Action().execute();

            verify(scenario.prefsDao, never()).merge(any(UserDSMessagePrefs.class));
            verify(scenario.prefsDao).persist(any(UserDSMessagePrefs.class));
        }
    }

    // ---- store ----

    @Test
    @DisplayName("should store one unarchived preference for the signed-in provider, the type and id, dated now")
    void shouldStoreTheNewPreference_withTheProviderTypeIdAndTheTime() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("type", "medispan");
            Date before = new Date();

            new ProviderNotification2Action().execute();

            UserDSMessagePrefs pref = scenario.persisted();
            assertThat(pref.getProviderNo()).isEqualTo("999998");
            assertThat(pref.getResourceId()).isEqualTo("42");
            assertThat(pref.getResourceType()).isEqualTo("medispan");
            assertThat(pref.isArchived()).isFalse();
            assertThat(pref.getResourceUpdatedDate()).isBetween(before, new Date(), true, true);
        }
    }

    @Test
    @DisplayName("should take the provider number from the session, never from the request")
    void shouldTakeTheProviderFromTheSession_notFromTheRequest() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");
            scenario.request.setParameter("providerNo", "000001");
            scenario.request.setParameter("provider_no", "000001");

            new ProviderNotification2Action().execute();

            assertThat(scenario.persisted().getProviderNo()).isEqualTo("999998");
            verify(scenario.prefsDao).findMessages(eq("999998"), any(), any(), anyBoolean());
        }
    }

    @Test
    @DisplayName("should store null for a missing id and type, and look them up as null")
    void shouldStoreNulls_whenNoIdOrTypeIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            new ProviderNotification2Action().execute();

            verify(scenario.prefsDao).findMessages("999998", null, null, false);
            UserDSMessagePrefs pref = scenario.persisted();
            assertThat(pref.getResourceId()).isNull();
            assertThat(pref.getResourceType()).isNull();
        }
    }

    @Test
    @DisplayName("should pass the id and type exactly as posted, not trimmed")
    void shouldPassTheValuesUntrimmed_whenTheyHaveSpaces() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", " 42 ");
            scenario.request.setParameter("type", " medispan ");

            new ProviderNotification2Action().execute();

            verify(scenario.prefsDao).findMessages("999998", " medispan ", " 42 ", false);
            assertThat(scenario.persisted().getResourceId()).isEqualTo(" 42 ");
            assertThat(scenario.persisted().getResourceType()).isEqualTo(" medispan ");
        }
    }

    @Test
    @DisplayName("should store the preference with a null provider when the session carries none")
    void shouldStoreANullProvider_whenTheSessionCarriesNone() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            when(scenario.loggedInInfo.getLoggedInProviderNo()).thenReturn(null);
            scenario.request.setParameter("id", "42");

            new ProviderNotification2Action().execute();

            assertThat(scenario.persisted().getProviderNo()).isNull();
            verify(scenario.prefsDao).findMessages(null, null, "42", false);
        }
    }

    // ---- answer ----

    @Test
    @DisplayName("should write the new preference's id and the status success as JSON, and return no result")
    void shouldWriteTheJsonAnswer_whenThePreferenceIsStored() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.storingGivesId(77);
            scenario.request.setParameter("id", "42");

            String result = new ProviderNotification2Action().execute();

            assertThat(result).isNull();
            assertThat(scenario.response.getContentAsString()).isEqualTo("{\"id\":77,\"status\":\"success\"}");
            verify(scenario.response).getOutputStream();
            verify(scenario.response, never()).getWriter();
        }
    }

    @Test
    @DisplayName("should write a null id when the stored preference has none")
    void shouldWriteANullId_whenTheStoredPreferenceHasNone() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");

            new ProviderNotification2Action().execute();

            assertThat(scenario.response.getContentAsString()).isEqualTo("{\"id\":null,\"status\":\"success\"}");
        }
    }

    @Test
    @DisplayName("should set no content type and no status on the JSON answer")
    void shouldSetNoContentType_onTheJsonAnswer() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("id", "42");

            new ProviderNotification2Action().execute();

            assertThat(scenario.response.getContentType()).isNull();
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(scenario.response.getErrorMessage()).isNull();
        }
    }

    @Test
    @DisplayName("should have stored the preference and then fail with a NullPointerException when the output stream fails")
    void shouldFailWithANullPointer_whenTheOutputStreamCannotBeOpened() {
        try (Scenario scenario = new Scenario("POST", true)) {
            scenario.request.setParameter("id", "42");
            ProviderNotification2Action action = new ProviderNotification2Action();

            assertThatThrownBy(action::execute).isInstanceOf(NullPointerException.class);
            verify(scenario.prefsDao).persist(any(UserDSMessagePrefs.class));
        }
    }
}
