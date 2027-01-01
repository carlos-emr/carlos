/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterWindowDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.service.MessageEncounterService.MissingMessageException;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Real root-entry action, with only its clinical loaders isolated from external/database state. */
@Tag("unit")
@Tag("encounter")
@DisplayName("Root encounter requests retain their own patient and appointment")
public class IncomingEncounterRequestIsolationUnitTest extends CarlosUnitTestBase {
    private LoggedInInfo login;
    private MockHttpSession session;
    private CarlosProperties properties;
    private SecurityInfoManager security;
    private CaseManagementManager manager;
    private CaseManagementNoteDAO notes;
    private EChartDao charts;
    private OscarAppointmentDao appointments;
    private EctSessionBean stale;
    private EchartDisplayPreferenceResolver displayPreferences;

    @BeforeEach
    void prepareLoginAndClinicalLoaders() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        manager = createAndRegisterMock(CaseManagementManager.class);
        notes = createAndRegisterMock(CaseManagementNoteDAO.class);
        charts = createAndRegisterMock(EChartDao.class);
        appointments = createAndRegisterMock(OscarAppointmentDao.class);
        // Each test patient's own visit; any other number is an appointment that does not exist.
        when(appointments.find(9001)).thenReturn(appointment(9001, 101));
        when(appointments.find(9002)).thenReturn(appointment(9002, 202));
        createAndRegisterMock(EncounterWindowDao.class);
        createAndRegisterMock(DrugDao.class);
        displayPreferences = createAndRegisterMock(EchartDisplayPreferenceResolver.class);
        // Every provider here has never saved a display setting: legacy eChart.
        when(displayPreferences.resolve(anyString())).thenReturn(EchartDisplayPreferences.fromStoredValues(java.util.Map.of()));
        login = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        login.setLoggedInProvider(provider);
        session = new MockHttpSession();
        session.setAttribute("user", "999998");
        session.setAttribute("userrole", "doctor");
        session.setAttribute("userfirstname", "Synthetic");
        session.setAttribute("userlastname", "Provider");
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        when(security.hasPrivilege(eq(login), eq("_demographic"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(security.hasPrivilege(eq(login), eq("_eChart"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(login), anyInt())).thenReturn(true);
        properties = mock(CarlosProperties.class);
        when(properties.getProperty(anyString(), anyString())).thenAnswer(call -> call.getArgument(1));
        when(properties.getProperty("program_domain.show_echart", "false")).thenReturn("true");
        stale = new EctSessionBean();
        stale.demographicNo = "202";
        stale.appointmentNo = "9002";
        stale.patientFirstName = "Other chart";
        session.setAttribute("EctSessionBean", stale);
        session.setAttribute("cur_appointment_no", "9002");
        session.setAttribute("eChartID", "old-global-chart");
    }

    @Test
    void shouldRetainAsExplicitVisitAndRequestBean_whenBOpensLater() throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest aRequest = request("101", "9001");
            assertThat(execute(aRequest, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
            EctSessionBean a = (EctSessionBean) aRequest.getAttribute("EctSessionBean");
            assertEncounter(a, "101", "9001");
            EctSessionBean aSnapshot = EncounterPatientContext.findEncounter(aRequest, "101");
            assertEncounter(aSnapshot, "101", "9001");
            verify(a).setUpEncounterPage(login);

            MockHttpServletRequest bRequest = request("202", "9002");
            assertThat(execute(bRequest, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=202&");
            EctSessionBean b = (EctSessionBean) bRequest.getAttribute("EctSessionBean");
            assertEncounter(b, "202", "9002");
            assertThat(b).isNotSameAs(a).isNotSameAs(stale);
            assertThat(aRequest.getAttribute("EctSessionBean")).isSameAs(a);
            assertEncounter(a, "101", "9001");
            assertEncounter(aSnapshot, "101", "9001");
            assertEncounter(EncounterPatientContext.findEncounter(bRequest, "101"), "101", "9001");
            assertEncounter(EncounterPatientContext.findEncounter(bRequest, "202"), "202", "9002");
            assertThat(stale.demographicNo).isEqualTo("202");
            assertThat(stale.appointmentNo).isEqualTo("9002");
            assertThat(stale.patientFirstName).isEqualTo("Other chart");
            assertThat(session.getAttribute("cur_appointment_no")).isEqualTo("9002");
            // The entry loads nothing that the chart page loads for itself.
            verifyNoInteractions(charts);
            patients.verifyNoInteractions();
            verify(security).hasPrivilege(login, "_demographic", "r", "101");
            verify(security).hasPrivilege(login, "_demographic", "r", "202");
        }
    }

    @Test
    void shouldLeaveAppointmentAbsent_whenOnlyAnotherChartsGlobalAppointmentExists() throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", null);
            assertThat(execute(request, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
            assertEncounter((EctSessionBean) request.getAttribute("EctSessionBean"), "101", null);
            assertEncounter(EncounterPatientContext.findEncounter(request, "101"), "101", null);
            assertThat(session.getAttribute("cur_appointment_no")).isEqualTo("9002");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "malformed", "zero", "overflow", "conflicting aliases", "conflicting repeats"})
    void shouldRejectInvalidIdentityBeforeLoadingOrPublishingPatientState_whenRequestIsAmbiguous(String scenario) throws Exception {
        MockHttpServletRequest request = request(null, "9001");
        switch (scenario) {
            case "empty" -> request.setParameter("demographicNo", "");
            case "malformed" -> request.setParameter("demographicNo", "101x");
            case "zero" -> request.setParameter("demographicNo", "0");
            case "overflow" -> request.setParameter("demographicNo", "2147483648");
            case "conflicting aliases" -> {
                request.setParameter("demographicNo", "101");
                request.setParameter("demographic_no", "202");
            }
            case "conflicting repeats" -> request.setParameter("demographicNo", "101", "202");
            default -> { }
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(execute(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(beans.constructed()).isEmpty();
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
            assertThat(session.getAttribute("eChartID")).isEqualTo("old-global-chart");
            verify(security).hasPrivilege(login, "_demographic", "r", null);
            verifyNoMoreInteractions(security);
            verifyNoInteractions(manager, notes, charts, appointments);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"providerNo,99-1", "curProviderNo,1234567", "reason,", "status,", "date,", "source,"})
    void shouldRefuseTheEntry_whenAValueOfTheProgramIsWrong(String name, String value) throws Exception {
        MockHttpServletRequest request = request("101", "9001");
        request.setParameter(name, value == null ? "F".repeat(256) : value);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var props = mockStatic(CarlosProperties.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(execute(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            beans.constructed().forEach(bean -> verify(bean, never()).setUpEncounterPage(any(LoggedInInfo.class)));
            assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        }
    }

    @Test
    void shouldLeaveOutADescription_whenItIsNotInItsFormat() throws Exception {
        MockHttpServletRequest request = request("101", "9001");
        request.setParameter("reason", "FAKE\nreason");
        request.setParameter("encType", "<FAKE>");
        request.setParameter("appointmentDate", "today");
        request.setParameter("userName", "FAKE\nname");
        try (var props = mockStatic(CarlosProperties.class);
             var _ = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            assertThat(execute(request, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
        }
        EctSessionBean entry = (EctSessionBean) request.getAttribute("EctSessionBean");
        assertThat(entry.reason).isNull();
        assertThat(entry.encType).isNull();
        assertThat(entry.appointmentDate).isNull();
        assertThat(entry.userName).isEqualTo("Synthetic Provider");
    }

    @Test
    void shouldCanonicalizeEquivalentAliases_whenOpeningTheRootEncounter() throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("00101", "9001");
            request.setParameter("demographic_no", "101", "000101");
            assertThat(execute(request, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
            assertEncounter((EctSessionBean) request.getAttribute("EctSessionBean"), "101", "9001");
            assertEncounter(EncounterPatientContext.findEncounter(request, "101"), "101", "9001");
            verify(security).hasPrivilege(login, "_demographic", "r", "101");
        }
    }

    @Test
    void shouldDenyPatientSpecificAccess_whenOnlyTheOtherChartIsAuthorized() {
        when(security.hasPrivilege(login, "_demographic", "r", "101")).thenReturn(false);
        MockHttpServletRequest request = request("101", "9001");
        try (var beans = clinicalBeans()) {
            assertThatThrownBy(() -> execute(request, new MockHttpServletResponse()))
                    .isInstanceOf(SecurityException.class);
            verify(security).hasPrivilege(login, "_demographic", "r", "101");
            verifyNoInteractions(manager, notes, charts, appointments);
            assertThat(beans.constructed()).isEmpty();
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
        }
    }

    /** Preferences &gt; eChart "Open Charts in ChartSpace" (#4349): which chart opens go to ChartSpace. */
    @Nested
    @DisplayName("ChartSpace preference")
    class ChartSpacePreference {

        @BeforeEach
        void chooseChartSpace() {
            when(displayPreferences.resolve("999998")).thenReturn(EchartDisplayPreferences.fromStoredValues(
                    java.util.Map.of("echart_open_chartspace", "true")));
        }

        @Test
        @DisplayName("should redirect a plain chart open to ChartSpace with the encounter context, before loading the chart")
        void shouldRedirectToChartSpace_whenProviderChoseIt() throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var patients = mockStatic(RxPatientData.class);
                 var beans = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "9001");
                request.setParameter("reason", "FAKE follow up");
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(request, response))
                        .startsWith("redirect:/encounter/chartspace?demographicNo=101&")
                        .contains("&curProviderNo=999998", "&appointmentNo=9001", "&reason=FAKE+follow+up",
                                "&encType=telephone", "&appointmentDate=2026-10-15");
                assertThat(beans.constructed()).as("no encounter bean is built for a redirected open").isEmpty();
                assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
                patients.verifyNoInteractions();
            }
        }

        @Test
        @DisplayName("should open the legacy eChart when the request asks for it with chartView=legacy")
        void shouldOpenLegacyEchart_whenChartViewIsLegacy() throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var patients = mockStatic(RxPatientData.class);
                 var beans = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "9001");
                request.setParameter("chartView", "legacy");
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(request, response))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                assertThat(response.getRedirectedUrl()).isNull();
            }
        }

        @Test
        @DisplayName("should keep the legacy eChart for an encounter that was opened from a message")
        void shouldOpenLegacyEchart_whenTheEntryNamesItsSource() throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var patients = mockStatic(RxPatientData.class);
                 var beans = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "9001");
                request.setParameter("source", "messenger");
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(request, response))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                assertThat(response.getRedirectedUrl()).isNull();
            }
        }

        /**
         * An encounter opened from Messenger records {@code source}, which hides the Bill button on
         * the notes page; ChartSpace's redirect does not carry it. A source-only entry and one that
         * also names its message both stay on the legacy eChart and record the source.
         */
        @ParameterizedTest(name = "with msgId: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("should record a supported entry source on the legacy eChart, with or without a message")
        void shouldRecordEntrySource_whenProviderChoseChartSpace(boolean withMessage) throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var _ = mockStatic(RxPatientData.class);
                 var _ = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "9001");
                request.setParameter("source", "messenger");
                if (withMessage) request.setParameter("msgId", "7");
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(request, response))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");

                assertThat(response.getRedirectedUrl()).isNull();
                EctSessionBean bean = (EctSessionBean) request.getAttribute("EctSessionBean");
                assertThat(bean.source).isEqualTo("messenger");
                assertThat(bean.oscarMsgID).isEqualTo(withMessage ? "7" : null);
                assertEncounter(bean, "101", "9001");
            }
        }

        @Test
        @DisplayName("should refuse a patient the provider may not read before offering ChartSpace")
        void shouldDenyBeforeRedirecting_whenThePatientIsNotReadable() {
            when(security.hasPrivilege(login, "_demographic", "r", "101")).thenReturn(false);
            MockHttpServletRequest request = request("101", null);
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertThatThrownBy(() -> execute(request, response)).isInstanceOf(SecurityException.class);
            assertThat(response.getRedirectedUrl()).isNull();
            verifyNoInteractions(displayPreferences);
        }

        @Test
        @DisplayName("should answer the program-domain refusal, not a redirect, for a patient outside the domain")
        void shouldReturnDomainError_beforeRedirecting() throws Exception {
            try (var props = mockStatic(CarlosProperties.class)) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                when(properties.getProperty("program_domain.show_echart", "false")).thenReturn("false");
                MockHttpServletRequest request = request("101", null);
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(request, response)).isEqualTo("casemgmt/domain-error");
                assertThat(response.getRedirectedUrl()).isNull();
                verifyNoInteractions(displayPreferences);
            }
        }
    }

    /**
     * Issue #4676: the entry remembers only the request's own patient's appointment.
     *
     * <p>The removed {@code appointmentList} branch loaded the named appointment's patient into the
     * bean and overwrote that patient's remembered entry before Index2.jsp refused the mismatch; the
     * ordinary entry remembered any appointment number it was given. The remembered appointment is
     * what the chart's later notes, forms and eForms are linked to.</p>
     */
    @Nested
    @DisplayName("appointment ownership (#4676)")
    class AppointmentOwnership {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"another patient's appointment", "another patient's appointment through appointmentList",
                "an appointment that does not exist", "an appointment that does not exist through appointmentList",
                "an appointment booked without a patient", "a deleted appointment"})
        @DisplayName("should refuse before loading or remembering either chart")
        void shouldRefuseBeforeLoadingOrRemembering_whenTheAppointmentIsNotThePatientsOwn(String scenario) throws Exception {
            when(appointments.find(9505)).thenReturn(appointment(9505, 0));
            if (scenario.equals("a deleted appointment")) {
                Appointment deleted = appointment(9404, 101);
                deleted.setStatus("D");
                when(appointments.find(9404)).thenReturn(deleted);
            }
            try (var props = mockStatic(CarlosProperties.class);
                 var patients = mockStatic(RxPatientData.class);
                 var beans = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest aEntry = request("101", "9001");
                aEntry.setParameter("reason", "FAKE reason A");
                assertThat(execute(aEntry, new MockHttpServletResponse()))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                MockHttpServletRequest bEntry = request("202", "9002");
                bEntry.setParameter("reason", "FAKE reason B");
                bEntry.setParameter("encType", "phone");
                assertThat(execute(bEntry, new MockHttpServletResponse()))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=202&");
                Object sessionBean = session.getAttribute("EctSessionBean");
                int built = beans.constructed().size();
                clearInvocations(notes, charts, manager, appointments);
                patients.clearInvocations();

                String appointment = scenario.startsWith("another") ? "9002"
                        : scenario.contains("without a patient") ? "9505" : "9404";
                MockHttpServletRequest hostile = request("101", appointment);
                if (scenario.endsWith("appointmentList")) hostile.setParameter("appointmentList", "true");
                hostile.setParameter("reason", "FAKE hostile reason");
                hostile.setParameter("encType", "hostile");
                MockHttpServletResponse response = new MockHttpServletResponse();

                assertThat(execute(hostile, response)).isNull();
                assertThat(response.getStatus()).isEqualTo(400);
                verify(appointments).find(Integer.parseInt(appointment));
                beans.constructed().subList(built, beans.constructed().size())
                        .forEach(bean -> verify(bean, never()).setUpEncounterPage(any(LoggedInInfo.class)));
                verifyNoInteractions(notes, charts);
                patients.verifyNoInteractions();
                assertThat(hostile.getAttribute("EctSessionBean")).isNull();
                assertThat(session.getAttribute("EctSessionBean")).isSameAs(sessionBean);
                EctSessionBean a = EncounterPatientContext.findEncounter(hostile, "101");
                assertEncounter(a, "101", "9001");
                assertThat(a.reason).isEqualTo("FAKE reason A");
                assertThat(a.encType).isEqualTo("telephone");
                EctSessionBean b = EncounterPatientContext.findEncounter(hostile, "202");
                assertEncounter(b, "202", "9002");
                assertThat(b.reason).isEqualTo("FAKE reason B");
                assertThat(b.encType).isEqualTo("phone");
            }
        }

        @Test
        @DisplayName("should open the patient's own appointment as an ordinary entry when appointmentList is sent")
        void shouldOpenAsOrdinaryEntry_whenAppointmentListNamesThePatientsOwnAppointment() throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var _ = mockStatic(RxPatientData.class);
                 var _ = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "9001");
                request.setParameter("appointmentList", "true");
                request.setParameter("reason", "FAKE reason A");
                assertThat(execute(request, new MockHttpServletResponse()))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                EctSessionBean bean = (EctSessionBean) request.getAttribute("EctSessionBean");
                assertEncounter(bean, "101", "9001");
                assertThat(bean.reason).as("the request's own entry metadata, not the appointment row's").isEqualTo("FAKE reason A");
                verify(bean).setUpEncounterPage(login);
                assertEncounter(EncounterPatientContext.findEncounter(request, "101"), "101", "9001");
                assertThat(EncounterPatientContext.findEncounter(request, "202")).isNull();
            }
        }

        @ParameterizedTest(name = "appointmentNo={0}")
        @ValueSource(strings = {"0", "000"})
        @DisplayName("should open without an appointment and without looking one up when none is named")
        void shouldOpenWithoutLookup_whenTheAppointmentIsZero(String zero) throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var _ = mockStatic(RxPatientData.class);
                 var _ = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", zero);
                assertThat(execute(request, new MockHttpServletResponse()))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                assertEncounter((EctSessionBean) request.getAttribute("EctSessionBean"), "101", "0");
                assertEncounter(EncounterPatientContext.findEncounter(request, "101"), "101", "0");
                verifyNoInteractions(appointments);
            }
        }

        @Test
        @DisplayName("should remember the appointment's own number, not the request's spelling of it")
        void shouldRememberTheRowsNumber_whenTheRequestPadsTheAppointment() throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var _ = mockStatic(RxPatientData.class);
                 var _ = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", "0009001");
                assertThat(execute(request, new MockHttpServletResponse()))
                        .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&");
                assertEncounter(EncounterPatientContext.findEncounter(request, "101"), "101", "9001");
            }
        }

        @ParameterizedTest(name = "appointmentNo={0}")
        @ValueSource(strings = {"9001x", "-9001", "1234567890", " 9001"})
        @DisplayName("should refuse a malformed appointment number without looking it up")
        void shouldRefuseWithoutLookup_whenTheAppointmentIsMalformed(String malformed) throws Exception {
            try (var props = mockStatic(CarlosProperties.class);
                 var _ = mockStatic(RxPatientData.class);
                 var beans = clinicalBeans()) {
                props.when(CarlosProperties::getInstance).thenReturn(properties);
                MockHttpServletRequest request = request("101", malformed);
                request.setParameter("appointmentList", "true");
                MockHttpServletResponse response = new MockHttpServletResponse();
                assertThat(execute(request, response)).isNull();
                assertThat(response.getStatus()).isEqualTo(400);
                beans.constructed().forEach(bean -> verify(bean, never()).setUpEncounterPage(any(LoggedInInfo.class)));
                assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
                verifyNoInteractions(appointments, notes, charts);
            }
        }

        @Test
        @DisplayName("should still refuse an unreadable patient before looking up the appointment")
        void shouldDenyBeforeLookup_whenThePatientIsNotReadable() {
            when(security.hasPrivilege(login, "_demographic", "r", "101")).thenReturn(false);
            MockHttpServletRequest request = request("101", "9002");
            request.setParameter("appointmentList", "true");
            MockHttpServletResponse response = new MockHttpServletResponse();
            try (var beans = clinicalBeans()) {
                assertThatThrownBy(() -> execute(request, response))
                        .isInstanceOf(SecurityException.class)
                        .hasMessage("missing required sec object (_demographic)");
                assertThat(beans.constructed()).isEmpty();
                verifyNoInteractions(appointments, manager, notes, charts);
                assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
                assertThat(EncounterPatientContext.findEncounter(request, "202")).isNull();
            }
        }
    }

    private static Appointment appointment(int id, int patient) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setDemographicNo(patient);
        return appointment;
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("invalidMessageIds")
    void shouldRefuseEveryInvalidHandoffValue_beforeCreatingClinicalBeans(String[] messageIds) throws Exception {
        MockHttpServletRequest request = request("101", "9001");
        request.setParameter("msgId", messageIds);
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (var beans = clinicalBeans()) {
            assertThat(execute(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(beans.constructed()).isEmpty();
        }
        assertThat(request.getAttribute("EctSessionBean")).isNull();
        assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
        verifyNoInteractions(manager, notes, charts, appointments);
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> invalidMessageIds() {
        return java.util.stream.Stream.of(
                new String[]{"0"}, new String[]{"-1"}, new String[]{"2147483648"},
                new String[]{"not-a-message"}, new String[]{"7", "8"},
                new String[]{"7", "not-a-message"}, new String[]{"7", ""},
                new String[]{"", "7"}, new String[0])
                .map(values -> org.junit.jupiter.params.provider.Arguments.of((Object) values));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7", "2147483647"})
    void shouldCanonicalizeEqualMessageValues_beforeTheLegacyEntryLoadsThem(String messageId) throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");
            request.setParameter("msgId", messageId, "7".equals(messageId) ? "0007" : messageId);

            assertThat(execute(request, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&")
                    .contains("&msgId=" + messageId);

            EctSessionBean bean = (EctSessionBean) request.getAttribute("EctSessionBean");
            assertThat(bean.oscarMsgID).isEqualTo(messageId);
            verify(bean).setUpEncounterPage(login);
            assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
        }
    }

    @Test
    void shouldReturnNotFoundWithoutRememberingTheEntry_whenTheLinkedMessageDisappears() throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = mockConstruction(EctSessionBean.class, (bean, context) ->
                     doThrow(new MissingMessageException()).when(bean).setUpEncounterPage(login))) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");
            request.setParameter("msgId", "7");
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertThat(execute(request, response)).isNull();

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(beans.constructed()).hasSize(1);
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
            assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
            verifyNoInteractions(manager, notes, charts);
        }
    }

    @Test
    void shouldPropagateClinicalLoaderErrors_whenTheyAreNotAMissingMessage() {
        try (var props = mockStatic(CarlosProperties.class);
             var patients = mockStatic(RxPatientData.class);
             var beans = mockConstruction(EctSessionBean.class, (bean, context) ->
                     doThrow(new IllegalArgumentException("FAKE unrelated clinical error"))
                             .when(bean).setUpEncounterPage(login))) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");
            request.setParameter("msgId", "7");

            assertThatThrownBy(() -> execute(request, new MockHttpServletResponse()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("FAKE unrelated clinical error");

            assertThat(beans.constructed()).hasSize(1);
            assertThat(request.getAttribute("EctSessionBean")).isNull();
            assertThat(session.getAttribute("EctSessionBean")).isSameAs(stale);
            verifyNoInteractions(manager, notes, charts);
        }
    }

    @Test
    @DisplayName("should redirect to logout without loading encounter when userrole is missing (DEF-260)")
    void shouldRedirectToLogout_whenUserRoleIsMissing() throws Exception {
        session.removeAttribute("userrole");
        try (var props = mockStatic(CarlosProperties.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");

            assertThat(execute(request, new MockHttpServletResponse())).isEqualTo("redirect:/logoutPage");
            assertThat(beans.constructed()).isEmpty();
            assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        }
    }

    @Test
    @DisplayName("should redirect to security error without loading encounter when _eChart read is denied")
    void shouldRedirectToSecurityError_whenEchartReadDenied() throws Exception {
        when(security.hasPrivilege(login, "_eChart", "r", null)).thenReturn(false);
        try (var props = mockStatic(CarlosProperties.class);
             var beans = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");

            assertThat(execute(request, new MockHttpServletResponse())).isEqualTo("redirect:/securityError?type=_eChart");
            assertThat(beans.constructed()).isEmpty();
            assertThat(EncounterPatientContext.findEncounter(request, "101")).isNull();
        }
    }

    @Test
    @DisplayName("should redirect to account locked when patient record is locked")
    void shouldRedirectToAccountLocked_whenPatientRecordLocked() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 101)).thenReturn(false);
        try (var props = mockStatic(CarlosProperties.class);
             var _ = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");

            assertThat(execute(request, new MockHttpServletResponse())).isEqualTo("redirect:/acctLocked.html");
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should URI-encode noteBody and reason when redirecting to the modern chart")
    void shouldEncodeRedirectParameters_whenRedirectingToModernChart() throws Exception {
        try (var props = mockStatic(CarlosProperties.class);
             var _ = clinicalBeans()) {
            props.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest request = request("101", "9001");
            request.setParameter("reason", "FAKE check&up");
            request.setParameter("noteBody", "line1&evil=1");

            assertThat(execute(request, new MockHttpServletResponse()))
                    .startsWith("redirect:/casemgmt/ViewForward?action=view&demographicNo=101&")
                    .contains("&reason=FAKE+check%26up")
                    .contains("&noteBody=line1%26evil%3D1");
        }
    }

    private MockedConstruction<EctSessionBean> clinicalBeans() {
        return mockConstruction(EctSessionBean.class, (bean, context) -> {
            when(bean.getDemographicNo()).thenAnswer(call -> bean.demographicNo);
            doAnswer(call -> {
                bean.patientFirstName = "Synthetic " + bean.demographicNo;
                bean.patientLastName = "Patient";
                bean.yearOfBirth = "1980";
                bean.monthOfBirth = "01";
                bean.dateOfBirth = "02";
                bean.eChartId = "chart-" + bean.demographicNo;
                bean.encounter = "Synthetic chart " + bean.demographicNo;
                return null;
            }).when(bean).setUpEncounterPage(login);
        });
    }

    private MockHttpServletRequest request(String patient, String appointment) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/encounter/IncomingEncounter");
        request.setSession(session);
        if (patient != null) request.setParameter("demographicNo", patient);
        if (appointment != null) request.setParameter("appointmentNo", appointment);
        request.setParameter("curProviderNo", "999998");
        request.setParameter("encType", "telephone");
        request.setParameter("appointmentDate", "2026-10-15");
        return request;
    }

    /** The page, or null if the entry was refused; the status is then in the response. */
    private String execute(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try {
            return PageRequests.answer(newController(EctIncomingEncounterController.class), "open", security, request,
                    response);
        } catch (ResponseStatusException refused) {
            response.setStatus(refused.getStatusCode().value());
            return null;
        }
    }

    private static void assertEncounter(EctSessionBean bean, String patient, String appointment) {
        assertThat(bean).isNotNull();
        assertThat(bean.demographicNo).isEqualTo(patient);
        assertThat(bean.appointmentNo).isEqualTo(appointment);
        assertThat(bean.patientFirstName).isEqualTo("Synthetic " + patient);
        assertThat(bean.providerNo).isEqualTo("999998");
    }
}
