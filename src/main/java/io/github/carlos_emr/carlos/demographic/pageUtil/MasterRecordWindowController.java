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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The windows that the master record of a patient opens beside itself: who has looked at the record, the enrolments, the
 * appointments and what is known about a First Nations status.
 */
@Controller
public class MasterRecordWindowController {

    private static final String DEMOGRAPHIC = "_demographic";

    private final SecurityInfoManager security;
    private final FirstNationsModuleViewModelAssembler firstNations;

    public MasterRecordWindowController(SecurityInfoManager security,
            FirstNationsModuleViewModelAssembler firstNations) {
        this.security = security;
        this.firstNations = firstNations;
    }

    @GetMapping("/demographic/ViewDemographicAudit")
    @RequiresSignIn("checks _demographic for the patient")
    public String showAudit(@RequestParam("demographic_no") String patient, LoggedInInfo user) {
        requirePatient(user, patient, SecurityInfoManager.READ);
        return "demographic/demographicAudit";
    }

    @GetMapping("/demographic/ViewEnrollmentHistory")
    @RequiresPrivilege("_demographic")
    public String showEnrolments(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE,
                PatientReadAccess.requireNamedPatient(request, security, user));
        return "demographic/EnrollmentHistory";
    }

    @GetMapping("/demographic/DemographicApptHistory")
    @RequiresPrivilege("_demographic")
    public String showAppointments() {
        return "demographic/demographicappthistory";
    }

    @GetMapping("/demographic/ViewDisplayFirstNationsModule")
    @RequiresSignIn("checks _demographic for the patient")
    public String showFirstNations(@RequestParam("demo") String patient, LoggedInInfo user) {
        requirePatient(user, patient, SecurityInfoManager.READ);
        return "demographic/displayFirstNationsModule";
    }

    @GetMapping("/demographic/ViewManageFirstNationsModule")
    @RequiresSignIn("checks _demographic for the patient")
    public String editFirstNations(@RequestParam("demo") String patient, LoggedInInfo user, Model model) {
        String canonicalPatient = requirePatient(user, patient, SecurityInfoManager.WRITE);
        model.addAttribute("firstNations", firstNations.forPatient(user, Integer.parseInt(canonicalPatient)));
        return "demographic/manageFirstNationsModule";
    }

    private String requirePatient(LoggedInInfo user, String patient, String right) {
        String canonicalPatient = PatientRecordAccess.canonicalizePositiveDemographicNo(patient);
        if (canonicalPatient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(security, user, patient, DEMOGRAPHIC, right);
        return canonicalPatient;
    }
}
