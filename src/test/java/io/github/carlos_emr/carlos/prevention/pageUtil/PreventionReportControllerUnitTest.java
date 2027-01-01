/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.prevention.pageUtil;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReport;
import io.github.carlos_emr.carlos.prevention.reports.PreventionReportFactory;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;


@Tag("unit")
@DisplayName("Ontario prevention report action")
class PreventionReportControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "prevention/PreventionReporting";

    private MockHttpServletRequest request;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletResponse response;
    private DemographicReportFavouriteService patientSets;
    private DemographicReportLoader patients;
    private DemographicManager demographics;
    private AppointmentManager appointments;

    @BeforeEach
    void setUp() {
        patientSets = mock(DemographicReportFavouriteService.class);
        when(patientSets.load(1)).thenReturn(Optional.of(new RptDemographicReport2Form()));
        patients = mock(DemographicReportLoader.class);
        demographics = mock(DemographicManager.class);
        appointments = mock(AppointmentManager.class);
        request = new MockHttpServletRequest("GET", "/prevention/PreventionReport");
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "r", null))
                .thenReturn(true);
    }

    private PreventionReportController controller() {
        return new PreventionReportController(
                patientSets,
                patients,
                demographics,
                securityInfoManager,
                new PreventionReportViewModelAssembler(patientSets, appointments));
    }

    private String show() throws Exception {
        return PageRequests.call(controller(), "show", request, response);
    }

    @Test
    void shouldAnswerNotFound_whenThePatientSetDoesNotExist() throws Exception {
        request.addParameter("patientSet", "2");
        request.addParameter("prevention", "Flu");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("404");
        org.mockito.Mockito.verifyNoInteractions(patients);
    }

    @Test
    @DisplayName("should render the report form when opened without selections")
    void shouldRenderForm_whenOpenedWithoutSelections() throws Exception {
        assertThat(show()).isEqualTo(PAGE);
    }

    @Test
    @DisplayName("should render the report form when placeholder selections are submitted")
    void shouldRenderForm_whenPlaceholderSelectionsSubmitted() throws Exception {
        request.addParameter("patientSet", "-1");
        request.addParameter("prevention", "-1");

        assertThat(show()).isEqualTo(PAGE);
    }

    @Test
    @DisplayName("should render the report form when the saved-query id is malformed")
    void shouldRenderForm_whenPatientSetIdMalformed() throws Exception {
        request.addParameter("patientSet", "not-a-query-id");
        request.addParameter("prevention", "Flu");

        assertThat(show()).isEqualTo(PAGE);
    }

    @Test
    @DisplayName("should render the report form when the report type is unknown")
    void shouldRenderForm_whenReportTypeUnknown() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "not-a-report");

        assertThat(show()).isEqualTo(PAGE);
    }

    @Test
    void shouldSurfaceRefusal_whenTheSavedQueryHasAnInvalidColumn() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "2026-11-01");
        PreventionReport report = (user, patients, asOf) -> {
            throw new AssertionError("The report must not run after the saved query is refused");
        };
        when(patients.rows(any())).thenThrow(new IllegalArgumentException("Unknown demographic report column"));
        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThatThrownBy(this::show)
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown demographic report column");
        }
        assertThat(request.getAttribute("returnReport")).isNull();
    }

    @Test
    @DisplayName("should pass the count of unreadable patients to the page with the report")
    void shouldPublishUnreadableCount_whenTheReportCouldNotReadSomePatients() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "2026-11-01");
        java.util.ArrayList<PreventionReportDisplay> rows = new java.util.ArrayList<>();
        rows.add(PreventionReportDisplay.unreadable(102));
        java.util.Hashtable<String, Object> ran = new java.util.Hashtable<>();
        ran.put("returnReport", rows);
        ran.put(PreventionReport.UNREADABLE_COUNT, "1");
        ran.put("up2date", "0");
        ran.put("percent", "0");
        ran.put("inEligible", "0");
        PreventionReport report = (user, patients, asOf) -> ran;

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        PreventionReportViewModel page = (PreventionReportViewModel) request.getAttribute("page");
        assertThat(page.unreadablePatients()).isEqualTo(1);
        assertThat(page.rows()).hasSize(1);
        assertThat(page.rows().getFirst().demographicNo()).isEqualTo("102");
        assertThat(page.rows().getFirst().unreadablePatient()).isTrue();
    }

    @Test
    @DisplayName("should run the report as of today's date, not this moment, when the as-of field is empty")
    void shouldRunTheReportAsOfTodaysDate_whenTheAsOfFieldIsEmpty() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "");
        java.util.Hashtable<String, Object> ran = new java.util.Hashtable<>();
        ran.put("returnReport", new java.util.ArrayList<PreventionReportDisplay>());
        java.util.concurrent.atomic.AtomicReference<java.util.Date> asOfSeen = new java.util.concurrent.atomic.AtomicReference<>();
        PreventionReport report = (user, patients, asOf) -> {
            asOfSeen.set(asOf);
            return ran;
        };
        java.time.LocalDate before = java.time.LocalDate.now();

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        // Midnight at the start of today, as a typed date parses: the reports' cutoff days then fall on whole days.
        java.time.LocalDateTime asOf = java.time.LocalDateTime.ofInstant(asOfSeen.get().toInstant(),
                java.time.ZoneId.systemDefault());
        assertThat(asOf.toLocalTime()).isEqualTo(java.time.LocalTime.MIDNIGHT);
        assertThat(asOf.toLocalDate()).isBetween(before, java.time.LocalDate.now());
        PreventionReportViewModel page = (PreventionReportViewModel) request.getAttribute("page");
        assertThat(page.asofDate()).isEqualTo(asOf.toLocalDate().toString());
        assertThat(page.asDateDisplay()).isEqualTo(asOf.toLocalDate().toString());
    }

    @Test
    @DisplayName("should count a row whose patient record is not found and give the page the records it found")
    void shouldCountARowWithoutAPatientRecord_whenTheDemographicIsNotFound() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "2026-11-01");
        java.util.ArrayList<PreventionReportDisplay> rows = new java.util.ArrayList<>();
        PreventionReportDisplay found = new PreventionReportDisplay();
        found.demographicNo = 101;
        found.state = "Up to date";
        PreventionReportDisplay missing = new PreventionReportDisplay();
        missing.demographicNo = 102;
        missing.state = "No Info";
        // Already counted by the report: must not be counted a second time for its missing record.
        PreventionReportDisplay unreadable = PreventionReportDisplay.unreadable(103);
        rows.add(found);
        rows.add(missing);
        rows.add(unreadable);
        java.util.Hashtable<String, Object> ran = new java.util.Hashtable<>();
        ran.put("returnReport", rows);
        ran.put(PreventionReport.UNREADABLE_COUNT, "1");
        PreventionReport report = (user, patients, asOf) -> ran;
        io.github.carlos_emr.carlos.commn.model.Demographic patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        when(demographics.getDemographic(loggedInInfo, "101")).thenReturn(patient);

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class);
             io.github.carlos_emr.carlos.test.logging.LogCapture logs =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(PreventionReportController.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);

            assertThat(logs.messages())
                    .hasSize(1)
                    .allSatisfy(message -> assertThat(message)
                            .contains("no patient record found")
                            .doesNotContain("demographicNo", "102"));
        }

        // One from the report (103) and one whose patient record was not found (102).
        PreventionReportViewModel page = (PreventionReportViewModel) request.getAttribute("page");
        assertThat(page.unreadablePatients()).isEqualTo(2);
        // No row is dropped: the page lists 102 as "could not be read" for want of its record.
        assertThat(page.rows()).extracting(PreventionReportViewModel.ReportRow::demographicNo)
                .containsExactly("101", "102", "103");
        assertThat(page.rows().get(0).unreadablePatient()).isFalse();
        assertThat(page.rows().get(1).unreadablePatient()).isTrue();
        assertThat(page.rows().get(2).unreadablePatient()).isTrue();
    }

    @Test
    @DisplayName("should preserve the report privilege requirement")
    void shouldRejectRequest_whenReportPrivilegeMissing() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null))
                .thenReturn(false);

        PreventionReportController action = controller();

        assertThatThrownBy(() -> DeclaredRights.check(action, "show", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_report");
    }

    @Test
    @DisplayName("should reject request when prevention read privilege is missing")
    void shouldRejectRequest_whenPreventionReadPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "r", null))
                .thenReturn(false);

        assertThatThrownBy(this::show)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_prevention");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-date", "2026-13-01", "2026-02-30", "2026-02-29", "0000-01-01", "-0001-01-01",
            "2026-11-01 extra"})
    void shouldNormalizeInvalidAsOfDateToToday_whenAsOfDateIsMalformed(String typed) throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", typed);
        Hashtable<String, Object> ran = new Hashtable<>();
        ran.put("returnReport", new ArrayList<PreventionReportDisplay>());
        AtomicReference<Date> asOfSeen = new AtomicReference<>();
        PreventionReport report = (user, rows, asOf) -> {
            asOfSeen.set(asOf);
            return ran;
        };
        LocalDate before = LocalDate.now(ZoneId.systemDefault());

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        LocalDateTime asOf = LocalDateTime.ofInstant(asOfSeen.get().toInstant(), ZoneId.systemDefault());
        assertThat(asOf.toLocalTime()).isEqualTo(LocalTime.MIDNIGHT);
        assertThat(asOf.toLocalDate()).isBetween(before, LocalDate.now(ZoneId.systemDefault()));
        assertThat(((PreventionReportViewModel) request.getAttribute("page")).asofDate())
                .isEqualTo(asOf.toLocalDate().toString());
        ArgumentCaptor<RptDemographicReport2Form> queryCaptor = ArgumentCaptor.forClass(RptDemographicReport2Form.class);
        verify(patients).rows(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getAsofDate()).isEqualTo(asOf.toLocalDate().toString());
    }

    @Test
    void shouldAcceptLeapDay_whenAsOfDateIs2024LeapDay() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "2024-02-29");
        Hashtable<String, Object> ran = new Hashtable<>();
        ran.put("returnReport", new ArrayList<PreventionReportDisplay>());
        AtomicReference<Date> asOfSeen = new AtomicReference<>();
        PreventionReport report = (user, rows, asOf) -> {
            asOfSeen.set(asOf);
            return ran;
        };

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        LocalDateTime asOf = LocalDateTime.ofInstant(asOfSeen.get().toInstant(), ZoneId.systemDefault());
        assertThat(asOf).isEqualTo(LocalDateTime.of(2024, 2, 29, 0, 0));
        ArgumentCaptor<RptDemographicReport2Form> queryCaptor = ArgumentCaptor.forClass(RptDemographicReport2Form.class);
        verify(patients).rows(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getAsofDate()).isEqualTo("2024-02-29");
    }

    @Test
    void shouldPassNormalizedAsOfDate_whenAsOfDateHasSurroundingWhitespace() throws Exception {
        request.addParameter("patientSet", "1");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", " 2026-11-01 ");
        Hashtable<String, Object> ran = new Hashtable<>();
        ran.put("returnReport", new ArrayList<PreventionReportDisplay>());
        AtomicReference<Date> asOfSeen = new AtomicReference<>();
        PreventionReport report = (user, rows, asOf) -> {
            asOfSeen.set(asOf);
            return ran;
        };

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        LocalDateTime asOf = LocalDateTime.ofInstant(asOfSeen.get().toInstant(), ZoneId.systemDefault());
        assertThat(asOf).isEqualTo(LocalDateTime.of(2026, 11, 1, 0, 0));
        ArgumentCaptor<RptDemographicReport2Form> queryCaptor = ArgumentCaptor.forClass(RptDemographicReport2Form.class);
        verify(patients).rows(queryCaptor.capture());
        assertThat(queryCaptor.getValue().getAsofDate()).isEqualTo("2026-11-01");
    }

    @Test
    void shouldNormalizePatientSetModelAttribute_whenPatientSetHasLeadingZeros() throws Exception {
        request.addParameter("patientSet", "001");
        request.addParameter("prevention", "Flu");
        request.addParameter("asofDate", "2026-11-01");
        Hashtable<String, Object> ran = new Hashtable<>();
        ran.put("returnReport", new ArrayList<PreventionReportDisplay>());
        PreventionReport report = (user, rows, asOf) -> ran;

        try (MockedStatic<PreventionReportFactory> factory = mockStatic(PreventionReportFactory.class)) {
            factory.when(() -> PreventionReportFactory.getPreventionReport("Flu")).thenReturn(report);

            assertThat(show()).isEqualTo(PAGE);
        }

        assertThat(((PreventionReportViewModel) request.getAttribute("page")).patientSet()).isEqualTo("1");
    }
}
