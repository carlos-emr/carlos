/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException.Reason;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AppointmentTransfer;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.xml.ws.soap.SOAPFaultException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@SuppressWarnings("deprecation") // Legacy and timezone-aware reads must enforce the same patient restrictions.
class ScheduleWsValidationUnitTest {
    private final LoggedInInfo caller = new LoggedInInfo();
    private final SecurityInfoManager policy = mock(SecurityInfoManager.class);
    private final ScheduleManager schedule = mock(ScheduleManager.class);
    private final GregorianCalendar day = new GregorianCalendar(2026, 0, 12, 9, 0);
    private final ScheduleWs service = new ScheduleWs() {
        @Override protected LoggedInInfo getLoggedInInfo() { return caller; }
        @Override protected void writeDenialAudit(LoggedInInfo actor, String data) { denial = data; }
    };
    private String denial;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "securityInfoManager", policy);
        ReflectionTestUtils.setField(service, "scheduleManager", schedule);
        when(policy.hasPrivilege(caller, "_appointment", "r", null)).thenReturn(true);
        when(policy.hasPrivilege(caller, "_appointment", "w", null)).thenReturn(true);
    }

    @Test
    void shouldRejectAnEditBeforeCallingTheManager_whenIdIsMissing() {
        var fault = assertThrows(SOAPFaultException.class, () -> service.updateAppointment(new AppointmentTransfer()));
        assertFault(fault, "Server", "Appointment ID is required");
        verifyNoInteractions(schedule);
    }

    @ParameterizedTest
    @CsvSource({"MISSING_VERSION, Appointment editVersion is required", "NOT_FOUND, Appointment not found"})
    void shouldReturnOnlyTheFixedMessage_whenTheManagerRefusesAnEdit(Reason reason, String message) {
        var edit = new AppointmentTransfer();
        edit.setId(42);
        when(schedule.updateAppointment(eq(caller), eq(42), isNull(), eq(AppointmentUpdateAction.UPDATE), any()))
                .thenThrow(new AppointmentUpdateException(reason));

        assertFault(assertThrows(SOAPFaultException.class, () -> service.updateAppointment(edit)), "Server", message);
    }

    @Test
    void shouldHideTheManagerReason_whenAnEditIsForbidden() {
        var edit = new AppointmentTransfer();
        edit.setId(42);
        when(schedule.updateAppointment(eq(caller), eq(42), isNull(), eq(AppointmentUpdateAction.UPDATE), any()))
                .thenThrow(new RestForbiddenException("private manager detail"));

        assertThatThrownBy(() -> service.updateAppointment(edit)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)").hasNoCause();
    }

    @Test
    void shouldReturnTheAssignedId_forAPatientBooking() {
        var security = new Security();
        caller.setLoggedInSecurity(security);
        when(policy.hasPrivilege(caller, "_appointment", "w", "71")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 71)).thenReturn(true);
        var booking = new AppointmentTransfer();
        booking.setDemographicNo(71);
        booking.setName("FAKE-Patient");
        doAnswer(invocation -> {
            Appointment stored = invocation.getArgument(2);
            assertThat(stored.getDemographicNo()).isEqualTo(71);
            assertThat(stored.getName()).isEqualTo("FAKE-Patient");
            stored.setId(42);
            return null;
        }).when(schedule).addAppointment(eq(caller), eq(security), any(Appointment.class));

        assertThat(service.addAppointment(booking)).isEqualTo(42);
    }

    @Test
    void shouldStopBeforeBooking_whenChartAccessIsDenied() {
        when(policy.hasPrivilege(caller, "_appointment", "w", "71")).thenReturn(true);
        var booking = new AppointmentTransfer();
        booking.setDemographicNo(71);

        assertThrows(SecurityException.class, () -> service.addAppointment(booking));
        assertThat(denial).contains("privilege=w", "demographicNo=71");
        verifyNoInteractions(schedule);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldSkipPatientHistoryQueries_withoutAPositiveId(Integer patient) {
        assertThat(service.getAppointmentsForPatient(patient, 0, 5)).isEmpty();
        assertThat(service.getAppointmentsForPatient2(patient, 0, 5, true)).isEmpty();
        assertThat(service.getAppointmentsByDemographicIdAfter(day, patient, true)).isEmpty();
        verifyNoInteractions(schedule);
    }

    @Test
    void shouldPassTheAuthorizedPatientAndHistoryBounds_toTheManager() {
        when(policy.hasPrivilege(caller, "_appointment", "r", "71")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 71)).thenReturn(true);
        when(schedule.getAppointmentsForPatient(caller, 71, 2, 5)).thenReturn(List.of(appointment(42, 71)));
        when(schedule.getAppointmentByDemographicIdUpdatedAfterDate(caller, 71, day.getTime()))
                .thenReturn(List.of(appointment(43, 71)));

        assertThat(service.getAppointmentsForPatient(71, 2, 5)).extracting(AppointmentTransfer::getId).containsExactly(42);
        assertThat(service.getAppointmentsForPatient2(71, 2, 5, true)).extracting(AppointmentTransfer::getId).containsExactly(42);
        assertThat(service.getAppointmentsByDemographicIdAfter(day, 71, true))
                .extracting(AppointmentTransfer::getId).containsExactly(43);
    }

    @Test
    void shouldReturnOnlyAuthorizedAppointments_whenChartAccessVaries() {
        when(schedule.getAppointment(caller, 42)).thenReturn(appointment(42, 71));
        when(schedule.getAppointment(caller, 43)).thenReturn(appointment(43, 72));
        when(policy.hasPrivilegeOrThrow(caller, "_appointment", "r", "71")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 71)).thenReturn(true);

        assertThat(service.getAppointment(43)).isNull();
        assertThat(denial).contains("privilege=r", "demographicNo=72");
        var result = service.getAppointment2(42, true);
        assertThat(result.getId()).isEqualTo(42);
        assertThat(result.getAppointmentStartDateTime().getTimeZone().getID()).isEqualTo("GMT");
    }

    @Test
    void shouldKeepOnlyReadablePatientsAndUnassignedSlots_acrossProviderQueries() {
        when(policy.hasPrivilegeReadOnly(caller, "_appointment", "r", null)).thenReturn(true);
        when(policy.hasPrivilegeReadOnly(caller, "_appointment", "r", "71")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 71)).thenReturn(true);
        var rows = List.of(appointment(42, 71), appointment(43, 72), appointment(44, 0));
        Date start = day.getTime();
        Date end = new Date(start.getTime() + 3_600_000);
        when(schedule.getDayAppointments(caller, "101", day)).thenReturn(rows);
        when(schedule.getAppointmentsForDateRangeAndProvider(caller, start, end, "101")).thenReturn(rows);

        for (var result : List.of(service.getAppointmentsForProvider("101", day),
                service.getAppointmentsForProvider2("101", day, true),
                service.getAppointmentsForDateRangeAndProvider(start, end, "101"),
                service.getAppointmentsForDateRangeAndProvider2(start, end, "101", true))) {
            assertThat(result).extracting(AppointmentTransfer::getId).containsExactly(42, 44);
        }
    }

    @Test
    void shouldReturnTheGridOrNull_whenReadingAProviderSchedule() {
        var grid = new DayWorkSchedule();
        grid.setTimeSlotDurationMin(15);
        grid.getTimeSlots().put(day, 'A');
        when(schedule.getDayWorkSchedule("101", day)).thenReturn(grid);

        var result = service.getDayWorkSchedule("101", day);
        assertThat(result.getTimeSlotDurationMin()).isEqualTo(15);
        assertThat(result.getTimeSlots()).singleElement().satisfies(slot -> {
            assertThat(slot.getDate()).isEqualTo(day);
            assertThat(slot.getScheduleCode()).isEqualTo('A');
        });
        assertThat(service.getDayWorkSchedule("102", day)).isNull();
    }

    @Test
    void shouldPreserveTheTimeZoneProbeInstant_whenConvertingToGmt() {
        var local = service.testTimeZone_1492_05_12_18_26_32(false);
        var gmt = service.testTimeZone_1492_05_12_18_26_32(true);

        assertThat(gmt.getTimeZone().getID()).isEqualTo("GMT");
        assertThat(gmt.getTimeInMillis()).isEqualTo(local.getTimeInMillis());
    }

    @Test
    void shouldListOnlyPatientsWithReadableCharts_forAProgramAndProvider() {
        when(schedule.getAllDemographicIdByProgramProvider(caller, 3, "101")).thenReturn(List.of(71, 72));
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_appointment", "r", "71")).thenReturn(true);
        when(policy.hasPrivilegeReadOnlyOrThrow(caller, "_appointment", "r", "72")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 71)).thenReturn(true);

        assertThat(service.getAllDemographicIdByProgramProvider(3, "101")).containsExactly(71);
    }

    @Test
    void shouldRejectMissingSyncTimestamp_withoutAPatientFilter() {
        var fault = assertThrows(SOAPFaultException.class,
                () -> service.getAppointmentsByProgramProviderDemographicDate(3, "101", null, null, 5, true));
        assertFault(fault, "Client", "Invalid schedule update timestamp or page size");
        verifyNoInteractions(schedule);
    }

    @Test
    void shouldSkipSync_whenThePatientIdIsZero() {
        assertThat(service.getAppointmentsByProgramProviderDemographicDate(3, "101", 0, day, 5, true)).isEmpty();
        verifyNoInteractions(schedule);
    }

    private static void assertFault(SOAPFaultException failure, String code, String message) {
        var fault = failure.getFault();
        assertThat(fault.getFaultCodeAsQName()).isEqualTo(SoapServlet.faultCode(code));
        assertThat(fault.getFaultString()).isEqualTo(message);
        assertThat(fault.hasDetail()).isFalse();
    }

    private Appointment appointment(int id, int patient) {
        var result = new Appointment();
        result.setId(id);
        result.setDemographicNo(patient);
        result.setAppointmentDate(day.getTime());
        result.setStartTime(day.getTime());
        result.setEndTime(new Date(day.getTimeInMillis() + 900_000));
        result.setCreateDateTime(day.getTime());
        result.setUpdateDateTime(day.getTime());
        return result;
    }
}
