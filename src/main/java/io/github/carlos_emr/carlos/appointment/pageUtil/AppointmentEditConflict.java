/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.pageUtil;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Appointment;

/**
 * The version the classic Edit Appointment form was rendered from, and the refusal of a form that
 * is no longer current.
 *
 * <p>The edit popup posts the whole appointment. A popup opened before another user's change used
 * to write its stale fields back, so a status letter clicked on the day sheet or a cancellation
 * saved from a second popup was silently undone. The form now carries
 * {@link Appointment#getEditVersion()} as {@value #PARAMETER}; every route the form posts to that
 * writes its fields (Update, Update &amp; Receipt, Cancel, No Show, Delete, Cut, the group and
 * repeat pages) compares it with the row it has just locked and refuses a mismatch with HTTP 409
 * and {@code appointmentEditConflict.jsp} before anything is written. This is the token the REST
 * edit already uses ({@code ScheduleManager.updateAppointment}); no second version scheme exists.</p>
 *
 * <p>A post without the parameter (an older page, a hand-built request) keeps the previous
 * last-writer-wins behaviour, as the REST edit does for clients that send no version.</p>
 *
 * @since 2026-11-12
 */
public final class AppointmentEditConflict {

    /** Hidden field of the edit form: the {@link Appointment#getEditVersion()} it was rendered from. */
    public static final String PARAMETER = "appointmentVersion";

    /**
     * Prefix of the group page's per-row field: {@code appointment_version<N>} is the version of
     * the row named by {@code appointment_no<N>} when that page listed it.
     */
    public static final String ROW_PARAMETER_PREFIX = "appointment_version";

    /** The answer of the form's write handlers to a stale edit; it shows {@link #VIEW}. */
    public static final String RESULT = "editConflict";

    /** The refusal page; the group page forwards to it directly. */
    public static final String VIEW = "/WEB-INF/jsp/appointment/appointmentEditConflict.jsp";

    private AppointmentEditConflict() { }

    /**
     * @param request the form post
     * @return the version the form carried, or {@code null} when it carried none (unversioned post)
     */
    public static String submittedVersion(HttpServletRequest request) {
        String version = request.getParameter(PARAMETER);
        return version == null || version.isBlank() ? null : version.trim();
    }

    /**
     * Answers a stale form: HTTP 409, never cached, and the appointment the refusal page offers to
     * reopen. Only the appointment number (digits) and a well-formed provider number are passed on;
     * nothing else the stale form posted is echoed.
     *
     * @param request the refused post
     * @param response its response
     * @return {@link #RESULT}
     */
    public static String refuse(HttpServletRequest request, HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setHeader("Cache-Control", "no-store");
        request.setAttribute("appointmentConflictNo", digits(request.getParameter("appointment_no")));
        String providerNo = request.getParameter("provider_no");
        request.setAttribute("appointmentConflictProviderNo",
                providerNo != null && providerNo.matches("[A-Za-z0-9]{1,6}") ? providerNo : null);
        return RESULT;
    }

    private static String digits(String value) {
        return value != null && value.matches("\\d{1,10}") ? value : null;
    }
}
