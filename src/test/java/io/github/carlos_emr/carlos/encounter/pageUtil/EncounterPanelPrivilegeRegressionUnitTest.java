/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;
import java.util.Locale;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockedConstruction;
import org.mockito.MockitoAnnotations;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;
import static org.mockito.Mockito.spy;

@DisplayName("Encounter panel privilege regression")
@Tag("unit")
@Tag("encounter")
@Tag("security")
class EncounterPanelPrivilegeRegressionUnitTest extends CarlosUnitTestBase {

    private static final String ROLE_NAME = "doctor,999998";

    private AutoCloseable mocks;
    private MockedStatic<OscarRoleObjectPrivilege> rolePrivilegeMock;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private EpisodeDao episodeDao;
    @Mock private SecobjprivilegeDao secobjprivilegeDao;
    @Mock private LoggedInInfo loggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(EpisodeDao.class, episodeDao);
        registerMock(SecobjprivilegeDao.class, secobjprivilegeDao);

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        request.setParameter("curProviderNo", "999998");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Synthetic");
        provider.setLastName("Provider");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(provider);
        Secuserrole role = new Secuserrole();
        role.setRoleName("doctor");
        when(securityInfoManager.getRoles(loggedInInfo)).thenReturn(List.of(role));
        when(securityInfoManager.isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);

        response = new MockHttpServletResponse();

        rolePrivilegeMock = mockStatic(OscarRoleObjectPrivilege.class);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.providerGroup(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenCallRealMethod();
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.asciiLowerCase(org.mockito.ArgumentMatchers.any()))
                .thenCallRealMethod();
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(org.mockito.ArgumentMatchers.any()))
                .thenCallRealMethod();
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode"))
                .thenReturn(List.of());
    }

    @AfterEach
    void tearDown() throws Exception {
        if (rolePrivilegeMock != null) {
            rolePrivilegeMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should deny panel loading when eChart privilege is denied")
    void shouldDenyPanelLoading_whenEChartPrivilegeDenied() {
        request.setParameter("cmd", "episode");
        request.setParameter("demographicNo", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "123")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(false);

        EctDisplayEpisodeController action = newController(EctDisplayEpisodeController.class);

        assertThatThrownBy(() -> action.execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eChart");

        assertThat(request.getSession().getAttribute("EctSessionBean")).isNull();
        assertThat(request.getSession().getAttribute("eChartID")).isNull();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eChart", "r", "123");
        verify(securityInfoManager, never()).hasPrivilege(loggedInInfo, "_demographic", "r", "123");
        verifyNoInteractions(episodeDao);
        rolePrivilegeMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should allow panel loading when eChart privilege is granted")
    @SuppressWarnings("deprecation")
    void shouldAllowPanelLoading_whenEChartPrivilegeGranted() throws Exception {
        EctSessionBean bean = encounterSession();
        RecordingDisplayAction action = new RecordingDisplayAction();
        request.getSession().setAttribute("EctSessionBean", bean);
        request.setParameter("cmd", "episode");
        request.setParameter("demographicNo", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(true);

        String result;
        try (MockedConstruction<EctSessionBean> beans = mockConstruction(EctSessionBean.class)) {
            result = action.execute(request, response, PageRequests.messages());
        }

        assertThat(result).isEqualTo("success");
        NavBarDisplayDAO dao = (NavBarDisplayDAO) request.getAttribute("DAO");
        assertThat(action.wasInvoked()).isTrue();
        assertThat(dao).isNotNull();
        assertThat(dao.getRightHeadingID()).isEqualTo("episode");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eChart", "r", "123");
        verifyNoInteractions(episodeDao);
    }

    @Test
    @DisplayName("should reject panel loading when demographic is missing for rebuild")
    void shouldRejectPanelLoading_whenDemographicMissingForRebuild() throws Exception {
        request.setParameter("cmd", "episode");

        EctDisplayEpisodeController action = newController(EctDisplayEpisodeController.class);

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        verifyNoInteractions(securityInfoManager, episodeDao);
        rolePrivilegeMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("shouldWriteUtf8Json_whenJsonPanelRequestSucceeds")
    @SuppressWarnings("deprecation")
    void shouldWriteUtf8Json_whenJsonPanelRequestSucceeds() throws Exception {
        EctSessionBean bean = encounterSession();
        RecordingDisplayAction action = new RecordingDisplayAction();
        request.getSession().setAttribute("EctSessionBean", bean);
        request.setParameter("cmd", "episode");
        request.setParameter("demographicNo", "123");
        request.setParameter("json", "TRUE");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(true);

        String result;
        try (MockedConstruction<EctSessionBean> beans = mockConstruction(EctSessionBean.class)) {
            result = action.execute(request, response, PageRequests.messages());
        }

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("episode");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eChart", "r", "123");
        verifyNoInteractions(episodeDao);
    }

    @Test
    @DisplayName("should skip episode panel population when privilege is denied")
    void shouldSkipPanelPopulation_whenEpisodePrivilegeDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.episode", SecurityInfoManager.READ, "123"))
                .thenReturn(false);
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        boolean result = newController(EctDisplayEpisodeController.class).getInfo(encounterSession(), request, PageRequests.messages(), dao);

        assertThat(result).isTrue();
        assertThat(dao.getLeftHeading()).isEmpty();
        assertThat(dao.getRightHeadingID()).isEmpty();
        assertThat(dao.getLeftPopup()).isNull();
        assertThat(dao.getRightPopup()).isNull();
        assertThat(dao.numItems()).isZero();
        assertThat(dao.numPopUpMenuItems()).isZero();
        verifyNoInteractions(episodeDao);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_newCasemgmt.episode", SecurityInfoManager.READ, "123");
        rolePrivilegeMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should populate episode panel heading when episode privilege is granted")
    void shouldPopulateEpisodePanel_whenEpisodePrivilegeGranted() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.episode", SecurityInfoManager.READ, "123"))
                .thenReturn(true);
        when(episodeDao.findAll(123)).thenReturn(List.of());
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        EctDisplayEpisodeController action = newController(EctDisplayEpisodeController.class);

        assertThat(action.getInfo(encounterSession(), request, PageRequests.messages(), dao)).isTrue();
        assertThat(dao.getLeftHeading()).isEqualTo("Episodes");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_newCasemgmt.episode", SecurityInfoManager.READ, "123");
    }

    @Test
    @DisplayName("should skip decision support alerts panel population when privilege is denied")
    void shouldSkipPanelPopulation_whenDecisionSupportAlertsPrivilegeDenied() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.decisionSupportAlerts",
                SecurityInfoManager.READ, "123")).thenReturn(false);
        NavBarDisplayDAO dao = new NavBarDisplayDAO();

        boolean result = newController(EctDisplayDecisionSupportAlertsController.class).getInfo(encounterSession(), request, PageRequests.messages(), dao);

        assertThat(result).isTrue();
        assertThat(dao.getLeftHeading()).isEmpty();
        assertThat(dao.numItems()).isZero();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_newCasemgmt.decisionSupportAlerts",
                SecurityInfoManager.READ, "123");
        rolePrivilegeMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"record", "_pregnancy", "_newCasemgmt.pregnancy"})
    @DisplayName("should skip pregnancy panel population when privilege is denied")
    void shouldSkipPanelPopulation_whenPregnancyPrivilegeDenied(String denied) {
        request.setParameter("demographicNo", "123");
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(!denied.equals("record"));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pregnancy", "r", 123))
                .thenReturn(!denied.equals("_pregnancy"));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_newCasemgmt.pregnancy", "r", 123))
                .thenReturn(!denied.equals("_newCasemgmt.pregnancy"));
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        EctSessionBean staleSession = encounterSession();
        staleSession.demographicNo = "999";

        boolean result = newController(EctDisplayPregnancyController.class).getInfo(staleSession, request, PageRequests.messages(), dao);

        assertThat(result).isTrue();
        assertThat(dao.getLeftHeading()).isEmpty();
        assertThat(dao.getRightHeadingID()).isEmpty();
        assertThat(dao.getLeftPopup()).isNull();
        assertThat(dao.getRightPopup()).isNull();
        assertThat(dao.numItems()).isZero();
        assertThat(dao.numPopUpMenuItems()).isZero();
        verifyNoInteractions(episodeDao);
        verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 123);
        if (!denied.equals("record")) {
            verify(securityInfoManager).hasPrivilege(loggedInInfo, denied, "r", 123);
        }
        rolePrivilegeMock.verifyNoInteractions();
    }

    @Test
    void shouldRefusePregnancyPanel_whenTheRequestOmitsPatientIdentity() {
        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        EctDisplayPregnancyController action = newController(EctDisplayPregnancyController.class);
        EctSessionBean session = encounterSession();

        assertThatThrownBy(() -> action.getInfo(session, request, PageRequests.messages(), dao))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Missing required demographicNo");
        assertThat(dao.numItems()).isZero();
        assertThat(dao.numPopUpMenuItems()).isZero();
        verifyNoInteractions(securityInfoManager, episodeDao);
        rolePrivilegeMock.verifyNoInteractions();
    }

    @SuppressWarnings("deprecation")
    private EctSessionBean encounterSession() {
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "123";
        bean.appointmentNo = "456";
        return bean;
    }

    @ParameterizedTest
    @CsvSource({
        "EctDisplayDecisionSupportAlertsController,global.decisionSupportAlerts",
        "EctDisplayMeasurementsController,encounter.Index.measurements",
        "EctDisplayDxController,encounter.LeftNavBar.DxRegistry",
        "EctDisplayIssuesController,encounter.NavBar.unresolvedIssues",
        "EctDisplayResolvedIssuesController,encounter.NavBar.resolvedIssues"
    })
    void shouldResolveReviewedHeadingKey_whenEachChangedPanelBuildsItsHeading(String type, String key) throws Exception {
        var panelType = Class.forName(getClass().getPackageName() + "." + type).asSubclass(EctDisplayController.class);
        var panel = spy(newController(panelType));
        doReturn(loggedInInfo).when(panel).getLoggedInInfo(request);
        doReturn(ROLE_NAME).when(panel).getRoleNames(request);
        when(securityInfoManager.hasPrivilege(org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq("r"),
                org.mockito.ArgumentMatchers.nullable(String.class))).thenReturn(true);
        // Stop at the real translation boundary, before unrelated database population.
        var observed = new HeadingObserved();
        MessageSource texts = mock(MessageSource.class);
        when(texts.getMessage(org.mockito.ArgumentMatchers.eq(key), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(Locale.class))).thenThrow(observed);
        PageMessages messages = new PageMessages(texts, Locale.ENGLISH);
        assertThatThrownBy(() -> panel.getInfo(encounterSession(), request, messages, new NavBarDisplayDAO())).isSameAs(observed);
    }

    private static final class HeadingObserved extends AssertionError { }

    private static final class RecordingDisplayAction extends EctDisplayController {
        RecordingDisplayAction() {
            super(registered(SecurityInfoManager.class), registered(OscarAppointmentDao.class));
        }


        private boolean invoked;

        @Override
        @SuppressWarnings("deprecation")
        public boolean getInfo(EctSessionBean bean, HttpServletRequest request, PageMessages messages, NavBarDisplayDAO dao) {
            invoked = true;
            dao.setRightHeadingID("episode");
            return true;
        }

        @Override
        public String getCmd() {
            return "episode";
        }

        private boolean wasInvoked() {
            return invoked;
        }
    }

    @Test
    @DisplayName("should enforce configured module override object through SecurityInfoManager")
    @SuppressWarnings("deprecation")
    void shouldEnforceConfiguredModuleOverride_whenModuleObjectHasRows() throws Exception {
        EctSessionBean bean = encounterSession();
        RecordingDisplayAction action = new RecordingDisplayAction();
        request.getSession().setAttribute("EctSessionBean", bean);
        request.setParameter("cmd", "episode");
        request.setParameter("demographicNo", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(true);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_episode", "doctor", "o", 0)));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_episode", "r", "123")).thenReturn(false);

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(action.wasInvoked()).isFalse();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_episode", "r", "123");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_episode", "r", "123")).thenReturn(true);
        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("success");
        assertThat(action.wasInvoked()).isTrue();
    }

    @Test
    @DisplayName("should show an unconfigured module unless a patient row for it applies to this login")
    @SuppressWarnings("deprecation")
    void shouldConsultPatientModuleRows_onlyWhenTheyApplyToTheLogin() throws Exception {
        EctSessionBean bean = encounterSession();
        RecordingDisplayAction action = new RecordingDisplayAction();
        request.getSession().setAttribute("EctSessionBean", bean);
        request.setParameter("cmd", "episode");
        request.setParameter("demographicNo", "123");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // The row classification (which rows apply to this login, what an _all cap means) runs for
        // real, through every private helper; only the privilege rows themselves are supplied.
        rolePrivilegeMock.close();
        rolePrivilegeMock = mockStatic(OscarRoleObjectPrivilege.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode"))
                .thenReturn(List.of());

        // A nurse-only lock on this patient's episode module does not hide it from the doctor.
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode$123"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_episode$123", "nurse", "o", 0)));
        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("success");
        assertThat(action.wasInvoked()).isTrue();
        verify(securityInfoManager, org.mockito.Mockito.never()).hasPrivilege(loggedInInfo, "_episode", "r", "123");

        // A merged chart's _all read-only cap alone leaves the module readable.
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode$123"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_episode$123", "_all", "|or|", 0),
                        new OscarRoleObjectPrivilege.PrivilegeRow("_episode$123", "nurse", "o", 0)));
        RecordingDisplayAction capped = new RecordingDisplayAction();
        assertThat(capped.execute(request, response, PageRequests.messages())).isEqualTo("success");
        assertThat(capped.wasInvoked()).isTrue();
        verify(securityInfoManager, org.mockito.Mockito.never()).hasPrivilege(loggedInInfo, "_episode", "r", "123");

        // An _all lockout is not a read-only cap: it is enforced through SecurityInfoManager.
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode$123"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_episode$123", "_all", "o", 0)));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_episode", "r", "123")).thenReturn(false);
        RecordingDisplayAction locked = new RecordingDisplayAction();
        assertThat(locked.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(locked.wasInvoked()).isFalse();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_episode", "r", "123");
        org.mockito.Mockito.clearInvocations(securityInfoManager);

        // A row naming the doctor's role is enforced through SecurityInfoManager.
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.getPrivilegeRows("_episode$123"))
                .thenReturn(List.of(new OscarRoleObjectPrivilege.PrivilegeRow("_episode$123", "Doctor", "o", 0)));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_episode", "r", "123")).thenReturn(false);
        RecordingDisplayAction denied = new RecordingDisplayAction();
        assertThat(denied.execute(request, response, PageRequests.messages())).isEqualTo(PageSupport.NONE);
        assertThat(denied.wasInvoked()).isFalse();
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_episode", "r", "123");
    }

    @Test
    @DisplayName("should resolve live active roles via SecurityInfoManager when getRoleNames called directly")
    void shouldResolveLiveRoles_whenGetRoleNamesCalledDirectly() {
        // A stale session role must not be used while live roles are available.
        request.getSession().setAttribute("userrole", "admin");
        RecordingDisplayAction action = new RecordingDisplayAction();
        assertThat(action.getRoleNames(request)).isEqualTo("doctor,999998");
    }

    @Test
    @DisplayName("should include only assigned roles when the provider number names a role")
    void shouldOmitProviderGroup_whenProviderNumberNamesARole() {
        when(securityInfoManager.isRoleGroup("999998")).thenReturn(true);

        assertThat(new RecordingDisplayAction().getRoleNames(request)).isEqualTo("doctor");
    }

    @Test
    @DisplayName("should gate EctDisplayMeasurementsController flowsheets with optional per-flowsheet overrides")
    @SuppressWarnings("deprecation")
    void shouldGateMeasurementsFlowsheets_withOptionalPerFlowsheetOverrides() {
        EctSessionBean bean = encounterSession();
        bean.providerNo = "999998";
        var dao = new NavBarDisplayDAO();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "123")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "124")).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FlowsheetDao.class));
        var admissionDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.AdmissionDao.class);
        when(admissionDao.getCurrentAdmissions(123)).thenReturn(List.of());
        registerMock(io.github.carlos_emr.carlos.commn.dao.AdmissionDao.class, admissionDao);
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class));

        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.tracker"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(true);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.allowedUni"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(true);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.deniedUni"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(false);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.allowedDx"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(true);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.deniedDx"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(false);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.allowedProg"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(true);
        rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.deniedProg"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("123"))).thenReturn(false);

        var config = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
        when(config.getUniveralFlowsheets()).thenReturn(new java.util.ArrayList<>(List.of("allowedUni", "deniedUni")));
        when(config.getFlowsheetsFromDxCodes(org.mockito.ArgumentMatchers.any())).thenReturn(new java.util.ArrayList<>(List.of("allowedDx", "deniedDx")));
        when(config.getFlowsheetsFromPrograms(org.mockito.ArgumentMatchers.any())).thenReturn(new java.util.ArrayList<>(List.of("allowedProg", "deniedProg")));
        when(config.getDisplayName(org.mockito.ArgumentMatchers.anyString())).thenAnswer(inv -> inv.getArgument(0));

        io.github.carlos_emr.CarlosProperties props = io.github.carlos_emr.CarlosProperties.getInstance();
        String prevTracker = props.getProperty("health_tracker");
        props.setProperty("health_tracker", "true");
        try (var cfgStatic = mockStatic(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.class);
             var dxMock = mockConstruction(io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler.class,
                     (dx, ctx) -> when(dx.getActiveCodeListWithCodingSystem()).thenReturn(new Vector<>()));
             var measMock = mockConstruction(io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.class,
                     (m, ctx) -> when(m.getMeasurementsDataVector()).thenReturn(new Vector<>()))) {
            cfgStatic.when(io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig::getInstance)
                    .thenReturn(config);
            var spied = newController(EctDisplayMeasurementsController.class);
            assertThat(spied.getInfo(bean, request, PageRequests.messages(), dao)).isTrue();
            List<String> titles = new java.util.ArrayList<>();
            for (int i = 0; i < dao.numItems(); i++) {
                titles.add(dao.getItem(i).getTitle());
            }
            assertThat(titles)
                    .contains("Health Tracker", "allowedUni", "allowedDx", "allowedProg")
                    .doesNotContain("deniedUni", "deniedDx", "deniedProg");

            // The same clinician sees a different set of flowsheets in the second chart.
            bean.demographicNo = "124";
            rolePrivilegeMock.when(() -> OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                    org.mockito.ArgumentMatchers.eq(securityInfoManager), org.mockito.ArgumentMatchers.eq(loggedInInfo),
                    org.mockito.ArgumentMatchers.eq("_measurement"), org.mockito.ArgumentMatchers.eq("_flowsheet.allowedUni"),
                    org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.eq("124"))).thenReturn(true);
            var secondChart = new NavBarDisplayDAO();
            assertThat(spied.getInfo(bean, request, PageRequests.messages(), secondChart)).isTrue();
            List<String> deniedTitles = new java.util.ArrayList<>();
            for (int i = 0; i < secondChart.numItems(); i++) {
                deniedTitles.add(secondChart.getItem(i).getTitle());
            }
            // Only the grant made for chart 124 shows; chart 123's diagnosis and program grants do not carry over.
            assertThat(deniedTitles).containsExactly("allowedUni");
            bean.demographicNo = "unknown";
            var invalidChart = new NavBarDisplayDAO();
            assertThat(spied.getInfo(bean, request, PageRequests.messages(), invalidChart)).isTrue();
            assertThat(invalidChart.numItems()).isZero();
            bean.demographicNo = "123";
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "123")).thenReturn(false);
            var deniedModule = new NavBarDisplayDAO();
            assertThat(spied.getInfo(bean, request, PageRequests.messages(), deniedModule)).isTrue();
            assertThat(deniedModule.numItems()).isZero();
        } finally {
            if (prevTracker == null) {
                props.remove("health_tracker");
            } else {
                props.setProperty("health_tracker", prevTracker);
            }
        }
    }

    @Test
    @DisplayName("should fall back to session role string when direct login lacks provider and allow blank cmd")
    void shouldFallbackToSessionRolesAndAllowBlankCmd_whenDirectLoginLacksProvider() throws Exception {
        RecordingDisplayAction action = new RecordingDisplayAction();
        LoggedInInfo incomplete = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), incomplete);
        assertThat(action.getRoleNames(request)).isEqualTo("doctor,999998");

        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        var blankCmdAction = new EctDisplayController(registered(SecurityInfoManager.class), registered(OscarAppointmentDao.class)) {
            @Override
            public boolean getInfo(EctSessionBean bean, HttpServletRequest req, PageMessages messages, NavBarDisplayDAO dao) {
                return true;
            }

            @Override
            public String getCmd() {
                return "   ";
            }
        };
        request.setParameter("cmd", "   ");
        request.setParameter("demographicNo", "123");
        request.getSession().setAttribute("EctSessionBean", encounterSession());
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", "123")).thenReturn(true);
        assertThat(blankCmdAction.execute(request, response, PageRequests.messages())).isEqualTo("success");
    }
}
