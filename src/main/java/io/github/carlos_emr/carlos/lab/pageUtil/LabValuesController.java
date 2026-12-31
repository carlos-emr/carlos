/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Shows the lab results of one patient: the list of the reports, the values of one test over time as a table or a
 * graph, and the overviews of all tests.
 *
 * <p>The right to read labs does not open the values of a patient whose record is closed to the user. Each page is
 * checked for the patient in the parameter that it reads itself.</p>
 *
 * @since 2026-04-13
 */
@Controller
public class LabValuesController {

    /** Whether the page with the graph may list the medications of the patient and draw them: a {@code Boolean}. */
    public static final String MEDICATIONS_ALLOWED = "labGraphMedicationsAllowed";

    private static final String LAB = "_lab";

    private final SecurityInfoManager rights;

    public LabValuesController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    /** The reports of one patient or, without one, those that are filed under nobody. */
    @GetMapping("/lab/ViewDemographicLab")
    @RequiresPrivilege(LAB)
    public String showReports(@RequestParam(required = false) String demographicNo, LoggedInInfo user) {
        if (demographicNo != null && !demographicNo.isEmpty() && !"0".equals(demographicNo)) {
            Integer patient = LabPatientAccess.positiveIdentity(demographicNo);
            if (patient == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            LabPatientAccess.requirePatient(rights, user, patient);
        }
        return "lab/DemographicLab";
    }

    /** The values of one test in a table. */
    @GetMapping("/lab/CA/ON/ViewLabValues")
    @RequiresPrivilege(LAB)
    public String showValues(@RequestParam(required = false) String demo, LoggedInInfo user) {
        requireRequestedPatient(user, demo);
        return "lab/CA/ON/labValues";
    }

    /** The values of one test as a graph, with the medications of the patient for a user who may read those too. */
    @GetMapping("/lab/CA/ON/ViewLabValuesGraph")
    @RequiresPrivilege(LAB)
    public String showGraph(@RequestParam(name = "demographic_no", required = false) String demographicNo,
                            LoggedInInfo user, Model model) {
        requireRequestedPatient(user, demographicNo);
        model.addAttribute(MEDICATIONS_ALLOWED, mayReadMedications(user, demographicNo));
        return "lab/CA/ON/labValuesGraph";
    }

    /** All tests of the patient in rows, which the page fills one after another from {@link #showCumulativeRow}. */
    @GetMapping("/lab/ViewCumulativeLabValues")
    @RequiresPrivilege(LAB)
    public String showCumulative(@RequestParam(name = "demographic_no", required = false) String demographicNo,
                                 LoggedInInfo user) {
        requirePatient(user, demographicNo);
        return "lab/CumulativeLabValues";
    }

    /** One row of {@link #showCumulative}, for which the page sends a POST. */
    @GetOrPostMapping("/lab/ViewDisplayLabValue")
    @RequiresPrivilege(LAB)
    public String showCumulativeRow(@RequestParam(required = false) String demographicNo, LoggedInInfo user) {
        requirePatient(user, demographicNo);
        return "lab/DisplayLabValue";
    }

    /** All tests of the patient in a grid with a column for each date. The page checks the patient itself. */
    @GetMapping("/lab/ViewCumulativeLabValues3")
    @RequiresPrivilege(LAB)
    public String showCumulativeGrid() {
        return "lab/CumulativeLabValues3";
    }

    /** A page that also opens without a patient; what the pages send for "none" passes. */
    private void requireRequestedPatient(LoggedInInfo user, String demographicNo) {
        if (!LabPatientAccess.requireRequestedPatient(rights, user, demographicNo)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /** A page that needs a patient. It reads the text of the number itself, so no other spelling of it passes. */
    private void requirePatient(LoggedInInfo user, String demographicNo) {
        if (PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PatientRecordAccess.require(rights, user, demographicNo, LAB, SecurityInfoManager.READ);
    }

    /** Decided for the number that the graph reads out of the text: 00123 is patient 123 there and here. */
    private boolean mayReadMedications(LoggedInInfo user, String demographicNo) {
        Integer patient = LabPatientAccess.positiveIdentity(demographicNo);
        if (patient == null) {
            return false;
        }
        try {
            PatientRecordAccess.require(rights, user, patient.toString(), "_rx", SecurityInfoManager.READ);
            return true;
        } catch (SecurityException _) {
            return false;
        }
    }
}
