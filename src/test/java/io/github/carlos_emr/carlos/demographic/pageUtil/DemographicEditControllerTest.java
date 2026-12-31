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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CountryCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;

import org.junit.jupiter.api.*;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Test suite for {@link DemographicEditController}.
 *
 * <p>Covers security enforcement (null session, missing privilege),
 * session expiry (null "user" attribute returns "logout"),
 * demographic_no validation (null, empty, non-numeric),
 * and null demographic record handling.</p>
 *
 * @since 2026-04-04
 */
@DisplayName("DemographicEditController Tests")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class DemographicEditControllerTest extends CarlosWebTestBase {

    private static final String TEST_PROVIDER = "999998";
    private DemographicEditController action;
    private final PageMessages messages = PageRequests.messages();

    @Mock
    private DemographicDao mockDemographicDao;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(DemographicDao.class, mockDemographicDao);

        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(true);
        setSessionAttribute("user", TEST_PROVIDER);
        String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        setSessionAttribute(key, mockLoggedInInfo);

        action = newController(DemographicEditController.class, mockSecurityInfoManager, mock(MasterRecordViewModelAssembler.class));
    }

    @Nested
    @DisplayName("Security Enforcement")
    class SecurityEnforcement {

        @Test
        @DisplayName("should throw SecurityException when session is null")
        void shouldThrowSecurityException_whenSessionIsNull() {
            String key = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
            setSessionAttribute(key, null);

            assertThatThrownBy(() -> executeAction(action, messages))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_demographic)");
        }

        @Test
        @DisplayName("should throw SecurityException when user lacks demographic read privilege")
        void shouldThrowSecurityException_whenUserLacksReadPrivilege() {
            denyPrivilege("_demographic", "r");

            assertThatThrownBy(() -> executeAction(action, messages))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_demographic)");

            verifySecurityCheck("_demographic", "r");
            verify(mockDemographicDao, never()).getDemographic(anyString());
        }

        @Test
        @DisplayName("should require read privilege for demographic edit")
        void shouldRequireReadPrivilege_forDemographicEdit() {
            denyPrivilege("_demographic", "r");

            assertThatThrownBy(() -> executeAction(action, messages))
                    .isInstanceOf(SecurityException.class);

            verify(mockSecurityInfoManager).hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), any());
        }

        @Test
        @DisplayName("should audit the refused attempt, naming the patient and the refused login")
        void shouldAuditRefusedAttempt_whenPatientRecordAclDeniesRead() {
            addRequestParameter("demographic_no", "12345");
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull(String.class)))
                    .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("12345")))
                    .thenReturn(false);

            try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
                assertThatThrownBy(() -> executeAction(action, messages)).isInstanceOf(SecurityException.class);

                // A refusal of access to a patient's record is itself an auditable event: the row is
                // written with the refused user (provider, client address), names the patient and
                // says which right was refused. It is not a read row and carries nothing of the record.
                audit.verify(() -> LogAction.addLog(mockLoggedInInfo, LogConst.NORIGHT, LogConst.CON_DEMOGRAPHIC,
                        "12345", "12345", LogConst.READ));
                audit.verifyNoMoreInteractions();
            }
            verify(mockDemographicDao, never()).getDemographic(anyString());
        }

        @Test
        @DisplayName("should not audit a patient refusal when the role itself may not read demographics")
        void shouldNotAuditAPatientRefusal_whenTheRoleLacksDemographicRead() {
            addRequestParameter("demographic_no", "12345");
            denyPrivilege("_demographic", "r");

            try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
                assertThatThrownBy(() -> executeAction(action, messages)).isInstanceOf(SecurityException.class);

                // That refusal is about the role, not about this patient.
                audit.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should still refuse when the refusal cannot be audited")
        void shouldStillRefuse_whenTheRefusalCannotBeAudited() {
            addRequestParameter("demographic_no", "12345");
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull(String.class)))
                    .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("12345")))
                    .thenReturn(false);

            try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
                audit.when(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                        anyString(), anyString())).thenThrow(new IllegalStateException("audit store unavailable"));

                assertThatThrownBy(() -> executeAction(action, messages))
                        .isInstanceOf(SecurityException.class)
                        .hasMessageContaining("missing required sec object (_demographic)");
            }
            verify(mockDemographicDao, never()).getDemographic(anyString());
        }

        @Test
        @DisplayName("should throw SecurityException when patient record ACL denies read")
        void shouldThrowSecurityException_whenPatientRecordAclDeniesRead() {
            addRequestParameter("demographic_no", "12345");
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull(String.class)))
                    .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_demographic"), eq("r"), eq("12345")))
                    .thenReturn(false);

            assertThatThrownBy(() -> executeAction(action, messages))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_demographic)");

            verify(mockDemographicDao, never()).getDemographic(anyString());
        }

        @Test
        @DisplayName("should deny when _eChart$N patient record lockout blocks access")
        void shouldThrowSecurityException_whenPatientRecordAccessDenied() {
            addRequestParameter("demographic_no", "12345");
            allowPrivilege("_demographic", "r");
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 12345)).thenReturn(false);

            assertThatThrownBy(() -> executeAction(action, messages))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("missing required sec object (_demographic)");

            verify(mockDemographicDao, never()).getDemographic(anyString());
        }
    }

    @Nested
    @DisplayName("Session Expiry")
    class SessionExpiry {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_demographic", "r");
        }

        @Test
        @DisplayName("should refuse the request when nobody is signed in")
        void shouldRefuse_whenNobodyIsSignedIn() throws Exception {
            mockSession.clearAttributes();

            assertThatThrownBy(() -> executeAction(action)).isInstanceOf(SecurityException.class);
        }
    }

    @Nested
    @DisplayName("Demographic Number Validation")
    class DemographicNoValidation {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_demographic", "r");
        }

        @Test
        @DisplayName("should answer 400 when demographic_no is null")
        void shouldReturnBadRequest_whenDemographicNoIsNull() throws Exception {
            // No demographic_no parameter set

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("should answer 400 when demographic_no is empty")
        void shouldReturnBadRequest_whenDemographicNoIsEmpty() throws Exception {
            addRequestParameter("demographic_no", "");

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("should answer 400 when demographic_no is whitespace only")
        void shouldReturnBadRequest_whenDemographicNoIsWhitespace() throws Exception {
            addRequestParameter("demographic_no", "   ");

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("should answer 400 when demographic_no is non-numeric")
        void shouldReturnBadRequest_whenDemographicNoIsNonNumeric() throws Exception {
            addRequestParameter("demographic_no", "abc");

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("should answer 400 when demographic_no is non-canonical numeric alias or comma-injected")
        void shouldReturnBadRequest_whenDemographicNoIsNonCanonicalAlias() throws Exception {
            for (String candidate : List.of("00123", "+123", " 123", "123 ", "0", "-1", "42,_demographic")) {
                addRequestParameter("demographic_no", candidate);
                assertThat(executeAction(action, messages)).as("candidate %s", candidate).isEqualTo(PageSupport.NONE);
                assertThat(getMockResponse().getStatus()).as("candidate %s", candidate).isEqualTo(400);
            }
            verify(mockDemographicDao, never()).getDemographic(anyString());
        }
    }

    @Nested
    @DisplayName("Demographic Record Loading")
    class DemographicRecordLoading {

        @BeforeEach
        void allowAccess() {
            allowPrivilege("_demographic", "r");
        }

        @Test
        @DisplayName("should answer 404 when demographic record not found")
        void shouldReturnNotFound_whenDemographicNotFound() throws Exception {
            addRequestParameter("demographic_no", "99999");
            when(mockDemographicDao.getDemographic("99999")).thenReturn(null);

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(404);
            assertThat(getMockResponse().getErrorMessage()).isEqualTo("Patient record not found");
        }

        @Test
        @DisplayName("should leave a committed response untouched when refusing")
        void shouldRefuseWithoutSendError_whenResponseAlreadyCommitted() throws Exception {
            addRequestParameter("demographic_no", "99999");
            when(mockDemographicDao.getDemographic("99999")).thenReturn(null);
            mockResponse.setCommitted(true);

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(200);
            assertThat(messages.errors()).containsExactly("Patient record not found");
        }

        @Test
        @DisplayName("should still refuse when the error response cannot be written")
        void shouldRefuse_whenSendErrorFails() throws Exception {
            addRequestParameter("demographic_no", "99999");
            when(mockDemographicDao.getDemographic("99999")).thenReturn(null);
            mockResponse = org.mockito.Mockito.spy(new org.springframework.mock.web.MockHttpServletResponse());
            org.mockito.Mockito.doThrow(new java.io.IOException("synthetic client abort"))
                    .when(mockResponse).sendError(404, "Patient record not found");

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(messages.errors()).containsExactly("Patient record not found");
        }

        @Test
        @DisplayName("should refuse without a servlet response")
        void shouldRefuse_whenNoServletResponseIsBound() throws Exception {
            addRequestParameter("demographic_no", "99999");
            when(mockDemographicDao.getDemographic("99999")).thenReturn(null);
            mockResponse = null;

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(messages.errors()).containsExactly("Patient record not found");
        }
    }

    @Nested
    @DisplayName("Happy Path - Successful Demographic Load")
    class HappyPath {

        @Mock private DemographicExtDao mockExtDao;
        @Mock private DemographicCustDao mockCustDao;
        @Mock private DemographicArchiveDao mockArchiveDao;
        @Mock private DemographicExtArchiveDao mockExtArchiveDao;
        @Mock private AdmissionManager mockAdmissionManager;
        @Mock private ProviderDao mockProviderDao;
        @Mock private CountryCodeDao mockCountryCodeDao;
        @Mock private CaseManagementManager mockCaseManagementManager;
        @Mock private ProgramManager2 mockProgramManager2;
        @Mock private PatientConsentManager mockPatientConsentManager;
        @Mock private LookupListManager mockLookupListManager;
        @Mock private ScheduleTemplateCodeDao mockScheduleTemplateCodeDao;
        @Mock private WaitingListDao mockWaitingListDao;
        @Mock private WaitingListNameDao mockWaitingListNameDao;
        @Mock private UserPropertyDAO mockUserPropertyDAO;
        @Mock private DemographicManager mockDemographicManager;
        @Mock private ProgramManager mockProgramManager;
        @Mock private ProgramDao mockProgramDao;
        @Mock private OscarAppointmentDao appointments;
        @Mock private OscarLogDao mockOscarLogDao;
        @Mock private WaitingListAvailabilityService mockWaitingListAvailability;

        private MockedStatic<LogAction> logActionMock;

        private static final String DEMO_NO = "12345";
        private Demographic testDemographic;

        @BeforeEach
        void setUpHappyPath() {
            MockitoAnnotations.openMocks(this);

            // Mock LogAction statically so that tests are deterministic regardless
            // of whether LogAction's static initializer has already run in the JVM.
            logActionMock = mockStatic(LogAction.class);

            registerSpringBeans();
            stubDefaultBehaviour();
            action = newController(DemographicEditController.class, mockSecurityInfoManager, mock(MasterRecordViewModelAssembler.class));

            allowPrivilege("_demographic", "r");
            addRequestParameter("demographic_no", DEMO_NO);
        }

        @AfterEach
        void tearDownHappyPath() {
            logActionMock.close();
        }

        /** Registers all SpringUtils beans needed by execute(). */
        private void registerSpringBeans() {
            replaceSpringUtilsBean(OscarAppointmentDao.class, appointments);
            replaceSpringUtilsBean(OscarLogDao.class, mockOscarLogDao);
            replaceSpringUtilsBean(DemographicExtDao.class, mockExtDao);
            replaceSpringUtilsBean(DemographicCustDao.class, mockCustDao);
            replaceSpringUtilsBean(DemographicArchiveDao.class, mockArchiveDao);
            replaceSpringUtilsBean(DemographicExtArchiveDao.class, mockExtArchiveDao);
            replaceSpringUtilsBean(AdmissionManager.class, mockAdmissionManager);
            replaceSpringUtilsBean(ProviderDao.class, mockProviderDao);
            replaceSpringUtilsBean(MasterRecordCountries.class, new MasterRecordCountries(mockCountryCodeDao));
            replaceSpringUtilsBean(CaseManagementManager.class, mockCaseManagementManager);
            replaceSpringUtilsBean(ProgramManager2.class, mockProgramManager2);
            replaceSpringUtilsBean(PatientConsentManager.class, mockPatientConsentManager);
            replaceSpringUtilsBean(LookupListManager.class, mockLookupListManager);
            replaceSpringUtilsBean(ScheduleTemplateCodeDao.class, mockScheduleTemplateCodeDao);
            replaceSpringUtilsBean(WaitingListDao.class, mockWaitingListDao);
            replaceSpringUtilsBean(WaitingListNameDao.class, mockWaitingListNameDao);
            replaceSpringUtilsBean(UserPropertyDAO.class, mockUserPropertyDAO);
            replaceSpringUtilsBean(DemographicManager.class, mockDemographicManager);
            replaceSpringUtilsBean(ProgramManager.class, mockProgramManager);
            replaceSpringUtilsBean(ProgramDao.class, mockProgramDao);
            replaceSpringUtilsBean(WaitingListAvailabilityService.class, mockWaitingListAvailability);
        }

        /** Stubs default return values for DAO/manager calls and creates test fixture. */
        private void stubDefaultBehaviour() {
            testDemographic = new Demographic();
            testDemographic.setDemographicNo(12345);
            testDemographic.setFirstName("John");
            testDemographic.setLastName("Doe");
            testDemographic.setYearOfBirth("1985");
            testDemographic.setMonthOfBirth("06");
            testDemographic.setDateOfBirth("15");

            when(mockDemographicDao.getDemographic(DEMO_NO)).thenReturn(testDemographic);
            when(mockExtDao.getAllValuesForDemo(12345)).thenReturn(new HashMap<>());
            when(mockCustDao.find(12345)).thenReturn(null);
            when(mockArchiveDao.findByDemographicNo(12345)).thenReturn(new ArrayList<>());
            when(mockExtArchiveDao.getDemographicExtArchiveByDemoAndKey(12345, "demo_cell"))
                    .thenReturn(new ArrayList<>());
            when(mockAdmissionManager.getCurrentCommunityProgramAdmission(12345)).thenReturn(null);
            when(mockAdmissionManager.getCurrentServiceProgramAdmission(12345)).thenReturn(new ArrayList<>());
            when(mockProviderDao.getActiveProviders()).thenReturn(new ArrayList<>());
            when(mockProviderDao.getActiveProvidersByRole(anyString())).thenReturn(new ArrayList<>());
            when(mockCountryCodeDao.getAllCountryCodes()).thenReturn(new ArrayList<>());
            when(mockCaseManagementManager.getLinkByTableId(anyInt(), anyLong())).thenReturn(new ArrayList<>());
            when(mockLookupListManager.findLookupListByName(any(), anyString())).thenReturn(null);
            when(mockPatientConsentManager.getActiveConsentTypes()).thenReturn(new ArrayList<>());
            when(mockPatientConsentManager.getAllConsentsByDemographic(any(), anyInt()))
                    .thenReturn(new ArrayList<>());
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.CsvSource({"12345,t,501", "12345,d,501", "12345,' D ',''", "23456,t,''"})
        void shouldKeepOnlyAnAvailableVisitForThisPatient(int patient, String status, String expected) throws Exception {
            Appointment visit = new Appointment();
            visit.setDemographicNo(patient);
            visit.setStatus(status);
            when(appointments.find(Integer.valueOf(501))).thenReturn(visit);
            addRequestParameter("appointment", "501");

            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("appointment")).isEqualTo(expected);
        }

        @Test
        void shouldOpenWithoutVisit_whenAppointmentNoLongerExists() throws Exception {
            addRequestParameter("appointment", "501");

            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("appointment")).isEqualTo("");
            verify(appointments).find(Integer.valueOf(501));
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"", "0", "-1", "0501", "abc", " 501", "1000000000"})
        void shouldIgnoreMalformedAppointmentWithoutLookup(String value) throws Exception {
            addRequestParameter("appointment", value);

            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("appointment")).isEqualTo("");
            verifyNoInteractions(appointments);
        }

        @Test
        void shouldIgnoreAmbiguousAppointmentWithoutLookup() throws Exception {
            mockRequest.setParameter("appointment", new String[]{"501", "502"});

            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("appointment")).isEqualTo("");
            verifyNoInteractions(appointments);
        }

        @Test
        void shouldOpenRecordUsingDefaultWindow_whenEncounterPreferenceIsUnavailable() throws Exception {
            when(mockUserPropertyDAO.getProp(TEST_PROVIDER, UserProperty.ENCOUNTER_OPEN_IN_TAB))
                    .thenThrow(new org.springframework.dao.DataRetrievalFailureException("preference unavailable"));
            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            MasterRecordScriptOptions options = (MasterRecordScriptOptions) mockRequest.getAttribute("recordScripts");
            assertThat(options.openEncounterInTab()).isFalse();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"YES", "no"})
        void shouldRenderTheCurrentEncounterPreference(String preference) throws Exception {
            UserProperty property = new UserProperty();
            property.setValue(preference);
            when(mockUserPropertyDAO.getProp(TEST_PROVIDER, UserProperty.ENCOUNTER_OPEN_IN_TAB)).thenReturn(property);
            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.SUCCESS);
            MasterRecordScriptOptions options = (MasterRecordScriptOptions) mockRequest.getAttribute("recordScripts");
            assertThat(options.openEncounterInTab()).isEqualTo("yes".equalsIgnoreCase(preference));
        }

        @Test
        @DisplayName("should return SUCCESS when valid demographic record exists")
        void shouldReturnSuccess_whenDemographicExists() throws Exception {
            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
        }

        @Test
        @DisplayName("should refuse a chart with cyclic merge links without rendering the form")
        void shouldReturnConflict_whenThereIsNoPrimaryChart() throws Exception {
            var pages = mock(MasterRecordViewModelAssembler.class);
            when(pages.assemble(eq(mockLoggedInInfo), eq(testDemographic), any(), eq("1985-06-15"), anyBoolean(), any()))
                    .thenThrow(new MasterRecordViewModelAssembler.UnresolvedChartException());
            action = newController(DemographicEditController.class, mockSecurityInfoManager, pages);
            assertThat(executeAction(action, messages)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockRequest.getAttribute("masterRecord")).isNull();
        }

        @Test
        @DisplayName("should set demographic and demographic_no request attributes on success")
        void shouldSetKeyRequestAttributes_onSuccess() throws Exception {
            var pages = mock(MasterRecordViewModelAssembler.class);
            var model = mock(MasterRecordViewModel.class);
            when(pages.assemble(eq(mockLoggedInInfo), eq(testDemographic), any(), eq("1985-06-15"), anyBoolean(), any())).thenReturn(model);
            action = newController(DemographicEditController.class, mockSecurityInfoManager, pages);
            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("masterRecord")).isSameAs(model);
            verify(pages).assemble(eq(mockLoggedInInfo), eq(testDemographic), any(), eq("1985-06-15"), anyBoolean(), any());

            assertThat(mockRequest.getAttribute("demographic")).isEqualTo(testDemographic);
            assertThat(mockRequest.getAttribute("demographic_no")).isEqualTo(DEMO_NO);
        }

        @Test
        @DisplayName("should offer the assigned provider in each care-team list when that provider is no longer active (issue #7003)")
        @SuppressWarnings("unchecked")
        void shouldOfferAssignedProviderInEachCareTeamList_whenThatProviderIsInactive() throws Exception {
            // A physician who left the clinic: no longer in any active list, still on the patient.
            Provider departed = careTeamProvider("100", "Departed", "Dana", "0");
            Provider current = careTeamProvider("200", "Current", "Casey", "1");
            when(mockProviderDao.getActiveProvidersByRole(anyString())).thenReturn(List.of(current));
            when(mockProviderDao.getProvider("100")).thenReturn(departed);
            testDemographic.setProviderNo("100");
            testDemographic.setRosterEnrolledTo("100");
            io.github.carlos_emr.carlos.commn.model.DemographicCust cust =
                    new io.github.carlos_emr.carlos.commn.model.DemographicCust();
            cust.setNurse("100");
            cust.setMidwife("100");
            cust.setResident("100");
            when(mockCustDao.find(12345)).thenReturn(cust);

            executeAction(action, messages);

            for (String list : List.of("mrpOptions", "nurseOptions", "midwifeOptions", "residentOptions",
                    "enrolledToOptions")) {
                List<CareTeamProviderOptions.Option> options =
                        (List<CareTeamProviderOptions.Option>) mockRequest.getAttribute(list);
                assertThat(options).as(list).containsExactly(
                        new CareTeamProviderOptions.Option("100", "Departed,Dana", true, true),
                        new CareTeamProviderOptions.Option("200", "Current,Casey", false, false));
            }
        }

        @Test
        @DisplayName("should offer only the active providers when the patient has no care team (issue #7003)")
        @SuppressWarnings("unchecked")
        void shouldOfferOnlyActiveProviders_whenPatientHasNoCareTeam() throws Exception {
            when(mockProviderDao.getActiveProvidersByRole(anyString()))
                    .thenReturn(List.of(careTeamProvider("200", "Current", "Casey", "1")));

            executeAction(action, messages);

            for (String list : List.of("mrpOptions", "nurseOptions", "midwifeOptions", "residentOptions",
                    "enrolledToOptions")) {
                assertThat((List<CareTeamProviderOptions.Option>) mockRequest.getAttribute(list)).as(list)
                        .containsExactly(new CareTeamProviderOptions.Option("200", "Current,Casey", false, false));
            }
        }

        @Test
        @DisplayName("should publish the waiting lists the provider may use for the Master Record (issue #4229)")
        void shouldPublishWaitingListAvailability_forMasterRecord() throws Exception {
            ProviderPreference preference = new ProviderPreference();
            preference.setMyGroupNo("clinicA");
            setSessionAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
            WaitingListName physio = new WaitingListName();
            physio.setId(7);
            physio.setName("Physio");
            when(mockWaitingListAvailability.hasCurrentLists()).thenReturn(true);
            when(mockWaitingListAvailability.findSelectableLists(preference)).thenReturn(List.of(physio));

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("waitingListLinkVisible")).isEqualTo(Boolean.TRUE);
            assertThat(mockRequest.getAttribute("selectableWaitingLists")).isEqualTo(List.of(physio));
        }

        @Test
        @DisplayName("should publish no waiting lists and hide the link when none are available")
        void shouldPublishNoWaitingLists_whenNoneAvailable() throws Exception {
            when(mockWaitingListAvailability.hasCurrentLists()).thenReturn(false);
            when(mockWaitingListAvailability.findSelectableLists(any())).thenReturn(List.of());

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("waitingListLinkVisible")).isEqualTo(Boolean.FALSE);
            assertThat((List<?>) mockRequest.getAttribute("selectableWaitingLists")).isEmpty();
        }

        @Test
        @DisplayName("should set prov attribute from billregion configuration")
        void shouldSetProvAttribute_fromBillregionConfiguration() throws Exception {
            executeAction(action, messages);

            // billregion=ON is set in the test carlos.properties
            assertThat(mockRequest.getAttribute("prov")).isEqualTo("ON");
        }

        @Test
        @DisplayName("should set birth date fields when demographic has populated dates")
        void shouldSetBirthDateFields_whenDatesProvided() throws Exception {
            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("birthYear")).isEqualTo("1985");
            assertThat(mockRequest.getAttribute("birthMonth")).isEqualTo("06");
            assertThat(mockRequest.getAttribute("birthDate")).isEqualTo("15");
        }

        @Test
        @DisplayName("should set default birth date fields when year/month/day are null")
        void shouldSetDefaultBirthDateFields_whenDatesAreNull() throws Exception {
            testDemographic.setYearOfBirth(null);
            testDemographic.setMonthOfBirth(null);
            testDemographic.setDateOfBirth(null);

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("birthYear")).isEqualTo("0000");
            assertThat(mockRequest.getAttribute("birthMonth")).isEqualTo("00");
            assertThat(mockRequest.getAttribute("birthDate")).isEqualTo("00");
        }

        @Test
        @DisplayName("should set default birth date fields when year/month/day are empty strings")
        void shouldSetDefaultBirthDateFields_whenDatesAreEmpty() throws Exception {
            testDemographic.setYearOfBirth("");
            testDemographic.setMonthOfBirth("");
            testDemographic.setDateOfBirth("");

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("birthYear")).isEqualTo("0000");
            assertThat(mockRequest.getAttribute("birthMonth")).isEqualTo("00");
            assertThat(mockRequest.getAttribute("birthDate")).isEqualTo("00");
        }

        @Test
        @DisplayName("should extract referral doctor XML fields when family doctor field is set")
        void shouldExtractReferralDoctorXmlFields_whenFamilyDoctorIsSet() throws Exception {
            testDemographic.setFamilyDoctor(
                    "<rd>Dr Smith</rd><rdohip>12345</rdohip><family_doc>Dr Jones</family_doc>");

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("rd")).isEqualTo("Dr Smith");
            assertThat(mockRequest.getAttribute("rdohip")).isEqualTo("12345");
            assertThat(mockRequest.getAttribute("family_doc")).isEqualTo("Dr Jones");
        }

        @Test
        @DisplayName("should set empty referral doctor fields when family doctor field is null")
        void shouldSetEmptyReferralDoctorFields_whenFamilyDoctorIsNull() throws Exception {
            testDemographic.setFamilyDoctor(null);

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("rd")).isEqualTo("");
            assertThat(mockRequest.getAttribute("rdohip")).isEqualTo("");
            assertThat(mockRequest.getAttribute("family_doc")).isEqualTo("");
        }

        @Test
        void rejectedPhoneRetainsOriginalVersionForConcurrentEditDetection() throws Exception {
            var pages = mock(MasterRecordViewModelAssembler.class);
            var model = mock(MasterRecordViewModel.class);
            when(pages.assemble(eq(mockLoggedInInfo), eq(testDemographic), any(), eq("1985-06-15"), anyBoolean(), any()))
                    .thenReturn(model);
            action = newController(DemographicEditController.class, mockSecurityInfoManager, pages);
            String submitted = "a".repeat(64);
            addRequestParameter(DemographicEditVersion.PARAMETER, submitted);
            mockRequest.setAttribute("phoneMessagesByInput", java.util.Map.of("phone", "Invalid phone"));
            assertThat(executeAction(action, messages)).isEqualTo("phonePostback");
            assertThat(mockRequest.getAttribute("patientPhoneEdit")).isEqualTo(true);
            assertThat(mockRequest.getAttribute("masterRecord")).isSameAs(model);
            verify(pages).assemble(eq(mockLoggedInInfo), eq(testDemographic), any(), eq("1985-06-15"), anyBoolean(), any());
            assertThat(mockRequest.getAttribute("demographicEditVersion")).isEqualTo(submitted);
        }

        @Test
        void rejectedPhoneWithoutSubmittedVersionUsesTheLoadedVersion() throws Exception {
            mockRequest.setAttribute("phoneMessagesByInput", java.util.Map.of("phone", "Invalid phone"));
            assertThat(executeAction(action, messages)).isEqualTo("phonePostback");
            assertThat(mockRequest.getAttribute("demographicEditVersion").toString()).matches("[0-9a-f]{64}");
        }

        @Test
        @DisplayName("should resolve current program name when CURRENT_PROGRAM_ID is in session")
        void shouldResolveCurrentProgramName_whenProgramIdInSession() throws Exception {
            setSessionAttribute(SessionConstants.CURRENT_PROGRAM_ID, "42");
            Program testProgram = new Program();
            testProgram.setName("Mental Health Program");
            when(mockProgramManager2.getProgram(any(LoggedInInfo.class), eq(42))).thenReturn(testProgram);

            executeAction(action, messages);

            assertThat(mockRequest.getAttribute("currentProgram")).isEqualTo("Mental Health Program");
        }

        @Test
        @DisplayName("should set empty currentProgram and not throw when CURRENT_PROGRAM_ID is non-numeric")
        void shouldSetEmptyCurrentProgram_whenProgramIdIsNonNumeric() throws Exception {
            setSessionAttribute(SessionConstants.CURRENT_PROGRAM_ID, "not-a-number");

            String result = executeAction(action, messages);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(mockRequest.getAttribute("currentProgram")).isEqualTo("");
        }

        @Test
        @DisplayName("should invoke audit log with provider number and demographic_no on successful load")
        void shouldInvokeAuditLog_onSuccessfulLoad() throws Exception {
            executeAction(action, messages);

            logActionMock.verify(() -> LogAction.addLog(
                    eq(TEST_PROVIDER),
                    eq(LogConst.READ),
                    eq(LogConst.CON_DEMOGRAPHIC),
                    eq(DEMO_NO),
                    any(),
                    eq(DEMO_NO)));
        }

        @Test
        @DisplayName("should load consent types when USE_NEW_PATIENT_CONSENT_MODULE is enabled")
        void shouldLoadConsentTypes_whenConsentModuleEnabled() throws Exception {
            // USE_NEW_PATIENT_CONSENT_MODULE=true is set in the test carlos.properties
            executeAction(action, messages);

            verify(mockPatientConsentManager).getActiveConsentTypes();
            verify(mockPatientConsentManager).getAllConsentsByDemographic(
                    any(LoggedInInfo.class), eq(12345));
        }

        @Test
        @DisplayName("should coerce null service admissions to an empty list")
        void shouldCoerceNullServiceAdmissions_toEmptyList() throws Exception {
            when(mockAdmissionManager.getCurrentServiceProgramAdmission(12345)).thenReturn(null);

            executeAction(action, messages);

            @SuppressWarnings("unchecked")
            List<?> serviceAdmissions = (List<?>) mockRequest.getAttribute("serviceAdmissions");
            assertThat(serviceAdmissions).isNotNull().isEmpty();
        }
    }

    /** A synthetic provider with the status {@code provider.status} holds ("1" is active). */
    private static Provider careTeamProvider(String providerNo, String lastName, String firstName, String status) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        provider.setStatus(status);
        return provider;
    }
}
