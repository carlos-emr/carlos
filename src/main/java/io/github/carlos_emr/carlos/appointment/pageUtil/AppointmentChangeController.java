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
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.AppointmentRecordService;
import io.github.carlos_emr.carlos.appointment.web.EditAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException;
import io.github.carlos_emr.carlos.appt.ApptData;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The buttons of the window Edit Appointment: Update, Cancel, No Show, Cut and Delete.
 *
 * <p>Each sends the whole form with the version of the appointment that it shows ({@link AppointmentEditConflict}). The row
 * is locked before the versions are compared, and the archive row and the change commit together. A form that was opened
 * before a colleague's change is refused with status 409: it would put the old fields back, for example book a cancelled
 * appointment again. If the appointment already has what the form asks for (a second click after the first one was stored),
 * nothing is written and the user sees the page of the first click. A form without a version is carried out unchecked.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class AppointmentChangeController {

    private static final String CANCELLED = "C";
    private static final String NO_SHOW = "N";

    private final AppointmentRecordService records;
    private final OscarAppointmentDao appointments;
    private final ScheduleManager schedule;
    private final EventService events;
    private final EditAppointmentViewModelAssembler editAssembler;

    /** A text that no longer fits the locked row; it takes the change back. */
    private static final class TextRefusedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final transient AppointmentTextBounds.Violation violation;

        TextRefusedException(AppointmentTextBounds.Violation violation) {
            super("Appointment text refused");
            this.violation = violation;
        }
    }

    /** Takes an appointment off the schedule. */
    private interface Removal {
        Appointment run();
    }

    public AppointmentChangeController(AppointmentRecordService records, OscarAppointmentDao appointments,
            ScheduleManager schedule, EventService events, EditAppointmentViewModelAssembler editAssembler) {
        this.records = records;
        this.appointments = appointments;
        this.schedule = schedule;
        this.events = events;
        this.editAssembler = editAssembler;
    }

    @PostMapping(value = "/appointment/UpdateRecord", params = {"buttoncancel!=Cancel Appt", "buttoncancel!=No Show"})
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String update(@RequestParam("appointment_no") int number, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) throws IOException {
        Appointment shown = appointments.find(number);
        if (shown == null) {
            return notFound(response);
        }
        AppointmentFormFields form = new AppointmentFormFields(request);
        try {
            requireFittingTexts(form, shown);
            if (!form.hasSlot()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no day or time");
            }
            return change(number, stored -> {
                form.applyTo(stored, requireFittingTexts(form, stored));
                stored.setUpdateDateTime(new java.util.Date());
            }, form::areStoredIn, user, request, response, model);
        } catch (TextRefusedException refused) {
            if (!AppointmentTextBounds.refuse(request, response, refused.violation)) {
                return null;
            }
            model.addAttribute("page", editAssembler.assemble(user, request, shown));
            return "appointment/editappointment";
        }
    }

    @PostMapping("/appointment/CancelRecord")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String cancel(@RequestParam("appointment_no") int number, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) throws IOException {
        return change(number, stored -> stored.setStatus(CANCELLED), stored -> CANCELLED.equals(stored.getStatus()),
                user, request, response, model);
    }

    @PostMapping("/appointment/NoShowRecord")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String noShow(@RequestParam("appointment_no") int number, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) throws IOException {
        return change(number, stored -> stored.setStatus(NO_SHOW), stored -> NO_SHOW.equals(stored.getStatus()),
                user, request, response, model);
    }

    /** Takes the appointment off the schedule and keeps the form in the session, from where Paste books it again. */
    @PostMapping("/appointment/CutRecord")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.DELETE)
    public String cut(@RequestParam("appointment_no") int number, LoggedInInfo user, HttpServletRequest request,
                      HttpServletResponse response, Model model) throws IOException {
        ApptData[] clipboard = new ApptData[1];
        Appointment removed;
        try {
            removed = remove(() -> schedule.removeAppointment(user, number, AppointmentEditConflict.submittedVersion(request),
                    stored -> clipboard[0] = ApptUtil.prepareAppointmentClipboard(request, stored)));
        } catch (AppointmentClipboardValidationException invalid) {
            // Its text is fixed and names no value of the form.
            response.sendError(HttpServletResponse.SC_CONFLICT, invalid.getMessage());
            return null;
        } catch (AppointmentUpdateException refused) {
            return refuse(refused, request, response);
        }
        // Only now: after a refusal, Paste would book the fields as a second appointment.
        ApptUtil.setAppointmentIntoSession(request, clipboard[0]);
        auditRemoval(user, "Appointment.cut", removed, "id=" + removed.getId());
        tellSuccess(model);
        return "appointment/appointmentcutrecord";
    }

    @PostMapping("/appointment/DeleteRecord")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.DELETE)
    public String delete(@RequestParam("appointment_no") int number, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response, Model model) throws IOException {
        Appointment removed;
        try {
            removed = remove(() -> schedule.removeAppointment(user, number, AppointmentEditConflict.submittedVersion(request)));
        } catch (AppointmentUpdateException refused) {
            return refuse(refused, request, response);
        }
        auditRemoval(user, LogConst.DELETE, removed, null);
        tellSuccess(model);
        return "appointment/appointmentdeletearecord";
    }

    private static AppointmentTextBounds.Values requireFittingTexts(AppointmentFormFields form, Appointment stored) {
        AppointmentTextBounds.Values texts = form.texts(form.text("keyword"), stored);
        AppointmentTextBounds.Violation refused = AppointmentTextBounds.validate(texts, stored);
        if (refused != null) {
            throw new TextRefusedException(refused);
        }
        return texts;
    }

    /**
     * Changes the appointment and tells the rest of CARLOS about a new status.
     *
     * @param isDone whether a stored appointment has all that the button asks for
     */
    private String change(int number, Consumer<Appointment> change, Predicate<Appointment> isDone, LoggedInInfo user,
                          HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        String[] statusBefore = new String[1];
        try {
            Appointment stored = records.change(user, number, AppointmentEditConflict.submittedVersion(request),
                    request.getParameter("appt_mc_number"), locked -> {
                        statusBefore[0] = locked.getStatus();
                        change.accept(locked);
                    });
            if (!Objects.equals(statusBefore[0], stored.getStatus())) {
                events.appointmentStatusChanged(this, String.valueOf(number), stored.getProviderNo(), stored.getStatus());
            }
        } catch (AppointmentUpdateException refused) {
            Appointment stored = refused.getReason() == AppointmentUpdateException.Reason.STALE_VERSION
                    ? appointments.find(number) : null;
            if (stored == null || !isDone.test(stored)) {
                return refuse(refused, request, response);
            }
        } catch (RestForbiddenException _) {
            throw noRightForPatient();
        }
        tellSuccess(model);
        model.addAttribute("appointmentNo", number);
        model.addAttribute("printReceipt", new AppointmentFormFields(request).wantsReceipt());
        return "appointment/appointmentupdatearecord";
    }

    /** The page then refreshes the day sheet, opens the receipt if it is wanted and closes the window. */
    private static void tellSuccess(Model model) {
        model.addAttribute("success", true);
    }

    private static Appointment remove(Removal removal) {
        try {
            return removal.run();
        } catch (RestForbiddenException _) {
            throw noRightForPatient();
        }
    }

    /** The schedule also asks for the right to the patient of the appointment. */
    private static SecurityException noRightForPatient() {
        return new SecurityException("missing required sec object (_appointment)");
    }

    private static String refuse(AppointmentUpdateException refused, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (refused.getReason() == AppointmentUpdateException.Reason.STALE_VERSION) {
            AppointmentEditConflict.refuse(request, response);
            return "appointment/appointmentEditConflict";
        }
        return notFound(response);
    }

    private static String notFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND, "Appointment not found");
        return null;
    }

    /** Written before the answer: once the appointment is gone, this row is the only place that names it. */
    private static void auditRemoval(LoggedInInfo user, String action, Appointment removed, String data) {
        LogAction.addLogSynchronous(user, action, LogConst.CON_APPT, String.valueOf(removed.getId()),
                removed.getDemographicNo() > 0 ? String.valueOf(removed.getDemographicNo()) : null, data);
    }
}
