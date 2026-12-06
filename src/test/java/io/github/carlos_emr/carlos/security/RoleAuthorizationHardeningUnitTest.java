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
package io.github.carlos_emr.carlos.security;

import java.util.List;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientRestrictionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramQueueManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.PMmodule.service.VacancyTemplateManager;
import io.github.carlos_emr.carlos.PMmodule.web.admin.ProgramManager2Action;
import io.github.carlos_emr.carlos.billings.ca.on.web.ViewBillingReportCenter2Action;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies exact live active role matching (rejecting substring matches such as
 * {@code clinic_administrator} or {@code pseudo_doctor} and ignoring stale
 * {@code session["userrole"]}) across {@link ViewBillingReportCenter2Action} and
 * {@link ProgramManager2Action}.
 *
 * @since 2026-12-05
 */
@DisplayName("Exact Live Role Authorization Hardening Tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
class RoleAuthorizationHardeningUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999901";

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        loggedInInfo.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.getSession().setAttribute("user", PROVIDER_NO);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    private static Secuserrole role(String roleName) {
        Secuserrole r = new Secuserrole();
        r.setProviderNo(PROVIDER_NO);
        r.setRoleName(roleName);
        r.setActiveyn(1);
        return r;
    }

    @Nested
    @DisplayName("ViewBillingReportCenter2Action exact role dispatch")
    class ViewBillingReportCenterTests {

        private ReportProviderDao reportProviderDao;

        @BeforeEach
        void setUpBilling() {
            reportProviderDao = createAndRegisterMock(ReportProviderDao.class);
            when(reportProviderDao.findByAction("ohipreport")).thenReturn(List.of());
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                    .thenReturn(true);
        }

        @ParameterizedTest
        @ValueSource(strings = {"clinic_administrator", "non_admin", "subadmin", "pseudo_doctor", "doctor_assistant"})
        @DisplayName("should not route custom substring role names to newReport")
        void shouldNotRouteToNewReport_whenRoleOnlyContainsAdminOrDoctorAsSubstring(String customRole) throws Exception {
            // Even if session["userrole"] contains "admin,doctor", live active roles govern routing.
            request.getSession().setAttribute("userrole", "admin,doctor");
            when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(role(customRole)));

            String result = new ViewBillingReportCenter2Action(securityInfoManager, reportProviderDao).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        }

        @ParameterizedTest
        @ValueSource(strings = {"admin", "doctor", " ADMIN ", "Doctor"})
        @DisplayName("should route exact active admin or doctor roles to newReport")
        void shouldRouteToNewReport_whenExactActiveAdminOrDoctorHeld(String activeRoleName) throws Exception {
            request.getSession().setAttribute("userrole", "receptionist");
            when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(role(activeRoleName)));

            String result = new ViewBillingReportCenter2Action(securityInfoManager, reportProviderDao).execute();

            assertThat(result).isEqualTo("newReport");
        }
    }

    @Nested
    @DisplayName("ProgramManager2Action exact live admin check")
    class ProgramManagerListTests {

        private ProgramManager programManager;
        private FacilityDao facilityDao;

        @BeforeEach
        void setUpProgramManager() {
            createAndRegisterMock(ClientRestrictionManager.class);
            createAndRegisterMock(AdmissionManager.class);
            programManager = createAndRegisterMock(ProgramManager.class);
            createAndRegisterMock(ProviderManager.class);
            createAndRegisterMock(ProgramQueueManager.class);
            createAndRegisterMock(RolesManager.class);
            createAndRegisterMock(VacancyTemplateManager.class);
            createAndRegisterMock(TicklerManager.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.FunctionalCentreDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.VacancyTemplateDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.CriteriaDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.CriteriaTypeOptionDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.WaitlistDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao.class);
            createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.VacancyClientMatchDao.class);
            facilityDao = createAndRegisterMock(FacilityDao.class);
            when(facilityDao.findAll(null)).thenReturn(List.of());
            when(programManager.getAllPrograms()).thenReturn(List.of(new Program()));
            when(programManager.getProgramDomain(PROVIDER_NO)).thenReturn(List.of());
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_pmm"), eq("r"), isNull()))
                    .thenReturn(true);
        }

        @ParameterizedTest
        @ValueSource(strings = {"subadmin", "non_admin", "clinic_administrator", "receptionist"})
        @DisplayName("should scope program list to provider domain when role only contains admin as substring")
        void shouldScopeToProviderDomain_whenRoleIsNotExactAdmin(String customRole) {
            request.getSession().setAttribute("userrole", "admin");
            when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(role(customRole)));

            ProgramManager2Action action = new ProgramManager2Action();
            String result = action.list();

            assertThat(result).isEqualTo("list");
            verify(programManager).getProgramDomain(PROVIDER_NO);
            verify(programManager, never()).getAllPrograms();
        }

        @Test
        @DisplayName("should return all programs when provider holds exact active admin role")
        void shouldReturnAllPrograms_whenProviderHoldsExactActiveAdminRole() {
            request.getSession().setAttribute("userrole", "doctor");
            when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(role("admin")));

            ProgramManager2Action action = new ProgramManager2Action();
            String result = action.list();

            assertThat(result).isEqualTo("list");
            verify(programManager).getAllPrograms();
            verify(programManager, never()).getProgramDomain(any());
        }

        @Test
        @DisplayName("should fall back to session user when LoggedInInfo has no provider number")
        void shouldFallbackToSessionUser_whenLoggedInInfoLacksProviderNo() {
            LoggedInInfo noProviderInfo = new LoggedInInfo();
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), noProviderInfo);
            when(securityInfoManager.hasPrivilege(eq(noProviderInfo), eq("_pmm"), eq("r"), isNull()))
                    .thenReturn(true);
            when(securityInfoManager.getRoles(noProviderInfo)).thenReturn(List.of());

            ProgramManager2Action action = new ProgramManager2Action();
            String result = action.list();

            assertThat(result).isEqualTo("list");
            verify(programManager).getProgramDomain(PROVIDER_NO);
            verify(programManager, never()).getAllPrograms();
        }
    }
}
