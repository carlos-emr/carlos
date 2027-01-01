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
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.commn.printing.FontSettings;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory;


import org.openpdf.text.Element;
import org.openpdf.text.*;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.*;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.engine.ImageDecoding;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Generates printable PDF documents from Hospital Report Manager (HRM) reports.
 *
 * <p>Converts HRM report data into printable PDF format, according to the source format:</p>
 * <ul>
 *   <li><strong>Text reports:</strong> Structured layout with demographics, report content,
 *       and metadata box</li>
 *   <li><strong>Image attachments</strong> (GIF, JPEG, PNG, and single- or multi-page TIFF):
 *       Scaled to fit page with auto-rotation for landscape images</li>
 *   <li><strong>HTML reports</strong> ({@code .html}): Converted to PDF via
 *       {@link ConvertToEdoc#saveAsTempPDF(EFormData)}</li>
 *   <li><strong>PDF attachments:</strong> Validated and emitted with their original bytes</li>
 * </ul>
 *
 * <p>Every page of a text report names the patient and carries the clinic's confidentiality
 * statement and the page number ({@link PdfWriterFactory}). Uses OpenPDF ({@code org.openpdf.*}) for PDF generation.</p>
 *
 * @see HRMReport
 * @see HRMReportParser
 * @see HRMDocument
 * @since 2019-04-12
 */
public class HRMPDFCreator {
    /**
     * Spring collaborators required to authorize and render an HRM report to PDF.
     *
     * @param securityInfoManager         SecurityInfoManager used to authorize report access
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao used to check linked patient access
     * @param hrmDocumentDao              HRMDocumentDao used to load the HRM document row
     * @param pdfConversionServices       ConvertToEdoc.Services used when rendering HTML HRM attachments
     */
    public record Collaborators(
            SecurityInfoManager securityInfoManager,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentDao hrmDocumentDao,
            ConvertToEdoc.Services pdfConversionServices) {
    }

    private Logger logger = MiscUtils.getLogger();
    private OutputStream outputStream;
    private HRMDocument hrmDocument;
    private HRMReport hrmReport;
    private final ConvertToEdoc.Services pdfConversionServices;


    /**
     * Constructs an HRM PDF creator for a specific report.
     *
     * <p>Loads the HRM document by ID and parses its report XML. If the document
     * is unavailable, {@link #printPdf()} reports the failure to the caller.</p>
     *
     * @param outputStream  OutputStream to write the generated PDF to
     * @param hrmId         Integer the HRM document ID to render
     * @param loggedInInfo  LoggedInInfo the current user session, used for report parsing
     * @param collaborators Collaborators injected Spring DAOs, security manager, and HTML-to-PDF services
     * @throws SecurityException if the report is filed to a patient the user may not read
     *         ({@link HRMReportAccess}); nothing has been read or written
     */
    public HRMPDFCreator(OutputStream outputStream, Integer hrmId, LoggedInInfo loggedInInfo,
                         Collaborators collaborators) {
        this.pdfConversionServices = collaborators.pdfConversionServices();

        // Every printed copy of a report is made here (the viewer's Print, attachments to
        // consultations, eForms, faxes and email), so the patient decision is made here too,
        // before the report row or file is read. The callers decide first for their own response;
        // this is the one place a new caller cannot forget.
        HRMReportAccess.requireReport(collaborators.securityInfoManager(),
                collaborators.hrmDocumentToDemographicDao(), loggedInInfo, hrmId);

        HRMDocumentDao hrmDocumentDao = collaborators.hrmDocumentDao();
        //Stores the output stream and hrmId
        this.outputStream = outputStream;

        try {
            //Gets the HRMDocument by the provided Id

            List<HRMDocument> hrmDocuments = hrmDocumentDao.findById(hrmId);

            //If the list is not null and it has items in it
            if (hrmDocuments != null && hrmDocuments.size() > 0) {
                hrmDocument = hrmDocuments.get(0);

                logger.info("Parsing the HRM Document into a report for printing");
                //Gets and parses the HRMReport storing it in the class variable
                hrmReport = HRMReportParser.parseReport(loggedInInfo, hrmDocument.getReportFile());
            }
        } catch (NumberFormatException e) {
            logger.error("HRM Id is not a valid integer", e);
        }
    }

    /**
     * Writes every page of a report, or tells the caller that the report could not be printed.
     *
     * @throws HrmAttachmentNotPrintableException if the report is an attachment of a type that is
     *         never printed; the caller can offer the download instead
     * @throws PDFGenerationException if a printable report could not be printed completely
     */
    public void printPdf() throws PDFGenerationException {
        if (hrmReport == null) {
            throw new PDFGenerationException("HRM report is unavailable");
        }
        try {
            if (!hrmReport.isBinary()) {
                writePageDocument(null, null);
            } else {
                byte[] content = hrmReport.getBinaryContent();
                if (content == null || content.length == 0) {
                    throw new PDFGenerationException("HRM attachment is empty");
                }
                HrmAttachmentFormat format = HrmAttachmentFormat.of(hrmReport.getFileExtension());
                switch (format) {
                    case GIF, JPEG, PNG, TIFF -> writePageDocument(content, format);
                    case HTML -> writeHtml(content);
                    default -> writeOriginalPdf(content);
                }
            }
            outputStream.flush();
        } catch (IOException | DocumentException e) {
            throw new PDFGenerationException("Could not print the complete HRM report", e);
        }
    }

    /**
     * Historical senders can omit or vary the extension. Accept an actual PDF while preserving its
     * original bytes. Other formats remain downloadable.
     */
    private void writeOriginalPdf(byte[] content) throws IOException, PDFGenerationException {
        try (var pdf = Loader.loadPDF(content)) {
            if (pdf.getNumberOfPages() == 0) {
                throw new PDFGenerationException("HRM attachment contains no PDF pages");
            }
        } catch (IOException e) {
            if (HrmAttachmentFormat.isPrintable(hrmReport.getFileExtension(), content)) {
                throw e;
            }
            throw new HrmAttachmentNotPrintableException();
        }
        outputStream.write(content);
    }

    private void writeHtml(byte[] content) throws IOException, PDFGenerationException {
        EFormData form = new EFormData();
        form.setFormData(new String(content, StandardCharsets.UTF_8));
        Path path = ConvertToEdoc.saveAsTempPDF(form, pdfConversionServices);
        if (path == null) {
            throw new PDFGenerationException("HTML HRM report could not be converted to PDF");
        }
        try {
            Files.copy(path, outputStream);
        } finally {
            deleteTemporaryPdf(path);
        }
    }

    private void writePageDocument(byte[] content, HrmAttachmentFormat format) throws IOException, DocumentException {
        // Stage the complete report. A failure on a later TIFF page must never emit a partial attachment.
        Path staged = PathValidationUtils.createSecureTempFile("hrm-print-", ".pdf").toPath();
        try {
            try (OutputStream file = Files.newOutputStream(staged); Document pages = new Document(PageSize.LETTER)) {
                if (content == null) {
                    PatientHeading heading = new PatientHeading(pages, hrmReport);
                    // HRM 4.3 (HRM04.03): the clinic's confidentiality statement is on every page.
                    PdfWriterFactory.newInstanceWithWrappedFooter(pages, file, FontSettings.HELVETICA_10PT) // NOSONAR java:S2095 - closed with the document "pages"
                            .setPageEvent(heading);
                } else {
                    PdfWriter.getInstance(pages, file);
                    pages.setMargins(0, 0, 0, 0);
                }
                pages.open();
                if (content == null) {
                    generateHRMReport(hrmReport, pages);
                } else if (format == HrmAttachmentFormat.TIFF) {
                    addTiffPages(pages, content);
                } else {
                    validateImageDimensions(content);
                    addImagePage(pages, Image.getInstance(content));
                }
            }
            Files.copy(staged, outputStream);
        } finally {
            deleteTemporaryPdf(staged);
        }
    }

    private static final int MAX_TIFF_PAGES = 200;

    private static void validateImageDimensions(byte[] content) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > ImageDecoding.MAX_DECODED_PIXELS) {
                    throw new IOException("HRM image exceeds the supported print size");
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private void addTiffPages(Document pages, byte[] content) throws IOException {
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            var readers = ImageIO.getImageReadersByFormatName("TIFF");
            if (!readers.hasNext()) {
                throw new IOException("TIFF reader unavailable");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                int count = reader.getNumImages(true);
                if (count < 1) {
                    throw new IOException("HRM TIFF contains no pages");
                }
                if (count > MAX_TIFF_PAGES) {
                    throw new IOException("HRM TIFF exceeds the supported page count");
                }
                for (int index = 0; index < count; index++) {
                    if ((long) reader.getWidth(index) * reader.getHeight(index) > ImageDecoding.MAX_DECODED_PIXELS) {
                        throw new IOException("HRM TIFF page exceeds the supported print size");
                    }
                    java.awt.image.BufferedImage frame = reader.read(index);
                    if (frame == null) {
                        throw new IOException("HRM TIFF page could not be decoded");
                    }
                    if (index > 0) {
                        pages.newPage();
                    }
                    addImagePage(pages, Image.getInstance(frame, null));
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private void addImagePage(Document pages, Image image) {
        float width = pages.getPageSize().getWidth();
        float height = pages.getPageSize().getHeight();
        image.scaleToFit(width, height);
        if (image.getScaledWidth() >= width && image.getScaledHeight() <= width) {
            image.setRotationDegrees(90);
            image.scaleToFit(width, height);
        }
        pages.add(image);
    }

    /**
     * Removes the staged PDF, which holds the whole report. A failure to
     * delete it is logged without the file's name or the exception, and never replaces the outcome of
     * the print.
     */
    private void deleteTemporaryPdf(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            logger.warn("Could not delete the temporary PDF of an HRM report ({})", e.getClass().getSimpleName());
        }
    }

    /**
     * Generates the structured PDF layout for a text-based HRM report.
     *
     * <p>Builds a single-column table with demographic info, reception timestamp,
     * report text content, and a bordered metadata box containing message ID,
     * sending author, facility, report number, date, and result status.</p>
     *
     * @param hrmReport HRMReport the parsed report data to render
     * @throws IOException if font creation fails
     * @throws DocumentException if PDF document operations fail
     */
    private void generateHRMReport(HRMReport hrmReport, Document document) throws IOException, DocumentException {
        BaseFont baseFont = PdfFonts.createFont(BaseFont.COURIER, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        Font font = new Font(baseFont, 10, Font.NORMAL);
        Font italicFont = new Font(baseFont, 10, Font.ITALIC);
        Font boldFont = new Font(baseFont, 10, Font.BOLD);

        //Creates a cell to be used to insert a small amount of space
        PdfPCell space = new PdfPCell();
        space.setBorder(0);
        space.setFixedHeight(2f);

        //Creates a cell to be used as a separator line
        PdfPCell separator = new PdfPCell();
        separator.setBorder(PdfPCell.BOTTOM);
        separator.setFixedHeight(0.1f);

        //Creates the main page table
        PdfPTable mainPage = new PdfPTable(1);
        mainPage.setWidthPercentage(100);
        // The text is one cell. Start it here and continue it, instead of moving it to page 2.
        mainPage.setSplitLate(false);
        PdfPCell cell = new PdfPCell();
        cell.setBorder(0);

        //Creates the Demographic Info area
        cell.setPhrase(PdfFonts.phrase("Demographic Info:", boldFont));
        mainPage.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getLegalName(), font));
        mainPage.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getHCN() + " " + hrmReport.getHCNVersion() + " " + hrmReport.getGender(), font));
        mainPage.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("DOB: " + hrmReport.getDateOfBirthAsString(), font));
        mainPage.addCell(cell);

        //Adds a spacing cell
        mainPage.addCell(space);

        //Outputs the when the HRM report was received
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setPhrase(PdfFonts.phrase("This report was received from the Hospital Report Manager (HRM) at " + hrmDocument.getTimeReceived(), italicFont));
        mainPage.addCell(cell);

        //Adds a separator and spacing
        mainPage.addCell(separator);
        mainPage.addCell(space);

        if (hrmReport.getReportCount() > 1) {
            cell.setPhrase(PdfFonts.phrase("The file from the sending facility holds " + hrmReport.getReportCount()
                    + " reports. Only the first one is printed here.", boldFont));
            mainPage.addCell(cell);
            mainPage.addCell(space);
        }

        //If the report is binary, outputs a message letting the user know that there was an attachment
        if (hrmReport.isBinary()) {
            cell.setPhrase(PdfFonts.phrase("This report contains an attachment", font));
            mainPage.addCell(cell);
        }

        //Outputs the main content from the report
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.setPhrase(PdfFonts.phrase(hrmReport.getFirstReportTextContent(), font));
        mainPage.addCell(cell);
        mainPage.addCell(space);

        //Creates a box at the bottom of the report that contains the metadata
        float[] metaDataBoxWidths = {1f, 2f};
        PdfPTable metaDataBox = new PdfPTable(metaDataBoxWidths);

        cell.setPhrase(PdfFonts.phrase("Message Unique ID: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getMessageUniqueId(), font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("Sending Author: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getSendingAuthor(), font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("Sending Facility ID: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getSendingFacilityId(), font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("Sending Facility Report No.: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(hrmReport.getSendingFacilityReportNo(), font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("Date and Time of Report: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(HRMReportParser.getAppropriateDateStringFromReport(hrmReport), font));

        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase("Result Status: ", boldFont));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        metaDataBox.addCell(cell);

        cell.setPhrase(PdfFonts.phrase(describeResultStatus(hrmReport.getResultStatus()), font));
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        metaDataBox.addCell(cell);

        cell = new PdfPCell(metaDataBox);
        cell.setBorder(15);

        //Adds the table to the document
        document.add(mainPage);

        //Adds the metaDataBox in a table of its own, which moves to the next page as a whole
        PdfPTable closingBox = new PdfPTable(1);
        closingBox.setWidthPercentage(100);
        closingBox.addCell(cell);
        document.add(closingBox);
    }

    /**
     * Writes above the text of every page whose report it is, so that a page which gets separated
     * can still be matched to its patient.
     */
    private static final class PatientHeading extends PdfPageEventHelper {
        private static final float PAPER_MARGIN = 18;
        private static final float GAP = 6;
        private final PdfPTable table = new PdfPTable(1);

        /** Reserves the heading's space, so the document must not be open yet. */
        PatientHeading(Document pages, HRMReport report) throws IOException, DocumentException {
            StringJoiner patient = new StringJoiner("  ");
            addKnown(patient, "", report.getLegalName());
            addKnown(patient, "DOB: ", report.getDateOfBirthAsString());
            if (report.getHCN() != null) {
                addKnown(patient, "HCN: ", report.getHCN() + " " + Objects.toString(report.getHCNVersion(), ""));
            }
            BaseFont baseFont = PdfFonts.createFont(BaseFont.COURIER, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            PdfPCell cell = new PdfPCell(PdfFonts.phrase(patient.toString(), new Font(baseFont, 8, Font.BOLD)));
            cell.setBorder(Rectangle.NO_BORDER);
            cell.setPadding(0);
            table.setTotalWidth(pages.right() - pages.left());
            table.setLockedWidth(true);
            table.addCell(cell);
            pages.setMargins(pages.leftMargin(), pages.rightMargin(),
                    Math.max(pages.topMargin(), PAPER_MARGIN + table.getTotalHeight() + GAP), pages.bottomMargin());
        }

        private static void addKnown(StringJoiner line, String label, String value) {
            if (value != null && !value.isBlank()) {
                line.add(label + value.strip());
            }
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            table.writeSelectedRows(0, -1, document.left(),
                    document.getPageSize().getHeight() - PAPER_MARGIN, writer.getDirectContent());
        }
    }

    /** Only a report that was sent as signed may be printed as signed. */
    private static String describeResultStatus(String resultStatus) {
        HrmReportStatusBanner.Banner status = HrmReportStatusBanner.classify(resultStatus);
        return switch (status.kind()) {
            case CANCELLED -> "Cancelled";
            case AMENDED -> "Corrected or amended";
            case PRELIMINARY -> "Preliminary, subject to final revision";
            case FINAL -> status.rawCode().startsWith("S")
                    ? "Signed by the responsible author and Released by health records" : "Final";
            case UNDEFINED -> status.rawCode() + " (not defined by the HRM standard, check with the sending facility)";
            case UNKNOWN -> "Not stated by the sending facility";
        };
    }
}
