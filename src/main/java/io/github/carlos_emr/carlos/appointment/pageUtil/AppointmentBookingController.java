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
import java.util.Calendar;
import java.util.Date;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.AppointmentRecordService;
import io.github.carlos_emr.carlos.appointment.web.AddAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.appointment.web.OpenProgram;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.waitinglist.WaitingListPromptLoader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Books what the window Add Appointment sends. One rendering of the form books once: a double click or a second click while
 * a slow save is out shows the page of the first booking (see {@link FormSubmissionGuard}).
 *
 * @since 2026-12-31
 */
@Controller
public class AppointmentBookingController {

    private final AppointmentRecordService records;
    private final DemographicManager patients;
    private final DemographicMergeResolver merges;
    private final EventService events;
    private final WaitingListPromptLoader waitingLists;
    private final AddAppointmentViewModelAssembler addAssembler;

    public AppointmentBookingController(AppointmentRecordService records, DemographicManager patients,
            DemographicMergeResolver merges, EventService events, WaitingListPromptLoader waitingLists,
            AddAppointmentViewModelAssembler addAssembler) {
        this.records = records;
        this.patients = patients;
        this.merges = merges;
        this.events = events;
        this.waitingLists = waitingLists;
        this.addAssembler = addAssembler;
    }

    @PostMapping("/appointment/AddRecord")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String add(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        AppointmentFormFields form = new AppointmentFormFields(request);
        int patient = remainingChart(form.patient());
        AppointmentTextBounds.Values texts = form.texts(nameOf(user, form, patient), null);
        AppointmentTextBounds.Violation refused = AppointmentTextBounds.validate(texts, null);
        if (refused != null) {
            if (!AppointmentTextBounds.refuse(request, response, refused)) {
                return null;
            }
            model.addAttribute("page", addAssembler.assemble(user, request));
            return "appointment/addappointment";
        }

        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                form.text(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.APPOINTMENT_ADD, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> {
                // Books below.
            }
            case ALREADY_SAVED -> {
                return booked(ConversionUtils.fromIntString(attempt.result()), patient, form, model);
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }

        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            // After the token: a repeat that has lost a field still shows the booking.
            String provider = form.text("provider_no");
            if (StringUtils.isBlank(provider) || !form.hasSlot()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            Appointment appointment = new Appointment();
            form.applyTo(appointment, texts);
            appointment.setProviderNo(provider);
            appointment.setDemographicNo(patient);
            appointment.setCreator(user.getLoggedInProviderNo());
            appointment.setCreateDateTime(DateUtils.truncate(new Date(), Calendar.SECOND));
            int program = OpenProgram.of(request);
            if (program > 0) {
                appointment.setProgramId(program);
            }

            int number = records.book(appointment, form.text("appt_mc_number"),
                    claim == null ? () -> { } : claim::storageStarted);
            if (number > 0) {
                if (claim != null) {
                    claim.saved(String.valueOf(number));
                }
                events.appointmentCreated(this, String.valueOf(number), provider);
                // Names the appointment and its patient, never the reason or the notes.
                LogAction.addLog(user, LogConst.ADD, LogConst.CON_APPT, String.valueOf(number),
                        patient > 0 ? String.valueOf(patient) : null, null);
            }
            return booked(number, patient, form, model);
        }
    }

    /** A patient who was merged into another chart is booked under that chart. */
    private int remainingChart(int patient) {
        Integer head = patient > 0 ? merges.findHead(patient) : null;
        return head == null ? patient : head;
    }

    /** The name of the patient's record instead of the typed one, which can be the short text of the search. */
    private String nameOf(LoggedInInfo user, AppointmentFormFields form, int patient) {
        Demographic record = StringUtils.isBlank(form.text("demographic_no")) ? null
                : patients.getDemographic(user, String.valueOf(patient));
        return record == null ? form.text("keyword") : record.getLastName() + "," + record.getFirstName();
    }

    /** The page that refreshes the day sheet, opens the receipt if it is wanted and closes the window. */
    private String booked(int number, int patient, AppointmentFormFields form, Model model) {
        model.addAttribute("success", true);
        model.addAttribute("apptId", number);
        model.addAttribute("printReceipt", form.wantsReceipt());
        waitingLists.firstListOf(patient).ifPresent(list -> {
            model.addAttribute("waitingListName", list.name());
            model.addAttribute("waitingListId", list.id());
            model.addAttribute("waitingListDemographicNo", patient);
        });
        return "appointment/appointmentaddarecord";
    }
}
