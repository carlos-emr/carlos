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

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;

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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the clinic administration action ({@code admin/ManageClinic}): the {@code _admin} write
 * check that comes first, that only {@code method=update} saves the clinic, and where the saved
 * clinic gets its id.
 *
 * <p>This class pins the action as it is. The action does not look at the HTTP method itself; the
 * request-method refusal of {@code method=update} sent as a GET lives in
 * {@code HttpMethodGuardFilter}, so no test here sends a GET to the save path. Not pinned either: a
 * non-numeric {@code clinic.id}, which makes {@code Integer.parseInt} throw out of {@code execute()}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Clinic administration action: privilege, dispatch and save")
class ClinicManage2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final ClinicDAO clinicDAO = mock(ClinicDAO.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinicDAO);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        void grantAdminWrite() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    @Test
    @DisplayName("should refuse naming _admin and touch nothing when the write privilege is missing")
    void shouldRefuseNamingAdmin_whenThePrivilegeIsMissing() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.request.setParameter("method", "update");
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(new Clinic());

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verifyNoInteractions(scenario.clinicDAO);
        }
    }

    @Test
    @DisplayName("should ask for the _admin object with the write right")
    void shouldAskForAdminWrite_whenTheActionRuns() throws Exception {
        // Only that the question is asked, with this object and right. That it is asked before the
        // clinic is read or saved is pinned by the refusal test above (nothing touches the DAO).
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantAdminWrite();
            when(scenario.clinicDAO.getClinic()).thenReturn(new Clinic());

            new ClinicManage2Action().execute();

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_admin", "w", null);
        }
    }

    @Test
    @DisplayName("should show the stored clinic and save nothing when no method is given")
    void shouldShowTheClinicAndSaveNothing_whenNoMethodIsGiven() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grantAdminWrite();
            Clinic stored = new Clinic();
            when(scenario.clinicDAO.getClinic()).thenReturn(stored);
            ClinicManage2Action action = new ClinicManage2Action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("clinicForm")).isSameAs(stored);
            assertThat(action.getClinic()).isSameAs(stored);
            verify(scenario.clinicDAO, never()).save(any(Clinic.class));
        }
    }

    @ParameterizedTest(name = "method={0} shows the clinic and saves nothing")
    // The action compares the whole value with equals: no trimming, no prefix match, no case folding.
    // (HttpMethodGuardFilter is looser: it refuses a GET for any value that starts with "update".)
    @ValueSource(strings = {"", "view", "save", "Update", "UPDATE", " update ", "updated", "updateXYZ"})
    @DisplayName("should show the clinic and save nothing when the method value is not exactly update")
    void shouldShowTheClinicAndSaveNothing_whenTheMethodIsNotExactlyUpdate(String method) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            Clinic stored = new Clinic();
            when(scenario.clinicDAO.getClinic()).thenReturn(stored);
            scenario.request.setParameter("method", method);

            String result = new ClinicManage2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("clinicForm")).isSameAs(stored);
            verify(scenario.clinicDAO, never()).save(any(Clinic.class));
        }
    }

    @Test
    @DisplayName("should save the posted clinic once and show it when the method is update")
    void shouldSaveThePostedClinicOnce_whenTheMethodIsUpdate() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            Clinic posted = new Clinic();
            posted.setId(3);
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(posted);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.clinicDAO).save(posted);
            assertThat(scenario.request.getAttribute("clinicForm")).isSameAs(posted);
        }
    }

    @Test
    @DisplayName("should take the id from the clinic.id parameter when the posted clinic has none")
    void shouldTakeTheIdFromTheParameter_whenThePostedClinicHasNone() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            scenario.request.setParameter("clinic.id", "7");
            Clinic posted = new Clinic();
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(posted);

            action.execute();

            assertThat(posted.getId()).isEqualTo(7);
            verify(scenario.clinicDAO).save(posted);
        }
    }

    @Test
    @DisplayName("should have set the id from the clinic.id parameter by the time the clinic is saved")
    void shouldHaveTheIdSet_whenTheClinicIsSaved() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            scenario.request.setParameter("clinic.id", "7");
            AtomicReference<Integer> idWhenSaved = new AtomicReference<>();
            doAnswer(invocation -> {
                idWhenSaved.set(invocation.<Clinic>getArgument(0).getId());
                return null;
            }).when(scenario.clinicDAO).save(any(Clinic.class));
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(new Clinic());

            action.execute();

            assertThat(idWhenSaved.get()).isEqualTo(7);
        }
    }

    @Test
    @DisplayName("should keep the id the posted clinic already has")
    void shouldKeepTheClinicsOwnId_whenItAlreadyHasOne() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            scenario.request.setParameter("clinic.id", "9");
            Clinic posted = new Clinic();
            posted.setId(3);
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(posted);

            action.execute();

            assertThat(posted.getId()).isEqualTo(3);
            verify(scenario.clinicDAO).save(posted);
        }
    }

    @Test
    @DisplayName("should save with no id when the clinic.id parameter is absent")
    void shouldSaveWithNoId_whenTheParameterIsAbsent() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            Clinic posted = new Clinic();
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(posted);

            action.execute();

            assertThat(posted.getId()).isNull();
            verify(scenario.clinicDAO).save(posted);
        }
    }

    @Test
    @DisplayName("should save with no id when the clinic.id parameter is empty")
    void shouldSaveWithNoId_whenTheParameterIsEmpty() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantAdminWrite();
            scenario.request.setParameter("method", "update");
            scenario.request.setParameter("clinic.id", "");
            Clinic posted = new Clinic();
            ClinicManage2Action action = new ClinicManage2Action();
            action.setClinic(posted);

            action.execute();

            assertThat(posted.getId()).isNull();
            verify(scenario.clinicDAO).save(posted);
        }
    }
}
