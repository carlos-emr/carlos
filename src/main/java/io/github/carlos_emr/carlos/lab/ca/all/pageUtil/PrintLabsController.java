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


/*
 * PrintLabsController.java
 *
 * Created on November 27, 2007, 9:42 AM
 *
 */

package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.ReportPdfResponse;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Prints one laboratory report.
 */
@Controller
public class PrintLabsController {
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public PrintLabsController(SecurityInfoManager securityInfoManager, PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    /**
     * The report as a file: RTF if the laboratory sent RTF, otherwise PDF. The button "Print" of a report sends the form
     * of its page, and links open the same address. If the file cannot be made, the report is shown again and says so.
     */
    @GetOrPostMapping("/lab/CA/ALL/PrintPDF")
    @RequiresPrivilege("_lab")
    public String print(@RequestParam(required = false) String segmentID,
                        @RequestParam(required = false) String providerNo, LoggedInInfo user,
                        HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        Integer report = LabPatientAccess.positiveIdentity(segmentID);
        if (report == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        // Resolve the real owner before logging, parsing HL7, setting PDF headers or creating files.
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, user, report, "HL7");
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_HL7_LAB, segmentID,
                request.getRemoteAddr(), LabPatientAccess.auditPatient(patientLabRoutingDao, report, "HL7"));

        try {
            MessageHandler handler = Factory.getHandler(segmentID);
            // A line break or a quotation mark in the name of the patient would end the header.
            String patient = handler.getPatientName().replaceAll("[\\r\\n\"\\\\]", "").replaceAll("\\s", "_");
            if ("CELLPATHR".equals(handler.getHeaders().getFirst())) {
                sendRtf(response, patient, segmentID, providerNo);
            } else {
                ReportPdfResponse.write(response, "attachment; filename=\"" + patient + "_LabReport.pdf\"",
                        output -> writePdf(output, segmentID, providerNo));
            }
            return null;
        } catch (IOException | RuntimeException failure) {
            logger.error("The laboratory report {} cannot be printed: {}", report, LogSafe.exceptionTrace(failure));
            if (response.isCommitted()) {
                // A part of the file is on its way: only a cut connection tells the browser that the rest is missing.
                throw failure;
            }
            model.addAttribute("printError", true);
            return "lab/CA/ALL/labDisplay";
        }
    }

    /** The headers follow the finished file, so that no error page goes out as a file of the patient. */
    private static void sendRtf(HttpServletResponse response, String patient, String report, String providerNo)
            throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        new LabPDFCreator(file, report, providerNo).printRtf();

        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/rtf");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + patient + "_LabReport.rtf\"");
        response.setContentLength(file.size());
        file.writeTo(response.getOutputStream());
    }

    /** The report itself, followed by the documents that the laboratory sent with it. */
    private static void writePdf(OutputStream output, String report, String providerNo) throws IOException {
        File main = PathValidationUtils.createSecureTempFile("labReport", ".pdf");
        try {
            LabPDFCreator creator;
            try (OutputStream file = Files.newOutputStream(main.toPath())) {
                creator = new LabPDFCreator(file, report, providerNo);
                creator.printPdf();
            }
            creator.addEmbeddedDocuments(main, output);
        } finally {
            Files.deleteIfExists(main.toPath());
        }
    }
}
