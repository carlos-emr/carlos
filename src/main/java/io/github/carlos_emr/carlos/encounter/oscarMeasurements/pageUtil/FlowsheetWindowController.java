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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewClinical2Action.java and
 * ViewFlowSheetPrint2Action.java.
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The flowsheets of a patient, and the pages that change what a flowsheet shows. */
@Controller
@RequiresPrivilege("_eChart")
public class FlowsheetWindowController {

    private final NamedPatientAccess patients;
    private final SecurityInfoManager security;
    private final PatientHeaderViewModelAssembler patientHeaders;

    public FlowsheetWindowController(NamedPatientAccess patients, SecurityInfoManager security,
                                     PatientHeaderViewModelAssembler patientHeaders) {
        this.patients = patients;
        this.security = security;
        this.patientHeaders = patientHeaders;
    }

    @GetMapping("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
    public String flowsheet(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "encounter/oscarMeasurements/TemplateFlowSheet";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewHealthTracker")
    public String healthTracker(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        return "encounter/oscarMeasurements/HealthTracker";
    }

    @GetOrPostMapping("/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint")
    public String print(@RequestParam(name = "demographic_no") String patient, LoggedInInfo user) {
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(patient) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(security, user, patient, "_eChart", "r");
        PatientRecordAccess.require(security, user, patient, "_flowsheet", "r");
        return "encounter/oscarMeasurements/TemplateFlowSheetPrint";
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementData")
    public String newReading(HttpServletRequest request, LoggedInInfo user) {
        requireParameters(request, "demographic_no");
        patients.require(request, user);
        return "encounter/oscarMeasurements/AddMeasurementData";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
    public String customization(HttpServletRequest request, LoggedInInfo user, Model model) {
        patients.require(request, user);
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        return "encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet")
    public String customizedMeasurement(HttpServletRequest request, LoggedInInfo user, Model model) {
        requireParameters(request, "flowsheet", "measurement");
        patients.require(request, user);
        model.addAttribute("patientHeader", patientHeaders.assemble(request));
        return "encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet";
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewNewFlowsheet")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String newFlowsheet() {
        return "encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet";
    }

    /** The page itself reads them, and cannot be drawn without them. */
    private static void requireParameters(HttpServletRequest request, String... names) {
        for (String name : names) {
            if (request.getParameter(name) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
    }
}
