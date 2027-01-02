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
 * Modifications by CARLOS Contributors, 2026: rewritten from PrintReferralLabel2Action.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.ReferralLabelPdfService;
import io.github.carlos_emr.carlos.commn.service.ReferralLabelPdfService.UnknownDoctorException;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Selection;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import net.sf.jasperreports.engine.JRException;

/**
 * Prints labels with the addresses of referral doctors: of one, or of all on the list that the user has made in
 * {@link ReferralDoctorDirectoryController}.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_demographic")
public class ReferralLabelController {

    private final ReferralLabelPdfService pdfs;

    public ReferralLabelController(ReferralLabelPdfService pdfs) {
        this.pdfs = pdfs;
    }

    @GetMapping(value = "/printReferralLabelAction", params = "useCheckList!=true")
    public void print(@RequestParam("billingreferralNo") int doctor, HttpServletResponse response)
            throws IOException, JRException, SQLException {
        if (doctor <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        send(pdfs.labels(List.of(doctor)), response);
    }

    /** Empties the list after the print, but not if it was changed in another window in the meantime. */
    @GetMapping("/printReferralLabelChecklist")
    public void printList(@RequestParam long revision, HttpServletRequest request, HttpServletResponse response)
            throws IOException, JRException, SQLException {
        ReferralLabelChecklist checklist = ReferralLabelChecklist.of(request.getSession());
        Selection selection = checklist.selection();
        if (selection.revision() != revision) {
            response.setHeader(ReferralLabelChecklist.REVISION_HEADER, String.valueOf(selection.revision()));
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The label selection has changed. Reload the checklist before printing.");
            return;
        }
        if (selection.labels().isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a referral to print.");
            return;
        }
        send(pdfs.labels(selection.doctors()), response);
        checklist.clear(revision);
    }

    private static void send(byte[] pdf, HttpServletResponse response) throws IOException {
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=label_.pdf");
        response.setHeader("Cache-Control", "no-store");
        response.setDateHeader("Expires", 0);
        response.getOutputStream().write(pdf);
    }

    @ExceptionHandler
    public void unknownDoctor(UnknownDoctorException failure, HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND, "A selected referral no longer exists.");
    }
}
