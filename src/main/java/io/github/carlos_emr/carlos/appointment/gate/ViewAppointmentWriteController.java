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

import java.io.IOException;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentEditConflict;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.appointment.web.AddAppointmentViewModelAssembler;
import io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The forms for a new appointment and for a copy of one, and the appointment card. The forms send what the user
 * enters to addresses of their own.
 *
 * @since 2026-04-14
 */
@Controller
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class ViewAppointmentWriteController {

    private final AddAppointmentViewModelAssembler addAssembler;
    private final AppointmentCardSaveService cardSaveService;

    /**
     * Creates the controller with the assembler and save service for new appointment and card views.
     *
     * @param addAssembler    AddAppointmentViewModelAssembler assembling {@code addappointment.jsp}
     * @param cardSaveService AppointmentCardSaveService persisting appointments for {@code appointmentaddrecordcard.jsp}
     */
    public ViewAppointmentWriteController(AddAppointmentViewModelAssembler addAssembler,
                                          AppointmentCardSaveService cardSaveService) {
        this.addAssembler = addAssembler;
        this.cardSaveService = cardSaveService;
    }

    /** The pages that find or add a patient post that patient to this form. */
    @GetOrPostMapping("/appointment/addappointment")
    public String showForm(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("page", addAssembler.assemble(user, request));
        return "appointment/addappointment";
    }

    /** Stores the appointment and prepares the printable card view model. */
    @PostMapping("/appointment/appointmentaddrecordcard")
    public String addWithCard(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        try {
            model.addAttribute("page", cardSaveService.saveAndBuildCard(user, request));
            return "appointment/appointmentaddrecordcard";
        } catch (AppointmentUpdateException conflict) {
            AppointmentEditConflict.refuse(request, response);
            return "appointment/appointmentEditConflict";
        } catch (SecurityException | RestForbiddenException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
    }

    /** Validates and copies the submitted appointment into the session clipboard. */
    @GetOrPostMapping("/appointment/appointmentcopyrecord")
    public String copy(HttpServletRequest request, HttpServletResponse response, Model model) {
        boolean copied = true;
        try {
            ApptUtil.copyAppointmentIntoSession(request);
        } catch (AppointmentClipboardValidationException invalid) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            copied = false;
        }
        model.addAttribute("copied", copied);
        return "appointment/appointmentcopyrecord";
    }
}
