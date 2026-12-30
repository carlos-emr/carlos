/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.services.security.SecurityManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.Level;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("encounter")
class EctDisplayRequestIsolationUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private MockHttpSession session;
    private EctSessionBean global;
    private DemographicManager demographics;
    private EncounterTemplateDao templates;
    private MeasurementGroupStyleDao groups;
    private EChartDao charts;
    private OscarAppointmentDao appointments;
    private MessageTblDao messages;
    private io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao privilegeDao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        demographics = createAndRegisterMock(DemographicManager.class);
        templates = createAndRegisterMock(EncounterTemplateDao.class);
        groups = createAndRegisterMock(MeasurementGroupStyleDao.class);
        charts = createAndRegisterMock(EChartDao.class);
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        messages = createAndRegisterMock(MessageTblDao.class);
        privilegeDao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao.class);
        when(privilegeDao.findByObjectNames(any())).thenReturn(List.of());
        login = mock(LoggedInInfo.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Synthetic");
        provider.setLastName("Provider");
        when(login.getLoggedInProvider()).thenReturn(provider);
        Secuserrole role = new Secuserrole();
        role.setRoleName("doctor");
        when(security.getRoles(login)).thenReturn(List.of(role));
        session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setAttribute("userrole", "doctor");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        global = new EctSessionBean();
        global.demographicNo = "202";
        global.appointmentNo = "9002";
        global.curProviderNo = "B22222";
        global.reason = "Other chart";
        session.setAttribute("EctSessionBean", global);
        session.setAttribute("eChartID", "202");
        when(appointments.find(Integer.valueOf(9001))).thenReturn(appointment(101, "A11111"));
        when(appointments.find(Integer.valueOf(9002))).thenReturn(appointment(202, "B22222"));
    }

    @Test
    void shouldKeepInterleavedPanelRequestsAndAppointmentsIndependent() throws Exception {
        when(security.hasPrivilege(eq(login), eq("_eChart"), eq("r"), anyString())).thenReturn(true);
        try (var beans = mockConstruction(EctSessionBean.class);
             var moduleSecurity = mockConstruction(SecurityManager.class,
                     (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            MockHttpServletRequest first = request("101", "9001");
            RecordingDisplay a = execute(first, new MockHttpServletResponse());
            MockHttpServletRequest second = request("202", "9002");
            RecordingDisplay b = execute(second, new MockHttpServletResponse());
            MockHttpServletRequest refresh = request("101", "9001");
            RecordingDisplay again = execute(refresh, new MockHttpServletResponse());

            assertThat(a.loaded).isSameAs(first.getAttribute("EctSessionBean"));
            assertThat(a.loaded.demographicNo).isEqualTo("101");
            assertThat(a.loaded.appointmentNo).isEqualTo("9001");
            assertThat(b.loaded.demographicNo).isEqualTo("202");
            assertThat(again.loaded.demographicNo).isEqualTo("101");
            assertThat(again.loaded.appointmentNo).isEqualTo("9001");
            assertThat(a.loaded.curProviderNo).isEqualTo("A11111");
            assertThat(b.loaded.curProviderNo).isEqualTo("B22222");
            assertThat(again.loaded.curProviderNo).isEqualTo("A11111");
            assertThat(a.loaded).isNotSameAs(b.loaded).isNotSameAs(again.loaded).isNotSameAs(global);
            assertThat(a.loaded.demographicNo).isEqualTo("101");
            assertThat(beans.constructed()).hasSize(3);
            beans.constructed().forEach(bean -> verify(bean, never()).setUpEncounterPage(any(LoggedInInfo.class)));
            verify(security, times(2)).hasPrivilege(login, "_eChart", "r", "101");
            verify(security).hasPrivilege(login, "_eChart", "r", "202");
            verify(appointments, times(2)).find(Integer.valueOf(9001));
            verify(appointments).find(Integer.valueOf(9002));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldKeepReloadUrlsStableAcrossMergedQueryAndPostCyclesWithoutLosingRepeatedFilters() throws Exception {
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        String reload = "/carlos/encounter/displayMeasurements?demographicNo=101&demographic_no=101"
                + "&appointmentNo=9001&curProviderNo=A11111&providerNo=999998"
                + "&hC=%23ABCDEF&hC=%23ABCDEF&reason=Lab+Results&filter=first&filter=second&filter=first";
        Map<String, String> postedContext = Map.of("demographicNo", "101", "demographic_no", "101",
                "appointmentNo", "9001", "curProviderNo", "A11111", "providerNo", "999998");
        String stable = null;
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            for (int cycle = 0; cycle < 6; cycle++) {
                MockHttpServletRequest request = reloadRequest(reload);
                // A servlet merges these POST values with the copies already in the reload URL.
                postedContext.forEach(request::addParameter);
                request.setParameter("cmd", "measurements");
                request.setParameter("reloadURL", reload);
                request.setParameter("numToDisplay", "6");
                request.setParameter("CSRF-TOKEN", "do-not-reflect");
                RecordingDisplay action = execute(request, new MockHttpServletResponse());
                assertThat(action.result).isEqualTo("success");
                reload = ((NavBarDisplayDAO) request.getAttribute("DAO")).getReloadUrl();
                Map<String, List<String>> parameters = queryParameters(reload);
                postedContext.forEach((name, value) -> assertThat(parameters.get(name)).as(name).containsExactly(value));
                assertThat(parameters.get("hC")).containsExactly("#ABCDEF", "#ABCDEF");
                assertThat(parameters.get("filter")).containsExactly("first", "second", "first");
                assertThat(parameters.get("reason")).containsExactly("Lab Results");
                assertThat(parameters).doesNotContainKeys("reloadURL", "cmd", "numToDisplay", "CSRF-TOKEN");
                assertThat(reload).startsWith("/carlos/encounter/displayMeasurements?").doesNotContain("://");
                if (stable == null) stable = reload;
                else assertThat(reload).as("reload cycle %s", cycle).isEqualTo(stable);
            }
        }
        verify(appointments, times(6)).find(Integer.valueOf(9001));
        verifyNoMoreInteractions(appointments);
        verifyNoInteractions(demographics, templates, groups, charts, messages);
        assertGlobalUnchanged();
    }

    @Test
    void shouldRetainDistinctContextValuesAndGenuineRepeatedNonidentityValuesInTheStandaloneBuilder() {
        Map<String, String[]> parameters = new LinkedHashMap<>();
        Map<String, List<String>> distinct = Map.of(
                "demographicNo", List.of("101", "202"), "demographic_no", List.of("101", "202"),
                "appointmentNo", List.of("9001", "9002"), "curProviderNo", List.of("A11111", "B22222"),
                "providerNo", List.of("999998", "A11111"));
        distinct.forEach((name, values) -> parameters.put(name, new String[]{values.get(0), values.get(0), values.get(1)}));
        parameters.put("hC", new String[]{"red", "red", "blue"});
        parameters.put("filter", new String[]{"active", "active", "signed"});
        Map<String, List<String>> result = queryParameters(EctDisplayAction.buildReloadUrl(
                "/carlos/encounter/displayMeasurements", parameters));
        distinct.forEach((name, values) -> assertThat(result.get(name)).as(name).containsExactlyElementsOf(values));
        assertThat(result.get("hC")).containsExactly("red", "red", "blue");
        assertThat(result.get("filter")).containsExactly("active", "active", "signed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographicNo", "demographic_no"})
    void shouldRejectConflictingQueryAndPostPatientsBeforeBuildingAReloadDao(String postedAlias) throws Exception {
        MockHttpServletRequest request = reloadRequest(
                "/carlos/encounter/displayMeasurements?demographicNo=101&appointmentNo=9001&filter=first&filter=second");
        request.addParameter(postedAlias, "202");
        request.setParameter("cmd", "measurements");
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var daos = mockConstruction(NavBarDisplayDAO.class);
             var beans = mockConstruction(EctSessionBean.class);
             var moduleSecurity = mockConstruction(SecurityManager.class)) {
            RecordingDisplay action = execute(request, response);
            assertThat(action.result).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(action.loaded).isNull();
            assertThat(request.getAttribute("DAO")).isNull();
            assertThat(daos.constructed()).isEmpty();
            assertThat(beans.constructed()).isEmpty();
            assertThat(moduleSecurity.constructed()).isEmpty();
            verifyNoInteractions(security, demographics, templates, groups, charts, appointments, messages);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldBuildARealLightweightRequestBeanWithoutInitializingClinicalOrChartData() throws Exception {
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        MockHttpServletRequest request = request("101", "0");
        request.setParameter("encType", "telephone");
        request.setParameter("reason", "Patient A visit");
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded).isSameAs(request.getAttribute("EctSessionBean")).isNotSameAs(global);
            assertThat(action.loaded.demographicNo).isEqualTo("101");
            assertThat(action.loaded.appointmentNo).isEqualTo("0");
            assertThat(action.loaded.encType).isEqualTo("telephone");
            assertThat(action.loaded.reason).isEqualTo("Patient A visit");
            assertThat(action.loaded.providerNo).isEqualTo("999998");
            verifyNoInteractions(demographics, templates, groups, charts, appointments, messages);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldValidateEachOwnedVisitAcrossInterleavedRefreshesDespiteTheLastOpenedChart() throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        when(security.hasPrivilege(eq(login), eq("_eChart"), eq("r"), anyString())).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            EctSessionBean first = null;
            for (String patient : new String[]{"101", "202", "101"}) {
                MockHttpServletRequest request = request(patient, patient.equals("101") ? "9001" : "9002");
                request.removeParameter("curProviderNo");
                RecordingDisplay action = execute(request, new MockHttpServletResponse());
                assertThat(action.result).isEqualTo("success");
                assertThat(action.loaded.curProviderNo).isEqualTo(patient.equals("101") ? "A11111" : "B22222");
                assertThat(action.loaded.demographicNo).isEqualTo(patient);
                if (first == null) first = action.loaded;
                else assertThat(action.loaded).isNotSameAs(first);
            }
            assertThat(first.curProviderNo).isEqualTo("A11111");
            assertSavedProvidersUnchanged();
            verify(appointments, times(2)).find(Integer.valueOf(9001));
            verify(appointments).find(Integer.valueOf(9002));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldPreferExplicitValidProviderOverCacheWhenOwnedAppointmentHasNoProvider() throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        when(appointments.find(Integer.valueOf(9001))).thenReturn(appointment(101, null));
        MockHttpServletRequest request = request("101", "9001");
        request.setParameter("curProviderNo", "C33333");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("C33333");
            assertSavedProvidersUnchanged();
            verify(appointments).find(Integer.valueOf(9001));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldPreferActualOwnedAppointmentProviderOverStaleCacheAndExplicitProviderWithOnlyOneLookup() throws Exception {
        remember("101", "9001", "S55555");
        remember("202", "9002", "B22222");
        MockHttpServletRequest request = request("101", "9001");
        request.setParameter("curProviderNo", "C33333");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("A11111");
            assertThat(action.loaded.demographicNo).isEqualTo("101");
            verify(appointments).find(Integer.valueOf(9001));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertThat(EncounterPatientContext.findEncounter(request, "101").curProviderNo).isEqualTo("S55555");
            assertThat(EncounterPatientContext.findEncounter(request, "202").curProviderNo).isEqualTo("B22222");
            assertGlobalUnchanged();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"bad!"})
    void shouldUseOnlyTheMatchingPatientsCachedProviderAfterValidatingAppointmentOwnership(String actualProvider) throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        when(appointments.find(Integer.valueOf(9001))).thenReturn(appointment(101, actualProvider));
        MockHttpServletRequest request = request("101", "9001");
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("A11111");
            verify(appointments).find(Integer.valueOf(9001));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertSavedProvidersUnchanged();
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldNotReuseCachedProviderForADifferentOwnedVisitWithoutAProvider() throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        when(appointments.find(Integer.valueOf(9003))).thenReturn(appointment(101, null));
        MockHttpServletRequest request = request("101", "9003");
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("999998");
            verify(appointments).find(Integer.valueOf(9003));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            assertSavedProvidersUnchanged();
            assertGlobalUnchanged();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldUseTheOwnedAppointmentProviderWhenCacheIsMissingOrNamesADifferentVisit(boolean cached) throws Exception {
        if (cached) remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        when(appointments.find(Integer.valueOf(9003))).thenReturn(appointment(101, "D44444"));
        MockHttpServletRequest request = request("101", "9003");
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("D44444");
            assertThat(action.loaded.appointmentNo).isEqualTo("9003");
            verify(appointments).find(Integer.valueOf(9003));
            verifyNoMoreInteractions(appointments);
            verifyNoInteractions(demographics, templates, groups, charts, messages);
            if (cached) assertSavedProvidersUnchanged();
            else assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldDropDeletedVisitOnRefreshAndKeepThePanelHeading() throws Exception {
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        Appointment visit = appointment(101, "A11111");
        when(appointments.find(Integer.valueOf(9001))).thenReturn(visit);
        MockHttpServletRequest first = request("101", "9001");
        first.setParameter("hC", "ABCDEF");
        first.setParameter("userName", "invalid\nname");
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            assertThat(execute(first, new MockHttpServletResponse()).loaded.appointmentNo).isEqualTo("9001");
            visit.setStatus("D");

            MockHttpServletRequest refresh = reloadRequest(((NavBarDisplayDAO) first.getAttribute("DAO")).getReloadUrl());
            refresh.setParameter("cmd", "measurements");
            assertThat(refresh.getParameter("appointmentNo")).isEqualTo("9001");
            RecordingDisplay panel = execute(refresh, new MockHttpServletResponse());
            assertThat(panel.loaded.appointmentNo).isEqualTo("0");
            assertThat(panel.loaded.curProviderNo).isEqualTo("999998");
            assertThat(panel.loaded.userName).isEqualTo("Synthetic Provider");
            assertThat(((NavBarDisplayDAO) refresh.getAttribute("DAO")).getHeadingColour()).isEqualTo("ABCDEF");
        }
    }

    @ParameterizedTest
    @CsvSource({"missing,false", "missing,true", "foreign,false", "foreign,true", "deleted,false", "deleted,true"})
    void shouldDropTheAppointment_whenItIsUnavailable(String reason, boolean explicit) throws Exception {
        // A visit deleted, or moved by cut and paste, while its chart is open leaves the window with a
        // stale appointment number; a forged request can name another patient's visit. Either way the
        // module renders as a chart without an appointment instead of failing, and neither the foreign
        // visit's provider nor the cached provider of the dropped visit is used.
        remember("101", "9003", "A11111");
        remember("202", "9002", "B22222");
        if ("foreign".equals(reason)) {
            when(appointments.find(Integer.valueOf(9003))).thenReturn(appointment(202, "B22222"));
        } else if ("deleted".equals(reason)) {
            Appointment deleted = appointment(101, "B22222");
            deleted.setStatus("D");
            when(appointments.find(Integer.valueOf(9003))).thenReturn(deleted);
        }
        MockHttpServletRequest request = request("101", "9003");
        if (explicit) request.setParameter("curProviderNo", "C33333");
        else request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, response);
            assertThat(action.result).isEqualTo("success");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(action.loaded.demographicNo).isEqualTo("101");
            assertThat(action.loaded.appointmentNo).isEqualTo("0");
            assertThat(action.loaded.curProviderNo).isEqualTo(explicit ? "C33333" : "999998");
            assertThat(request.getAttribute("EctSessionBean")).isSameAs(action.loaded);
        }
        verify(appointments).find(Integer.valueOf(9003));
        verifyNoMoreInteractions(appointments);
        verifyNoInteractions(demographics, templates, groups, charts, messages);
        assertThat(EncounterPatientContext.findEncounter(request, "101").appointmentNo).isEqualTo("9003");
        assertThat(EncounterPatientContext.findEncounter(request, "101").curProviderNo).isEqualTo("A11111");
        assertThat(EncounterPatientContext.findEncounter(request, "202").curProviderNo).isEqualTo("B22222");
        assertGlobalUnchanged();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0"})
    void shouldUseLoggedInProviderWhenNoPositiveAppointmentWasRequested(String appointmentNo) throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        MockHttpServletRequest request = request("101", appointmentNo);
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        try (var moduleSecurity = mockConstruction(SecurityManager.class,
                (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            RecordingDisplay action = execute(request, new MockHttpServletResponse());
            assertThat(action.result).isEqualTo("success");
            assertThat(action.loaded.curProviderNo).isEqualTo("999998");
            verifyNoInteractions(demographics, templates, groups, charts, appointments, messages);
            assertSavedProvidersUnchanged();
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldRejectBlankAppointmentBeforeAnyAppointmentOrClinicalLookupOrPanelLoad() throws Exception {
        remember("101", "9001", "A11111");
        remember("202", "9002", "B22222");
        MockHttpServletRequest request = request("101", "");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var moduleSecurity = mockConstruction(SecurityManager.class)) {
            RecordingDisplay action = execute(request, response);
            assertThat(action.result).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(action.loaded).isNull();
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            assertThat(moduleSecurity.constructed()).isEmpty();
            verifyNoInteractions(demographics, templates, groups, charts, appointments, messages);
            assertSavedProvidersUnchanged();
            assertGlobalUnchanged();
        }
    }

    /** Reproduces both logout timing windows without depending on concurrent thread scheduling. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepAuthorizedProvider_whenLogoutInvalidatesSessionDuringPreparation(boolean duringAppointmentLookup) throws Exception {
        MockHttpServletRequest request = request("101", "9002");
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        if (duringAppointmentLookup) {
            when(appointments.find(Integer.valueOf(9002))).thenAnswer(invocation -> {
                session.invalidate();
                return appointment(202, "B22222");
            });
        } else {
            when(security.isAllowedAccessToPatientRecord(login, 101)).thenAnswer(invocation -> {
                session.invalidate();
                return true;
            });
        }
        io.github.carlos_emr.carlos.commn.model.SecObjPrivilege measRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        measRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", "_measurements"));
        measRow.setPrivilege("r");
        measRow.setPriority(0);
        when(privilegeDao.findByObjectNames(List.of("_measurements"))).thenReturn(List.of(measRow));
        when(security.hasPrivilege(login, "_measurements", "r", "101")).thenReturn(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var logs = LogCapture.forLogger(EctDisplayAction.class)) {
            RecordingDisplay action = execute(request, response);

            assertThat(action.result).isEqualTo("success");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(logs.events()).filteredOn(event -> event.getLevel().isMoreSpecificThan(Level.ERROR)).isEmpty();
            assertThat(action.loaded.curProviderNo).isEqualTo("999998");
            assertThat(action.loaded.providerNo).isEqualTo("999998");
            assertThat(action.loaded.userName).isEqualTo("Synthetic Provider");
            assertThat(action.loadedLogin).isSameAs(login);
            assertThat(action.loadedRoleNames).isEqualTo("doctor,999998");
            assertThat(action.loadedProviderNo).isEqualTo("999998");
            assertThat(action.loaded.appointmentNo).isEqualTo("0");
            assertThat(LoggedInInfo.getLoggedInInfoFromSession(request)).isNull();
            assertThat(request.getSession()).isNotSameAs(session);
            assertThat(action.getLoggedInInfo(request)).isNull();
            assertThat(action.getProviderNo(request)).isNull();
            assertThat(action.getRoleNames(request)).isEqualTo("null,null");
            verify(security).hasPrivilege(login, "_eChart", "r", "101");
            verify(security).isAllowedAccessToPatientRecord(login, 101);
            verify(security).hasPrivilege(login, "_measurements", "r", "101");
            verifyNoInteractions(demographics, templates, groups, charts, messages);
        }
    }

    /** Keeps each real module's privilege check bound to the login authorized before logout. */
    @ParameterizedTest
    @CsvSource({"forms,_form", "eforms,_eform", "docs,_edoc", "msgs,_msg"})
    void shouldUseAuthorizedLogin_forModulePrivilegesAfterConcurrentLogout(String command, String object) throws Exception {
        createAndRegisterMock(MessagingManager.class);
        MockHttpServletRequest request = request("101", "9002");
        request.removeParameter("curProviderNo");
        request.setParameter("cmd", command);
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(appointments.find(Integer.valueOf(9002))).thenAnswer(invocation -> {
            session.invalidate();
            return appointment(202, "B22222");
        });
        try (var servlet = mockStatic(ServletActionContext.class);
             var moduleSecurity = mockConstruction(SecurityManager.class,
                     (mock, context) -> when(mock.hasReadAccess(anyString(), anyString())).thenReturn(true))) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            EctDisplayAction action = switch (command) {
                case "forms" -> new EctDisplayForm2Action();
                case "eforms" -> new EctDisplayEForm2Action();
                case "docs" -> new EctDisplayDocs2Action();
                case "msgs" -> new EctDisplayMsg2Action();
                default -> throw new AssertionError(command);
            };

            assertThat(action.execute()).isEqualTo("success");
            verify(security).hasPrivilege(login, object, "r", null);
            verify(security, never()).hasPrivilege(isNull(), eq(object), eq("r"), isNull());
            assertThat(LoggedInInfo.getLoggedInInfoFromSession(request)).isNull();
            assertThat(action.getLoggedInInfo(request)).isNull();
            verifyNoInteractions(demographics, templates, groups, charts, messages);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"_measurements", "_measurements$101"})
    void shouldKeepModuleRefusal_whenLogoutInvalidatesSessionAfterPatientAuthorization(String object) throws Exception {
        MockHttpServletRequest request = request("101", "9002");
        request.removeParameter("curProviderNo");
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(appointments.find(Integer.valueOf(9002))).thenAnswer(invocation -> {
            session.invalidate();
            return appointment(202, "B22222");
        });
        io.github.carlos_emr.carlos.commn.model.SecObjPrivilege measRow = new io.github.carlos_emr.carlos.commn.model.SecObjPrivilege();
        measRow.setId(new io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey("doctor", object));
        measRow.setPrivilege("o");
        measRow.setPriority(0);
        when(privilegeDao.findByObjectNames(List.of(object))).thenReturn(List.of(measRow));
        when(security.hasPrivilege(login, "_measurements", "r", "101")).thenReturn(false);
        RecordingDisplay action = execute(request, new MockHttpServletResponse());
        assertThat(action.result).isNull();
        assertThat(action.loaded).isNull();
        verify(security).hasPrivilege(login, "_measurements", "r", "101");
        verifyNoInteractions(demographics, templates, groups, charts, messages);
    }

    /**
     * Every chart asks for the eConsult box, but most clinics and roles have no use for it: without
     * reports and without a configured launch, or without the right to consultations, the answer is
     * an empty body, not an empty heading or an error box.
     */
    @ParameterizedTest
    @CsvSource({"true,false,false,false", "true,true,false,true", "true,false,true,true", "false,true,true,false"})
    void shouldShowTheEconsultBox_onlyWithReportsOrAConfiguredLaunch(boolean consultations, boolean report,
                                                                     boolean launchEnabled, boolean shown) throws Exception {
        ConsultationManager manager = createAndRegisterMock(ConsultationManager.class);
        ContextualLaunchService launch = createAndRegisterMock(ContextualLaunchService.class);
        when(launch.isEnabled()).thenReturn(launchEnabled);
        when(security.hasPrivilege(eq(login), anyString(), eq("r"), any())).thenReturn(true);
        when(security.hasPrivilege(eq(login), eq("_con"), eq("r"), any())).thenReturn(consultations);
        Document document = new Document();
        document.setDocumentNo(77);
        document.setDocdesc("FAKE specialist reply");
        when(manager.getEconsultDocuments(login, 101)).thenReturn(report ? List.of(document) : List.of());
        MockHttpServletRequest request = request("101", "0");
        request.setParameter("cmd", "eConsult");
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class);
             var logs = LogCapture.forLogger(EctDisplayAction.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);

            assertThat(new EctDisplayEconsult2Action().execute()).isEqualTo(shown ? "success" : null);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString()).isEmpty();
            assertThat(logs.events()).filteredOn(event -> event.getLevel().isMoreSpecificThan(Level.ERROR)).isEmpty();
        }
    }

    @Test
    void shouldRefuseMissingLogin_beforeConstructingOrLoadingNavbarData() {
        MockHttpServletRequest request = request("101", "9001");
        session.invalidate();
        try (var beans = mockConstruction(EctSessionBean.class)) {
            assertThatThrownBy(() -> execute(request, new MockHttpServletResponse()))
                    .isInstanceOf(SecurityException.class);
            assertThat(beans.constructed()).isEmpty();
            verifyNoInteractions(security, demographics, templates, groups, charts, appointments, messages);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "conflictingAliases", "conflictingDuplicates", "overflow", "zero"})
    void shouldReturn400BeforeConstructingOrLoadingChartData(String invalid) throws Exception {
        MockHttpServletRequest request = request(null, "9001");
        if (invalid.equals("conflictingAliases")) {
            request.setParameter("demographicNo", "101");
            request.setParameter("demographic_no", "202");
        } else if (invalid.equals("conflictingDuplicates")) {
            request.setParameter("demographicNo", "101", "202");
        } else if (invalid.equals("overflow")) {
            request.setParameter("demographicNo", "2147483648");
        } else if (invalid.equals("zero")) {
            request.setParameter("demographicNo", "0");
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var beans = mockConstruction(EctSessionBean.class)) {
            RecordingDisplay action = execute(request, response);
            assertThat(action.result).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(action.loaded).isNull();
            assertThat(beans.constructed()).isEmpty();
            verifyNoInteractions(security);
            assertGlobalUnchanged();
        }
    }

    @Test
    void shouldAuthorizeRequestedPatientBeforeConstructingOrLoadingChartData() {
        MockHttpServletRequest request = request("101", "9001");
        when(security.hasPrivilege(login, "_eChart", "r", "202")).thenReturn(true);
        try (var beans = mockConstruction(EctSessionBean.class)) {
            assertThatThrownBy(() -> execute(request, new MockHttpServletResponse()))
                    .isInstanceOf(SecurityException.class);
            verify(security).hasPrivilege(login, "_eChart", "r", "101");
            assertThat(beans.constructed()).isEmpty();
            assertGlobalUnchanged();
        }
    }

    private MockHttpServletRequest request(String patient, String appointment) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/encounter/displayMeasurements");
        request.setSession(session);
        request.setParameter("cmd", "measurements");
        request.setParameter("curProviderNo", "999998");
        request.setParameter("appointmentNo", appointment);
        if (patient != null) request.setParameter("demographicNo", patient);
        return request;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseLockedRecord_beforeNavbarContextOrClinicalReads(boolean json) {
        MockHttpServletRequest request = request("000101", "9001");
        request.setParameter("json", String.valueOf(json));
        when(security.hasPrivilege(login, "_eChart", "r", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        try (var beans = mockConstruction(EctSessionBean.class)) {
            assertThatThrownBy(() -> execute(request, new MockHttpServletResponse()))
                    .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
            verify(security).isAllowedAccessToPatientRecord(login, 101);
            assertThat(beans.constructed()).isEmpty();
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            verifyNoInteractions(demographics, templates, groups, charts, appointments, messages);
            assertGlobalUnchanged();
        }
    }

    private MockHttpServletRequest reloadRequest(String url) {
        URI uri = URI.create(url);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri.getPath());
        request.setContextPath("/carlos");
        request.setSession(session);
        request.setQueryString(uri.getRawQuery());
        queryParameters(url).forEach((name, values) -> request.addParameter(name, values.toArray(String[]::new)));
        return request;
    }

    private static Map<String, List<String>> queryParameters(String url) {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        String query = URI.create(url).getRawQuery();
        if (query == null || query.isEmpty()) return parameters;
        for (String parameter : query.split("&")) {
            String[] parts = parameter.split("=", 2);
            String name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            parameters.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
        }
        return parameters;
    }

    private RecordingDisplay execute(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            RecordingDisplay action = new RecordingDisplay();
            action.result = action.execute();
            return action;
        }
    }

    private void remember(String patient, String appointment, String provider) {
        EctSessionBean entry = new EctSessionBean();
        entry.demographicNo = patient;
        entry.appointmentNo = appointment;
        entry.curProviderNo = provider;
        EncounterPatientContext.rememberEncounter(request(patient, appointment), entry);
    }

    private Appointment appointment(int patient, String provider) {
        Appointment appointment = new Appointment();
        appointment.setDemographicNo(patient);
        appointment.setProviderNo(provider);
        return appointment;
    }

    private void assertSavedProvidersUnchanged() {
        MockHttpServletRequest request = request("101", "9001");
        EctSessionBean a = EncounterPatientContext.findEncounter(request, "101");
        EctSessionBean b = EncounterPatientContext.findEncounter(request, "202");
        assertThat(a.curProviderNo).isEqualTo("A11111");
        assertThat(a.appointmentNo).isEqualTo("9001");
        assertThat(b.curProviderNo).isEqualTo("B22222");
        assertThat(b.appointmentNo).isEqualTo("9002");
    }

    private void assertGlobalUnchanged() {
        assertThat(session.getAttribute("EctSessionBean")).isSameAs(global);
        assertThat(global.demographicNo).isEqualTo("202");
        assertThat(global.appointmentNo).isEqualTo("9002");
        assertThat(global.curProviderNo).isEqualTo("B22222");
        assertThat(global.reason).isEqualTo("Other chart");
        assertThat(session.getAttribute("eChartID")).isEqualTo("202");
    }

    private static final class RecordingDisplay extends EctDisplayAction {
        EctSessionBean loaded;
        LoggedInInfo loadedLogin;
        String loadedRoleNames;
        String loadedProviderNo;
        String result;

        @Override public String getCmd() { return "measurements"; }
        @Override public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO dao) {
            loaded = bean;
            loadedLogin = getLoggedInInfo(request);
            loadedRoleNames = getRoleNames(request);
            loadedProviderNo = getProviderNo(request);
            return true;
        }
    }
}
