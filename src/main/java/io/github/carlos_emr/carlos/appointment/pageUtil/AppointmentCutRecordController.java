/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appointment.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.appt.ApptData;
import io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts 2 action that handles appointment cut/move (migrated from appointmentcutrecord.jsp).
 * Copies appointment data into session for later paste, then archives and removes the appointment.
 * Requires {@code _appointment} delete privileges.
 * This action adds the previously missing role-based authorization check.
 *
 * @since 2026-04-05
 */
@PageController
public final class AppointmentCutRecordController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ScheduleManager scheduleManager;

    /** Struts creates this action through its no-argument constructor. */
    public AppointmentCutRecordController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ScheduleManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param scheduleManager ScheduleManager schedule and appointment archive manager
     */
    public AppointmentCutRecordController(SecurityInfoManager securityInfoManager,
            ScheduleManager scheduleManager) {
        this.securityInfoManager = securityInfoManager;
        this.scheduleManager = scheduleManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/appointment/CutRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/appointment/appointmentcutrecord.jsp")
    @Outcome(name = "editConflict", view = "/WEB-INF/jsp/appointment/appointmentEditConflict.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "d", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }

        String apptNoParam = request.getParameter("appointment_no");
        if (StringUtils.isEmpty(apptNoParam)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "appointment_no required");
            return NONE;
        }

        Integer apptNo;
        try {
            apptNo = Integer.valueOf(apptNoParam);
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid appointment_no");
            return NONE;
        }

        // Lock, compare the version the edit form was rendered from, archive and remove in one
        // transaction. A form opened before another user changed the appointment is refused
        // (HTTP 409) instead of removing the newer appointment unseen; a post without a version
        // keeps the unconditional removal this route always had.
        Appointment appt;
        ApptData[] prepared = new ApptData[1];
        try {
            appt = scheduleManager.removeAppointment(loggedInInfo, apptNo, AppointmentEditConflict.submittedVersion(request),
                    source -> prepared[0] = ApptUtil.prepareAppointmentClipboard(request, source));
        } catch (AppointmentClipboardValidationException invalid) {
            response.sendError(HttpServletResponse.SC_CONFLICT, invalid.getMessage());
            return NONE;
        } catch (AppointmentUpdateException refused) {
            if (refused.getReason() == AppointmentUpdateException.Reason.STALE_VERSION) {
                return AppointmentEditConflict.refuse(request, response);
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Appointment not found");
            return NONE;
        } catch (io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException denied) {
            // The manager also enforces a patient-specific denial of the appointment's patient.
            throw new SecurityException("missing required sec object (_appointment)");
        } catch (io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid appointment_no");
            return NONE;
        }

        // Copy the form into the session only once the appointment is really gone: a refused
        // (stale) cut must not leave fields behind that Paste would book as a new appointment.
        ApptUtil.setAppointmentIntoSession(request, prepared[0]);

        // The action name and "id=N" data are the receipt the cut-recovery flow is checked by; the
        // row also names the appointment, its patient and the client address. It is written in this
        // thread once the appointment is really gone, so a refused (stale) cut leaves no removal row.
        LogAction.addLogSynchronous(loggedInInfo, "Appointment.cut", LogConst.CON_APPT, String.valueOf(appt.getId()),
                appt.getDemographicNo() > 0 ? String.valueOf(appt.getDemographicNo()) : null, "id=" + appt.getId());

        request.setAttribute("success", true);
        return SUCCESS;
    }
}
