/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.pdf;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisObservationTime;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Clean-room OntarioMD OLIS v4.4 laboratory report PDF composer built on OpenPDF 3.0.5
 * ({@code org.openpdf.*}) and {@link PdfFonts} for full Unicode, accented French, and CJK glyph
 * rendering.
 *
 * <p>Renders all OntarioMD OLIS report sections: status header banner, sensitive consent-override
 * notice banner when applicable, {@code 320}/{@code 920} consent warnings, patient demographics,
 * clinicians and laboratories, specimen &amp; test request blocks, observation tables with
 * distinct Abnormal and Critically Abnormal highlighting, indented microbiology
 * organism/susceptibility hierarchies, blocked-result confidentiality placeholders (never leaking
 * raw blocked values), and {@code NTE} comments. PDF documents attached to a result follow the
 * report's own pages.</p>
 *
 * @since 2026-12-20
 */
public class OlisLabPdfComposer {

    private static final DateTimeFormatter PRINT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private static final float MARGIN = 32f;
    private static final float CONTINUED_TOP_MARGIN = 54f;
    private static final Color HEADER_BG = new Color(24, 58, 92);
    private static final Color SECTION_BG = new Color(235, 241, 248);
    private static final Color BORDER_GRAY = new Color(196, 205, 213);
    private static final Color ABNORMAL_BG = new Color(255, 244, 229);
    private static final Color ABNORMAL_FG = new Color(165, 68, 0);
    private static final Color CRITICAL_BG = new Color(253, 232, 232);
    private static final Color CRITICAL_FG = new Color(155, 28, 28);
    private static final Color OVERRIDE_BG = new Color(255, 243, 205);
    private static final Color OVERRIDE_FG = new Color(102, 77, 3);
    private static final Color MUTED_FG = new Color(85, 95, 105);

    /**
     * Composes a PDF document from an initialized {@link OlisHl7DisplayHandler}.
     *
     * @param handler   OlisHl7DisplayHandler initialized OLIS display handler
     * @param printedAt Instant print timestamp (defaults to {@link Instant#now()} when {@code null})
     * @return byte[] PDF bytes starting with {@code %PDF-}
     */
    public byte[] composeFromHandler(OlisHl7DisplayHandler handler, Instant printedAt) {
        Objects.requireNonNull(handler, "handler");
        OlisNormalizedReport normalized = handler.getNormalizedReport();
        if (normalized == null) {
            throw new IllegalArgumentException("OlisHl7DisplayHandler has not been initialized");
        }
        return compose(normalized, printedAt);
    }

    /**
     * Composes a PDF document from a canonical {@link OlisNormalizedReport}.
     *
     * @param report    OlisNormalizedReport canonical OLIS report
     * @param printedAt Instant print timestamp (defaults to {@link Instant#now()} when {@code null})
     * @return byte[] PDF bytes starting with {@code %PDF-}
     */
    public byte[] compose(OlisNormalizedReport report, Instant printedAt) {
        return compose(List.of(Objects.requireNonNull(report, "report")), false, printedAt);
    }

    /**
     * Composes one PDF document from the reports of a search. Every report starts on a page of its own and is
     * followed by the documents attached to it.
     *
     * @param reports    List&lt;OlisNormalizedReport&gt; canonical OLIS reports, at least one
     * @param incomplete boolean whether the search ended before OLIS had sent everything, which the print then says
     * @param printedAt  Instant print timestamp (defaults to {@link Instant#now()} when {@code null})
     * @return byte[] PDF bytes starting with {@code %PDF-}
     */
    public byte[] compose(List<OlisNormalizedReport> reports, boolean incomplete, Instant printedAt) {
        if (reports.isEmpty()) {
            throw new IllegalArgumentException("There is no OLIS report to print");
        }
        Instant timestamp = printedAt == null ? Instant.now() : printedAt;
        Iterator<OlisNormalizedReport> remaining = reports.iterator();
        List<Object> parts = new ArrayList<>();
        byte[] pages;
        do {
            List<Object> attachedPdfs = new ArrayList<>();
            pages = composeUpToAttachment(remaining, incomplete && parts.isEmpty(), timestamp, attachedPdfs);
            parts.add(new ByteArrayInputStream(pages));
            parts.addAll(attachedPdfs);
        } while (remaining.hasNext());
        if (parts.size() == 1) {
            return pages;
        }
        ByteArrayOutputStream joined = new ByteArrayOutputStream(pages.length);
        ConcatPDF.concatRequired(parts, joined);
        return joined.toByteArray();
    }

    /**
     * Prints reports into one file until one of them has an attached document. Reports that share a file share its
     * embedded fonts, which are many times larger than the text of a report.
     */
    private static byte[] composeUpToAttachment(
            Iterator<OlisNormalizedReport> remaining, boolean incomplete, Instant timestamp,
            List<Object> attachedPdfs) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
        Document doc = new Document(PageSize.LETTER, MARGIN, MARGIN, MARGIN, MARGIN);
        try {
            ContinuedPages continuedPages = new ContinuedPages();
            PdfWriter.getInstance(doc, out).setPageEvent(continuedPages);
            doc.open();
            boolean noticeDue = incomplete;
            do {
                OlisNormalizedReport report = remaining.next();
                continuedPages.startOf(report, doc);
                if (noticeDue) {
                    addNoticeBox(doc,
                            "INCOMPLETE LIST — The search ended before OLIS had sent everything. "
                                    + "OLIS may have results that are not printed here.",
                            OVERRIDE_BG, PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9f, Font.BOLD, OVERRIDE_FG));
                    noticeDue = false;
                }
                addReport(doc, report, timestamp, attachedPdfs);
            } while (remaining.hasNext() && attachedPdfs.isEmpty());
            doc.close();
            return out.toByteArray();
        } catch (DocumentException e) {
            throw new IllegalStateException("Could not compose OLIS laboratory PDF report", e);
        } finally {
            if (doc.isOpen()) {
                doc.close();
            }
        }
    }

    private static void addReport(
            Document doc, OlisNormalizedReport report, Instant timestamp, List<Object> attachedPdfs)
            throws DocumentException {
        Font titleFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 13f, Font.BOLD, Color.WHITE);
        Font subtitleFont = PdfFonts.getFont(BaseFont.HELVETICA, 8.5f, Font.NORMAL, Color.WHITE);
        Font sectionFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10f, Font.BOLD, HEADER_BG);
        Font labelFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8.5f, Font.BOLD, Color.BLACK);
        Font bodyFont = PdfFonts.getFont(BaseFont.HELVETICA, 8.5f, Font.NORMAL, Color.BLACK);
        Font mutedFont = PdfFonts.getFont(BaseFont.HELVETICA, 8f, Font.NORMAL, MUTED_FG);
        Font abnormalFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8.5f, Font.BOLD, ABNORMAL_FG);
        Font criticalFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8.5f, Font.BOLD, CRITICAL_FG);
        Font overrideFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9f, Font.BOLD, OVERRIDE_FG);

        addHeaderBanner(doc, report, timestamp, titleFont, subtitleFont);

        if (report.overrideApplied()) {
            addNoticeBox(doc,
                    "SENSITIVE CONSENT OVERRIDE — This OLIS report includes results accessed via "
                            + "an audited temporary patient consent block override (PHIPA).",
                    OVERRIDE_BG, overrideFont);
        }

        for (ConsentWarning warning : report.consentWarnings()) {
            String msg = warning.code().isEmpty()
                    ? warning.canonicalNotice()
                    : "[OLIS " + warning.code() + "] " + warning.canonicalNotice();
            addNoticeBox(doc, msg, OVERRIDE_BG, overrideFont);
        }

        addDemographicsAndOrderBlock(doc, report, sectionFont, labelFont, bodyFont);
        addCliniciansAndLabsBlock(doc, report, sectionFont, labelFont, bodyFont);

        if (!report.patient().patientNotes().isEmpty()
                && (!report.patient().patientLevelBlocked() || report.overrideApplied())) {
            addNotesSection(doc, "Patient Notes", report.patient().patientNotes(), sectionFont, bodyFont);
        }

        for (TestRequestRecord req : report.testRequests()) {
            addTestRequestSection(doc, report, req, attachedPdfs, sectionFont, labelFont, bodyFont,
                    mutedFont, abnormalFont, criticalFont);
        }

        Paragraph footer = PdfFonts.paragraph(
                "Ontario Laboratories Information System (OLIS) — Generated by CARLOS EMR ("
                        + PRINT_TIME_FORMAT.format(timestamp) + ")",
                mutedFont);
        footer.setSpacingBefore(10f);
        footer.setAlignment(Element.ALIGN_RIGHT);
        doc.add(footer);
    }

    private static void addHeaderBanner(
            Document doc, OlisNormalizedReport report, Instant printedAt, Font titleFont, Font subtitleFont)
            throws DocumentException {
        PdfPTable banner = new PdfPTable(new float[]{3.2f, 1.8f});
        banner.setWidthPercentage(100f);
        banner.setSpacingAfter(8f);

        PdfPCell left = new PdfPCell();
        left.setBackgroundColor(HEADER_BG);
        left.setBorder(Rectangle.NO_BORDER);
        left.setPadding(8f);
        left.addElement(PdfFonts.paragraph("Ontario Laboratories Information System (OLIS) Report", titleFont));
        String disciplineLine = report.discipline().isEmpty() ? "Laboratory Results" : report.discipline();
        left.addElement(PdfFonts.paragraph(
                disciplineLine + "  |  Source: " + report.sourceTransport().name(), subtitleFont));
        banner.addCell(left);

        PdfPCell right = new PdfPCell();
        right.setBackgroundColor(HEADER_BG);
        right.setBorder(Rectangle.NO_BORDER);
        right.setPadding(8f);
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        Paragraph statusPara = PdfFonts.paragraph("Status: " + report.reportStatus().name(), titleFont);
        statusPara.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(statusPara);
        Paragraph printedPara = PdfFonts.paragraph("Printed: " + PRINT_TIME_FORMAT.format(printedAt), subtitleFont);
        printedPara.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(printedPara);
        banner.addCell(right);

        doc.add(banner);
    }

    private static void addNoticeBox(Document doc, String text, Color bg, Font font) throws DocumentException {
        PdfPTable box = new PdfPTable(1);
        box.setWidthPercentage(100f);
        box.setSpacingAfter(6f);
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(normalizeLineBreaks(text), font));
        cell.setBackgroundColor(bg);
        cell.setBorderColor(BORDER_GRAY);
        cell.setPadding(6f);
        box.addCell(cell);
        doc.add(box);
    }

    private static void addDemographicsAndOrderBlock(
            Document doc, OlisNormalizedReport report, Font sectionFont, Font labelFont, Font bodyFont)
            throws DocumentException {
        PatientSnapshot p = report.patient();
        PdfPTable table = new PdfPTable(new float[]{1.2f, 2.3f, 1.3f, 2.2f});
        table.setWidthPercentage(100f);
        table.setSpacingAfter(6f);

        PdfPCell header = new PdfPCell(PdfFonts.phrase("Patient & Report Identification", sectionFont));
        header.setColspan(4);
        header.setBackgroundColor(SECTION_BG);
        header.setBorderColor(BORDER_GRAY);
        header.setPadding(5f);
        table.addCell(header);

        addKeyValuePair(table, "Patient Name:", p.formattedFullName(), labelFont, bodyFont);
        addKeyValuePair(table, "Placer Group #:", report.placerGroupNumber(), labelFont, bodyFont);
        addKeyValuePair(table, "Health Card (HIN):", healthCard(p), labelFont, bodyFont);
        addKeyValuePair(table, "Filler Order #:", report.fillerOrderNumber(), labelFont, bodyFont);
        addKeyValuePair(table, "DOB / Sex:", p.dob() + (p.sex().isEmpty() ? "" : " (" + p.sex() + ")"),
                labelFont, bodyFont);
        addKeyValuePair(table, "Accession #:", report.accessionNumber(), labelFont, bodyFont);
        addKeyValuePair(table, "MRN:", p.mrn(), labelFont, bodyFont);
        addKeyValuePair(table, "Issued:", OlisObservationTime.storedText(report.issuedTimestamp()), labelFont, bodyFont);

        doc.add(table);
    }

    private static String healthCard(PatientSnapshot p) {
        return p.hin().isEmpty() || p.hinVersion().isEmpty() ? p.hin() : p.hin() + " " + p.hinVersion();
    }

    private static void addCliniciansAndLabsBlock(
            Document doc, OlisNormalizedReport report, Font sectionFont, Font labelFont, Font bodyFont)
            throws DocumentException {
        PdfPTable table = new PdfPTable(new float[]{1.2f, 2.3f, 1.3f, 2.2f});
        table.setWidthPercentage(100f);
        table.setSpacingAfter(8f);

        PdfPCell header = new PdfPCell(PdfFonts.phrase("Clinicians & Laboratories", sectionFont));
        header.setColspan(4);
        header.setBackgroundColor(SECTION_BG);
        header.setBorderColor(BORDER_GRAY);
        header.setPadding(5f);
        table.addCell(header);

        addKeyValuePair(table, "Ordering Provider:", formatPractitioner(report.orderingProvider()), labelFont, bodyFont);
        addKeyValuePair(table, "Reporting Lab:", formatOrg(report.reportingLab()), labelFont, bodyFont);
        addKeyValuePair(table, "Attending Provider:", formatPractitioner(report.attendingProvider()), labelFont, bodyFont);
        addKeyValuePair(table, "Performing Lab:", formatOrg(report.performingLab()), labelFont, bodyFont);
        addKeyValuePair(table, "Copied To:", formatCopiedTo(report.copiedToProviders()), labelFont, bodyFont);
        addKeyValuePair(table, "Collecting Lab:", formatOrg(report.collectingLab()), labelFont, bodyFont);

        doc.add(table);
    }

    private static void addTestRequestSection(
            Document doc,
            OlisNormalizedReport report,
            TestRequestRecord req,
            List<Object> attachedPdfs,
            Font sectionFont,
            Font labelFont,
            Font bodyFont,
            Font mutedFont,
            Font abnormalFont,
            Font criticalFont) throws DocumentException {
        String title = req.heading();
        if (!req.requestCode().isEmpty() && !title.contains(req.requestCode())) {
            title = title + " (" + req.requestCode() + ")";
        }

        PdfPTable reqHeader = new PdfPTable(new float[]{2.5f, 1.5f, 1.5f});
        reqHeader.setWidthPercentage(100f);
        reqHeader.setSpacingBefore(4f);

        PdfPCell titleCell = new PdfPCell(PdfFonts.phrase("Test Request: " + title, sectionFont));
        titleCell.setColspan(3);
        titleCell.setBackgroundColor(SECTION_BG);
        titleCell.setBorderColor(BORDER_GRAY);
        titleCell.setPadding(5f);
        reqHeader.addCell(titleCell);

        addMetaCell(reqHeader, "Collected: " + OlisObservationTime.storedText(req.specimenCollectedAt()), mutedFont);
        addMetaCell(reqHeader, "Received: " + OlisObservationTime.storedText(req.specimenReceivedAt()), mutedFont);
        String specimenDesc = req.specimenType()
                + (req.specimenSourceSite().isEmpty() ? "" : " (" + req.specimenSourceSite() + ")");
        addMetaCell(reqHeader, "Specimen: " + specimenDesc, mutedFont);
        doc.add(reqHeader);

        if (req.testRequestBlocked() && !report.overrideApplied()) {
            addNoticeBox(doc, OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER, OVERRIDE_BG, abnormalFont);
        }
        if (req.sensitivityMarked()) {
            addNoticeBox(doc, OlisNormalizedReport.CONSENT_BLOCK_MARK, OVERRIDE_BG, abnormalFont);
        }

        boolean requestNotesRedacted = (req.testRequestBlocked() || report.patient().patientLevelBlocked())
                && !report.overrideApplied();
        if (!requestNotesRedacted && !req.requestNotes().isEmpty()) {
            addNotesSection(doc, "Request Comments", req.requestNotes(), labelFont, bodyFont);
        }

        PdfPTable obsTable = new PdfPTable(new float[]{2.4f, 1.5f, 0.8f, 1.1f, 0.6f, 0.5f, 1.3f});
        obsTable.setWidthPercentage(100f);
        obsTable.setSpacingAfter(8f);
        obsTable.setHeaderRows(1);

        for (String col : new String[]{"Test / LOINC", "Result", "Units", "Ref Range", "Flag", "Sts", "Performing Lab"}) {
            PdfPCell hdr = new PdfPCell(PdfFonts.phrase(col, labelFont));
            hdr.setBackgroundColor(SECTION_BG);
            hdr.setBorderColor(BORDER_GRAY);
            hdr.setPadding(4f);
            obsTable.addCell(hdr);
        }

        boolean parentBlocked = req.testRequestBlocked() || report.patient().patientLevelBlocked();
        // Result status Z: the requisition said it, the laboratory did not measure it.
        Map<Boolean, List<ObservationRecord>> byOrigin = req.observations().stream()
                .collect(Collectors.partitioningBy(obs -> "Z".equals(obs.resultStatus())));
        for (ObservationRecord obs : byOrigin.get(false)) {
            addObservationRows(obsTable, obs, 0, parentBlocked, report.overrideApplied(), attachedPdfs,
                    bodyFont, mutedFont, abnormalFont, criticalFont);
        }
        if (!byOrigin.get(true).isEmpty()) {
            PdfPCell heading = new PdfPCell(PdfFonts.phrase("Information given with the order", labelFont));
            heading.setColspan(7);
            heading.setBackgroundColor(SECTION_BG);
            heading.setBorderColor(BORDER_GRAY);
            heading.setPadding(4f);
            obsTable.addCell(heading);
        }
        for (ObservationRecord obs : byOrigin.get(true)) {
            addObservationRows(obsTable, obs, 0, parentBlocked, report.overrideApplied(), attachedPdfs,
                    bodyFont, mutedFont, abnormalFont, criticalFont);
        }

        doc.add(obsTable);
    }

    private static void addObservationRows(
            PdfPTable table,
            ObservationRecord obs,
            int depth,
            boolean parentBlocked,
            boolean reportOverrideApplied,
            List<Object> attachedPdfs,
            Font bodyFont,
            Font mutedFont,
            Font abnormalFont,
            Font criticalFont) {
        boolean effectiveBlocked = parentBlocked || obs.blocked();
        boolean effectiveOverride = obs.sensitiveOverride() || reportOverrideApplied;
        boolean blockedWithoutOverride = effectiveBlocked && !effectiveOverride;
        boolean critical = !blockedWithoutOverride && !obs.isCancelled() && obs.isCritical();
        boolean abnormal = !blockedWithoutOverride && !obs.isCancelled() && obs.isAbnormal();

        Font rowFont = critical ? criticalFont : (abnormal ? abnormalFont : bodyFont);
        Color rowBg = critical ? CRITICAL_BG : (abnormal ? ABNORMAL_BG : Color.WHITE);

        String indent = depth > 0 ? "  ".repeat(depth) + "↳ " : "";
        String testLabel = indent + (obs.observationName().isEmpty() ? obs.observationCode() : obs.observationName());
        if (!obs.observationCode().isEmpty()) {
            testLabel += " [" + obs.observationCode() + "]";
        }

        String valueText;
        if (blockedWithoutOverride) {
            valueText = OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER;
        } else if ("ED".equalsIgnoreCase(obs.valueType())) {
            valueText = attachDocument(obs.value(), attachedPdfs);
        } else {
            valueText = normalizeLineBreaks(obs.value());
        }
        String units = blockedWithoutOverride ? "" : obs.units();
        String refRange = blockedWithoutOverride ? "" : obs.referenceRange();
        String flag = blockedWithoutOverride ? "" : obs.abnormalFlag();
        String status = obs.resultStatus();
        String perfLab = obs.performingLabName();

        addStyledCell(table, testLabel, bodyFont, rowBg);
        addStyledCell(table, valueText, rowFont, rowBg);
        addStyledCell(table, units, bodyFont, rowBg);
        addStyledCell(table, refRange, bodyFont, rowBg);
        addStyledCell(table, flag, rowFont, rowBg);
        addStyledCell(table, status, bodyFont, rowBg);
        addStyledCell(table, perfLab, mutedFont, rowBg);

        if (!blockedWithoutOverride && !obs.observationNotes().isEmpty()) {
            String noteText = indent + "Note: " + normalizeLineBreaks(String.join("\n", obs.observationNotes()));
            PdfPCell noteCell = new PdfPCell(PdfFonts.phrase(noteText, mutedFont));
            noteCell.setColspan(7);
            noteCell.setBorderColor(BORDER_GRAY);
            noteCell.setBackgroundColor(new Color(250, 251, 252));
            noteCell.setPadding(4f);
            table.addCell(noteCell);
        }

        for (ObservationRecord child : obs.childObservations()) {
            addObservationRows(table, child, depth + 1, effectiveBlocked, effectiveOverride, attachedPdfs,
                    bodyFont, mutedFont, abnormalFont, criticalFont);
        }
    }

    /**
     * Keeps the document of an {@code ED} value ({@code ^TEXT^PDF^Base64^<data>}) for the end of the
     * report, and returns the text printed in place of the value.
     */
    private static String attachDocument(String value, List<Object> attachedPdfs) {
        String[] components = value.split("\\^", 5);
        try {
            byte[] document = components.length == 5
                    ? Base64.getMimeDecoder().decode(components[4]) : new byte[0];
            if (EmbeddedLabDocumentLoader.isPdf(document)) {
                // Read here on its own: a damaged document must not stop the results from printing.
                ByteArrayOutputStream readable = new ByteArrayOutputStream(document.length);
                ConcatPDF.concatRequired(List.of(new ByteArrayInputStream(document)), readable);
                attachedPdfs.add(new ByteArrayInputStream(readable.toByteArray()));
                return "PDF document (appended to the end of this report)";
            }
        } catch (RuntimeException unreadable) {
            // The text below tells the reader; ConcatPDF has logged the kind of failure.
        }
        return "The attached document could not be printed. Check the result in OLIS or with the laboratory.";
    }

    private static void addNotesSection(
            Document doc, String heading, List<String> notes, Font headingFont, Font bodyFont)
            throws DocumentException {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        table.setSpacingAfter(6f);
        Phrase phrase = new Phrase();
        PdfFonts.addText(phrase, heading + ": ", headingFont);
        PdfFonts.addText(phrase, normalizeLineBreaks(String.join("\n", notes)), bodyFont);
        PdfPCell cell = new PdfPCell(phrase);
        cell.setBorderColor(BORDER_GRAY);
        cell.setPadding(5f);
        table.addCell(cell);
        doc.add(table);
    }

    private static void addKeyValuePair(
            PdfPTable table, String label, String value, Font labelFont, Font bodyFont) {
        PdfPCell l = new PdfPCell(PdfFonts.phrase(label, labelFont));
        l.setBorderColor(BORDER_GRAY);
        l.setPadding(4f);
        table.addCell(l);

        PdfPCell v = new PdfPCell(PdfFonts.phrase(value == null ? "" : value, bodyFont));
        v.setBorderColor(BORDER_GRAY);
        v.setPadding(4f);
        table.addCell(v);
    }

    private static void addMetaCell(PdfPTable table, String text, Font font) {
        PdfPCell c = new PdfPCell(PdfFonts.phrase(text == null ? "" : text, font));
        c.setBorderColor(BORDER_GRAY);
        c.setPadding(4f);
        table.addCell(c);
    }

    private static void addStyledCell(PdfPTable table, String text, Font font, Color bg) {
        PdfPCell c = new PdfPCell(PdfFonts.phrase(text == null ? "" : text, font));
        c.setBackgroundColor(bg);
        c.setBorderColor(BORDER_GRAY);
        c.setPadding(4f);
        table.addCell(c);
    }

    private static String formatPractitioner(PractitionerInfo p) {
        if (p == null) {
            return "";
        }
        String name = p.formattedName();
        if (!p.identifier().isEmpty()) {
            return name.isEmpty() ? p.identifier() : name + " (" + p.identifier() + ")";
        }
        return name;
    }

    private static String formatCopiedTo(List<PractitionerInfo> list) {
        if (list == null || list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (PractitionerInfo p : list) {
            String f = formatPractitioner(p);
            if (!f.isEmpty()) {
                if (!sb.isEmpty()) {
                    sb.append(", ");
                }
                sb.append(f);
            }
        }
        return sb.toString();
    }

    private static String formatOrg(OrganizationInfo org) {
        return org == null ? "" : org.displayLabel();
    }

    private static String normalizeLineBreaks(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("(?i)<br\\s*/?>", "\n");
    }

    /**
     * Says above each page after the first one of a report whose report it is. One print can hold the reports of
     * several patients, and its pages can be separated.
     */
    private static final class ContinuedPages extends PdfPageEventHelper {

        private final Font font = PdfFonts.getFont(BaseFont.HELVETICA, 8f, Font.NORMAL, Color.BLACK);
        private OlisNormalizedReport report;
        private int page;

        /** Starts a report on a page of its own. The pages that follow it leave room for the lines about it. */
        private void startOf(OlisNormalizedReport next, Document doc) {
            doc.setMargins(MARGIN, MARGIN, MARGIN, MARGIN);
            doc.newPage();
            doc.setMargins(MARGIN, MARGIN, CONTINUED_TOP_MARGIN, MARGIN);
            report = next;
            page = 1;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document doc) {
            if (page > 1) {
                PatientSnapshot p = report.patient();
                String lines = p.formattedFullName() + "  |  DOB: " + p.dob() + "  |  HIN: " + healthCard(p)
                        + "\nPlacer Group #: " + report.placerGroupNumber()
                        + "  |  Issued: " + OlisObservationTime.storedText(report.issuedTimestamp())
                        + "  |  Page " + page + " of this report";
                ColumnText above = new ColumnText(writer.getDirectContent());
                // Room for three lines: a long name takes two.
                above.setSimpleColumn(PdfFonts.phrase(lines, font), doc.left(), doc.top() + 4f, doc.right(),
                        doc.top() + 32f, 9f, Element.ALIGN_LEFT);
                try {
                    above.go();
                } catch (DocumentException e) {
                    throw new IllegalStateException("Could not name the patient on a page of an OLIS report", e);
                }
            }
            page++;
        }
    }
}
