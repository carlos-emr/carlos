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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * View gate for {@code appointment/editappointment}. Extends the shared
 * {@code _appointment w} gate with the request validation the edit form needs.
 *
 * <p>{@code editappointment.jsp} parses {@code appointment_no} and looks the record up
 * unguarded, so a request with no {@code appointment_no}, a non-numeric one, or one that
 * matches no row answered HTTP 500 out of the compiled JSP (issue #3729). The three cases
 * are a malformed or stale link rather than a server fault, so they are answered here —
 * 400 for a missing or non-numeric id, 404 for one that does not resolve — and the JSP is
 * reached only with an appointment it can actually render.
 *
 * <p>The sibling routes on the base gate ({@code addappointment},
 * {@code appointmentaddrecordcard}, {@code appointmentcopyrecord}) legitimately have no
 * {@code appointment_no}, which is why this check lives on the edit route alone.
 *
 * <p>On rejection this action writes the error response itself and returns {@link #NONE}
 * so Struts does not also resolve the {@code success} JSP forward, per the
 * direct-response contract in CLAUDE.md.
 */
@PageController
public final class ViewEditAppointmentWriteController extends ViewAppointmentWriteController {

    /** Exactly the shape {@code Integer.parseInt} accepts with no normalisation. */
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private final OscarAppointmentDao oscarAppointmentDao;
    private final SecurityInfoManager securityInfoManager;

    public ViewEditAppointmentWriteController(OscarAppointmentDao oscarAppointmentDao,
            SecurityInfoManager securityInfoManager) {
        super();
        this.oscarAppointmentDao = oscarAppointmentDao;
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    protected String afterPrivilegeGranted(HttpServletRequest request,
                                           HttpServletResponse response) throws Exception {
        String appointmentNo = request.getParameter("appointment_no");
        if (appointmentNo == null || appointmentNo.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "missing appointment_no");
            return NONE;
        }

        // Deliberately strict, and deliberately NOT trimmed: editappointment.jsp re-reads the
        // raw request parameter and parses it again, so any shape this gate normalises away is
        // one the JSP would still choke on. Accepting " 11 " here let the gate resolve the
        // appointment while the JSP's own parse threw, leaving it with a null appointment and
        // answering 500 — the very failure this gate exists to prevent.
        if (!DIGITS.matcher(appointmentNo).matches()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid appointment_no");
            return NONE;
        }

        int parsed;
        try {
            parsed = Integer.parseInt(appointmentNo);
        } catch (NumberFormatException e) {
            // Digits that overflow an int.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid appointment_no");
            return NONE;
        }
        if (parsed <= 0) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid appointment_no");
            return NONE;
        }

        Appointment appointment = oscarAppointmentDao.find(parsed);
        if (appointment == null) {
            // The identifier is not echoed back: it is a PHI-correlating operational id and
            // the caller already knows what it asked for.
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "appointment not found");
            return NONE;
        }
        try {
            io.github.carlos_emr.carlos.managers.AppointmentPatientAccess.require(
                    io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                    securityInfoManager,
                    appointment.getDemographicNo(), "w");
        } catch (io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        return SUCCESS;
    }

    @GetOrPostMapping("/appointment/editappointment")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/appointment/editappointment.jsp")
    public String editappointment(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
