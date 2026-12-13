/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.TreeSet;

/** Checks the legacy group form's whole selection before it makes its first change. */
public final class AppointmentGroupAccess {
    private AppointmentGroupAccess() { }

    /** Call inside the group edit transaction. A new group has no stored rows to lock. */
    public static void requireSelection(HttpServletRequest request, LoggedInInfo actor,
                                        SecurityInfoManager security, OscarAppointmentDao appointments) {
        String action = request.getParameter("groupappt");
        boolean adding = "Add Group Appointment".equals(action);
        boolean deleting = "Group Delete".equals(action);
        if (actor == null || !security.hasPrivilege(actor, "_appointment", "w", null)
                || (!adding && !deleting && !security.hasPrivilege(actor, "_appointment", "u", null))
                || (deleting && !security.hasPrivilege(actor, "_appointment", "d", null))) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        String patient = request.getParameter("demographic_no");
        if ((adding || "Group Update".equals(action)) && patient != null && !patient.isBlank()) {
            AppointmentPatientAccess.require(actor, security, Integer.parseInt(patient), "w");
        }
        if (adding) return;

        var ids = new TreeSet<Integer>();
        for (var names = request.getParameterNames(); names.hasMoreElements();) {
            String name = names.nextElement();
            if (!name.contains("one") && !name.contains("two")) continue;
            int position = Integer.parseInt(request.getParameter(name));
            String selected = request.getParameter("appointment_no" + position);
            if (selected != null) ids.add(Integer.parseInt(selected));
        }
        for (Integer id : ids) {
            var stored = appointments.findForUpdate(id);
            if (stored == null) throw new SecurityException("Missing group appointment");
            AppointmentPatientAccess.require(actor, security, stored.getDemographicNo(), deleting ? "d" : "w");
        }
    }
}
