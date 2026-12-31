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
package io.github.carlos_emr.carlos.appointment.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The audit rows of the appointment popup's writes (Add, Update, Cancel, Delete, Cut). Each write
 * leaves one row that names the appointment ({@code contentId}), its patient
 * ({@code demographic_no}) and, through the {@link LoggedInInfo} it is written with, the provider
 * and the client address. No row carries the reason, notes or the patient's name.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("appointment")
@Tag("security")
@DisplayName("Appointment popup audit rows")
class AppointmentAuditUnitTest extends CarlosUnitTestBase {

    private static final String REASON = "FAKE-REASON chest pain follow-up";
    private static final String NOTES = "FAKE-NOTES bring previous imaging";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final AppointmentArchiveDao archives = mock(AppointmentArchiveDao.class);
    private final ScheduleManager schedule = mock(ScheduleManager.class);
    private final EventService events = mock(EventService.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<OtherIdManager> otherIds;

    @BeforeEach
    void setUpActions() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(OscarAppointmentDao.class, appointments);
        registerMock(AppointmentArchiveDao.class, archives);
        registerMock(ScheduleManager.class, schedule);
        registerMock(DemographicManager.class, patients);
        registerMock(DemographicMergedDao.class, mock(DemographicMergedDao.class));
        registerMock(WaitingListDao.class, mock(WaitingListDao.class));
        registerMock(WaitingListNameDao.class, mock(WaitingListNameDao.class));
        registerMock(EventService.class, events);
        // OtherIdManager resolves its DAO when the class is first loaded.
        registerMock(OtherIdDAO.class, mock(OtherIdDAO.class));

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        when(info.getLoggedInProviderNo()).thenReturn("999998");

        otherIds = mockStatic(OtherIdManager.class);

        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), anyString(), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDownActions() {
        if (otherIds != null) {
            otherIds.close();
        }
    }

    private Appointment stored(int id, int demographicNo, String status) {
        Appointment appt = new Appointment();
        appt.setId(id);
        appt.setDemographicNo(demographicNo);
        appt.setProviderNo("999998");
        appt.setStatus(status);
        appt.setName("FAKE-PATIENT,Audit");
        appt.setReason(REASON);
        appt.setNotes(NOTES);
        appt.setLastUpdateUser("999998");
        when(appointments.find(id)).thenReturn(appt);
        // The edit, Delete and Cut buttons go through the manager, which locks the row, applies the
        // edit or archives and removes it, and hands back the row it wrote.
        when(schedule.updateAppointment(eq(info), eq(id), any(), any())).thenAnswer(call -> {
            call.<java.util.function.Consumer<Appointment>>getArgument(3).accept(appt);
            return appt;
        });
        when(schedule.removeAppointment(eq(info), eq(id), any())).thenReturn(appt);
        when(schedule.removeAppointment(eq(info), eq(id), any(), any())).thenAnswer(call -> {
            call.<java.util.function.Consumer<Appointment>>getArgument(3).accept(appt);
            return appt;
        });
        return appt;
    }

    private String call(String handler) throws Exception {
        return PageRequests.call(newController(AppointmentChangeController.class), handler, request, response);
    }

    private void fillEditForm(String demographicNo, String status) {
        request.setParameter("appointment_no", "77");
        request.setParameter("demographic_no", demographicNo);
        request.setParameter("provider_no", "999998");
        request.setParameter("appointment_date", "2027-11-20");
        request.setParameter("start_time", "09:00");
        request.setParameter("end_time", "09:14");
        request.setParameter("keyword", "FAKE-PATIENT,Audit");
        request.setParameter("reason", REASON + " edited");
        request.setParameter("notes", NOTES);
        request.setParameter("status", status);
        request.setParameter("duration", "15");
        for (String field : new String[]{"chart_no", "location", "resources", "type", "remarks"}) {
            request.setParameter(field, "");
        }
    }

    /** No audit call of any overload may carry the appointment's free text or the patient's name. */
    private void assertNoAppointmentTextIsAudited() {
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                nullable(String.class), org.mockito.ArgumentMatchers.argThat(AppointmentAuditUnitTest::carriesText)), never());
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString(),
                anyString(), nullable(String.class), org.mockito.ArgumentMatchers.argThat(AppointmentAuditUnitTest::carriesText)), never());
    }

    private static boolean carriesText(String data) {
        return data != null && (data.contains("FAKE-REASON") || data.contains("FAKE-NOTES") || data.contains("FAKE-PATIENT"));
    }

    @Test
    void shouldAuditTheBookingAgainstItsPatient_whenAnAppointmentIsAdded() throws Exception {
        doAnswer(inv -> {
            inv.<Appointment>getArgument(0).setId(501);
            return null;
        }).when(appointments).persist(any(Appointment.class));
        request.setParameter("provider_no", "999998");
        request.setParameter("demographic_no", "42");
        request.setParameter("appointment_date", "2027-11-20");
        request.setParameter("start_time", "09:00");
        request.setParameter("end_time", "09:14");
        request.setParameter("keyword", "FAKE-PATIENT,Audit");
        request.setParameter("reason", REASON);
        request.setParameter("notes", NOTES);
        request.setParameter("status", "t");
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-PATIENT");
        patient.setFirstName("Audit");

        when(patients.getDemographic(info, "42")).thenReturn(patient);

        String result = PageRequests.call(newController(AppointmentBookingController.class), "add", request, response);

        assertThat(result).isEqualTo("appointment/appointmentaddarecord");
        logActionMock.verify(() -> LogAction.addLog(info, LogConst.ADD, LogConst.CON_APPT, "501", "42", null), times(1));
        assertNoAppointmentTextIsAudited();
    }

    @Test
    void shouldAuditTheBookingWithoutAPatient_whenTheSlotIsBookedForNoPatient() throws Exception {
        doAnswer(inv -> {
            inv.<Appointment>getArgument(0).setId(502);
            return null;
        }).when(appointments).persist(any(Appointment.class));
        request.setParameter("provider_no", "999998");
        request.setParameter("appointment_date", "2027-11-20");
        request.setParameter("start_time", "09:00");
        request.setParameter("end_time", "09:14");
        request.setParameter("keyword", "FAKE-PATIENT,Meeting");
        request.setParameter("status", "t");

        PageRequests.call(newController(AppointmentBookingController.class), "add", request, response);

        logActionMock.verify(() -> LogAction.addLog(info, LogConst.ADD, LogConst.CON_APPT, "502", null, null), times(1));
    }

    @Test
    void shouldNotAuditABooking_whenNothingWasStored() throws Exception {
        // persist() assigns no id: the booking did not reach the table.
        request.setParameter("provider_no", "999998");
        request.setParameter("appointment_date", "2027-11-20");
        request.setParameter("start_time", "09:00");
        request.setParameter("end_time", "09:14");
        request.setParameter("keyword", "FAKE-PATIENT,Meeting");

        PageRequests.call(newController(AppointmentBookingController.class), "add", request, response);

        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq(LogConst.ADD), eq(LogConst.CON_APPT),
                anyString(), nullable(String.class), nullable(String.class)), never());
    }

    @Test
    void shouldLeaveTheEditAuditToTheManager_whenAnAppointmentIsUpdated() throws Exception {
        stored(77, 42, "t");
        fillEditForm("42", "t");

        String result = call("update");

        assertThat(result).isEqualTo("appointment/appointmentupdatearecord");
        // The schedule manager writes the edit's one audit row (ScheduleManagerUnitTest); a second
        // row from the popup action would record the same edit twice.
        verify(schedule).updateAppointment(eq(info), eq(77), any(), any());
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                nullable(String.class), nullable(String.class)), never());
        assertNoAppointmentTextIsAudited();
    }

    @Test
    void shouldCancelThroughTheManager_whenTheCancelButtonIsUsed() throws Exception {
        Appointment appt = stored(77, 42, "t");
        request.setParameter("appointment_no", "77");

        call("cancel");

        // The status change the manager then names in its audit row.
        assertThat(appt.getStatus()).isEqualTo("C");
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                nullable(String.class), nullable(String.class)), never());
    }

    @Test
    void shouldNotAuditAnEdit_whenTheAppointmentDoesNotExist() throws Exception {
        request.setParameter("appointment_no", "78");

        call("update");

        assertThat(response.getStatus()).isEqualTo(404);
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                nullable(String.class), nullable(String.class)), never());
    }

    @Test
    void shouldAuditTheRemovalAgainstItsPatient_whenAnAppointmentIsDeleted() throws Exception {
        stored(77, 42, "t");
        request.setParameter("appointment_no", "77");

        String result = call("delete");

        assertThat(result).isEqualTo("appointment/appointmentdeletearecord");
        // The row is written in the request thread, for the appointment the manager archived and removed.
        verify(schedule).removeAppointment(eq(info), eq(77), any());
        logActionMock.verify(() -> LogAction.addLogSynchronous(info, LogConst.DELETE, LogConst.CON_APPT, "77", "42",
                null), times(1));
        assertNoAppointmentTextIsAudited();
    }

    @Test
    void shouldNotAuditARemoval_whenAStaleDeleteIsRefused() throws Exception {
        stored(77, 42, "t");
        request.setParameter("appointment_no", "77");
        when(schedule.removeAppointment(eq(info), eq(77), any()))
                .thenThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION));

        call("delete");

        assertThat(response.getStatus()).isEqualTo(409);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString(),
                anyString(), nullable(String.class), nullable(String.class)), never());
    }

    @Test
    void shouldNotAuditACut_whenAStaleCutIsRefused() throws Exception {
        stored(77, 42, "t");
        request.setParameter("appointment_no", "77");
        when(schedule.removeAppointment(eq(info), eq(77), any(), any()))
                .thenThrow(new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION));

        call("cut");

        assertThat(response.getStatus()).isEqualTo(409);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString(),
                anyString(), nullable(String.class), nullable(String.class)), never());
    }

    @Test
    void shouldKeepTheCutReceiptAndNameThePatient_whenAnAppointmentIsCut() throws Exception {
        stored(77, 42, "t");
        fillEditForm("42", "t");
        request.setParameter("appointment_no", "77");

        String result = call("cut");

        assertThat(result).isEqualTo("appointment/appointmentcutrecord");
        // The action name and "id=N" data are the receipt the cut-recovery check reads.
        logActionMock.verify(() -> LogAction.addLogSynchronous(info, "Appointment.cut", LogConst.CON_APPT, "77", "42",
                "id=77"), times(1));
        assertNoAppointmentTextIsAudited();
    }
}
