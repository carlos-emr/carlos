/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DemographicManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.service.MessageEncounterService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Chart opening and billing links must use the requested chart even if a different window is active. */
class CaseManagementEntryPatientIsolationUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager permissions = mock(SecurityInfoManager.class);
    private final ClientImageManager images = mock(ClientImageManager.class);
    private final MessageEncounterService messages = mock(MessageEncounterService.class);
    private DemographicManager demographics;
    private OscarAppointmentDao appointments;
    private LoggedInInfo login;
    private MockHttpServletRequest request;
    private EctSessionBean otherChart;

    @BeforeEach
    void prepareUncachedPatient() {
        demographics = createAndRegisterMock(DemographicManager.class);
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        request = new MockHttpServletRequest("POST", "/carlos/CaseManagementEntry");
        request.setContextPath("/carlos");
        request.setSession(new MockHttpSession());
        request.setParameter("demographicNo", "303");
        request.setAttribute("from", "casemgmt");
        request.getSession().setAttribute("casemgmt_oscar_baseurl", "https://clinic.example");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        otherChart = new EctSessionBean();
        otherChart.demographicNo = "202";
        otherChart.patientFirstName = "Bob";
        otherChart.patientLastName = "Brown";
        otherChart.appointmentNo = "9002";
        otherChart.encType = "office";
        EncounterPatientContext.rememberEncounter(request, otherChart);
        request.getSession().setAttribute("EctSessionBean", otherChart);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseBeforeOpeningTheEncounter_whenOnlyThePatientReadIsDenied(boolean withMessage) throws Exception {
        if (withMessage) linkEncounterMessage();
        when(permissions.hasPrivilege(login, "_demographic", "r", 303)).thenReturn(false);
        when(permissions.isAllowedAccessToPatientRecord(login, 303)).thenReturn(true);
        var patients = mock(DemographicDao.class);
        var manager = new DemographicManagerImpl();
        injectDependency(manager, "securityInfoManager", permissions);
        injectDependency(manager, "demographicDao", patients);

        MockHttpServletResponse reply = openEncounter(manager);

        assertThat(reply.getStatus()).isEqualTo(403);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        assertThat(request.getAttribute("chartHeaderPatient")).isNull();
        verify(permissions).hasPrivilege(login, "_demographic", "r", 303);
        assertThat(request.getAttribute("encounterMessage")).isNull();
        if (withMessage) {
            verify(messages).load(login, 42, 303);
        } else {
            verifyNoInteractions(messages);
        }
        verifyNoInteractions(patients, images);
        assertOtherChartUnchanged();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPrepareTheRequestedHeaderOnce_whenOpeningAnEncounterFromTheChart(boolean withMessage) throws Exception {
        if (withMessage) linkEncounterMessage();
        when(permissions.hasPrivilege(login, "_demographic", "r", 303)).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(login, 303)).thenReturn(true);
        var patient = new Demographic();
        patient.setDemographicNo(303);
        when(demographics.getDemographicWithExt(login, 303)).thenReturn(patient);

        MockHttpServletResponse reply = openEncounter(demographics);

        assertThat(reply.getStatus()).isEqualTo(200);
        assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp");
        assertThat(request.getAttribute("chartHeaderPatient")).isSameAs(patient);
        verify(demographics).getDemographicWithExt(login, 303);
        verifyNoMoreInteractions(demographics);
        assertThat(request.getAttribute("encounterMessage")).isEqualTo(withMessage ? "FAKE message" : null);
        if (withMessage) {
            verify(messages).load(login, 42, 303);
        } else {
            verifyNoInteractions(messages);
        }
        verify(images).getClientImage(303);
        assertOtherChartUnchanged();
    }

    @Test
    void shouldRedirectBeforeOpeningTheEncounter_whenThePatientNoLongerExists() throws Exception {
        when(permissions.isAllowedAccessToPatientRecord(login, 303)).thenReturn(true);

        MockHttpServletResponse reply = openEncounter(demographics);

        assertThat(reply.getStatus()).isEqualTo(302);
        assertThat(reply.getRedirectedUrl()).isEqualTo(PageServletFixture.CONTEXT_PATH + "/casemgmt/ViewError");
        assertThat(request.getAttribute("chartHeaderPatient")).isNull();
        verify(demographics).getDemographicWithExt(login, 303);
        verifyNoInteractions(images);
        assertOtherChartUnchanged();
    }

    @Test
    void shouldRejectAnEncounterWithoutAPatient_beforeReadingTheChart() throws Exception {
        request.removeParameter("demographicNo");

        MockHttpServletResponse reply = openEncounter(demographics);

        assertThat(reply.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("chartHeaderPatient")).isNull();
        verifyNoInteractions(demographics, images);
        assertOtherChartUnchanged();
    }

    @Test
    void shouldStopBeforeOpeningTheChart_whenTheLinkedMessageNoLongerExists() throws Exception {
        request.setParameter("msgId", "42");
        when(messages.load(login, 42, 303)).thenThrow(new MessageEncounterService.MissingMessageException());

        MockHttpServletResponse reply = openEncounter(demographics);

        assertThat(reply.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("encounterMessage")).isNull();
        verify(messages).load(login, 42, 303);
        verifyNoInteractions(demographics, images);
        assertOtherChartUnchanged();
    }

    private void linkEncounterMessage() {
        request.setParameter("msgId", "42");
        when(messages.load(login, 42, 303)).thenReturn("FAKE message");
    }

    private MockHttpServletResponse openEncounter(DemographicManager manager) throws Exception {
        when(permissions.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
        request.setMethod("GET");
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath("/CaseManagementEntrySetUpMainEncounter");
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + "/CaseManagementEntrySetUpMainEncounter");
        request.setParameter("from", "casemgmt");
        request.setParameter("chain", "list");
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(UserPropertyDAO.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        try (PageServletFixture pages = PageServletFixture.with(permissions, CaseManagementEntryController.class,
                () -> newController(CaseManagementEntryController.class, permissions, manager, images, messages))) {
            return pages.send(request);
        }
    }

    @Test
    void shouldUseEmptyBillingNames_whenTheRequestedDemographicDoesNotExist() {
        when(demographics.getDemographic(login, "303")).thenReturn(null);

        assertThat(billing()).containsEntry("demographic_no", "303")
                .doesNotContainKey("demographic_name").containsEntry("appointment_no", "0")
                .containsEntry("user_no", "999998");
        assertThat(URI.create((String) request.getAttribute("billing_url")))
                .hasScheme("https").hasHost("clinic.example").hasPath("/billing");
        assertOtherChartUnchanged();
    }

    @Test
    void shouldRetainRequestedDemographicNames_whenTheRecordExists() {
        Demographic patient = new Demographic();
        patient.setFirstName("Carol");
        patient.setLastName("Clark");
        when(demographics.getDemographic(login, "303")).thenReturn(patient);

        assertThat(billing()).containsEntry("demographic_no", "303")
                .doesNotContainKey("demographic_name").containsEntry("appointment_no", "0")
                .containsEntry("user_no", "999998");
        assertOtherChartUnchanged();
    }

    @Test
    void shouldAppendBillingRouteOnce_whenBaseUrlIsTheContextPathIndex2Stores() {
        request.getSession().setAttribute("casemgmt_oscar_baseurl", "/carlos");

        billing();

        assertThat(billingPath()).isEqualTo("/carlos/billing");
    }

    @Test
    void shouldKeepExternalBase_whenBaseUrlIncludesTheOriginAndContext() {
        request.getSession().setAttribute("casemgmt_oscar_baseurl", "https://clinic.example/carlos");

        billing();

        assertThat(URI.create((String) request.getAttribute("billing_url")))
                .hasScheme("https").hasHost("clinic.example").hasPath("/carlos/billing");
    }

    @Test
    void shouldFallBackToContextPath_whenBaseUrlIsAbsent() {
        request.getSession().removeAttribute("casemgmt_oscar_baseurl");

        billing();

        assertThat(billingPath()).isEqualTo("/carlos/billing");
        assertThat((String) request.getAttribute("billing_url")).doesNotContain("null");
    }

    @Test
    void shouldBuildRootBillingPath_whenApplicationIsDeployedAtRootContext() {
        request.setContextPath("");
        request.getSession().setAttribute("casemgmt_oscar_baseurl", "");

        billing();

        assertThat(billingPath()).isEqualTo("/billing");
    }

    private String billingPath() {
        return URI.create((String) request.getAttribute("billing_url")).getPath();
    }

    private Map<String, String> billing() {
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(properties.getProperty("billregion", "")).thenReturn("ON");
        CaseManagementEntrySupport support = newController(CaseManagementEntrySupport.class, demographics, appointments);
        try (var configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            ReflectionTestUtils.invokeMethod(support, "prepareBillingUrl", request, "303");
        }
        String url = (String) request.getAttribute("billing_url");
        assertThat(url).isNotNull();
        Map<String, String> parameters = new HashMap<>();
        for (String parameter : URI.create(url).getRawQuery().split("&")) {
            String[] parts = parameter.split("=", 2);
            parameters.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        verify(demographics).getDemographic(login, "303");
        verifyNoMoreInteractions(demographics);
        verifyNoInteractions(appointments);
        return parameters;
    }

    private void assertOtherChartUnchanged() {
        assertThat(request.getSession().getAttribute("billing_url")).isNull();
        assertThat(request.getSession().getAttribute("EctSessionBean")).isSameAs(otherChart);
        EctSessionBean saved = EncounterPatientContext.findEncounter(request, "202");
        assertThat(saved.patientFirstName).isEqualTo("Bob");
        assertThat(saved.patientLastName).isEqualTo("Brown");
        assertThat(saved.appointmentNo).isEqualTo("9002");
        assertThat(saved.encType).isEqualTo("office");
        assertThat(EncounterPatientContext.findEncounter(request, "303")).isNull();
    }
}
