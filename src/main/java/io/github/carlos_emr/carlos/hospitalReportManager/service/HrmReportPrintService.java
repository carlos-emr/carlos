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

package io.github.carlos_emr.carlos.hospitalReportManager.service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentNotPrintableException;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.ServletContext;
import org.springframework.beans.factory.annotation.Autowired;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/** Puts hospital reports together into one PDF. */
@Service
public class HrmReportPrintService {

    private static final Logger logger = MiscUtils.getLogger();

    private final HRMDocumentToDemographicDao patientLinks;

    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private HRMDocumentDao hrmDocumentDao;
    @Autowired
    private NioFileManager nioFileManager;
    @Autowired
    private HtmlPdfRenderService htmlPdfRenderService;
    @Autowired(required = false)
    private ServletContext servletContext;

    public HrmReportPrintService(HRMDocumentToDemographicDao patientLinks) {
        this.patientLinks = patientLinks;
    }

    /**
     * Prints reports in the order they are named. The user's right to read each of them is checked again by
     * {@link HRMPDFCreator}.
     *
     * @return byte[] one PDF with every report; the print is on record by then
     * @throws HrmAttachmentNotPrintableException if a report is an attachment of a type that is never printed
     * @throws PDFGenerationException if a report could not be printed completely
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the folder is the validated DOCUMENT_DIR and the name holds only a number.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the folder is the validated DOCUMENT_DIR and the name holds only a number")
    public byte[] print(LoggedInInfo user, List<Integer> reports) throws IOException, PDFGenerationException {
        Path folder = validatedDocumentDirectory(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        List<File> parts = new ArrayList<>();
        try {
            for (Integer report : reports) {
                File part = Files.createTempFile(folder, "hrm-report-" + report + "-", ".pdf").toFile();
                parts.add(part);
                try (FileOutputStream out = new FileOutputStream(part)) {
                    new HRMPDFCreator(out, report, user, new HRMPDFCreator.Collaborators(
                            securityInfoManager, patientLinks, hrmDocumentDao,
                            new ConvertToEdoc.Services(nioFileManager, htmlPdfRenderService, servletContext))).printPdf();
                }
            }
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            ConcatPDF.concatRequired(new ArrayList<>(parts.stream().map(File::getPath).toList()), packet);
            // A report that leaves CARLOS on paper must be on record: without its row nobody gets the PDF.
            for (Integer report : new LinkedHashSet<>(reports)) {
                HrmReportAudit.record(user, "print", report, patientLinks.findByHrmDocumentId(report), null);
            }
            return packet.toByteArray();
        } finally {
            for (File part : parts) {
                if (part.exists() && !part.delete()) {
                    logger.warn("Could not delete a temporary PDF of a hospital report");
                }
            }
        }
    }

    /**
     * Resolves and validates the configured document directory before a temporary PDF is created in it.
     *
     * @param configuredDocumentDir raw {@code DOCUMENT_DIR} {@link CarlosProperties} configuration value
     * @return normalized absolute document directory
     * @throws IOException when the value is blank, invalid, or not an existing directory
     */
    static Path validatedDocumentDirectory(String configuredDocumentDir) throws IOException {
        if (configuredDocumentDir == null || configuredDocumentDir.trim().isEmpty()) {
            throw new IOException("DOCUMENT_DIR is not configured for HRM PDF generation");
        }

        Path documentDirectory;
        try {
            documentDirectory = Path.of(configuredDocumentDir).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new IOException("DOCUMENT_DIR is not a valid path for HRM PDF generation", e);
        }

        if (!Files.isDirectory(documentDirectory)) {
            throw new IOException("DOCUMENT_DIR is not an existing directory for HRM PDF generation");
        }
        return documentDirectory;
    }
}
