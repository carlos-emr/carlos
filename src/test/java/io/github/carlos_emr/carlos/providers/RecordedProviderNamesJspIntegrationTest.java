/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.appointment.gate.ViewAppointmentWriteController;
import io.github.carlos_emr.carlos.appointment.gate.ViewEditAppointmentWriteController;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentDaySheetService;
import io.github.carlos_emr.carlos.appointment.service.DaySheetLoader;
import io.github.carlos_emr.carlos.appointment.web.AddAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.appointment.web.EditAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicPatientPickerViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicSearchBarViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicSearchController;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicSearchResultsViewModelAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler;
import io.github.carlos_emr.carlos.report.gate.ReportDaySheetController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the patient search, appointment and day sheet pages for a provider who joined after the user
 * logged in and one who has left. The session's {@code providerBean} holds neither, and the pages must
 * not show their patients as having no doctor.
 */
@Tag("integration")
@Tag("provider")
@DisplayName("Names of recorded providers on the search, appointment and day sheet pages")
class RecordedProviderNamesJspIntegrationTest {
    private static final String SEARCH = "/WEB-INF/jsp/demographic/demographicsearchresults.jsp";
    private static final String APPOINTMENT_SEARCH = "/WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp";
    private static final String REPORT_SEARCH = "/WEB-INF/jsp/demographic/demographicsearch2reportresults.jsp";
    private static final String LAB_SEARCH = "/WEB-INF/jsp/oscarMDS/PatientSearch.jsp";
    private static final String DAY_SHEET = "/WEB-INF/jsp/report/reportdaysheet.jsp";
    private static final String ADD = "/WEB-INF/jsp/appointment/addappointment.jsp";
    private static final String EDIT = "/WEB-INF/jsp/appointment/editappointment.jsp";
    private static final String USER = "999998";
    /** Added after the user logged in. */
    private static final String NEW = "101";
    /** Has left the clinic. */
    private static final String GONE = "102";
    /** A number no provider record holds, as an import can leave behind. */
    private static final String UNKNOWN = "999";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static PatientSearchViewModelAssembler labSearchAssembler;

    @BeforeAll
    static void startServer() throws Exception {
        Provider added = provider(NEW, "FAKE-New", "1");
        Provider gone = provider(GONE, "FAKE-Gone", "0");
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider(NEW)).thenReturn(added);
        when(providers.getProvider(GONE)).thenReturn(gone);

        List<Demographic> patients = List.of(patient(1, NEW), patient(2, GONE), patient(3, UNKNOWN), patient(4, ""));
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.searchForPatientList(any(), any(), anyBoolean())).thenReturn(patients);
        when(demographics.searchDemographicByNameAndNotStatus(any(), any(), anyInt(), anyInt(), any(), anyBoolean()))
                .thenReturn(patients);
        when(demographics.findLabPatientChoices(anyString(), anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(patients.stream().map(patient -> new DemographicDao.LabPatientChoice(
                        patient.getDemographicNo().toString(), "Sam", "FAKE-Patient", "", "", "", "",
                        "1980", "01", "01", patient.getProviderNo())).toList());
        labSearchAssembler = new PatientSearchViewModelAssembler(demographics, providers);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);

        List<AppointmentDaySheetRow> rows = List.of(row(NEW), row(GONE));
        DaySheetLoader daySheets = mock(DaySheetLoader.class);
        when(daySheets.load(any(), any())).thenReturn(rows);

        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        for (Demographic patient : patients) {
            Appointment appointment = new Appointment();
            appointment.setId(patient.getDemographicNo());
            appointment.setDemographicNo(patient.getDemographicNo());
            appointment.setProviderNo(USER);
            appointment.setName("FAKE-Patient, Sam");
            appointment.setStatus("t");
            appointment.setAppointmentDate(java.sql.Date.valueOf("2026-12-24"));
            appointment.setStartTime(java.sql.Time.valueOf("09:00:00"));
            appointment.setEndTime(java.sql.Time.valueOf("09:14:00"));
            when(appointments.find(patient.getDemographicNo().intValue())).thenReturn(appointment);
        }
        AppointmentStatus toDo = new AppointmentStatus();
        toDo.setStatus("t");
        toDo.setDescription("To Do");
        toDo.setColor("#FDFEC7");
        AppointmentStatusDao statuses = mock(AppointmentStatusDao.class);
        when(statuses.findActive()).thenReturn(List.of(toDo));
        DemographicManager patientsByNumber = mock(DemographicManager.class);
        when(patientsByNumber.getDemographic(any(), anyString())).thenAnswer(call -> patients.stream()
                .filter(patient -> patient.getDemographicNo().toString().equals(call.getArgument(1))).findFirst().orElse(null));

        AddAppointmentViewModelAssembler addAssembler = new AddAppointmentViewModelAssembler(
                mock(DemographicCustDao.class),
                providers,
                demographics,
                mock(EncounterFormDao.class),
                appointments,
                mock(SiteDao.class),
                mock(AppointmentTypeDao.class),
                statuses,
                mock(LookupListManager.class),
                mock(ScheduleDateDao.class),
                mock(RScheduleDao.class));
        EditAppointmentViewModelAssembler editAssembler = new EditAppointmentViewModelAssembler(
                mock(DemographicCustDao.class),
                mock(EncounterFormDao.class),
                patientsByNumber,
                appointments,
                mock(ProviderDataDao.class),
                mock(SiteDao.class),
                providers,
                mock(BillingONCHeader1Dao.class),
                mock(BillingONExtDao.class),
                mock(LookupListManager.class),
                mock(AppointmentTypeDao.class),
                statuses);
        DemographicMergedDao merged = mock(DemographicMergedDao.class);
        OscarLogDao oscarLogs = mock(OscarLogDao.class);
        UserPropertyDAO userProperties = mock(UserPropertyDAO.class);
        DemographicSearchBarViewModelAssembler searchBarAssembler =
                new DemographicSearchBarViewModelAssembler(security);
        DemographicSearchResultsViewModelAssembler searchResultsAssembler =
                new DemographicSearchResultsViewModelAssembler(
                        demographics, oscarLogs, merged, userProperties, providers, security);
        DemographicPatientPickerViewModelAssembler pickerAssembler =
                new DemographicPatientPickerViewModelAssembler(demographics, oscarLogs, merged, providers);
        server = JspRenderServer.builder(directory)
                .jsp(SEARCH, APPOINTMENT_SEARCH, REPORT_SEARCH, LAB_SEARCH, DAY_SHEET, ADD, EDIT)
                .grantRole("doctor", "x", security)
                .bean(ProviderDao.class, providers)
                .bean(DemographicDao.class, demographics)
                .bean(DemographicManager.class, patientsByNumber)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicMergedDao.class, merged)
                .bean(RecycleBinDao.class, mock(RecycleBinDao.class))
                .bean(OscarLogDao.class, oscarLogs)
                .bean(CaseManagementManager.class, mock(CaseManagementManager.class))
                .bean(UserPropertyDAO.class, userProperties)
                .controller(DemographicSearchController.class, () -> new DemographicSearchController(
                        security, searchBarAssembler, searchResultsAssembler, pickerAssembler))
                .controller(ReportDaySheetController.class, () -> new ReportDaySheetController(daySheets,
                        mock(AppointmentDaySheetService.class), security, providers))
                .controller(ViewAppointmentWriteController.class, () -> new ViewAppointmentWriteController(
                        addAssembler, mock(AppointmentCardSaveService.class)))
                .controller(ViewEditAppointmentWriteController.class, () -> new ViewEditAppointmentWriteController(
                        appointments, security, editAssembler))
                .bean(OscarAppointmentDao.class, appointments)
                .bean(AppointmentStatusDao.class, statuses)
                .bean(AppointmentTypeDao.class, mock(AppointmentTypeDao.class))
                .bean(BillingONCHeader1Dao.class, mock(BillingONCHeader1Dao.class))
                .bean(BillingONExtDao.class, mock(BillingONExtDao.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(MyGroupDao.class, mock(MyGroupDao.class))
                .bean(ProgramManager.class, mock(ProgramManager.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ProviderManager.class, mock(ProviderManager.class))
                .bean(SiteDao.class, mock(SiteDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @Test
    void shouldNameEachPatientsDoctor_onThePatientSearch() throws Exception {
        Document page = open(server.open("/demographic/DemographicSearch")
                .parameter("keyword", "FAKE").parameter("search_mode", "search_name"));

        // The column holds twelve characters; the mark of a doctor who has left is not cut off.
        assertThat(page.select("td.doctor").eachText())
                .containsExactly("FAKE-New, Da", "FAKE-Gone, D (Inactive)", UNKNOWN, "_");
    }

    @Test
    void shouldNameEachPatientsDoctor_onTheAppointmentPatientSearch() throws Exception {
        Document page = open(server.open("/demographic/DemographicSearchChoosePatient")
                .parameter("keyword", "FAKE").parameter("search_mode", "search_name").parameter("provider_no", USER));

        assertThat(page.select("td.doctor")).extracting(Element::text)
                .containsExactly("FAKE-New, Dana", "FAKE-Gone, Dana (Inactive)", UNKNOWN, "");
    }

    @ParameterizedTest
    @ValueSource(strings = {REPORT_SEARCH, LAB_SEARCH})
    void shouldResolveDoctorsMissingFromTheSession_onLabAndStatementSearches(String search) throws Exception {
        JspRenderServer.Request request = REPORT_SEARCH.equals(search)
                ? server.open("/demographic/ViewDemographicSearch2ReportResults")
                : server.request(search);
        Document page = request.parameter("keyword", "FAKE")
                .parameter("search_mode", "search_name").parameter("provider_no", USER)
                .render(req -> {
                    signIn(req);
                    if (LAB_SEARCH.equals(search)) {
                        req.setAttribute("page", labSearchAssembler.assemble(
                                "", "", "", "FAKE", "search_name", "", "0", "500", Locale.ENGLISH));
                    }
                }).assertOk().document();

        assertThat(page.select("td").eachText()).contains("FAKE-New, Dana", "FAKE-Gone, Dana (Inactive)", UNKNOWN);
    }

    @Test
    void shouldNameTheProviderOfEachTable_onTheDaySheet() throws Exception {
        Document page = open(server.open("/report/ViewReportdaysheet").parameter("provider_no", "*").parameter("dsmode", "all")
                .parameter("sdate", "2026-12-24").parameter("edate", "2026-12-24"));

        assertThat(page.select(".section-header").eachText())
                .containsExactly("FAKE-New, Dana - 2026-12-24", "FAKE-Gone, Dana (Inactive) - 2026-12-24");
    }

    @ParameterizedTest
    @CsvSource({"1, 'FAKE-New, Dana'", "2, 'FAKE-Gone, Dana (Inactive)'", "3, 999", "4, ''"})
    void shouldNameThePatientsDoctor_onTheEditAppointmentForm(int patient, String doctor) throws Exception {
        Document edit = open(server.open("/appointment/editappointment").parameter("appointment_no", String.valueOf(patient))
                .parameter("provider_no", USER));
        assertThat(edit.getElementById("mrp").val()).isEqualTo(doctor);
    }

    @ParameterizedTest
    @CsvSource({NEW + ", 'FAKE-New, Dana'", GONE + ", 'FAKE-Gone, Dana (Inactive)'", UNKNOWN + ", 999", "'', ''"})
    void shouldNameThePatientsDoctor_onTheAddAppointmentForm(String doctorNo, String doctor) throws Exception {
        Document add = open(server.open("/appointment/addappointment").parameter("bFirstDisp", "false").parameter("doctor_no", doctorNo)
                .parameter("provider_no", USER).parameter("year", "2026").parameter("month", "12").parameter("day", "24")
                .parameter("appointment_date", "2026-12-24").parameter("start_time", "09:00").parameter("duration", "15"));
        assertThat(add.getElementById("mrp").val()).isEqualTo(doctor);
    }

    private static Document open(JspRenderServer.Request request) throws Exception {
        return request.render(RecordedProviderNamesJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", USER);
        session.setAttribute("userfirstname", "FAKE");
        session.setAttribute("userlastname", "User");
        session.setAttribute("programId_oscarView", "0");
        // As the schedule left it when the user logged in.
        Properties active = new Properties();
        active.setProperty(USER, "FAKE-User, Dana");
        session.setAttribute("providerBean", active);
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-group");
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider(USER, "FAKE-User", "1"));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }

    private static Provider provider(String number, String lastName, String status) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("Dana");
        provider.setStatus(status);
        return provider;
    }

    private static Demographic patient(int number, String doctor) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(number);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("Sam");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        patient.setProviderNo(doctor);
        return patient;
    }

    private static AppointmentDaySheetRow row(String provider) {
        return new AppointmentDaySheetRow("1990-01-15", null, "2026-12-24", provider, "09:00:00", "09:14:00", "",
                "FAKE-Patient, Sam", null, "FAKE-Patient", "Sam", "F", null, null, null, null, null, null, null, null,
                1, "unversioned");
    }
}
