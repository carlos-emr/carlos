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
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.report.ReportPdfResponse;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Prints a laboratory report in HL7 for the download. The response stays untouched until the whole printout is there,
 * so that a failure never looks like a file.
 *
 * @since 2007-11-27
 */
@Service
public class LabPrintoutComposer {

    private static final Logger logger = MiscUtils.getLogger();

    private final Hl7TextMessageDao hl7TextMessageDao;

    /**
     * @param hl7TextMessageDao Hl7TextMessageDao used to look up lab receipt timestamps
     */
    public LabPrintoutComposer(Hl7TextMessageDao hl7TextMessageDao) {
        this.hl7TextMessageDao = hl7TextMessageDao;
    }

    /**
     * Writes the report as PDF, followed by the documents that came inside it. A report that the Vancouver Island
     * Health Authority sent as RTF (CELLPATHR) stays RTF. Without a report that can be read, the answer is 404.
     *
     * @throws IOException if a part of the printout cannot be made
     */
    public void write(int report, HttpServletResponse response) throws IOException {
        String number = String.valueOf(report);
        MessageHandler message = Factory.getHandler(number);
        if (message == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        // The name of the patient comes from the laboratory; it must not end the header or the name of the file.
        String file = message.getPatientName().replaceAll("[\\r\\n\"\\\\]", "").replaceAll("\\s", "_") + "_LabReport";
        if ("CELLPATHR".equals(message.getHeaders().getFirst())) {
            var content = new ByteArrayOutputStream();
            new LabPDFCreator(content, number, null, hl7TextMessageDao).printRtf();
            response.setContentType("text/rtf");
            response.setHeader("Content-Disposition", "attachment; filename=\"" + file + ".rtf\"");
            response.setHeader("Cache-Control", "no-store");
            content.writeTo(response.getOutputStream());
        } else {
            ReportPdfResponse.write(response, "attachment; filename=\"" + file + ".pdf\"",
                    output -> composePdf(number, output));
        }
    }

    private void composePdf(String report, OutputStream output) throws IOException {
        File pages = PathValidationUtils.createSecureTempFile("labReport", ".pdf");
        try {
            LabPDFCreator printout;
            try (var file = new FileOutputStream(pages)) {
                printout = new LabPDFCreator(file, report, null, hl7TextMessageDao);
                printout.printPdf();
            }
            printout.addEmbeddedDocuments(pages, output);
        } finally {
            if (pages.exists() && !pages.delete()) {
                pages.deleteOnExit();
                logger.warn("The temporary file with printed report {} stays until the server stops", report);
            }
        }
    }
}
