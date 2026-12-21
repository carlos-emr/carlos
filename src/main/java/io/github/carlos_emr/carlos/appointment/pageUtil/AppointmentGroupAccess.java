/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.TreeSet;

/** Checks the legacy group form's whole selection before it makes its first change. */
public final class AppointmentGroupAccess {
    private AppointmentGroupAccess() { }

    /**
     * Call inside the group edit transaction. A new group has no stored rows to lock.
     * @return false when a versioned selection disappeared, requiring rollback and the conflict view
     */
    public static boolean requireSelection(HttpServletRequest request, LoggedInInfo actor,
                                        SecurityInfoManager security, OscarAppointmentDao appointments,
                                        ScheduleDateDao schedules) {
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
        if (adding) return true;
        var ids = new TreeSet<Integer>();
        var versioned = new TreeSet<Integer>();
        var targets = new TreeSet<String>();
        for (var names = request.getParameterNames(); names.hasMoreElements();) {
            String name = names.nextElement();
            if (!name.contains("one") && !name.contains("two")) continue;
            int position = Integer.parseInt(request.getParameter(name));
            String selected = request.getParameter("appointment_no" + position);
            if ("Group Update".equals(action)) {
                String provider = request.getParameter("provider_no" + position);
                if (provider == null || provider.isBlank()) throw new SecurityException("Missing target provider");
                targets.add(provider);
            }
            if (selected != null) {
                int id = Integer.parseInt(selected);
                ids.add(id);
                String version = request.getParameter(AppointmentEditConflict.ROW_PARAMETER_PREFIX + position);
                if (version != null && !version.isBlank()) versioned.add(id);
            }
        }
        // Match SOAP booking and recurring-add lock order before either appointment lookup.
        for (String target : targets) {
            if (!schedules.lockProviderForScheduleChange(target)) throw new SecurityException("Unknown target provider");
        }
        for (Integer id : ids) {
            var stored = appointments.findForUpdate(id);
            if (stored == null) {
                if (versioned.contains(id) || (id.toString().equals(request.getParameter("appointment_no"))
                        && AppointmentEditConflict.submittedVersion(request) != null)) return false;
                throw new SecurityException("Missing group appointment");
            }
            AppointmentPatientAccess.require(actor, security, stored.getDemographicNo(), deleting ? "d" : "w");
        }
        return true;
    }
}
