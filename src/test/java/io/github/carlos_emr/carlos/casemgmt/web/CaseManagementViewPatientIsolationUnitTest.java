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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.mockito.Mockito.spy;

/**
 * The chart view action takes its patient from the request alone (issue #4673). It used to fall
 * back to a session attribute holding the chart opened last in any window of the login whenever a
 * request named no patient or an invalid one, so a CPP note list or a note search from one window
 * read the other window's patient and a Disease Registry add wrote to it. It also kept a patient's
 * draft-restore signal under one name per login, so opening another chart consumed it. The
 * Disease Registry add, which no page calls, also answered a GET with no privilege check.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Case management view patient isolation")
class CaseManagementViewPatientIsolationUnitTest extends CarlosUnitTestBase {
    private CaseManagementViewController action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private CaseManagementManager manager;
    private SecurityInfoManager security;
    private LoggedInInfo user;
    private ClientImageManager images;
    private DemographicDao patients;

    @BeforeEach
    void prepare() {
        registerMock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class,
                new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService(
                        mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class)));
        session = new MockHttpSession();
        request = new MockHttpServletRequest();
        request.setSession(session);
        response = new MockHttpServletResponse();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "4249");
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        images = mock(ClientImageManager.class);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), nullable(String.class)))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt())).thenReturn(true);
        io.github.carlos_emr.carlos.model.security.Secuserrole doctorRole = new io.github.carlos_emr.carlos.model.security.Secuserrole();
        doctorRole.setRoleName("doctor");
        when(security.getRoles(user)).thenReturn(List.of(doctorRole));
        // What the action used to fall back to: the other window's chart, opened last.
        session.setAttribute("casemgmt_DemoNo", "202");
        patients = mock(DemographicDao.class);
        Demographic authorized = new Demographic();
        authorized.setFirstName("Authorized");
        authorized.setLastName("patient");
        when(patients.getClientByDemographicNo(101)).thenReturn(authorized);
        action = spy(newController(CaseManagementViewController.class, manager, images, security, patients));
    }

    @Test
    void shouldUseTheAuthenticatedProviderForBothIssuesTabsAndTheEFormTimeline() {
        createAndRegisterMock(IssueDAO.class);
        createAndRegisterMock(CaseManagementNoteDAO.class);
        createAndRegisterMock(SecUserRoleDao.class);
        createAndRegisterMock(GroupNoteDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(CaseManagementIssueNotesDao.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(BillingONCHeader1Dao.class);
        createAndRegisterMock(NoteService.class);
        createAndRegisterMock(TicklerManager.class);
        createAndRegisterMock(RolesManager.class);
        createAndRegisterMock(ProgramManager.class);
        createAndRegisterMock(AdmissionManager.class);
        registerMock(CaseManagementManager.class, manager);
        registerMock(ClientImageManager.class, images);
        registerMock(SecurityInfoManager.class, security);
        when(user.getLoggedInProviderNo()).thenReturn("HAR100");
        try (var eforms = mockStatic(EFormUtil.class); var paperForms = mockStatic(EctFormData.class)) {
            var chart = newController(CaseManagementViewController.class);
            chart.setHideActiveIssue("true");
            chart.setFilter_roles(new String[]{"a"});
            ReflectionTestUtils.invokeMethod(chart, "viewCurrentIssuesTab_oldCme", request, user, "101", "0");
            ReflectionTestUtils.invokeMethod(chart, "viewCurrentIssuesTab_newCme", request, user, "101", "0");
            verify(manager).getIssues(101, false);
            verify(manager).getIssues(101, null);
            assertThat(request.getAttribute("Issues")).isNotNull();
            assertThat(request.getAttribute("cme_issues")).isNotNull();

            eforms.when(() -> EFormUtil.listPatientEForms(user, EFormUtil.DATE, EFormUtil.CURRENT, "101", null))
                    .thenReturn(new ArrayList<>());
            paperForms.when(() -> EctFormData.getGroupedPatientFormsFromAllTables(any(), eq(101))).thenReturn(new ArrayList<>());
            ReflectionTestUtils.invokeMethod(chart, "viewCurrentIssuesTab_newCmeNotes", request, "101", "0");
            eforms.verify(() -> EFormUtil.listPatientEForms(user, EFormUtil.DATE, EFormUtil.CURRENT, "101", null));
        }
    }

    @Test
    void shouldRefuseRegistryWriteBeforeAnyRead_whenTheRegistryPrivilegeIsMissing() {
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        when(security.hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, "101")).thenReturn(false);

        assertThatThrownBy(() -> action.addToDx(request, response)).isInstanceOf(SecurityException.class);
        verify(security).hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, "101");
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"GET,save", "HEAD,save", "GET,saveAndExit",
            "HEAD,saveAndExit", "GET,patientCPPSave", "HEAD,patientCPPSave"})
    void shouldRefuseAllCppWrites_whenRequestUsesGetOrHead(String method, String operation) throws Exception {
        request.setMethod(method);
        request.setParameter("demographicNo", "101");
        String result = switch (operation) {
            case "save" -> action.save(request, response);
            case "saveAndExit" -> action.saveAndExit(request, response);
            default -> action.patientCPPSave(request, response);
        };
        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseCppWrite_whenPatientRecordAccessIsDenied() {
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        assertThatThrownBy(() -> action.save(request, response)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> action.patientCPPSave(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldBindCppIdentityFromStorage_whenSubmittedIdentityNamesAnotherPatient() throws Exception {
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        var existing = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP();
        existing.setId(11L);
        existing.setDemographic_no("101");
        when(manager.getCPP("101")).thenReturn(existing);
        var submitted = new io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP();
        submitted.setId(22L);
        submitted.setDemographic_no("202");
        doReturn(submitted).when(action).getCpp();
        action.save(request, response);
        assertThat(submitted.getId()).isEqualTo(11L);
        assertThat(submitted.getDemographic_no()).isEqualTo("101");
        verify(manager).saveCPP(submitted, "4249");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0100000000"})
    void shouldReachChartDomainValidation_whenPatientFitsTheDatabaseIntegerRange(String patient) throws Exception {
        request.setParameter("demographicNo", patient);
        String canonical = Integer.toString(Integer.parseInt(patient));

        assertThat(action.view(request, response)).isEqualTo("domain-error");

        verify(manager).isClientInProgramDomain("4249", canonical);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldRefuseNoteReads_whenPatientPrivilegeIsDenied() {
        request.setParameter("demographicNo", "101");
        when(security.hasPrivilege(user, "_eChart", "r", "101")).thenReturn(false);
        assertThatThrownBy(() -> action.listNotes(request, response)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> action.viewNotesOpt(request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(manager);
    }

    static Stream<Arguments> refusedChartReadPermissions() {
        return Stream.of("view", "viewNotes").flatMap(operation ->
                Stream.of("_eChart", "_casemgmt.notes", "record lock")
                        .map(denial -> Arguments.of(operation, denial)));
    }

    @ParameterizedTest
    @MethodSource("refusedChartReadPermissions")
    void shouldRefuseBeforeDomainOrClinicalReads_whenChartReadPermissionIsDenied(String operation, String denial) {
        request.setParameter("demographicNo", "00101");
        action.setDemographicNo("202");
        if ("record lock".equals(denial)) {
            when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        } else {
            when(security.hasPrivilege(user, denial, "r", "101")).thenReturn(false);
        }

        assertThatThrownBy(() -> readChart(operation)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(manager, images, patients);
        assertThat(request.getAttribute("casemgmt_demoName")).isNull();
        assertThat(request.getAttribute("notesToDisplay")).isNull();
        assertThat(request.getAttribute("cpp")).isNull();
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
    }

    static Stream<Arguments> invalidChartReadPatients() {
        return Stream.of("view", "viewNotes").flatMap(operation ->
                Stream.of(null, "", "0", "202abc", "2147483648")
                        .map(patient -> Arguments.of(operation, patient)));
    }

    @ParameterizedTest
    @MethodSource("invalidChartReadPatients")
    void shouldRefuseBeforeAuthorizationOrDataReads_whenTheChartPatientIsInvalid(String operation, String patient) throws Exception {
        if (patient != null) request.setParameter("demographicNo", patient);
        action.setDemographicNo("202");

        assertThat(readChart(operation)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(security, manager, images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"view", "viewNotes"})
    void shouldRefuseBeforeAuthorizationOrDataReads_whenChartPatientAliasesConflict(String operation) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("demographic_no", "202");

        assertThat(readChart(operation)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(security, manager, images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"view", "viewNotes"})
    void shouldRefuseBeforeDomainOrClinicalReads_whenTheChartLoginIsMissing(String operation) {
        request.setParameter("demographicNo", "101");
        LoggedInInfo.setLoggedInInfoIntoSession(session, null);

        assertThatThrownBy(() -> readChart(operation)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(manager, images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"view", "viewNotes"})
    void shouldReadOnlyTheCanonicalRequestPatient_whenChartAndRecordReadAccessAreGranted(String operation) throws Exception {
        request.setParameter("demographicNo", "00101");
        request.setParameter("demographic_no", "101");
        action.setDemographicNo("202");
        request.setParameter("tab", "Client History");
        request.setParameter("offset", "1");
        request.setParameter("numToReturn", "5");
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        when(manager.getNotesWithLimit("101", 1, 5)).thenReturn(List.of());
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(readChart(operation)).isEqualTo("viewNotes".equals(operation) ? "ajaxDisplayNotes" : "page.casemgmt.view");
        }

        assertThat(response.getStatus()).isEqualTo(200);
        verify(security).hasPrivilege(user, "_eChart", "r", "101");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
        verify(manager).isClientInProgramDomain("4249", "101");
        verify(manager, never()).isClientInProgramDomain(anyString(), eq("202"));
        if ("viewNotes".equals(operation)) {
            verify(manager).getNotesWithLimit("101", 1, 5);
            assertThat(request.getAttribute("notesToDisplay")).isEqualTo(List.of());
            verifyNoInteractions(images);
        } else {
            verify(manager).getCPP("101");
            verify(manager).getAllergies("101");
            verify(images).getClientImage(101);
            assertThat(request.getAttribute("casemgmt_demoName")).isEqualTo("Authorized patient");
        }
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldOpenCurrentIssuesWithTheAuthorizedLogin_forEitherCaseManagementMode(boolean newCaseManagement) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("tab", "Current Issues");
        session.setAttribute("newCaseManagement", String.valueOf(newCaseManagement));
        if (newCaseManagement) {
            Demographic header = new Demographic();
            header.setDemographicNo(101);
            when(createAndRegisterMock(DemographicManager.class).getDemographicWithExt(user, 101)).thenReturn(header);
        }
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        doNothing().when(action).viewCurrentIssuesTab_newCme(any(), any(), anyString(), nullable(String.class));
        doNothing().when(action).viewCurrentIssuesTab_oldCme(any(), any(), anyString(), nullable(String.class));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));

        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(action.view(request, response)).isEqualTo(newCaseManagement ? "page.newcasemgmt.view" : "page.casemgmt.view");
        }

        // The tab gets the same login view() authorized for patient 101, not a second read of the session.
        if (newCaseManagement) {
            verify(action).viewCurrentIssuesTab_newCme(any(), same(user), eq("101"), nullable(String.class));
            verify(action, never()).viewCurrentIssuesTab_oldCme(any(), any(), anyString(), nullable(String.class));
        } else {
            verify(action).viewCurrentIssuesTab_oldCme(any(), same(user), eq("101"), nullable(String.class));
            verify(action, never()).viewCurrentIssuesTab_newCme(any(), any(), anyString(), nullable(String.class));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseBeforeDispatchingTheLayout_whenGeneralOrPatientHeaderReadIsDenied(boolean generalRead)
            throws Exception {
        DemographicManagerImpl demographics = new DemographicManagerImpl();
        injectDependency(demographics, "securityInfoManager", security);
        injectDependency(demographics, "demographicDao", patients);
        registerMock(DemographicManager.class, demographics);
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(generalRead);
        when(security.hasPrivilege(user, "_demographic", "r", 101)).thenReturn(!generalRead);

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(403);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        verify(security).hasPrivilege(user, "_demographic", "r", null);
        verify(security, generalRead ? times(1) : never()).hasPrivilege(user, "_demographic", "r", 101);
        verify(patients, never()).getDemographicById(anyInt());
        verify(patients, never()).getClientByDemographicNo(anyInt());
        verifyNoInteractions(images);
    }

    @Test
    void shouldRedirectBeforeRendering_whenTheRequestedPatientNoLongerExists() throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        when(demographics.getDemographicWithExt(user, 101)).thenReturn(null);

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(302);
        assertThat(reply.getRedirectedUrl()).isEqualTo(PageServletFixture.CONTEXT_PATH + "/casemgmt/ViewError");
        assertThat(reply.getForwardedUrl()).isNull();
        assertThat(request.getAttribute("chartHeaderPatient")).isNull();
        verify(demographics).getDemographicWithExt(user, 101);
        verify(patients, never()).getClientByDemographicNo(anyInt());
        verifyNoInteractions(images);
    }

    @Test
    void shouldPrepareTheRequestedPatientsHeader_beforeDispatchingTheNewLayout() throws Exception {
        Demographic header = new Demographic();
        header.setDemographicNo(101);
        header.setFirstName("FAKE");
        header.setLastName("Requested");
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        when(demographics.getDemographicWithExt(user, 101)).thenReturn(header);

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(200);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp");
        assertThat(request.getAttribute("chartHeaderPatient")).isSameAs(header);
        assertThat(request.getAttribute("casemgmt_demoName")).isEqualTo("FAKE Requested");
        verify(patients, never()).getClientByDemographicNo(anyInt());
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
        verify(demographics).getDemographicWithExt(user, 101);
    }

    @ParameterizedTest
    @CsvSource({
            "false, , , 200, encounterLayout.jsp",
            "true, ajaxView, , 200, ChartNotes.jsp",
            "true, , patientCppPrintPreview, 200, client_history_printPreview.jsp",
            "true, unknown, , 400,"
    })
    void shouldLeaveOtherChartOutcomesAlone(String newLayout, String part, String method,
                                           int status, String page) throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        session.setAttribute("newCaseManagement", newLayout);
        if (part != null) request.setParameter("ajaxview", part);
        if (method != null) request.setParameter("method", method);

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(status);
        assertThat(reply.getForwardedUrl()).isEqualTo(page == null ? null : "/WEB-INF/jsp/casemgmt/" + page);
        verify(demographics, never()).getDemographicWithExt(any(), anyInt());
        if (!"ajaxView".equals(part)) verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRedirectBeforeReadingThePatientOrConsent_whenTheSelectedRoleCannotOpenNotes(boolean consentRefused)
            throws Exception {
        // Both roles are active. Only doctor has the notes grant, and it is not selected for this session.
        var doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        var receptionist = new Secuserrole();
        receptionist.setRoleName("receptionist");
        when(security.getRoles(user)).thenReturn(List.of(doctor, receptionist));
        session.setAttribute("userrole", "receptionist");
        request.setParameter("ajaxview", "ajaxView");
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        if (consentRefused) {
            when(demographics.getDemographicExt(user, 101, "informedConsent"))
                    .thenThrow(new SecurityException("FAKE consent read refused"));
        }

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(302);
        assertThat(reply.getRedirectedUrl()).isEqualTo(PageServletFixture.CONTEXT_PATH + "/securityError?type=_casemgmt.notes");
        assertThat(reply.getForwardedUrl()).isNull();
        assertThat(request.getAttribute("chartNotesPatient")).isNull();
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
        verify(manager).isClientInProgramDomain("4249", "101");
        verifyNoInteractions(demographics, patients, images);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAnswerTheNotesReadRefusalBeforeDispatchingTheFragment(boolean consent) throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        SecurityException refusal = new SecurityException("FAKE chart read refused");
        if (consent) {
            when(demographics.getDemographicExt(user, 101, "informedConsent")).thenThrow(refusal);
        } else {
            when(demographics.getDemographic(user, 101)).thenThrow(refusal);
        }
        request.setParameter("ajaxview", "ajaxView");

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(403);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        assertThat(request.getAttribute("chartNotesPatient")).isNull();
        verify(demographics).getDemographic(user, 101);
        verify(demographics, consent ? times(1) : never()).getDemographicExt(user, 101, "informedConsent");
        verify(patients, never()).getClientByDemographicNo(anyInt());
        verifyNoInteractions(images);
        verify(demographics, never()).getDemographicWithExt(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"demographicNo, YES", "demographic_no, no", "demographicNo, "})
    void shouldPrepareOnlyThisPatientsNotes_beforeRenderingTheFragment(String alias, String answer)
            throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setFirstName("FAKE");
        patient.setLastName("Requested");
        when(demographics.getDemographic(user, 101)).thenReturn(patient);
        DemographicExt extension = null;
        if (answer != null) {
            extension = new DemographicExt();
            extension.setValue(answer);
            when(demographics.getDemographicExt(user, 101, "informedConsent")).thenReturn(extension);
        }
        request.setParameter("ajaxview", "ajaxView");

        MockHttpServletResponse reply = openChart(alias, "00101");

        assertThat(reply.getStatus()).isEqualTo(200);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/ChartNotes.jsp");
        assertThat(request.getAttribute("chartNotesPatient")).isNotNull()
                .extracting("patientNo", "demographic", "informedConsent").containsExactly(101, patient, extension);
        assertThat(request.getAttribute("casemgmt_demoName")).isEqualTo("FAKE Requested");
        assertThat(session.getAttribute("chartNotesPatient")).isNull();
        verify(patients, never()).getClientByDemographicNo(anyInt());
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
        verify(demographics).getDemographic(user, 101);
        verify(demographics).getDemographicExt(user, 101, "informedConsent");
        verify(demographics, never()).getDemographicWithExt(any(), anyInt());
    }

    @Test
    void shouldKeepAnUnexpectedNotesReadFailureAsAServerError() throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        when(demographics.getDemographic(user, 101)).thenThrow(new IllegalStateException("FAKE read failed"));
        request.setParameter("ajaxview", "ajaxView");

        MockHttpServletResponse reply = openChart();

        assertThat(reply.getStatus()).isEqualTo(500);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
        assertThat(request.getAttribute("chartNotesPatient")).isNull();
        verify(demographics).getDemographic(user, 101);
        verify(demographics, never()).getDemographicExt(user, 101, "informedConsent");
    }

    private MockHttpServletResponse openChart() throws Exception {
        return openChart("demographicNo", "101");
    }

    private MockHttpServletResponse openChart(String alias, String patient) throws Exception {
        var notesGrant = new SecObjPrivilege();
        notesGrant.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.notes"));
        notesGrant.setPrivilege("r");
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(List.of("_casemgmt.notes"))).thenReturn(List.of(notesGrant));
        request.setMethod("POST");
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath("/CaseManagementView");
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + "/CaseManagementView");
        request.setParameter(alias, patient);
        request.setParameter("newCaseManagement", "true");
        request.setParameter("tab", "Allergies");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        try (PageServletFixture pages = PageServletFixture.with(security, CaseManagementViewController.class,
                () -> newController(CaseManagementViewController.class, manager, images, security, patients));
             var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            return pages.send(request);
        }
    }

    private String readChart(String operation) throws Exception {
        return "viewNotes".equals(operation) ? action.viewNotes(request, response) : action.view(request, response);
    }

    @Test
    void shouldRefuseWithoutWritingAnyPatient_whenADiseaseRegistryAddNamesNoPatient() throws Exception {
        request.setMethod("POST");
        request.setParameter("issue_code", "73");

        assertThat(action.addToDx(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).saveToDx(any(), any(), any(), any(), anyBoolean());
        verify(manager, never()).saveToDx(any(), any(), any());
    }

    @Test
    void shouldRefuseWithoutWritingAnyPatient_whenADiseaseRegistryAddNamesAnInvalidPatient() throws Exception {
        request.setMethod("POST");
        request.setParameter("demographicNo", "202abc");
        request.setParameter("issue_code", "73");

        assertThat(action.addToDx(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).saveToDx(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void shouldRefuseWithoutWriting_whenADiseaseRegistryAddIsNotPosted() throws Exception {
        request.setMethod("GET");
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "73");

        assertThat(action.addToDx(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(manager, never()).saveToDx(any(), any(), any(), any(), anyBoolean());
        verifyNoInteractions(security);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"registry write privilege", "patient record access"})
    void shouldRefuseWithoutWriting_whenTheUserMayNotWriteThePatientsRegistry(String deniedBy) {
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "73");
        if ("registry write privilege".equals(deniedBy)) {
            when(security.hasPrivilege(user, "_dxresearch", "w", "101")).thenReturn(false);
        } else {
            when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        }

        assertThatThrownBy(() -> action.addToDx(request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_dxresearch)");

        verify(manager, never()).saveToDx(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void shouldAddToTheNamedPatientsRegistry_whenPostedByAUserWhoMayWriteIt() throws Exception {
        request.setMethod("POST");
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "73");
        doReturn("view").when(action).view(any(), any());

        assertThat(action.addToDx(request, response)).isEqualTo("view");

        verify(manager).saveToDx(eq(user), eq("101"), eq("73"), nullable(String.class), eq(false));
        verify(manager, never()).saveToDx(any(), eq("202"), any(), any(), anyBoolean());
    }

    @Test
    void shouldRefuseWithoutReadingNotes_whenACppNoteListNamesNoPatient() throws Exception {
        request.setParameter("issue_code", "SocHistory");

        assertThat(action.listNotes(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "blank"})
    void shouldReturnBadRequest_whenTheCppIssueSelectionIsIncomplete(String selection) throws Exception {
        request.setParameter("demographicNo", "101");
        if ("empty".equals(selection)) {
            request.setParameter("issue_code", new String[0]);
        } else if ("blank".equals(selection)) {
            request.setParameter("issue_code", " ");
        }

        assertThat(action.listNotes(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldReturnForbidden_whenTheGenericIssueReadIsDenied() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "SocHistory");
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        var overrideRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        overrideRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_SocHistory"));
        overrideRow.setPrivilege("o");
        overrideRow.setPriority(0);
        when(privilegeDao.findByObjectNames(List.of("_SocHistory"))).thenReturn(List.of(overrideRow));
        when(security.hasPrivilege(user, "_SocHistory", "r", "101")).thenReturn(false);

        assertThat(action.listNotes(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(security).hasPrivilege(user, "_SocHistory", "r", "101");
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({
            "OMeds,_newCasemgmt.otherMeds",
            "RiskFactors,_newCasemgmt.riskFactors",
            "FamHistory,_newCasemgmt.familyHistory",
            "MedHistory,_newCasemgmt.medicalHistory"
    })
    void shouldCompleteForbiddenResponse_whenACppListPrivilegeIsMissing(String code, String privilege) throws Exception {
        request.setMethod("POST");
        request.setParameter("method", "listNotes");
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", new String[]{"SocHistory", code});
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        when(security.hasPrivilege(user, privilege, "r", "101")).thenReturn(false);

        assertThat(action.execute(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getAttribute("Notes")).isNull();
        verify(security).hasPrivilege(user, privilege, "r", "101");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldAuthorizeTheStoredCppCode_beforeReadingTheNotesForItsId() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "MedHistory ");
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        var issue = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        issue.setCode("MedHistory");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of(issue));
        when(security.hasPrivilege(user, "_newCasemgmt.medicalHistory", "r", "101")).thenReturn(false);

        assertThat(action.listNotes(request, response)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getAttribute("Notes")).isNull();
        verify(manager, never()).getActiveNotes(anyString(), any(String[].class));
    }

    @Test
    void shouldKeepVisibleNoteOrderAndNewestExtensionsPerNote_withoutReadingThemAgain() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "SocHistory");
        var privilegeDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        var issue = new Issue();
        issue.setId(73L);
        issue.setCode("SocHistory");
        issue.setDescription("Social history");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of(issue));
        var visible = new CaseManagementNote();
        visible.setId(10L);
        var hidden = new CaseManagementNote();
        hidden.setId(20L);
        var empty = new CaseManagementNote();
        empty.setId(30L);
        empty.setExtend(null);
        var last = new CaseManagementNote();
        last.setId(40L);
        var older = extension(visible, 1L);
        var newer = extension(visible, 2L);
        extension(hidden, 3L);
        var lastExtension = extension(last, 4L);
        var candidates = List.of(visible, hidden, empty, last);
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(candidates);
        when(manager.filterNotes(eq(user), eq("4249"), same(candidates), anyString()))
                .thenReturn(List.of(visible, empty, last));

        assertThat(action.listNotes(request, response)).isEqualTo("listNotes");
        assertThat(request.getAttribute("NoteExts")).isEqualTo(List.of(newer, older, lastExtension));
        verify(manager, never()).getExtByNote(any());
    }

    private static CaseManagementNoteExt extension(CaseManagementNote note, long id) {
        var extension = new CaseManagementNoteExt();
        extension.setNoteId(note.getId());
        extension.setId(id);
        extension.setKeyVal(CaseManagementNoteExt.PROBLEMDESC);
        note.getExtend().add(extension);
        return extension;
    }

    @Test
    void shouldEncodeCppIssueFieldsIndependently_whenClinicalTextContainsDelimiters() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        request.setParameter("issue_code", new String[]{"MedHistory", "MedHistory", "normal"});
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        var first = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        first.setId(73L);
        first.setCode("A&B;#+é");
        first.setDescription("<unsafe>; plus+ space");
        var second = new io.github.carlos_emr.carlos.casemgmt.model.Issue();
        second.setId(74L);
        second.setCode("normal");
        second.setDescription("plain");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of(first, second));
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(List.of());

        when(security.hasPrivilege(user, "_newCasemgmt.medicalHistory", "r", "101")).thenReturn(true);
        assertThat(action.listNotes(request, response)).isEqualTo("listNotes");

        assertThat(request.getAttribute("cppIssue")).isEqualTo(
                "73;A%26B%3B%23%2B%C3%A9;%3Cunsafe%3E%3B%20plus%2B%20space;74;normal;plain");
        assertThat(request.getAttribute("issueIds")).isEqualTo("73,74");
        verify(manager).getActiveNotes("101", new String[]{"73", "74"});
        verify(security, org.mockito.Mockito.atLeastOnce()).isAllowedAccessToPatientRecord(user, 101);
    }

    @Test
    void shouldRefuseWithoutSearching_whenTheSearchLoginIsMissing() {
        request.setParameter("method", "search");
        request.setParameter("demographicNo", "101");
        LoggedInInfo.setLoggedInInfoIntoSession(session, null);

        // The address refuses it, before the provider is looked up.
        assertThatThrownBy(() -> PageRequests.answer(action, "execute", security, request, response)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseWithoutSearching_whenANoteSearchNamesNoPatient() throws Exception {
        assertThat(action.search(request, response)).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(manager, never()).search(any());
    }

    @Test
    void shouldResolveTheRequestsPatient_whenTheRequestNamesOne() {
        request.setParameter("demographicNo", "0101");

        assertThat(action.getDemographicNo(request)).isEqualTo("101");
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
    }

    @Test
    void shouldOfferThisChartsDraftRestore_whenAnotherChartSignalledItsOwnRestore() {
        session.setAttribute(ChartSessionKeys.draftRestoring("202"), "true");

        assertThat(CaseManagementViewController.offersDraftRestore(session, "101")).isTrue();

        assertThat(session.getAttribute(ChartSessionKeys.draftRestoring("202"))).isEqualTo("true");
    }

    @Test
    void shouldWithholdTheRestoreOnce_whenThisChartsEditorIsRestoringItsDraft() {
        session.setAttribute(ChartSessionKeys.draftRestoring("101"), "true");

        assertThat(CaseManagementViewController.offersDraftRestore(session, "101")).isFalse();
        assertThat(CaseManagementViewController.offersDraftRestore(session, "101")).isTrue();
    }

    @Test
    void shouldHonorPriorityNoRightsAndHandleBlankOrEmptyActiveRoles_inCaseManagementView() throws Exception {
        var privilegeDao = mock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class, privilegeDao);
        var denyRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        denyRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("restricted", "_newCasemgmt.medicalHistory"));
        denyRow.setPrivilege("o");
        denyRow.setPriority(1);
        var grantRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        grantRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_newCasemgmt.medicalHistory"));
        grantRow.setPrivilege("x");
        grantRow.setPriority(0);
        when(privilegeDao.findByObjectNames(List.of("_newCasemgmt.medicalHistory"))).thenReturn(List.of(denyRow, grantRow));
        when(privilegeDao.findByObjectNames(List.of("_other"))).thenReturn(List.of());

        assertThat(action.hasPrivilege("_newCasemgmt.medicalHistory", "doctor,restricted")).isFalse();
        assertThat(action.hasPrivilege("_newCasemgmt.medicalHistory", "doctor")).isTrue();

        // Blank active role names should not prevent opening the notes list.
        var blankRole = new io.github.carlos_emr.carlos.model.security.Secuserrole();
        blankRole.setRoleName("   ");
        when(security.getRoles(user)).thenReturn(List.of(blankRole));
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        request.setParameter("issue_code", "other");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of());
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(List.of());
        assertThat(action.listNotes(request, response)).isEqualTo("listNotes");

    }
}
