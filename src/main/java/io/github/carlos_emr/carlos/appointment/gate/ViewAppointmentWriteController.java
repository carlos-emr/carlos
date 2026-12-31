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

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * The forms for a new appointment and for a copy of one, and the appointment card. The forms send what the user
 * enters to addresses of their own.
 *
 * @since 2026-04-14
 */
@Controller
@RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
public class ViewAppointmentWriteController {

    /** The pages that find or add a patient post that patient to this form. */
    @GetOrPostMapping("/appointment/addappointment")
    public String showForm() {
        return "appointment/addappointment";
    }

    /** The page stores the appointment itself, then shows the card. */
    @PostMapping("/appointment/appointmentaddrecordcard")
    public String addWithCard() {
        return "appointment/appointmentaddrecordcard";
    }

    /** The page stores the appointment itself, then prints it. */
    @PostMapping("/appointment/appointmentaddrecordprint")
    public String addAndPrint() {
        return "appointment/appointmentaddrecordprint";
    }

    @GetOrPostMapping("/appointment/appointmentcopyrecord")
    public String copy() {
        return "appointment/appointmentcopyrecord";
    }
}
