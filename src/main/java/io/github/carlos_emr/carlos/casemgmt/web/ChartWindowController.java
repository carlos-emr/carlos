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

package io.github.carlos_emr.carlos.casemgmt.web;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The windows of a chart that show a page without preparing it. */
@Controller
@RequiresPrivilege("_eChart")
public class ChartWindowController {

    private final NamedPatientAccess patients;

    public ChartWindowController(NamedPatientAccess patients) {
        this.patients = patients;
    }

    @GetMapping("/casemgmt/ViewCaseManagementEntry")
    public String entry(HttpServletRequest request, LoggedInInfo user) {
        if (patients.require(request, user) == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return "casemgmt/CaseManagementEntry";
    }

    /** The notes alone. The page answers a request without a patient itself. */
    @GetMapping("/casemgmt/ViewChartNotes")
    public String notes(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/ChartNotes";
    }

    @GetMapping("/casemgmt/ViewForward")
    public String openChart(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/forward";
    }

    @GetMapping("/casemgmt/ViewNoteBrowser")
    public String noteBrowser(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/noteBrowser";
    }

    @GetMapping("/casemgmt/ViewUploadimage")
    public String patientPhoto(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/uploadimage";
    }

    @GetMapping("/casemgmt/ViewGroupNoteSelectAction")
    public String closeGroupNote(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/groupNoteSelectAction";
    }

    @GetMapping("/casemgmt/ViewError")
    public String error(HttpServletRequest request, LoggedInInfo user) {
        patients.require(request, user);
        return "casemgmt/error";
    }
}
