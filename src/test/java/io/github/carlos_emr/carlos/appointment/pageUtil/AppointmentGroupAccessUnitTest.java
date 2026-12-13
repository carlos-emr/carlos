/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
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
    void shouldLockTheSelectionAndCheckDeletePermissionForEachStoredPatient() {
        var request = new MockHttpServletRequest();
        request.setParameter("groupappt", "Group Delete");
        request.setParameter("one0", "0");
        request.setParameter("two1", "1");
        request.setParameter("appointment_no0", "8");
        request.setParameter("appointment_no1", "7");
        var db = mock(OscarAppointmentDao.class);
        var actor = mock(LoggedInInfo.class);
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(true);
        when(policy.hasPrivilege(actor, "_appointment", "u", null)).thenReturn(false);
        assertThrows(SecurityException.class, () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db));
        verifyNoInteractions(db);
        when(policy.hasPrivilege(actor, "_appointment", "d", null)).thenReturn(true);
        var stored = new Appointment();
        stored.setDemographicNo(42);
        when(db.findForUpdate(Integer.valueOf(7))).thenReturn(new Appointment());
        when(db.findForUpdate(Integer.valueOf(8))).thenReturn(stored);
        when(policy.hasPrivilege(actor, "_appointment", "d", "42")).thenReturn(true);
        assertThrows(jakarta.ws.rs.ForbiddenException.class,
                () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db));
        var order = inOrder(db);
        order.verify(db).findForUpdate(Integer.valueOf(7));
        order.verify(db).findForUpdate(Integer.valueOf(8));
        when(policy.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        AppointmentGroupAccess.requireSelection(request, actor, policy, db);

        request.setParameter("groupappt", "Add Group Appointment");
        request.setParameter("demographic_no", "43");
        assertThrows(jakarta.ws.rs.ForbiddenException.class,
                () -> AppointmentGroupAccess.requireSelection(request, actor, policy, db));
    }
}
