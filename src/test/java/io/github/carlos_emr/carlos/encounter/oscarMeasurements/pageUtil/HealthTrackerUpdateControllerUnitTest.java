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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister.ValidationFailure;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionResult;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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

    private static final String PROVIDER = "999998";
    private static final String TRACKER = "/WEB-INF/jsp/encounter/oscarMeasurements/HealthTracker.jsp";

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final FlowSheetCustomizationDao flowSheetCustomizationDao = mock(FlowSheetCustomizationDao.class);
    private final HealthTrackerSubmissionService submissionService = mock(HealthTrackerSubmissionService.class);
    private final OscarAppointmentDao appointmentDao = mock(OscarAppointmentDao.class);
    private final EctProgramManager programs = mock(EctProgramManager.class);
    private final MeasurementTemplateFlowSheetConfig flowSheetConfig = mock(MeasurementTemplateFlowSheetConfig.class);
    private MockedStatic<MeasurementTemplateFlowSheetConfig> flowSheetConfigStatic;
    private MockedStatic<EctProgram> ectProgram;
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        // The flowsheet registry is a Spring-populated singleton; stubbing the
        // accessor keeps this a unit test and lets each case choose whether the
        // requested template resolves.
        flowSheetConfigStatic = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        flowSheetConfigStatic.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(flowSheetConfig);
        ectProgram = mockStatic(EctProgram.class);
        ectProgram.when(() -> EctProgram.programFor(programs, PROVIDER)).thenReturn("10");
        pages = PageServletFixture.with(securityInfoManager, HealthTrackerUpdateController.class,
                () -> new HealthTrackerUpdateController(securityInfoManager, flowSheetCustomizationDao,
                        submissionService, appointmentDao, programs, mock(PatientHeaderViewModelAssembler.class),
                        mock(CarlosHealthTrackerViewModelAssembler.class)));
        request = pages.signedIn("POST", "/encounter/oscarMeasurements/HealthTrackerUpdate");
        request.addParameter("demographic_no", "111");
        grantPrivilege(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
        flowSheetConfigStatic.close();
        ectProgram.close();
    }

    private void save() throws Exception {
        response = pages.send(request);
    }

    private void assertRefused(int status) throws Exception {
        save();
        assertThat(response.getStatus()).isEqualTo(status);
        verifyNoInteractions(submissionService);
    }

    private void assertSavedTo(int appointmentNo) {
        verify(submissionService).submit(any(), any(), eq(111), any(), eq(appointmentNo), eq("10"), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should reject unsafe methods with 405 before any save work happens")
    void shouldReject_whenMethodIsNotPost(String method) throws Exception {
        request.setMethod(method);
        request.addParameter("template", "tracker");
        clearInvocations(securityInfoManager);

        assertRefused(405);

        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, flowSheetCustomizationDao);
    }

    @Test
    @DisplayName("should answer 403 when the provider lacks measurement write access")
    void shouldAnswer403_whenMeasurementWriteMissing() throws Exception {
        request.addParameter("template", "tracker");
        grantPrivilege(false);

        assertRefused(403);

        verifyNoInteractions(flowSheetCustomizationDao);
    }

    @Test
    @DisplayName("should answer 403 when the provider may not open that patient's record")
    void shouldAnswer403_whenPatientRecordNotAccessible() throws Exception {
        // Chart-wide _measurement w is held; this patient's chart is locked to the
        // role. The demographic number is submitted, so without this check a
        // hand-built POST could write measurements and a signed note into it.
        request.addParameter("template", "tracker");
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(false);

        assertRefused(403);

        verifyNoInteractions(flowSheetCustomizationDao);
    }

    @Test
    @DisplayName("should answer 403 when measurement write is denied for that patient")
    void shouldAnswer403_whenPatientScopedWriteMissing() throws Exception {
        request.addParameter("template", "tracker");
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), eq("111"))).thenReturn(false);

        assertRefused(403);

        verifyNoInteractions(flowSheetCustomizationDao);
    }

    @Test
    @DisplayName("should answer 400 when demographic_no is not a positive number")
    void shouldReturnBadRequest_whenDemographicNoNotPositive() throws Exception {
        request.setParameter("demographic_no", "0");
        request.addParameter("template", "tracker");

        assertRefused(400);

        verifyNoInteractions(flowSheetCustomizationDao);
    }

    @Test
    @DisplayName("should answer 400 when demographic_no is not a number")
    void shouldReturnBadRequest_whenDemographicNoNotNumeric() throws Exception {
        request.setParameter("demographic_no", "not-a-number");
        request.addParameter("template", "tracker");

        assertRefused(400);
    }

    @Test
    @DisplayName("should answer 404 when the request names no template")
    void shouldReturnNotFound_whenTemplateMissing() throws Exception {
        assertRefused(404);
    }

    @Test
    @DisplayName("should forward back to the page when a value was rejected")
    void shouldReturnFailure_whenSubmissionRejectsValues() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        when(submissionService.submit(any(), any(), anyInt(), any(), anyInt(), any(), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(
                        1,
                        List.of("Weight (kg): 9999"),
                        List.of(new ValidationFailure("errors.range", List.of("Weight (kg)", "0.0", "500.0"))),
                        ""));

        save();

        assertThat(response.getForwardedUrl()).isEqualTo(TRACKER);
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

        save();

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

        save();

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/ViewHealthTracker"
                        + "?demographic_no=111&appointmentNo=0&template=tracker");
    }

    @Test
    void shouldShowWarning_whenMeasurementsSaveButNoteFails() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        when(submissionService.submit(any(), any(), anyInt(), any(), anyInt(), any(), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(1, List.of(),
                        List.of(new ValidationFailure("oscarEncounter.healthTracker.noteSaveFailed", List.of())), ""));

        save();

        assertThat(response.getForwardedUrl()).isEqualTo(TRACKER);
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

        save();

        assertSavedTo(501);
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

        save();

        assertThat(response.getRedirectedUrl()).endsWith("?demographic_no=111&appointmentNo=501&template=tracker");
        assertSavedTo(501);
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

        save();

        assertSavedTo(0);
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

        save();

        assertSavedTo(0);
        verifyNoInteractions(appointmentDao);
    }

    @Test
    void shouldKeepChartWithoutVisit_whenSamePatientHasSessionAppointment() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "0");
        request.getSession().setAttribute(ChartSessionKeys.currentAppointment("111"), "503");
        givenCleanSubmission();

        save();

        assertSavedTo(0);
        verifyNoInteractions(appointmentDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "+1", "5x", "2147483648"})
    void shouldRejectSave_whenVisitMalformed(String value) throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", value);

        assertRefused(400);

        verifyNoInteractions(appointmentDao);
    }

    @Test
    void shouldRejectSave_whenVisitAmbiguous() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "501", "502");

        assertRefused(400);

        verifyNoInteractions(appointmentDao);
    }

    @Test
    void shouldRejectSave_whenVisitReassigned() throws Exception {
        givenTrackerFlowsheet();
        request.addParameter("template", "tracker");
        request.addParameter("appointmentNo", "503");
        when(appointmentDao.find(503)).thenReturn(appointment(503, 222));

        assertRefused(409);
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

        assertRefused(409);
    }

    private static Appointment appointment(int id, int demographicNo) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setDemographicNo(demographicNo);
        return appointment;
    }

    private void givenCleanSubmission() {
        when(submissionService.submit(any(), any(), anyInt(), any(), anyInt(), any(), anyString()))
                .thenReturn(new HealthTrackerSubmissionResult(2, List.of(), List.of(), ""));
    }

    /**
     * Sets up a POST whose template resolves, which is what lets the action get
     * as far as the submission service.
     */
    private void givenTrackerFlowsheet() {
        MeasurementFlowSheet flowSheet = mock(MeasurementFlowSheet.class);
        when(flowSheetCustomizationDao.getFlowSheetCustomizations(anyString(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(flowSheetConfig.getFlowSheet(anyString(), anyString(), anyInt(), any()))
                .thenReturn(flowSheet);
    }

    @Test
    @DisplayName("should answer 404 when the named flowsheet does not exist")
    void shouldReturnNotFound_whenFlowsheetUnknown() throws Exception {
        request.addParameter("template", "no-such-flowsheet");
        when(flowSheetCustomizationDao.getFlowSheetCustomizations(anyString(), anyString(), anyInt()))
                .thenReturn(List.of());
        when(flowSheetConfig.getFlowSheet(anyString(), anyString(), anyInt(), any())).thenReturn(null);

        assertRefused(404);
    }

    /**
     * Grants (or denies) both halves of the gate: the chart-wide privilege and the
     * patient-scoped one the action applies once it knows which patient is named.
     */
    private void grantPrivilege(boolean granted) {
        when(securityInfoManager.hasPrivilege(any(), eq("_measurement"), eq("w"), nullable(String.class))).thenReturn(granted);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(granted);
    }
}
