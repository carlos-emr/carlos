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
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicManagerImpl;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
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
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.util.Arrays;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The addresses of the chart take their patient from the request alone (issue #4673). The chart opened
 * last in any window of the login must not stand in for a request that names no patient or an invalid
 * one: a CPP box or a note search of one window would read the patient of the other, and an addition to
 * the Disease Registry would be written to that patient. The signal that a draft is being restored
 * belongs to one patient too, so that opening another chart does not consume it.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@Tag("casemgmt")
@DisplayName("Case management view patient isolation")
class CaseManagementViewPatientIsolationUnitTest extends CarlosUnitTestBase {
    private static final String CHART = "/CaseManagementView";
    private static final String HISTORY = "/CaseManagementViewClientHistorySave";
    private static final String HISTORY_PREVIEW = "/CaseManagementViewClientHistoryPrintPreview";
    private static final String SEARCH = "/CaseManagementViewSearch";
    private static final String REGISTRY = "/CaseManagementViewAddToDiseaseRegistry";
    private static final String NOTES_PAGE = "/CaseManagementViewNotesPage";
    private static final String NOTE = "/CaseManagementViewNote";
    private static final String BOX = "/CaseManagementViewListNotes";
    private static final String BOXES = "/CaseManagementViewListNotesBatch";
    private static final String FORBIDDEN_PAGE = "/WEB-INF/jsp/error/securityError.jsp";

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
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(ProgramManager2.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(UserPropertyDAO.class);
        EchartDisplayPreferenceResolver preferences = createAndRegisterMock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(any())).thenReturn(EchartDisplayPreferences.defaults());
        createAndRegisterMock(EchartHeaderViewModelAssembler.class);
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
        Secuserrole doctorRole = new Secuserrole();
        doctorRole.setRoleName("doctor");
        when(security.getRoles(user)).thenReturn(List.of(doctorRole));
        // The chart that another window opened last. No answer may be about this patient.
        session.setAttribute("casemgmt_DemoNo", "202");
        patients = mock(DemographicDao.class);
        Demographic authorized = new Demographic();
        authorized.setFirstName("Authorized");
        authorized.setLastName("patient");
        when(patients.getClientByDemographicNo(101)).thenReturn(authorized);
    }

    /** Sends the request to the address through the page servlet, as Tomcat does. */
    private MockHttpServletResponse send(String method, String address) throws Exception {
        request.setMethod(method);
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        try (PageServletFixture pages = pages(address)) {
            return pages.send(request);
        }
    }

    private PageServletFixture pages(String address) {
        return switch (address) {
            case BOX, BOXES -> PageServletFixture.with(security, CppBoxController.class,
                    () -> newController(CppBoxController.class, manager, security));
            case NOTES_PAGE, NOTE -> PageServletFixture.with(security, ChartNotesPageController.class,
                    () -> newController(ChartNotesPageController.class, manager, security));
            default -> PageServletFixture.with(security, CaseManagementViewController.class, this::chart);
        };
    }

    private CaseManagementViewController chart() {
        return newController(CaseManagementViewController.class, manager, images, security, patients);
    }

    private static CarlosProperties shippedProperties() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        return properties;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldListTheIssuesForTheAuthorizedLogin_inEitherLayout(boolean newLayout) throws Exception {
        createAndRegisterMock(CaseManagementNoteDAO.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        when(user.getLoggedInProviderNo()).thenReturn("HAR100");
        when(manager.isClientInProgramDomain("HAR100", "101")).thenReturn(true);
        session.setAttribute("newCaseManagement", String.valueOf(newLayout));
        request.setParameter("hideActiveIssue", "true");
        request.setParameter("filter_roles", "a");
        Demographic header = new Demographic();
        header.setDemographicNo(101);
        when(createAndRegisterMock(DemographicManager.class).getDemographicWithExt(user, 101)).thenReturn(header);

        MockHttpServletResponse reply = openChart(CHART, "demographicNo", "101", "Current Issues");

        assertThat(reply.getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/casemgmt/" + (newLayout ? "newEncounterLayout.jsp" : "encounterLayout.jsp"));
        // Only the tabbed chart lets the user hide the resolved issues.
        verify(manager).getIssues(101, newLayout ? null : false);
        assertThat(request.getAttribute(newLayout ? "cme_issues" : "Issues")).isNotNull();
        assertThat(request.getAttribute(newLayout ? "Issues" : "cme_issues")).isNull();
    }

    /** Before the user has chosen, and for a page that names no choice, the resolved issues are hidden. */
    @ParameterizedTest
    @CsvSource(value = {"NULL,true", "'',true", "true,true", "false,false"}, nullValues = "NULL")
    void shouldTellThePageWhetherTheResolvedIssuesAreHidden_asChosen(String sent, boolean hidden) throws Exception {
        createAndRegisterMock(CaseManagementNoteDAO.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        when(user.getLoggedInProviderNo()).thenReturn("HAR100");
        when(manager.isClientInProgramDomain("HAR100", "101")).thenReturn(true);
        session.setAttribute("newCaseManagement", "false");
        if (sent != null) {
            request.setParameter("hideActiveIssue", sent);
        }

        openChart(CHART, "demographicNo", "101", "Current Issues");

        verify(manager).getIssues(101, hidden ? false : null);
        assertThat(request.getAttribute("resolvedIssuesHidden")).isEqualTo(hidden);
        assertThat(request.getAttribute("expiredPrescriptionsShown")).isEqualTo(false);
    }

    @Test
    void shouldRefuseRegistryWriteBeforeAnyRead_whenTheRegistryPrivilegeIsMissing() throws Exception {
        request.setParameter("demographicNo", "101");
        when(security.hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, "101")).thenReturn(false);

        assertThat(send("POST", REGISTRY).getStatus()).isEqualTo(403);

        verify(security).hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, "101");
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({"GET," + HISTORY, "HEAD," + HISTORY, "GET," + REGISTRY, "HEAD," + REGISTRY})
    void shouldRefuseAllChartWrites_whenRequestUsesGetOrHead(String method, String address) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "73");

        MockHttpServletResponse reply = send(method, address);

        assertThat(reply.getStatus()).isEqualTo(405);
        assertThat(reply.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(manager, security);
    }

    @ParameterizedTest
    @ValueSource(strings = {"patientCPPSave", "patientCppPrintPreview", "search", "addToDx", "viewNote", "viewNotesOpt",
            "listNotes", "listNotesBatch", "saveAndExit"})
    void shouldRefuseTheChartAddress_whenMethodNamesAnOperationWithItsOwnAddress(String operation) throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("method", operation);

        assertThat(send("POST", CHART).getStatus()).isEqualTo(400);

        verifyNoInteractions(manager, security);
    }

    @Test
    void shouldShowTheChart_whenTheSaveOfANoteIsAnsweredWithIt() throws Exception {
        session.setAttribute("newCaseManagement", "false");

        assertThat(openChart().getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/encounterLayout.jsp");
    }

    @Test
    void shouldRefuseCppWrite_whenPatientRecordAccessIsDenied() throws Exception {
        request.setParameter("demographicNo", "101");
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);

        assertThat(send("POST", HISTORY).getStatus()).isEqualTo(403);

        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eChart", "_casemgmt.notes"})
    void shouldRefuseCppWrite_whenAWriteRightForThePatientIsMissing(String object) throws Exception {
        request.setParameter("demographicNo", "101");
        when(security.hasPrivilege(user, object, SecurityInfoManager.WRITE, "101")).thenReturn(false);

        assertThat(send("POST", HISTORY).getStatus()).isEqualTo(403);

        verifyNoInteractions(manager);
    }

    @Test
    void shouldBindCppIdentityFromStorage_whenTheFormNamesAnotherRow() throws Exception {
        session.setAttribute("newCaseManagement", "false");
        var existing = new CaseManagementCPP();
        existing.setId(11L);
        existing.setDemographic_no("101");
        when(manager.getCPP("101")).thenReturn(existing);
        request.setParameter("id", "22");
        request.setParameter("cpp.demographic_no", "202");
        request.setParameter("socialHistory", "FAKE social history");
        request.setParameter("reminders", "FAKE reminder");

        MockHttpServletResponse reply = openChart(HISTORY, "demographicNo", "101", "Client History");

        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/encounterLayout.jsp");
        var saved = ArgumentCaptor.forClass(CaseManagementCPP.class);
        verify(manager).saveCPP(saved.capture(), eq("4249"));
        assertThat(saved.getValue().getId()).isEqualTo(11L);
        assertThat(saved.getValue().getDemographic_no()).isEqualTo("101");
        assertThat(saved.getValue().getSocialHistory()).isEqualTo("FAKE social history");
        assertThat(saved.getValue().getReminders()).isEqualTo("FAKE reminder");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0100000000"})
    void shouldReachChartDomainValidation_whenPatientFitsTheDatabaseIntegerRange(String patient) throws Exception {
        request.setParameter("demographicNo", patient);
        String canonical = Integer.toString(Integer.parseInt(patient));

        MockHttpServletResponse reply = send("GET", CHART);

        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/domain-error.jsp");
        verify(manager).isClientInProgramDomain("4249", canonical);
        assertThat(reply.getStatus()).isEqualTo(200);
    }

    /** Every address that reads the chart, with the method that the chart uses. */
    private static Stream<Arguments> reads() {
        return Stream.of(Arguments.of("GET", CHART), Arguments.of("POST", CHART), Arguments.of("POST", HISTORY_PREVIEW),
                Arguments.of("POST", SEARCH), Arguments.of("POST", NOTES_PAGE), Arguments.of("POST", NOTE),
                Arguments.of("GET", BOX), Arguments.of("POST", BOX), Arguments.of("POST", BOXES));
    }

    /** Every address of the chart. */
    private static Stream<Arguments> operations() {
        return Stream.concat(reads(), Stream.of(Arguments.of("POST", HISTORY), Arguments.of("POST", REGISTRY)));
    }

    private static Stream<Arguments> each(Stream<Arguments> addresses, String... cases) {
        return addresses.flatMap(address -> Arrays.stream(cases)
                .map(one -> Arguments.of(address.get()[0], address.get()[1], one)));
    }

    static Stream<Arguments> refusedChartReadPermissions() {
        return each(reads(), "_eChart", "_casemgmt.notes", "record lock");
    }

    @ParameterizedTest
    @MethodSource("refusedChartReadPermissions")
    void shouldRefuseBeforeDomainOrClinicalReads_whenChartReadPermissionIsDenied(String method, String address, String denial)
            throws Exception {
        request.setParameter("demographicNo", "00101");
        if ("record lock".equals(denial)) {
            when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        } else {
            when(security.hasPrivilege(user, denial, "r", "101")).thenReturn(false);
        }

        MockHttpServletResponse reply = send(method, address);

        assertThat(reply.getStatus()).isEqualTo(403);
        assertThat(reply.getForwardedUrl()).isEqualTo(FORBIDDEN_PAGE);
        verifyNoInteractions(manager, images, patients);
        for (String shown : List.of("casemgmt_demoName", "notesToDisplay", "cpp", "Notes", "search_results", "noteStr")) {
            assertThat(request.getAttribute(shown)).as(shown).isNull();
        }
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
    }

    static Stream<Arguments> invalidChartPatients() {
        return each(operations(), null, "", "0", "202abc", "2147483648");
    }

    @ParameterizedTest
    @MethodSource("invalidChartPatients")
    void shouldRefuseBeforeAuthorizationOrDataReads_whenTheChartPatientIsInvalid(String method, String address, String patient)
            throws Exception {
        if (patient != null) {
            request.setParameter("demographicNo", patient);
        }

        assertThat(send(method, address).getStatus()).isEqualTo(400);

        verifyNoInteractions(security, manager, images);
    }

    @ParameterizedTest
    @MethodSource("operations")
    void shouldRefuseBeforeAuthorizationOrDataReads_whenChartPatientAliasesConflict(String method, String address)
            throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("demographic_no", "202");

        assertThat(send(method, address).getStatus()).isEqualTo(400);

        verifyNoInteractions(security, manager, images);
    }

    @ParameterizedTest
    @MethodSource("operations")
    void shouldRefuseBeforeDomainOrClinicalReads_whenTheChartLoginIsMissing(String method, String address) throws Exception {
        request.setParameter("demographicNo", "101");
        LoggedInInfo.setLoggedInInfoIntoSession(session, null);

        assertThat(send(method, address).getStatus()).isEqualTo(403);

        verifyNoInteractions(manager, images);
    }

    @ParameterizedTest
    @ValueSource(strings = {CHART, NOTES_PAGE})
    void shouldReadOnlyTheCanonicalRequestPatient_whenChartAndRecordReadAccessAreGranted(String address) throws Exception {
        session.setAttribute("newCaseManagement", "false");
        request.setParameter("demographic_no", "101");
        request.setParameter("offset", "1");
        request.setParameter("numToReturn", "5");
        NoteService notes = createAndRegisterMock(NoteService.class);
        when(notes.findNotes(same(user), any())).thenReturn(new NoteSelectionResult());

        MockHttpServletResponse reply = openChart(address, "demographicNo", "00101", "Client History");

        assertThat(reply.getStatus()).isEqualTo(200);
        verify(security).hasPrivilege(user, "_eChart", "r", "101");
        verify(security).hasPrivilege(user, "_casemgmt.notes", "r", "101");
        verify(manager).isClientInProgramDomain("4249", "101");
        verify(manager, never()).isClientInProgramDomain(anyString(), eq("202"));
        if (NOTES_PAGE.equals(address)) {
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp");
            var wanted = ArgumentCaptor.forClass(NoteSelectionCriteria.class);
            verify(notes).findNotes(same(user), wanted.capture());
            assertThat(wanted.getValue()).extracting(NoteSelectionCriteria::getDemographicId,
                    NoteSelectionCriteria::getFirstResult, NoteSelectionCriteria::getMaxResults).containsExactly(101, 1, 5);
            assertThat(request.getAttribute("notesToDisplay")).isEqualTo(List.of());
            verifyNoInteractions(images);
        } else {
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/encounterLayout.jsp");
            verify(manager).getCPP("101");
            verify(manager).getAllergies("101");
            verify(images).getClientImage(101);
            assertThat(request.getAttribute("casemgmt_demoName")).isEqualTo("Authorized patient");
        }
        assertThat(session.getAttribute("casemgmt_DemoNo")).isEqualTo("202");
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
            "false, , " + CHART + ", 200, encounterLayout.jsp",
            "true, ajaxView, " + CHART + ", 200, ChartNotes.jsp",
            "true, , " + HISTORY_PREVIEW + ", 200, client_history_printPreview.jsp",
            "true, unknown, " + CHART + ", 400,"
    })
    void shouldLeaveOtherChartOutcomesAlone(String newLayout, String part, String address,
                                           int status, String page) throws Exception {
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
        session.setAttribute("newCaseManagement", newLayout);
        if (part != null) request.setParameter("ajaxview", part);

        MockHttpServletResponse reply = openChart(address, "demographicNo", "101", "Allergies");

        assertThat(reply.getStatus()).isEqualTo(status);
        assertThat(reply.getForwardedUrl()).isEqualTo(page == null ? null : "/WEB-INF/jsp/casemgmt/" + page);
        verify(demographics, never()).getDemographicWithExt(any(), anyInt());
        if ("false".equals(newLayout)) {
            verify(demographics).getDemographic(user, "101");
            verifyNoMoreInteractions(demographics);
        } else if (!"ajaxView".equals(part)) {
            verifyNoInteractions(demographics);
        }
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

        MockHttpServletResponse reply = openChart(CHART, alias, "00101", "Allergies");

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
        return openChart(CHART, "demographicNo", "101", "Allergies");
    }

    /** Posts to the address as a doctor who may read notes, with the properties as they are shipped. */
    private MockHttpServletResponse openChart(String address, String alias, String patient, String tab) throws Exception {
        var notesGrant = new SecObjPrivilege();
        notesGrant.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.notes"));
        notesGrant.setPrivilege("r");
        var privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(List.of("_casemgmt.notes"))).thenReturn(List.of(notesGrant));
        request.setParameter(alias, patient);
        request.setParameter("newCaseManagement", "true");
        request.setParameter("tab", tab);
        CarlosProperties properties = shippedProperties();
        try (var config = mockStatic(CarlosProperties.class)) {
            config.when(CarlosProperties::getInstance).thenReturn(properties);
            return send("POST", address);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"registry write privilege", "patient record access"})
    void shouldRefuseWithoutWriting_whenTheUserMayNotWriteThePatientsRegistry(String deniedBy) {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "73");
        if ("registry write privilege".equals(deniedBy)) {
            when(security.hasPrivilege(user, "_dxresearch", "w", "101")).thenReturn(false);
        } else {
            when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        }

        assertThatThrownBy(() -> PageRequests.call(chart(), "addToDiseaseRegistry", request, response))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_dxresearch)");

        verify(manager, never()).saveToDx(any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void shouldAddToTheNamedPatientsRegistry_whenPostedByAUserWhoMayWriteIt() throws Exception {
        session.setAttribute("newCaseManagement", "false");
        request.setParameter("issue_code", "73");

        MockHttpServletResponse reply = openChart(REGISTRY, "demographicNo", "101", "Client History");

        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/encounterLayout.jsp");

        verify(manager).saveToDx(user, "101", "73", "icd10", false);
        verify(manager, never()).saveToDx(any(), eq("202"), any(), any(), anyBoolean());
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

        assertThat(send("GET", BOX).getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(manager);
    }

    @Test
    void shouldReturnForbidden_whenTheGenericIssueReadIsDenied() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "SocHistory");
        var privilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        var overrideRow = new SecObjPrivilege();
        overrideRow.setId(new SecObjPrivilegePrimaryKey("doctor", "_SocHistory"));
        overrideRow.setPrivilege("o");
        overrideRow.setPriority(0);
        when(privilegeDao.findByObjectNames(List.of("_SocHistory"))).thenReturn(List.of(overrideRow));
        when(security.hasPrivilege(user, "_SocHistory", "r", "101")).thenReturn(false);

        assertThat(send("GET", BOX).getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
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
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", new String[]{"SocHistory", code});
        var privilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        when(security.hasPrivilege(user, privilege, "r", "101")).thenReturn(false);

        assertThat(send("POST", BOX).getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getAttribute("Notes")).isNull();
        verify(security).hasPrivilege(user, privilege, "r", "101");
        verifyNoInteractions(manager);
    }

    @Test
    void shouldAuthorizeTheStoredCppCode_beforeReadingTheNotesForItsId() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "MedHistory ");
        var privilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        var issue = new Issue();
        issue.setCode("MedHistory");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of(issue));
        when(security.hasPrivilege(user, "_newCasemgmt.medicalHistory", "r", "101")).thenReturn(false);

        assertThat(send("GET", BOX).getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(request.getAttribute("Notes")).isNull();
        verify(manager, never()).getActiveNotes(anyString(), any(String[].class));
    }

    @Test
    void shouldKeepVisibleNoteOrderAndNewestExtensionsPerNote_withoutReadingThemAgain() throws Exception {
        request.setParameter("demographicNo", "101");
        request.setParameter("issue_code", "SocHistory");
        var privilegeDao = createAndRegisterMock(SecObjPrivilegeDao.class);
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

        assertThat(send("GET", BOX).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/viewNotes.jsp");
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
        var privilegeDao = mock(SecObjPrivilegeDao.class);
        registerMock(SecObjPrivilegeDao.class, privilegeDao);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        var first = new Issue();
        first.setId(73L);
        first.setCode("A&B;#+é");
        first.setDescription("<unsafe>; plus+ space");
        var second = new Issue();
        second.setId(74L);
        second.setCode("normal");
        second.setDescription("plain");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of(first, second));
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(List.of());

        when(security.hasPrivilege(user, "_newCasemgmt.medicalHistory", "r", "101")).thenReturn(true);
        assertThat(send("GET", BOX).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/viewNotes.jsp");

        assertThat(request.getAttribute("cppIssue")).isEqualTo(
                "73;A%26B%3B%23%2B%C3%A9;%3Cunsafe%3E%3B%20plus%2B%20space;74;normal;plain");
        assertThat(request.getAttribute("issueIds")).isEqualTo("73,74");
        verify(manager).getActiveNotes("101", new String[]{"73", "74"});
        verify(security, org.mockito.Mockito.atLeastOnce()).isAllowedAccessToPatientRecord(user, 101);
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
    void shouldListTheNotesOfABox_whenAnActiveRoleHasABlankName() throws Exception {
        when(createAndRegisterMock(SecObjPrivilegeDao.class).findByObjectNames(List.of("_other"))).thenReturn(List.of());
        var blankRole = new Secuserrole();
        blankRole.setRoleName("   ");
        when(security.getRoles(user)).thenReturn(List.of(blankRole));
        request.setParameter("demographicNo", "101");
        request.setParameter("providerNo", "4249");
        request.setParameter("issue_code", "other");
        when(manager.getIssueInfoByCode(eq("4249"), any(String[].class))).thenReturn(List.of());
        when(manager.getActiveNotes(eq("101"), any(String[].class))).thenReturn(List.of());
        assertThat(send("GET", BOX).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/viewNotes.jsp");
    }
}
