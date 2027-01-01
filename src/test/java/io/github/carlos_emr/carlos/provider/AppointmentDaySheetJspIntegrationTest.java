/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModel;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModelAssembler;
import io.github.carlos_emr.carlos.provider.web.ProviderScheduleController;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModelAssembler;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModelAssembler;
import io.github.carlos_emr.carlos.provider.web.TabAlertsRefreshViewModel;
import io.github.carlos_emr.carlos.provider.web.TabAlertsRefreshViewModelAssembler;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader;
import io.github.carlos_emr.carlos.schedule.service.ScheduleViewAuditService;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.sec.LoginFilter;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.UserActivityFilter;
import java.net.URI;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the day and week schedule ({@code appointmentprovideradminday.jsp}) and reads what the browser
 * gets for the visits of the day.
 */
@Tag("integration")
@Tag("schedule")
@DisplayName("Day and week schedule page")
@ExtendWith(MockInvocationReleaseExtension.class)
class AppointmentDaySheetJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/appointmentprovideradminday.jsp";
    private static final String VIEWER = "101";
    private static final LocalDate DAY = LocalDate.of(2027, 2, 1);
    private static final Set<String> RIGHTS = Set.of("_appointment", "_day", "_billing", "_appointment.doctorLink",
            "_masterLink", "_con");

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final WebApplicationContext TAG_CONTEXT = mock(WebApplicationContext.class);
    private static final ProviderDao PROVIDERS = mock(ProviderDao.class);
    private static final ProviderPreference PREFERENCE = new ProviderPreference();
    private static final Set<Integer> LOADED = new HashSet<>();
    private static final List<Appointment> VISITS = new ArrayList<>();
    private static final Map<Integer, Demographic> PATIENTS = new HashMap<>();
    /** The patients whose record is closed to the viewer. */
    private static final Set<Integer> CLOSED = new HashSet<>();
    private static final ScheduleViewAuditService AUDIT = mock(ScheduleViewAuditService.class);
    /** Whether the viewer has the general rights to patient records and ticklers. */
    private static boolean generalRights;
    private static boolean ticklerPolicyFailure;
    private static boolean alertPolicyFailure;
    private static String viewerLastName;

    @BeforeAll
    static void startServer() throws Exception {
        Provider viewer = provider(VIEWER, "FAKE-Viewer");
        viewer.setOhipNo("222222");
        when(PROVIDERS.getProvider(VIEWER)).thenReturn(viewer);
        when(PROVIDERS.getActiveProviders()).thenReturn(List.of(viewer));
        when(PROVIDERS.getProviders(any(String[].class))).thenReturn(List.of(viewer));

        PREFERENCE.setProviderNo(VIEWER);
        PREFERENCE.setStartHour(8);
        ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
        when(preferences.find(VIEWER)).thenReturn(PREFERENCE);

        AppointmentStatusDao statuses = mock(AppointmentStatusDao.class);
        List<AppointmentStatus> clinicStatuses = List.of(status("t", "#FDFEC7", "starbill.gif"),
                status("B", "#3ea4e1", "billed.gif"), status("C", "#999999", "cancel.gif"));
        when(statuses.findActive()).thenReturn(clinicStatuses);

        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        when(appointments.findByProvidersAndDateRange(any(), any(), any(), any(), any()))
                .thenAnswer(call -> new ArrayList<>(VISITS));

        SecurityInfoManager security = security();
        ScheduleDateDao scheduleDates = mock(ScheduleDateDao.class);
        UserPropertyDAO userProperties = mock(UserPropertyDAO.class);
        UserProperty allTeams = new UserProperty();
        allTeams.setValue("-1");
        when(userProperties.getProp(VIEWER, UserProperty.CONSULTATION_TEAM_WARNING)).thenReturn(allTeams);
        ConsultationRequestDao consultations = mock(ConsultationRequestDao.class);
        when(consultations.getCountReferralsAfterCutOffDateAndNotCompleted(any())).thenReturn(3);
        // ConsultTag resolves these beans through the servlet context.
        when(TAG_CONTEXT.getBean(ConsultationRequestDao.class)).thenReturn(consultations);
        when(TAG_CONTEXT.getBean(UserPropertyDAO.class)).thenReturn(userProperties);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.getDemographics(any())).thenAnswer(call -> {
            List<Integer> ids = call.getArgument(0);
            LOADED.addAll(ids);
            for (int patient : ids) {
                require(security, "_demographic", patient);
            }
            return ids.stream().map(PATIENTS::get).toList();
        });
        DemographicCustDao alerts = mock(DemographicCustDao.class);
        when(alerts.findByDemographicNos(any())).thenAnswer(_ -> {
            require(security, "_demographic", 0);
            return Map.of();
        });
        when(alerts.find(0)).thenAnswer(_ -> {
            require(security, "_demographic", 0);
            return null;
        });
        TicklerDao ticklers = mock(TicklerDao.class);
        when(ticklers.search_tickler(any(), any())).thenAnswer(_ -> {
            require(security, "_tickler", 0);
            return List.of();
        });
        when(ticklers.findActiveByDemographicNosAndDate(any(), any())).thenAnswer(call -> {
            require(security, "_tickler", 0);
            for (int patient : call.<Collection<Integer>>getArgument(0)) {
                require(security, "_tickler", patient);
            }
            return Map.of();
        });
        PreventionManager preventions = mock(PreventionManager.class);
        // The rules read the birth date, which throws when it is not one.
        when(preventions.getWarningsForPatients(any())).thenAnswer(call -> {
            Map<Integer, Optional<String>> warnings = new HashMap<>();
            for (Demographic patient : call.<Collection<Demographic>>getArgument(0)) {
                require(security, "_demographic", patient.getDemographicNo());
                try {
                    warnings.put(patient.getDemographicNo(), Optional.of(
                            patient.getBirthDay() == null ? "" : "[Flu=FAKE flu vaccine due]"));
                } catch (NumberFormatException invalidDate) {
                    warnings.put(patient.getDemographicNo(), Optional.empty());
                }
            }
            return warnings;
        });
        LegacyScheduleDayPreloader preloader = new LegacyScheduleDayPreloader(
                scheduleDates, appointments, patients, alerts, ticklers, userProperties, security, preventions);

        SiteDao sites = mock(SiteDao.class);
        MyGroupDao groups = mock(MyGroupDao.class);
        MyGroupAccessRestrictionDao restrictions = mock(MyGroupAccessRestrictionDao.class);

        ScheduleWorkspacePreferenceResolver workspace = mock(ScheduleWorkspacePreferenceResolver.class);
        when(workspace.resolve(VIEWER)).thenReturn(new ScheduleWorkspacePreferences(false, true, true));

        ScheduleResourceResolver resourceResolver =
                new ScheduleResourceResolver(security, sites, groups, restrictions, PROVIDERS);
        TabAlertsRefreshViewModelAssembler tabAlerts = mock(TabAlertsRefreshViewModelAssembler.class);
        when(tabAlerts.assemble(eq("oscar_aged_consults"), any())).thenReturn(
                new TabAlertsRefreshViewModel("oscar_aged_consults", 3, 0, false));
        MainMenuViewModelAssembler menuAssembler = mock(MainMenuViewModelAssembler.class);
        when(menuAssembler.assemble(any(), any())).thenAnswer(_ -> new MainMenuViewModel(
                "/carlos", "/carlos/images/oscar_logo_small.png", false, false, false,
                true, false, false, false, false, false, false, false, false,
                "/carlos/provider/providercontrol", null, "/carlos/demographic/ViewSearch",
                "/carlos/web/inboxhub/Inboxhub?method=displayInboxForm", "#",
                "/carlos/web/inboxhub/Inboxhub?method=displayInboxForm&unclaimed=1", "#",
                "/carlos/tickler/ViewTicklerMain", "/carlos/messenger/DisplayMessages",
                "/carlos/encounter/IncomingConsultation", "/carlos/documentManager/ViewDocumentReport",
                "/carlos/report/ViewReportindex", "/carlos/admin/ManageBillingReferral",
                "/carlos/oscarWorkflow/WorkFlowList", "/carlos/programs/ProgramWaitlist",
                "/carlos/administration", "/carlos/web/dashboard/display/sharedOutcomesDashboard",
                "/carlos/Scratch", "/carlos/provider/ViewProviderPreference", "/carlos/logoutPage",
                false, false, false, 0, false, 0, false, 0, 0, true, false, false, false, false,
                false, 0L, false, false, false, List.of(), "", List.of(), false, "Dana FAKE-Viewer"));
        ScheduleDayViewModelAssembler dayAssembler = new ScheduleDayViewModelAssembler(
                security,
                userProperties,
                PROVIDERS,
                preferences,
                sites,
                groups,
                restrictions,
                mock(ScheduleTemplateCodeDao.class),
                scheduleDates,
                mock(ProviderSiteDao.class),
                mock(LookupListManager.class),
                preventions,
                preloader,
                resourceResolver,
                mock(ClinicMessageManager.class),
                AUDIT,
                new SchedulePageScriptService(userProperties),
                menuAssembler,
                tabAlerts);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .bean(SecurityInfoManager.class, security)
                .bean(SecObjPrivilegeDao.class, privileges())
                .bean(AppointmentStatusDao.class, statuses)
                .controller(ProviderScheduleController.class, () -> new ProviderScheduleController(
                        security, workspace, mock(AppointmentStatusTransitionService.class),
                        dayAssembler, mock(ScheduleMonthViewModelAssembler.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @BeforeEach
    void clearDay() {
        PREFERENCE.setEndHour(18);
        PREFERENCE.setEveryMin(15);
        PREFERENCE.getAppointmentScreenQuickLinks().clear();
        LOADED.clear();
        VISITS.clear();
        PATIENTS.clear();
        CLOSED.clear();
        clearInvocations(AUDIT, PROVIDERS);
        generalRights = true;
        ticklerPolicyFailure = false;
        alertPolicyFailure = false;
        viewerLastName = "FAKE-Viewer";
    }

    @ParameterizedTest
    @CsvSource({"viewall, 0", "weekView, true"})
    void shouldArriveComplete_atTheAddressOfTheSchedule(String parameter, String value) throws Exception {
        visit(11, 501, patient(501, "Firstchart"), "t", "09:00", "09:14");

        JspRenderServer.RenderedPage page = open(server.open("/provider/providercontrol"), parameter, value);

        assertThat(cellOf(page.document(), 11).text()).containsIgnoringCase("Firstchart");
        assertThat(page.document().getElementById("contextPath")).isNotNull();
        assertThat(page.body().stripTrailing()).contains("</html>").endsWith("</html>");
    }

    @Test
    void shouldRenderTheOverdueConsultationCount_beforeAnyBrowserRefresh() throws Exception {
        Document page = open("viewall", "0");

        assertThat(page.select("#oscar_aged_consults .tabalert sup").text()).isEqualTo("3");
    }

    @Test
    @DisplayName("quick links use the provider's updated OHIP number for every visit with one lookup")
    void shouldUseCurrentProviderOhipOnce_whenTheSessionHasAnOlderNumber() throws Exception {
        PREFERENCE.getAppointmentScreenQuickLinks().add(new ProviderPreference.QuickLink(
                "Lookup", "https://fake.example.invalid/${providerOhip}/${demographicId}"));
        visit(11, 501, patient(501, "Firstchart"), "t", "09:00", "09:14");
        visit(12, 502, patient(502, "Secondchart"), "t", "10:00", "10:14");

        Document page = open("viewall", "0");

        assertThat(cellOf(page, 11).select("a[title=Lookup]").attr("data-url")).contains("222222/501");
        assertThat(cellOf(page, 12).select("a[title=Lookup]").attr("data-url")).contains("222222/502");
        verify(PROVIDERS).getProvider(VIEWER);
    }

    @ParameterizedTest
    @CsvSource({"en,Quick links", "fr,Les liens rapides", "'de-DE,fr;q=0.9',Les liens rapides"})
    @DisplayName("a stored HTTP health-number link stays visible with a localized explanation and no destination")
    void shouldDisableExternalHttpQuickLink_whenItWouldExposeAHealthNumber(String languages, String explanation)
            throws Exception {
        PREFERENCE.getAppointmentScreenQuickLinks().add(new ProviderPreference.QuickLink(
                "Old", "http://fake.example.invalid/?hin=${demographicHin}"));
        Demographic chart = patient(501, "Firstchart");
        chart.setHin("0000007478");
        visit(11, 501, chart, "t", "09:00", "09:14");

        var cell = cellOf(open("viewall", "0", languages), 11);

        var disabled = cell.select("[role=link][aria-disabled=true]");
        assertThat(disabled.text()).isEqualTo("Old");
        assertThat(disabled.attr("title")).startsWith(explanation).contains("HTTPS");
        assertThat(cell.html()).doesNotContain("fake.example.invalid", "0000007478");
    }

    @Test
    @DisplayName("the page title shows the signed-in provider's name as text, whatever it contains")
    void shouldShowTheProvidersNameAsText_inThePageTitle() throws Exception {
        viewerLastName = "FAKE</title><s>&amp;";

        Document page = open("viewall", "0");

        assertThat(page.select("s")).isEmpty();
        assertThat(page.title()).contains("FAKE</title><s>&amp;, D").contains("Appointment Access");
    }

    @Test
    @DisplayName("the provider list of the week view shows the names as text, whatever they contain")
    void shouldShowTheProvidersNameAsText_inTheListOfTheWeekView() throws Exception {
        viewerLastName = "FAKE</select><s>&amp;";

        Document page = open("weekView", "true");

        assertThat(page.select("s")).isEmpty();
        assertThat(page.select("select[name=provider_select] option").eachText())
                .containsExactly("FAKE</select><s>&amp;, Dana");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"day of one provider, viewall, 0", "day of a group, viewall, 1", "week, weekView, true"})
    @DisplayName("a visit of a patient whose record is closed to the user is drawn as occupied time")
    void shouldDrawOccupiedTime_forAPatientClosedToTheUser(String view, String parameter, String value) throws Exception {
        visit(11, 501, patient(501, "Openchart"), "t", "09:00", "09:29");
        visit(12, 502, patient(502, "Closedchart"), "B", "10:00", "10:44");
        CLOSED.add(502);

        Document page = open(parameter, value);

        assertThat(cellOf(page, 11).text()).containsIgnoringCase("Openchart");
        Element closed = onlyOccupied(page);
        assertThat(closed.attr("rowspan")).isEqualTo("3");
        assertThat(closed.select("a, img, [title], [onclick], [data-url], [data-on-click]")).isEmpty();
        // The class and colour of the block say nothing of the visit's status either.
        assertThat(closed.outerHtml()).doesNotContain("Cancelled").doesNotContain("#3ea4e1");
        assertThat(page.html()).doesNotContainIgnoringCase("Closedchart").doesNotContain("FAKE reason 12")
                .doesNotContain("FAKE notes 12").doesNotContain("appointment_no=12&");
        assertThat(patientsOnRecord()).containsExactly(501);
    }

    @Test
    @DisplayName("a cancelled visit of a patient whose record is closed to the user is left out, for its time is free")
    void shouldLeaveOutACancelledVisit_forAPatientClosedToTheUser() throws Exception {
        visit(12, 502, patient(502, "Closedchart"), "C", "10:00", "10:44");
        visit(13, 503, patient(503, "Openchart"), "t", "11:00", "11:14");
        CLOSED.add(502);

        Document page = open("viewall", "0");

        assertThat(page.select("td.appt")).hasSize(1);
        assertThat(cellOf(page, 13).text()).containsIgnoringCase("Openchart");
        assertThat(page.html()).doesNotContainIgnoringCase("Closedchart").doesNotContain("Occupied");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"day of one provider, viewall, 0", "day of a group, viewall, 1", "week, weekView, true"})
    @DisplayName("the column says how many visits lie outside the hours shown, which draw none of them")
    void shouldSayHowManyVisitsAreNotDrawn_outsideTheHoursShown(String view, String parameter, String value) throws Exception {
        visit(11, 501, patient(501, "Earlychart"), "t", "06:00", "06:14");
        visit(12, 502, patient(502, "Closedchart"), "t", "07:45", "07:59");
        CLOSED.add(502);
        visit(13, 503, patient(503, "Reachingin"), "t", "07:50", "08:04");
        // An end hour of 18 is drawn up to 19:00.
        visit(14, 504, patient(504, "Lastchart"), "t", "18:45", "19:14");
        booking(15, "FAKE-Walkin, Wim", "19:00", "19:14");
        visit(16, 505, patient(505, "Cancelledchart"), "C", "20:00", "20:14");

        Document page = open(parameter, value);

        assertThat(page.select(".outside-hours").eachText()).containsExactly("2 visits before 08:00", "1 visit after 19:00");
        assertThat(cellOf(page, 13).text()).containsIgnoringCase("Reachingin");
        assertThat(cellOf(page, 14).text()).containsIgnoringCase("Lastchart");
        assertThat(page.select("td.appt")).hasSize(2);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"day of one provider, viewall, 0", "day of a group, viewall, 1", "week, weekView, true"})
    @DisplayName("a 45-minute schedule counts later visits without loading their patients")
    void shouldLoadOnlyPatientsInDrawnSlots_whenTheFinalHourIsPartial(String view, String parameter, String value)
            throws Exception {
        PREFERENCE.setEndHour(17);
        PREFERENCE.setEveryMin(45);
        visit(11, 501, patient(501, "Lastchart"), "t", "17:44", "17:44");
        visit(12, 502, patient(502, "Latechart"), "t", "17:50", "17:59");

        Document page = open(parameter, value);

        assertThat(page.select(".outside-hours").eachText()).containsExactly("1 visit after 17:45");
        assertThat(cellOf(page, 11).text()).containsIgnoringCase("Lastchart");
        assertThat(page.select("td.appt")).hasSize(1);
        assertThat(LOADED).containsExactly(501);
    }

    @Test
    @DisplayName("nothing is said of the hours when they show every visit")
    void shouldSayNothingOfTheHours_whenTheyShowEveryVisit() throws Exception {
        visit(11, 501, patient(501, "Openchart"), "t", "08:00", "08:14");
        visit(12, 502, patient(502, "Lastchart"), "t", "18:45", "18:59");
        // Runs past midnight from the day before, on which it is counted.
        visit(13, 503, patient(503, "Nightchart"), "t", "23:30", "00:29").setAppointmentDate(Date.valueOf(DAY.minusDays(1)));

        assertThat(open("viewall", "0").select(".outside-hours")).isEmpty();
    }

    @Test
    @DisplayName("a user without the general right to patient records still gets the day")
    void shouldDrawTheDay_forAUserWithoutTheGeneralRight() throws Exception {
        generalRights = false;
        visit(12, 502, patient(502, "Closedchart"), "t", "10:00", "10:44");
        CLOSED.add(502);
        booking(14, "FAKE-Walkin, Wim", "11:00", "11:14");

        Document page = open("viewall", "0");

        assertThat(onlyOccupied(page).text()).doesNotContainIgnoringCase("Closedchart");
        assertThat(cellOf(page, 14).text()).contains("FAKE-WALKIN, WIM");
    }

    @ParameterizedTest
    @CsvSource({"19x1,05,06", "1980,xx,06", "1980,--,06", "1980,05,1O"})
    @DisplayName("a visit of a patient whose stored birth date is not a date is drawn without an age")
    void shouldDrawAVisitWithoutAnAge_whenTheBirthDateIsNotADate(String year, String month, String day) throws Exception {
        Demographic patient = patient(504, "Oddbirth");
        patient.setYearOfBirth(year);
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        visit(15, 504, patient, "t", "09:00", "09:29");
        visit(13, 503, patient(503, "Openchart"), "t", "11:00", "11:14");

        Document page = open("viewall", "0");

        assertThat(tooltipOf(page, 15)).contains("Oddbirth, Fay<br>").doesNotContain("flu vaccine");
        assertThat(cellOf(page, 15).select(".prevention-warning-unavailable").text())
                .isEqualTo("Prevention warnings could not be loaded.");
        assertThat(cellOf(page, 13).select(".prevention-warning-unavailable")).isEmpty();
        assertThat(tooltipOf(page, 13)).containsPattern("Openchart, Fay - 4\\d ").contains("FAKE flu vaccine due");
    }

    @Test
    void shouldWarnOnceAndRecover_whenPatientAlertAccessCannotBeChecked() throws Exception {
        visit(15, 504, patient(504, "Openchart"), "t", "09:00", "09:29");
        visit(13, 503, patient(503, "Second"), "t", "11:00", "11:14");
        alertPolicyFailure = true;
        Document failed = open("viewall", "0");
        var warnings = failed.select(".patient-alerts-unavailable[role=alert]");
        assertThat(warnings).hasSize(1);
        assertThat(warnings.text()).isEqualTo("Patient alerts and notes could not be loaded.");
        assertThat(failed.select(".tickler-warning-unavailable")).isEmpty();
        assertThat(tooltipOf(failed, 15)).contains("Openchart, Fay");

        alertPolicyFailure = false;
        assertThat(open("viewall", "0").select(".patient-alerts-unavailable")).isEmpty();
    }

    @Test
    void shouldWarnOnceAndRecover_whenTheTicklerPolicyCannotBeRead() throws Exception {
        visit(15, 504, patient(504, "Openchart"), "t", "09:00", "09:29");
        visit(13, 503, patient(503, "Second"), "t", "11:00", "11:14");
        ticklerPolicyFailure = true;

        Document failed = open("viewall", "0");
        var warnings = failed.select(".tickler-warning-unavailable[role=alert]");
        assertThat(warnings).hasSize(1);
        assertThat(warnings.text()).isEqualTo("Tickler notes could not be loaded.");
        assertThat(tooltipOf(failed, 15)).contains("Openchart, Fay");

        ticklerPolicyFailure = false;
        assertThat(open("viewall", "0").select(".tickler-warning-unavailable")).isEmpty();
    }

    @Test
    void shouldReplaceUnavailableIndicatorWithWarnings_whenTheNextEvaluationSucceeds() throws Exception {
        Demographic patient = patient(504, "Oddbirth");
        patient.setYearOfBirth("19x1");
        visit(15, 504, patient, "t", "09:00", "09:29");

        Document failed = open("viewall", "0");
        assertThat(cellOf(failed, 15).select(".prevention-warning-unavailable")).hasSize(1);
        assertThat(cellOf(failed, 15).select("img[src$=stop_sign.png]")).isEmpty();

        patient.setYearOfBirth("1980");
        Document recovered = open("viewall", "0");
        assertThat(cellOf(recovered, 15).select(".prevention-warning-unavailable")).isEmpty();
        assertThat(cellOf(recovered, 15).select("img[src$=stop_sign.png]")).hasSize(1);
        assertThat(tooltipOf(recovered, 15)).contains("FAKE flu vaccine due");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"day of one provider, viewall, 0", "day of a group, viewall, 1", "week, weekView, true"})
    @DisplayName("a booking that was stored without a name is drawn, with the link that opens it")
    void shouldDrawABooking_whenItWasStoredWithoutAName(String view, String parameter, String value) throws Exception {
        booking(14, null, "09:00", "09:29");
        booking(16, "FAKE-Walkin, Wim", "11:00", "11:14");

        Document page = open(parameter, value);

        assertThat(cellOf(page, 14).select("a[data-title-full] span").text()).isEqualTo(".");
        assertThat(tooltipOf(page, 14)).contains("9:00-9:29").doesNotContain("null");
        assertThat(cellOf(page, 16).text()).contains("FAKE-WALKIN");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"day of one provider, viewall, 0", "day of a group, viewall, 1", "week, weekView, true"})
    @DisplayName("nothing that one automatic refresh loads counts as the user's activity")
    void shouldLeaveBothInactivityTimersAlone_duringAnAutomaticRefresh(String view, String parameter, String value)
            throws Exception {
        visit(11, 501, patient(501, "Openchart"), "t", "09:00", "09:29");
        List<String> refresh = new ArrayList<>(List.of("/carlos/provider/providercontrol?displaymode=day"));
        refresh.addAll(filesOf(open(parameter, value)));
        // What the filters around the page and its scripts add to it.
        refresh.addAll(List.of("/carlos/csrfguard", "/carlos/share/javascript/logoutBroadcast.js",
                "/carlos/provider/ViewTabAlertsRefresh?id=oscar_new_lab",
                "/carlos/status/SessionHeartbeat?autoRefresh=true", "/carlos/library/fontawesome/webfonts/fa-solid-900.woff2"));
        assertThat(refresh)
                .anyMatch(address -> address.startsWith("/carlos/js/provider/schedulePage.js?v="))
                .anyMatch(address -> address.startsWith("/carlos/js/provider/appointmentDay.js?v="))
                .anyMatch(address -> address.startsWith("/carlos/css/topnav.css?v="))
                .contains("/carlos/images/oscar_logo_small.png");

        MockHttpSession session = new MockHttpSession();
        session.setMaxInactiveInterval(7200);
        session.setAttribute("user", VIEWER);
        session.setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, 42);
        java.util.Date signInTimer = new java.util.Date(System.currentTimeMillis() - 59 * 60_000L);
        long activityTimer = signInTimer.getTime();
        session.setAttribute("last_request_time", signInTimer);
        session.setAttribute("LAST_USER_ACTIVITY", activityTimer);

        List<String> counted = new ArrayList<>();
        for (String address : refresh) {
            assertThat(answerOfTheFilters(session, address)).as(address).isNull();
            if (session.getAttribute("last_request_time") != signInTimer
                    || !session.getAttribute("LAST_USER_ACTIVITY").equals(activityTimer)) {
                counted.add(address);
                session.setAttribute("last_request_time", signInTimer);
                session.setAttribute("LAST_USER_ACTIVITY", activityTimer);
            }
        }
        assertThat(counted).as("requests of the refresh that restarted a timer").isEmpty();

        signInTimer.setTime(System.currentTimeMillis() - 61 * 60_000L);
        assertThat(answerOfTheFilters(session, refresh.getFirst())).isEqualTo("/carlos/logoutPage");
    }

    /** The files the browser fetches for a page. */
    private static List<String> filesOf(Document page) {
        List<String> files = new ArrayList<>(page.select("link[href]").eachAttr("href"));
        files.addAll(page.select("script[src], img[src], input[src]").eachAttr("src"));
        files.removeIf(file -> !file.startsWith("/carlos/"));
        return files;
    }

    /** Sends a request through both inactivity filters; the address it is redirected to, or null when it may pass. */
    private static String answerOfTheFilters(MockHttpSession session, String address) throws Exception {
        URI target = URI.create(address);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", target.getPath());
        request.setContextPath("/carlos");
        request.setSession(session);
        for (String pair : target.getQuery() == null ? new String[0] : target.getQuery().split("&")) {
            request.addParameter(pair.substring(0, pair.indexOf('=')), pair.substring(pair.indexOf('=') + 1));
        }
        AccountLivenessResolver accounts = mock(AccountLivenessResolver.class);
        when(accounts.isLoginLive(42)).thenReturn(true);
        LoginFilter signIn = new LoginFilter(accounts);
        MockHttpServletResponse response = new MockHttpServletResponse();
        signIn.doFilter(request, response, (next, answer) ->
                new UserActivityFilter().doFilter(next, answer, new MockFilterChain()));
        return response.getRedirectedUrl();
    }

    private static Document open(String parameter, String value) throws Exception {
        return open(parameter, value, "en");
    }

    private static Document open(String parameter, String value, String languages) throws Exception {
        return open(server.open("/provider/providercontrol").header("Accept-Language", languages), parameter, value).document();
    }

    private static JspRenderServer.RenderedPage open(JspRenderServer.Request page, String parameter, String value)
            throws Exception {
        return page
                .parameter("year", String.valueOf(DAY.getYear()))
                .parameter("month", String.valueOf(DAY.getMonthValue()))
                .parameter("day", String.valueOf(DAY.getDayOfMonth()))
                .parameter("view", "0")
                .parameter("displaymode", "day")
                .parameter("dboperation", "searchappointmentday")
                .parameter("provider_no", VIEWER)
                .parameter(parameter, value)
                .render(request -> {
                    request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, TAG_CONTEXT);
                    request.getSession().setAttribute("user", VIEWER);
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("userfirstname", "Dana");
                    request.getSession().setAttribute("userlastname", viewerLastName);
                    LoggedInInfo info = new LoggedInInfo();
                    Provider signedIn = provider(VIEWER, viewerLastName);
                    signedIn.setOhipNo("111111");
                    info.setLoggedInProvider(signedIn);
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
                })
                .assertOk();
    }

    /** The cell whose link opens the appointment with this number. */
    private static Element cellOf(Document page, int appointment) {
        Elements cells = page.select("td.appt:has(a[data-url*=appointment_no=" + appointment + "&])");
        assertThat(cells).as("cells of appointment " + appointment).hasSize(1);
        return cells.first();
    }

    private static String tooltipOf(Document page, int appointment) {
        return cellOf(page, appointment).select("a[data-title-full]").attr("data-title-full");
    }

    private static Element onlyOccupied(Document page) {
        Elements cells = page.select("td.appt:contains(Occupied (Restricted))");
        assertThat(cells).as("cells drawn as occupied").hasSize(1);
        return cells.first();
    }

    @SuppressWarnings("unchecked")
    private static Collection<Integer> patientsOnRecord() {
        ArgumentCaptor<Collection<Integer>> shown = ArgumentCaptor.forClass(Collection.class);
        verify(AUDIT).recordOpened(any(), any(), any(), shown.capture());
        return shown.getValue();
    }

    private static Appointment visit(int number, int patient, Demographic record, String status, String from, String to) {
        Appointment visit = new Appointment();
        ReflectionTestUtils.setField(visit, "id", number);
        visit.setProviderNo(VIEWER);
        visit.setAppointmentDate(Date.valueOf(DAY));
        visit.setStartTime(Time.valueOf(from + ":00"));
        visit.setEndTime(Time.valueOf(to + ":00"));
        visit.setDemographicNo(patient);
        visit.setStatus(status);
        visit.setReason("FAKE reason " + number);
        visit.setNotes("FAKE notes " + number);
        if (record != null) {
            visit.setName(record.getLastName());
            PATIENTS.put(patient, record);
        }
        VISITS.add(visit);
        return visit;
    }

    /** A booking under a name that is no patient's. */
    private static Appointment booking(int number, String name, String from, String to) {
        Appointment booking = visit(number, 0, null, "t", from, to);
        booking.setName(name);
        return booking;
    }

    private static Demographic patient(int number, String lastName) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(number);
        patient.setLastName(lastName);
        patient.setFirstName("Fay");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("06");
        return patient;
    }

    /** Answers as the real manager does: a closed record is refused whatever the general right says. */
    private static SecurityInfoManager security() {
        Secuserrole doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.getRoles(any())).thenReturn(List.of(doctor));
        Answer<Boolean> right = call -> {
            String object = call.getArgument(1);
            String patient = call.getArgument(3) == null ? null : String.valueOf(call.<Object>getArgument(3));
            if ("_appointment".equals(object)) {
                return true;
            }
            return generalRights && (patient == null || !CLOSED.contains(Integer.valueOf(patient)));
        };
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class))).thenAnswer(right);
        when(security.hasPrivilegeReadOnly(any(), any(), any(), nullable(String.class))).thenAnswer(right);
        when(security.hasPrivilegeReadOnlyOrThrow(any(), any(), any(), nullable(String.class))).thenAnswer(call -> {
            if ((ticklerPolicyFailure && "_tickler".equals(call.getArgument(1)))
                    || (alertPolicyFailure && "_demographic".equals(call.getArgument(1)) && call.getArgument(3) == null)) {
                throw new IllegalStateException("policy read unavailable");
            }
            return right.answer(call);
        });
        when(security.getReadableDemographicIds(any(), any())).thenCallRealMethod();
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        return security;
    }

    private static void require(SecurityInfoManager security, String object, int patient) {
        if (!security.hasPrivilege(null, object, "r", patient > 0 ? String.valueOf(patient) : null)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }

    private static AppointmentStatus status(String code, String colour, String icon) {
        AppointmentStatus status = new AppointmentStatus();
        status.setStatus(code);
        status.setDescription("FAKE status " + code);
        status.setColor(colour);
        status.setIcon(icon);
        status.setActive(1);
        return status;
    }

    /** The doctor role can see the day sheet, visit links and consultation tab. */
    private static SecObjPrivilegeDao privileges() {
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(any())).thenAnswer(call -> {
            List<SecObjPrivilege> granted = new ArrayList<>();
            for (String object : call.<Collection<String>>getArgument(0)) {
                if (!RIGHTS.contains(object)) continue;
                SecObjPrivilege right = new SecObjPrivilege();
                right.setId(new SecObjPrivilegePrimaryKey("doctor", object));
                right.setPrivilege("x");
                right.setPriority(0);
                granted.add(right);
            }
            return granted;
        });
        return privileges;
    }

    private static Provider provider(String number, String lastName) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("Dana");
        return provider;
    }
}
