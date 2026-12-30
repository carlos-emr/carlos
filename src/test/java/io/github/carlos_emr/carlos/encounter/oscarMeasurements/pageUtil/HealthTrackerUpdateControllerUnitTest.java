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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister.ValidationFailure;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionResult;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link HealthTrackerUpdateController}.
 *
 * <p>This is the Health Tracker's only write endpoint, so the tests pin the two
 * things that must hold before anything is stored — POST-only and
 * {@code _measurement w} — plus the split between the redirect the clean path
 * takes and the forward the validation-error path needs. It also pins which
 * appointment the save is linked to: only this patient's own, never the one last
 * opened for another patient (issue #4673).
 */
@Tag("unit")
@Tag("fast")
@Tag("measurement")
class HealthTrackerUpdateControllerUnitTest {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> loggedInInfo;
    private MockedStatic<MeasurementTemplateFlowSheetConfig> flowSheetConfigStatic;
    private MeasurementTemplateFlowSheetConfig flowSheetConfig;
    private MockedConstruction<EctProgram> ectProgram;

    private SecurityInfoManager securityInfoManager;
    private FlowSheetCustomizationDao flowSheetCustomizationDao;
    private HealthTrackerSubmissionService submissionService;
    private OscarAppointmentDao appointmentDao;
    private HealthTrackerUpdateController action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = mockStatic(LoggedInInfo.class);
        loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mock(LoggedInInfo.class));

        // The flowsheet registry is a Spring-populated singleton; stubbing the
        // accessor keeps this a unit test and lets each case choose whether the
        // requested template resolves.
        flowSheetConfig = mock(MeasurementTemplateFlowSheetConfig.class);
        flowSheetConfigStatic = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        flowSheetConfigStatic.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(flowSheetConfig);

        // EctProgram resolves the CAISI program from the servlet context's Spring
        // context, which a unit test has no way to supply; stub the lookup so the
        // note's program_no is a fixed value instead of an NPE.
        ectProgram = mockConstruction(EctProgram.class,
                (mockProgram, context) -> when(mockProgram.getProgram(nullable(String.class))).thenReturn("10"));

        securityInfoManager = mock(SecurityInfoManager.class);
        flowSheetCustomizationDao = mock(FlowSheetCustomizationDao.class);
        submissionService = mock(HealthTrackerSubmissionService.class);
        appointmentDao = mock(OscarAppointmentDao.class);

        action = new HealthTrackerUpdateController(securityInfoManager, flowSheetCustomizationDao, submissionService,
                appointmentDao);
    }

    @AfterEach
    void tearDown() {
        loggedInInfo.close();
        flowSheetConfigStatic.close();
        ectProgram.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should reject unsafe methods with 405 before any save work happens")
    void shouldReject_whenMethodIsNotPost(String method) throws Exception {
        request.setMethod(method);
        request.addParameter("demographic_no", "111");
        request.addParameter("template", "tracker");

        DeclaredMethods.refuse(action, "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, flowSheetCustomizationDao, submissionService);
    }

    @Test
    @DisplayName("should throw when the provider lacks measurement write access")
    void shouldThrowSecurityException_whenMeasurementWriteMissing() {
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        request.addParameter("template", "tracker");
        grantPrivilege(false);

        assertThatThrownBy(() -> action.execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verifyNoInteractions(flowSheetCustomizationDao, submissionService);
    }

    @Test
    @DisplayName("should throw when the provider may not open that patient's record")
    void shouldThrowSecurityException_whenPatientRecordNotAccessible() {
        // Chart-wide _measurement w is held; this patient's chart is locked to the
        // role. The demographic number is submitted, so without this check a
        // hand-built POST could write measurements and a signed note into it.
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        request.addParameter("template", "tracker");
        grantPrivilege(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verifyNoInteractions(flowSheetCustomizationDao, submissionService);
    }

    @Test
    @DisplayName("should throw when measurement write is denied for that patient")
    void shouldThrowSecurityException_whenPatientScopedWriteMissing() {
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        request.addParameter("template", "tracker");
        grantPrivilege(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), eq("111")))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response, PageRequests.messages()))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verifyNoInteractions(flowSheetCustomizationDao, submissionService);
    }

    @Test
    @DisplayName("should answer 400 when demographic_no is not a positive number")
    void shouldReturnBadRequest_whenDemographicNoNotPositive() throws Exception {
        request.setMethod("POST");
        request.addParameter("demographic_no", "0");
        request.addParameter("template", "tracker");
        grantPrivilege(true);

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(flowSheetCustomizationDao, submissionService);
    }

    @Test
    @DisplayName("should answer 400 when demographic_no is not a number")
    void shouldReturnBadRequest_whenDemographicNoNotNumeric() throws Exception {
        request.setMethod("POST");
        request.addParameter("demographic_no", "not-a-number");
        request.addParameter("template", "tracker");
        grantPrivilege(true);

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(submissionService);
    }

    @Test
    @DisplayName("should answer 404 when the request names no template")
    void shouldReturnNotFound_whenTemplateMissing() throws Exception {
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        grantPrivilege(true);

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(submissionService);
    }

    @Test
    @DisplayName("should forward back to the page when a value was rejected")
    void shouldReturnFailure_whenSubmissionRejectsValues() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        when(submissionService.submit(any(), any(), anyInt(), any(LoggedInInfo.class), anyInt(),
                nullable(String.class), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(
                        1,
                        List.of("Weight (kg): 9999"),
                        List.of(new ValidationFailure("errors.range", List.of("Weight (kg)", "0.0", "500.0"))),
                        ""));

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("failure");
        assertThat(String.valueOf(request.getAttribute("testOutput")))
                .contains("Weight (kg): 9999")
                .contains("Weight (kg) is not in the range 0.0 through 500.0")
                .doesNotContain("errors.range");
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should redirect back to the tracker when everything saved")
    void shouldRedirectToTracker_whenSubmissionClean() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("ycoord", "480");
        givenCleanSubmission();

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("none");
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/ViewHealthTracker"
                        + "?demographic_no=111&appointmentNo=0&template=tracker&ycoord=480");
    }

    @Test
    @DisplayName("should leave a non-numeric scroll offset out of the redirect")
    void shouldOmitScrollOffset_whenYcoordNotNumeric() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("ycoord", "javascript:alert(1)");
        givenCleanSubmission();

        action.execute(request, response, PageRequests.messages());

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/ViewHealthTracker"
                        + "?demographic_no=111&appointmentNo=0&template=tracker");
    }

    @Test
    void shouldShowWarning_whenMeasurementsSaveButNoteFails() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        when(submissionService.submit(any(), any(), anyInt(), any(LoggedInInfo.class), anyInt(),
                nullable(String.class), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(1, List.of(),
                        List.of(new ValidationFailure("oscarEncounter.healthTracker.noteSaveFailed", List.of())), ""));
        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("failure");
        assertThat(request.getAttribute("testOutput")).isEqualTo("The measurements were saved, but the progress note "
                + "could not be confirmed. Check the chart before adding the note manually. "
                + "Do not submit the measurements again.");
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should link the save to the appointment this patient was opened for from the day sheet")
    void shouldLinkSaveToOwnAppointment_whenPatientOpenedFromDaySheet() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "501");
        givenCleanSubmission();
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("111"), "501");
        when(appointmentDao.find(501)).thenReturn(appointment(501, 111));

        action.execute(request, response, PageRequests.messages());

        verify(submissionService).submit(any(), any(), eq(111), any(LoggedInInfo.class), eq(501),
                nullable(String.class), anyString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"d", "D1", "t"})
    @DisplayName("should save to the chart visit after another visit for this patient was selected")
    void shouldUseChartVisit_whenAnotherVisitOfSamePatientWasOpened(String status) throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        givenCleanSubmission();
        request.addParameter("appointmentNo", "501");
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("111"), "502");
        Appointment original = appointment(501, 111);
        original.setStatus(status);
        when(appointmentDao.find(501)).thenReturn(original);

        action.execute(request, response, PageRequests.messages());

        assertThat(response.getRedirectedUrl()).endsWith("?demographic_no=111&appointmentNo=501&template=tracker");
        verify(submissionService).submit(any(), any(), eq(111), any(LoggedInInfo.class), eq(501),
                nullable(String.class), anyString());
    }

    @Test
    @DisplayName("should link no appointment when only another patient's appointment was opened since")
    void shouldLinkNoAppointment_whenOnlyAnotherPatientsAppointmentOpened() throws Exception {
        // Patient 222's appointment was opened from the day sheet after this chart was;
        // the old login-wide value would have tied patient 111's save to it.
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        givenCleanSubmission();
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("222"), "502");
        request.getSession().setAttribute("cur_appointment_no", "502");

        action.execute(request, response, PageRequests.messages());

        verify(submissionService).submit(any(), any(), eq(111), any(LoggedInInfo.class), eq(0),
                nullable(String.class), anyString());
        verifyNoInteractions(appointmentDao);
    }

    @Test
    @DisplayName("should link no appointment when the stored appointment now belongs to another patient")
    void shouldLinkNoAppointment_whenStoredAppointmentMovedToAnotherPatient() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        givenCleanSubmission();
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("111"), "503");
        when(appointmentDao.find(503)).thenReturn(appointment(503, 222));

        action.execute(request, response, PageRequests.messages());

        verify(submissionService).submit(any(), any(), eq(111), any(LoggedInInfo.class), eq(0),
                nullable(String.class), anyString());
        verifyNoInteractions(appointmentDao);
    }

    @Test
    void shouldKeepChartWithoutVisit_whenSamePatientHasSessionAppointment() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "0");
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("111"), "503");
        givenCleanSubmission();

        action.execute(request, response, PageRequests.messages());

        verify(submissionService).submit(any(), any(), eq(111), any(LoggedInInfo.class), eq(0),
                nullable(String.class), anyString());
        verifyNoInteractions(appointmentDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "+1", "5x", "2147483648"})
    void shouldRejectSave_whenVisitMalformed(String value) throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", value);

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(appointmentDao, submissionService);
    }

    @Test
    void shouldRejectSave_whenVisitAmbiguous() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "501", "502");

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(appointmentDao, submissionService);
    }

    @Test
    void shouldRejectSave_whenVisitReassigned() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "503");
        when(appointmentDao.find(503)).thenReturn(appointment(503, 222));

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verifyNoInteractions(submissionService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"D", "D "})
    void shouldRejectSave_whenVisitDeleted(String status) throws Exception {
        givenTrackerFlowsheet();
        if (status != null) {
            Appointment deleted = appointment(504, 111);
            deleted.setStatus(status);
            when(appointmentDao.find(504)).thenReturn(deleted);
        }
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "504");

        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verifyNoInteractions(submissionService);
    }

    private static Appointment appointment(int id, int demographicNo) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setDemographicNo(demographicNo);
        return appointment;
    }

    private void givenCleanSubmission() {
        when(submissionService.submit(any(), any(), anyInt(), any(LoggedInInfo.class), anyInt(),
                nullable(String.class), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(2, List.of(), List.of(), ""));
    }

    /**
     * Sets up a POST whose template resolves, which is what lets the action get
     * as far as the submission service.
     */
    private void givenTrackerFlowsheet() {
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        grantPrivilege(true);
        when(flowSheetCustomizationDao.getFlowSheetCustomizations(anyString(), nullable(String.class), anyInt()))
                .thenReturn(List.of());
        when(flowSheetConfig.getFlowSheet(anyString(), nullable(String.class), anyInt(), any(List.class)))
                .thenReturn(mock(MeasurementFlowSheet.class));
    }

    @Test
    @DisplayName("should answer 404 when the named flowsheet does not exist")
    void shouldReturnNotFound_whenFlowsheetUnknown() throws Exception {
        request.setMethod("POST");
        request.addParameter("demographic_no", "111");
        request.addParameter("template", "no-such-flowsheet");
        grantPrivilege(true);
        when(flowSheetCustomizationDao.getFlowSheetCustomizations(anyString(), nullable(String.class), anyInt()))
                .thenReturn(List.of());
        when(flowSheetConfig.getFlowSheet(anyString(), nullable(String.class), anyInt(), any(List.class))).thenReturn(null);

        String result = action.execute(request, response, PageRequests.messages());

        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(submissionService);
    }

    /**
     * Grants (or denies) both halves of the gate: the chart-wide privilege and the
     * patient-scoped one the action applies once it knows which patient is named.
     */
    private void grantPrivilege(boolean granted) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(),
                nullable(String.class))).thenReturn(granted);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), anyInt()))
                .thenReturn(granted);
    }

    @Test
    void shouldUseTheApplicationSecurityService_forTheDefaultSubmissionService() {
        try (var spring = mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            spring.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class))
                    .thenReturn(securityInfoManager);
            var wired = newController(HealthTrackerUpdateController.class);
            var service = org.springframework.test.util.ReflectionTestUtils.getField(wired, "submissionService");
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(service, "security")).isSameAs(securityInfoManager);
        }
    }
}
