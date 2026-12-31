/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.gate;

import java.io.IOException;
import java.nio.file.Files;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.report.service.PatientAppointmentExportService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;

/** The patient list by appointment time, as a download. */
@Controller
public class PatientAppointmentListController {

    private final PatientAppointmentExportService exports;

    public PatientAppointmentListController(PatientAppointmentExportService exports) {
        this.exports = exports;
    }

    /** Sends the file, or 400 for a selection that is not possible and 413 for one that gives too much. */
    @GetOrPostMapping("/patientlistbyappt")
    @RequiresSignIn("the service asks for _report or _admin.reporting and writes a refusal into the audit log")
    public void export(@RequestParam(name = "provider_no", required = false) String provider,
            @RequestParam(name = "date_from", required = false) String from,
            @RequestParam(name = "date_to", required = false) String to,
            LoggedInInfo user, HttpServletResponse response) throws IOException {
        try {
            exports.export(user, provider, from, to, file -> {
                response.setContentType("text/plain; charset=UTF-8");
                response.setHeader("Content-disposition", "attachment; filename=patientlist.txt");
                Files.copy(file, response.getOutputStream());
            });
        } catch (PatientAppointmentExportService.RefusedException refused) {
            response.sendError(refused.refusal().isTooLarge()
                    ? HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE : HttpServletResponse.SC_BAD_REQUEST,
                    refused.getMessage());
        }
    }
}
