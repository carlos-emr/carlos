/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartSessionKeys;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;

/**
 * Remembers in the session for which visit a patient was opened from the schedule. The chart and the prescription page read
 * it with {@code EncounterPatientContext.currentAppointment}.
 *
 * <p>The visit is kept under the patient whom the appointment itself names. With the windows of two patients open, the work
 * in one of them so belongs to the right visit (issue #4673). Nothing else is changed, for an appointment that the user sees
 * on the schedule, so the right to read is enough.</p>
 *
 * @since 2026-04-13
 */
@Controller
public class ScheduleVisitController {

    private final OscarAppointmentDao appointments;

    public ScheduleVisitController(OscarAppointmentDao appointments) {
        this.appointments = appointments;
    }

    /**
     * Answers without content. The workspace waits for the answer: it gets 409 for an appointment that is gone or has no
     * patient, and for a click that a later one has overtaken. The sheet of the day reads no answer.
     */
    @PostMapping("/provider/ViewStoreApptInSession")
    @RequiresPrivilege("_appointment")
    public void remember(@Valid @ModelAttribute OpenedVisitForm visit, HttpServletRequest request,
            HttpServletResponse response) {
        int appointmentNo = visit.appointmentNo();
        Appointment appointment = appointments.find(appointmentNo);
        boolean accepted = appointment != null && appointment.getDemographicNo() > 0
                ? store(request.getSession(), appointment, visit) : visit.page() == null;
        response.setStatus(accepted ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_CONFLICT);
    }

    /** A request that timed out may arrive after the next click, so the numbers are compared under the lock of the session. */
    private static boolean store(HttpSession session, Appointment appointment, OpenedVisitForm visit) {
        String key = ChartSessionKeys.currentAppointment(Integer.toString(appointment.getDemographicNo()));
        String appointmentNo = Integer.toString(appointment.getId());
        synchronized (WebUtils.getSessionMutex(session)) {
            if (visit.page() != null) {
                String orderKey = key + ".visitOrder." + visit.page();
                if (session.getAttribute(orderKey) instanceof Integer last && last >= visit.sequence()) {
                    // Two windows for this same visit can still open in either order.
                    return appointmentNo.equals(session.getAttribute(key));
                }
                BoundedSessionAttributes.put(session, "appointmentOrder", orderKey, visit.sequence());
            }
            BoundedSessionAttributes.put(session, "appointments", key, appointmentNo); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- key and value come from the appointment row
            return true;
        }
    }
}
