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
package io.github.carlos_emr.carlos.integration.ereferral.pdf;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader.ClinicalDetails;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfCopy;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Clean-room consolidated Ontario eReferral / eConsult PDF composer built on OpenPDF and
 * CARLOS's CJK-safe {@link PdfFonts} helper.
 *
 * <p>Renders referral metadata, SDC {@code QuestionnaireResponse} extracted questions/answers,
 * clinical communications thread, clinical attachment manifest, and optionally appends valid
 * binary {@code %PDF-} clinical attachments into a single consolidated PDF document (bounded by
 * {@link #MAX_MERGED_PAGES}).</p>
 *
 * @since 2026-12-21
 */
public class EReferralPdfComposer {

    private static final Logger LOG = LogManager.getLogger(EReferralPdfComposer.class);

    /** Hard ceiling on total pages in a merged legal referral packet PDF to prevent memory exhaustion. */
    public static final int MAX_MERGED_PAGES = 200;

    private static final String ANSWER_NOT_SHOWN =
            "The answer holds a file or other content that CARLOS cannot show. Ask the sender for it.";

    /** Descriptor for an attachment included in or appended to the consolidated referral PDF. */
    public record AttachmentEntry(String title, String contentType, byte[] pdfBytes) {
        public AttachmentEntry {
            pdfBytes = pdfBytes == null ? null : pdfBytes.clone();
        }

        @Override
        public byte[] pdfBytes() {
            return pdfBytes == null ? null : pdfBytes.clone();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof AttachmentEntry other)) {
                return false;
            }
            return Objects.equals(title, other.title)
                    && Objects.equals(contentType, other.contentType)
                    && Arrays.equals(pdfBytes, other.pdfBytes);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(title, contentType);
            return 31 * result + Arrays.hashCode(pdfBytes);
        }

        @Override
        public String toString() {
            return "AttachmentEntry{title='" + title + "', contentType='" + contentType
                    + "', pdfBytesLength=" + (pdfBytes == null ? 0 : pdfBytes.length) + '}';
        }
    }

    /**
     * Composes a consolidated referral summary + SDC questionnaire + attachment PDF.
     *
     * @param request      EReferralRequest referral metadata (refuses revoked referrals)
     * @param patientLabel String optional non-empty display label for the printed chart copy
     * @param reasonText   String optional referral clinical reason text
     * @param sdcAnswers   List&lt;SdcQuestionnaireService.ExtractedAnswer&gt; extracted SDC Q&amp;A rows
     * @param attachments  List&lt;AttachmentEntry&gt; optional linked attachments (valid PDFs appended)
     * @return byte[] valid {@code %PDF-} binary bytes
     */
    public byte[] compose(
            EReferralRequest request,
            String patientLabel,
            String reasonText,
            List<SdcQuestionnaireService.ExtractedAnswer> sdcAnswers,
            List<AttachmentEntry> attachments) {
        ClinicalDetails details = new ClinicalDetails(
                reasonText == null || reasonText.isBlank() ? List.of() : List.of(reasonText.trim()),
                null, null, List.of(), List.of());
        return compose(request, patientLabel, details, sdcAnswers, List.of(), attachments);
    }

    /**
     * Composes a consolidated referral summary + SDC questionnaire + clinical communications thread
     * + attachment PDF.
     *
     * @param request        EReferralRequest referral metadata (refuses revoked referrals)
     * @param patientLabel   String optional non-empty display label for the printed chart copy
     * @param details        ClinicalDetails the reason, requested service, priority, notes and
     *                       appointments of the referral
     * @param sdcAnswers     List&lt;SdcQuestionnaireService.ExtractedAnswer&gt; extracted SDC Q&amp;A rows
     * @param communications List&lt;EReferralCommunication&gt; optional clinical communications thread
     * @param attachments    List&lt;AttachmentEntry&gt; optional linked attachments (valid PDFs appended)
     * @return byte[] valid {@code %PDF-} binary bytes
     */
    public byte[] compose(
            EReferralRequest request,
            String patientLabel,
            ClinicalDetails details,
            List<SdcQuestionnaireService.ExtractedAnswer> sdcAnswers,
            List<EReferralCommunication> communications,
            List<AttachmentEntry> attachments) {
        Objects.requireNonNull(request, "request");
        if (request.isRevoked()) {
            throw new IllegalStateException("Cannot compose clinical PDF for a revoked referral");
        }
        byte[] summaryPdf = renderSummaryPage(
                request, patientLabel, details, sdcAnswers, communications, attachments);
        List<AttachmentEntry> pdfAttachments = attachments == null ? List.of()
                : attachments.stream()
                        .filter(a -> a != null && isPdfBytes(a.pdfBytes()))
                        .toList();
        if (pdfAttachments.isEmpty()) {
            return summaryPdf;
        }
        return mergePdfStreams(summaryPdf, pdfAttachments);
    }

    private byte[] renderSummaryPage(
            EReferralRequest request,
            String patientLabel,
            ClinicalDetails details,
            List<SdcQuestionnaireService.ExtractedAnswer> sdcAnswers,
            List<EReferralCommunication> communications,
            List<AttachmentEntry> attachments) {
        Font titleFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 14f, Font.BOLD, Color.BLACK);
        Font headingFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 11f, Font.BOLD, Color.DARK_GRAY);
        Font labelFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9.5f, Font.BOLD, Color.BLACK);
        Font bodyFont = PdfFonts.getFont(BaseFont.HELVETICA, 9.5f, Font.NORMAL, Color.BLACK);

        ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
        try (Document doc = new Document(PageSize.LETTER, 36f, 36f, 40f, 36f);
                PdfWriter ignoredWriter = PdfWriter.getInstance(doc, out)) {
            doc.open();

            doc.add(paragraph("CARLOS EMR — Ontario eReferral / eConsult Summary", titleFont, 8f));

            PdfPTable meta = new PdfPTable(2);
            meta.setWidthPercentage(100f);
            meta.setWidths(new float[] {30f, 70f});
            addRow(meta, "FHIR ServiceRequest ID", safe(request.getFhirServiceRequestId()), labelFont, bodyFont);
            addRow(meta, "Workflow", safe(request.getWorkflowKind()), labelFont, bodyFont);
            addRow(meta, "Status / Task Status",
                    safe(request.getStatus()) + " / " + safe(request.getTaskStatus()), labelFont, bodyFont);
            if (request.getPendingCorrectionAt() != null) {
                addRow(meta, "Waiting Change",
                        "A change from the partner waits for a decision. It is not in this packet.", labelFont, bodyFont);
            }
            if (patientLabel != null && !patientLabel.isBlank()) {
                addRow(meta, "Patient", patientLabel.trim(), labelFont, bodyFont);
            }
            if (request.getPlacerIdentifier() != null && !request.getPlacerIdentifier().isBlank()) {
                addRow(meta, "Placer Identifier", request.getPlacerIdentifier(), labelFont, bodyFont);
            }
            if (request.getCentralIntakeRoutingId() != null && !request.getCentralIntakeRoutingId().isBlank()) {
                addRow(meta, "Central Intake Routing", request.getCentralIntakeRoutingId(), labelFont, bodyFont);
            }
            if (details.service() != null) {
                addRow(meta, "Requested Service", details.service(), labelFont, bodyFont);
            }
            if (details.priority() != null) {
                addRow(meta, "Priority", details.priority(), labelFont, bodyFont);
            }
            doc.add(meta);

            doc.add(paragraph("Clinical Reason", headingFont, 6f));
            // An update replaces the stored message, so the packet says when the newest one gives no reason.
            // The reason can stand among the answers of a form instead.
            String noReason = sdcAnswers == null || sdcAnswers.isEmpty()
                    ? "The newest message gives no reason for referral."
                    : "The newest message gives no separate reason for referral. "
                            + "A form came with this referral and may give it: see its answers below.";
            for (String reason : details.reasons().isEmpty() ? List.of(noReason) : details.reasons()) {
                doc.add(paragraph(reason, bodyFont, 6f));
            }

            if (!details.notes().isEmpty()) {
                doc.add(paragraph("Notes", headingFont, 6f));
                for (String note : details.notes()) {
                    doc.add(paragraph(note, bodyFont, 6f));
                }
            }

            if (!details.appointments().isEmpty()) {
                doc.add(paragraph("Appointments (" + details.appointments().size() + ")", headingFont, 6f));
                PdfPTable table = new PdfPTable(2);
                table.setWidthPercentage(100f);
                table.setWidths(new float[] {40f, 60f});
                for (EReferralAppointments.Entry appointment : details.appointments()) {
                    String time = appointment.when() == null ? "Time not given" : appointment.when();
                    addRow(table, time + "\n" + appointment.status(), describe(appointment), labelFont, bodyFont);
                }
                doc.add(table);
            }

            if (sdcAnswers != null && !sdcAnswers.isEmpty()) {
                doc.add(paragraph("Ontario eForms (SDC) Questionnaire Responses", headingFont, 6f));
                PdfPTable qa = new PdfPTable(2);
                qa.setWidthPercentage(100f);
                qa.setWidths(new float[] {40f, 60f});
                for (SdcQuestionnaireService.ExtractedAnswer row : sdcAnswers) {
                    String answers = String.join("; ", row.answers());
                    if (row.incomplete()) {
                        answers += (answers.isEmpty() ? "" : "\n") + ANSWER_NOT_SHOWN;
                    }
                    addRow(qa, safe(row.questionText()), answers, labelFont, bodyFont);
                }
                doc.add(qa);
            }

            if (communications != null && !communications.isEmpty()) {
                List<EReferralCommunication> visibleComms = communications.stream()
                        .filter(c -> c != null && !c.isPayloadRedacted()
                                && c.getMessageText() != null && !c.getMessageText().isBlank())
                        .toList();
                if (!visibleComms.isEmpty()) {
                    doc.add(paragraph("Clinical Communications (" + visibleComms.size() + ")", headingFont, 6f));
                    PdfPTable commTable = new PdfPTable(2);
                    commTable.setWidthPercentage(100f);
                    commTable.setWidths(new float[] {30f, 70f});
                    for (EReferralCommunication comm : visibleComms) {
                        String header = safe(comm.getDirection()) + " (" + safe(comm.getSenderRole()) + ")"
                                + (comm.getSentAt() != null ? "\n" + comm.getSentAt() : "");
                        addRow(commTable, header, comm.getMessageText().trim(), labelFont, bodyFont);
                    }
                    doc.add(commTable);
                }
            }

            if (attachments != null && !attachments.isEmpty()) {
                doc.add(paragraph("Clinical Attachments (" + attachments.size() + ")", headingFont, 6f));
                for (AttachmentEntry att : attachments) {
                    if (att != null) {
                        String line = "• " + safe(att.title()) + " (" + safe(att.contentType()) + ")";
                        doc.add(paragraph(line, bodyFont, 2f));
                    }
                }
            }
            doc.close();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Failed to compose eReferral summary PDF", ex);
        }
        return out.toByteArray();
    }

    private static String describe(EReferralAppointments.Entry appointment) {
        List<String> lines = new ArrayList<>();
        if (appointment.description() != null) {
            lines.add(appointment.description());
        }
        if (appointment.place() != null) {
            lines.add("Place: " + appointment.place());
        }
        if (appointment.instructions() != null) {
            lines.add("Instructions for the patient: " + appointment.instructions());
        }
        if (appointment.comment() != null) {
            lines.add("Comment: " + appointment.comment());
        }
        return String.join("\n", lines);
    }

    private byte[] mergePdfStreams(byte[] summaryPdf, List<AttachmentEntry> pdfAttachments) {
        ByteArrayOutputStream mergedOut = new ByteArrayOutputStream(summaryPdf.length + 16_384);
        try (Document mergedDoc = new Document();
                PdfCopy copy = new PdfCopy(mergedDoc, mergedOut)) {
            mergedDoc.open();
            int appendedPages = appendReaderPages(copy, summaryPdf, 0);
            for (AttachmentEntry att : pdfAttachments) {
                if (appendedPages >= MAX_MERGED_PAGES) {
                    LOG.warn("eReferral PDF packet reached page cap ({}); remaining attachment pages omitted",
                            MAX_MERGED_PAGES);
                    break;
                }
                try {
                    appendedPages = appendReaderPages(copy, att.pdfBytes(), appendedPages);
                } catch (IOException | RuntimeException corruptEx) {
                    LOG.warn("Skipping unreadable eReferral PDF attachment ({})",
                            corruptEx.getClass().getSimpleName());
                }
            }
            mergedDoc.close();
        } catch (DocumentException | IOException ex) {
            throw new IllegalStateException("Failed to merge eReferral PDF attachments", ex);
        }
        return mergedOut.toByteArray();
    }

    private static int appendReaderPages(PdfCopy copy, byte[] pdfBytes, int currentPages)
            throws IOException, DocumentException {
        int totalPages = currentPages;
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            int pages = reader.getNumberOfPages();
            for (int page = 1; page <= pages && totalPages < MAX_MERGED_PAGES; page++) {
                copy.addPage(copy.getImportedPage(reader, page));
                totalPages++;
            }
        }
        return totalPages;
    }

    private static Paragraph paragraph(String text, Font font, float spacingAfter) {
        Phrase phrase = new Phrase();
        PdfFonts.addText(phrase, text, font);
        Paragraph p = new Paragraph(phrase);
        p.setSpacingBefore(4f);
        p.setSpacingAfter(spacingAfter);
        return p;
    }

    private static void addRow(PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        Phrase lp = new Phrase();
        PdfFonts.addText(lp, label, labelFont);
        PdfPCell c1 = new PdfPCell(lp);
        c1.setPadding(4f);
        c1.setBackgroundColor(new Color(245, 247, 250));
        table.addCell(c1);

        Phrase vp = new Phrase();
        PdfFonts.addText(vp, value, valueFont);
        PdfPCell c2 = new PdfPCell(vp);
        c2.setPadding(4f);
        table.addCell(c2);
    }

    private static boolean isPdfBytes(byte[] bytes) {
        return bytes != null && bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
