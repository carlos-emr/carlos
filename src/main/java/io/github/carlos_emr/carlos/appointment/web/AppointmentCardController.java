/*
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.appointment.web;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URLConnection;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.appointment.service.AppointmentCardSaveService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClinicLogoUtility;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FileUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * What a patient takes home about an appointment: the card and the receipt. Each opens in a window of its own and prints
 * itself.
 *
 * @since 2026-12-31
 */
@Controller
public class AppointmentCardController {

    private final OscarAppointmentDao appointments;
    private final AppointmentCardViewModelAssembler cardAssembler;
    private final AppointmentCardSaveService cardSaveService;

    public AppointmentCardController(OscarAppointmentDao appointments,
                                     AppointmentCardViewModelAssembler cardAssembler,
                                     AppointmentCardSaveService cardSaveService) {
        this.appointments = appointments;
        this.cardAssembler = cardAssembler;
        this.cardSaveService = cardSaveService;
    }

    @GetMapping("/appointment/appointmentviewrecordcard")
    @RequiresPrivilege("_appointment")
    public String showCard(@RequestParam("appointment_no") int number, Model model) {
        Appointment appointment = appointments.find(number);
        if (appointment == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "appointment not found");
        }
        model.addAttribute("page", cardAssembler.assemble(appointment));
        return "appointment/appointmentviewrecordcard";
    }

    /** Sends the logo that the clinic has configured for the card, or 404 without one. */
    @GetMapping("/appointment/ClinicLogo")
    @RequiresSignIn("the logo is on the letterhead of the clinic")
    public void sendLogo(HttpServletResponse response) throws IOException {
        File logo = ClinicLogoUtility.resolveAppointmentCardLogo();
        byte[] image = null;
        if (logo != null) {
            try {
                image = FileUtils.readFileToByteArray(logo);
            } catch (IOException failure) {
                MiscUtils.getLogger().warn("The logo of the clinic could not be read: {}", LogSafe.exceptionTrace(failure));
            }
        }
        if (image == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String type = URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(image));
        response.setContentType(type != null && type.startsWith("image/") ? type : "image/jpeg");
        response.setContentLength(image.length);
        response.getOutputStream().write(image); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- a picture sent with the type of a picture
    }

    /** The page holds the receipt in a frame, and names the printer that the user has chosen for it. */
    @GetMapping("/appointment/printappointment")
    @RequiresPrivilege("_appointment")
    public String showReceipt(@RequestParam(name = "appointment_no", required = false) String appointmentNo,
                              LoggedInInfo user, Model model) {
        model.addAttribute("page", cardAssembler.assembleReceipt(user.getLoggedInProviderNo(), appointmentNo));
        return "appointment/printappointment";
    }

    /** Stores the appointment through {@link AppointmentCardSaveService}, then opens the day sheet. */
    @PostMapping("/appointment/appointmentaddrecordprint")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public String addAndPrint(@RequestParam(name = "demographic_no", required = false) String patientNo,
                              LoggedInInfo user, HttpServletRequest request, Model model) {
        AppointmentPatientNumber.require(patientNo);
        model.addAttribute("page", cardSaveService.addAndPrint(user, request));
        return "appointment/appointmentaddrecordprint";
    }
}
