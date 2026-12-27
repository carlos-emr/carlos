/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@Tag("unit")
class AppointmentGroupAccessUnitTest {
    @Test
    void shouldCheckDeletePermissionForEachStoredPatient_whenLockingTheSelection() {
        var request = new MockHttpServletRequest();
        request.setParameter("groupappt", "Group Delete");
        request.setParameter("one0", "0");
        request.setParameter("two1", "1");
        request.setParameter("appointment_no0", "8");
        request.setParameter("appointment_no1", "7");
        var db = mock(OscarAppointmentDao.class);
        var schedules = mock(ScheduleDateDao.class);
        var actor = mock(LoggedInInfo.class);
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(true);
        when(policy.hasPrivilege(actor, "_appointment", "u", null)).thenReturn(false);
        assertThrows(SecurityException.class, () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules));
        verifyNoInteractions(db);
        when(policy.hasPrivilege(actor, "_appointment", "d", null)).thenReturn(true);
        var stored = new Appointment();
        stored.setDemographicNo(42);
        when(db.findForUpdate(Integer.valueOf(7))).thenReturn(new Appointment());
        when(db.findForUpdate(Integer.valueOf(8))).thenReturn(stored);
        when(policy.hasPrivilege(actor, "_appointment", "d", "42")).thenReturn(true);
        assertThrows(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class,
                () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules));
        var order = inOrder(db);
        order.verify(db).findForUpdate(Integer.valueOf(7));
        order.verify(db).findForUpdate(Integer.valueOf(8));
        when(policy.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules);

        request.setParameter("groupappt", "Add Group Appointment");
        request.setParameter("demographic_no", "43");
        assertThrows(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class,
                () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules));
    }

    @Test
    void shouldLockDistinctProvidersBeforeAppointments_andReportOnlyDeletedVersionedRowsAsStale() {
        var request = new MockHttpServletRequest();
        request.setParameter("groupappt", "Group Update");
        for (int i = 0; i < 3; i++) {
            request.setParameter("one" + i, String.valueOf(i));
            request.setParameter("provider_no" + i, i == 1 ? "101" : "202");
            request.setParameter("appointment_no" + i, String.valueOf(10 + i));
        }
        var db = mock(OscarAppointmentDao.class);
        var schedules = mock(ScheduleDateDao.class);
        var actor = mock(LoggedInInfo.class);
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(true);
        when(policy.hasPrivilege(actor, "_appointment", "u", null)).thenReturn(true);
        when(schedules.lockProviderForScheduleChange(anyString())).thenReturn(true);
        when(db.findForUpdate(Integer.valueOf(10))).thenReturn(new Appointment());
        request.setParameter("appointment_version1", "prior");
        org.junit.jupiter.api.Assertions.assertFalse(
                AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules));
        var order = inOrder(schedules, db);
        order.verify(schedules).lockProviderForScheduleChange("101");
        order.verify(schedules).lockProviderForScheduleChange("202");
        order.verify(db).findForUpdate(Integer.valueOf(10));
        order.verify(db).findForUpdate(Integer.valueOf(11));
        verifyNoMoreInteractions(schedules, db);
        request.removeParameter("appointment_version1");
        assertThrows(SecurityException.class,
                () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db, schedules));
    }
}
