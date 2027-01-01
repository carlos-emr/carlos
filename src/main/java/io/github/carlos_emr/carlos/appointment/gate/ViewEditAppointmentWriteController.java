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
package io.github.carlos_emr.carlos.appointment.gate;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.web.AppointmentPatientNumber;
import io.github.carlos_emr.carlos.appointment.web.EditAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;

/**
 * The form that changes an appointment. Its page reads {@code appointment_no} again and cannot do without the
 * appointment, so a malformed or stale link is answered here (issue #3729).
 */
@Controller
public class ViewEditAppointmentWriteController {

    private static final Pattern DIGITS = Pattern.compile("\\d+");

    private final OscarAppointmentDao appointments;
    private final SecurityInfoManager rights;
    private final EditAppointmentViewModelAssembler editAssembler;

    public ViewEditAppointmentWriteController(OscarAppointmentDao appointments,
                                              SecurityInfoManager rights,
                                              EditAppointmentViewModelAssembler editAssembler) {
        this.appointments = appointments;
        this.rights = rights;
        this.editAssembler = editAssembler;
    }

    @GetOrPostMapping("/appointment/editappointment")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(name = "appointment_no", required = false) String appointmentNo,
                       @RequestParam(name = "demographic_no", required = false) String patientNo,
                       LoggedInInfo user, HttpServletRequest request, HttpServletResponse response,
                       Model model) throws IOException {
        if (appointmentNo == null || appointmentNo.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "missing appointment_no");
            return null;
        }
        int number = numberOf(appointmentNo);
        if (number <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid appointment_no");
            return null;
        }
        AppointmentPatientNumber.require(patientNo);
        Appointment appointment = appointments.find(number);
        if (appointment == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "appointment not found");
            return null;
        }
        try {
            AppointmentPatientAccess.require(user, rights, appointment.getDemographicNo(), "w");
        } catch (RestForbiddenException _) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        model.addAttribute("page", editAssembler.assemble(user, request, appointment));
        return "appointment/editappointment";
    }

    /** @return 0 for a text that the page could not read: it parses the same text again, and spaces or a sign stop it */
    private static int numberOf(String text) {
        try {
            return DIGITS.matcher(text).matches() ? Integer.parseInt(text) : 0;
        } catch (NumberFormatException _) {
            return 0; // more digits than a number has
        }
    }
}
