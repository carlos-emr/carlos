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
package io.github.carlos_emr.carlos.appointment.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Write-scope view gate for appointment forms (add / edit / copy /
 * add-record-card). Requires {@code _appointment w}. Accepts GET, HEAD, and
 * POST — POST is required for the demographic-search handoff forms
 * ({@code demographicsearch2apptresults.jsp},
 * {@code demographicsearch2reportresults.jsp},
 * {@code demographicaddarecord.jsp}) that submit to {@code addappointment}
 * to open the add-appointment screen pre-populated with the selected patient.
 * The forms themselves submit to separate AddRecord / UpdateRecord /
 * CutRecord endpoints.
 *
 * <p>This base gate enforces only the shared {@code _appointment w} check and the
 * allowed methods, then forwards. Routes that need additional request validation use
 * a dedicated subclass and override {@link #afterPrivilegeGranted}; see
 * {@link ViewEditAppointmentWriteController}. Detection is therefore by mapped class, not
 * by sniffing the request path — a route can never silently fail open to the base
 * "forward" behavior.
 *
 * @since 2026-04-14
 */
@PageController
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class ViewAppointmentWriteController extends PageSupport {

    @GetOrPostMapping("/appointment/addappointment")
    @Outcome(view = "/WEB-INF/jsp/appointment/addappointment.jsp")
    public String addappointment(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetOrPostMapping("/appointment/appointmentaddrecordcard")
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentaddrecordcard.jsp")
    public String appointmentaddrecordcard(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetOrPostMapping("/appointment/appointmentcopyrecord")
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentcopyrecord.jsp")
    public String appointmentcopyrecord(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    /**
     * Checks {@code _appointment w} then permits GET, HEAD, or POST.
     *
     * @return {@link #SUCCESS} when authorized and the method is allowed;
     *         {@link #NONE} after sending 405 for unsupported methods
     * @throws SecurityException when the session is missing or the caller
     *         lacks {@code _appointment w}
     * @throws Exception propagated from Struts I/O
     */
    public final String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return afterPrivilegeGranted(request, response);
    }

    /**
     * Hook invoked after the shared {@code _appointment w} and method checks pass. The
     * base gate forwards to its mapped JSP ({@link #SUCCESS}). Subclasses that gate a
     * route needing extra request validation override this and may write an error
     * response and return {@link #NONE}.
     */
    protected String afterPrivilegeGranted(HttpServletRequest request,
                                           HttpServletResponse response) throws Exception {
        return SUCCESS;
    }
}
