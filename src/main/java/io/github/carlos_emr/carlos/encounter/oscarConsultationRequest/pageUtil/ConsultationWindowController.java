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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The form of a consultation request, what follows after saving it, and the list of a patient's requests. */
@Controller
@RequiresPrivilege("_eChart")
public class ConsultationWindowController {

    private final NamedPatientAccess patients;

    public ConsultationWindowController(NamedPatientAccess patients) {
        this.patients = patients;
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewConsultationFormRequest")
    public String form(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/ConsultationFormRequest";
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest")
    public String confirmation(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/ConfirmConsultationRequest";
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests")
    public String requestsOfPatient(@RequestParam("de") int patient, HttpServletRequest request, LoggedInInfo user) {
        if (patient <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        patients.require(request, user);
        return "encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests";
    }
}
