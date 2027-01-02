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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * What stands around the drugs on every sheet of a prescription: the logo, the prescriber, the pharmacy, the patient, the
 * border, the signature, the page number and the disclaimer.
 *
 * <p>All distances are points, 72 to an inch, and the origin is the lower left corner of the sheet.</p>
 */
final class RxPrescriptionPageFrame extends PdfPageEventHelper {

    private static final String TELEPHONE_LABEL = "RxPreview.msgTel";
    /** Distance from the page top to the patient heading's top edge. */
    private static final float PATIENT_HEADER_TOP_OFFSET = 110f;
    /** Distance from the page top to the pharmacy on a narrow sheet. */
    private static final float NARROW_PHARMACY_TOP_OFFSET = 170f;
    /** Vertical clearance kept between the patient heading and what a long heading displaces. */
    private static final float NARROW_PHARMACY_GAP = 5f;
    /** Top margin of the drugs when neither a pharmacy nor a long patient heading reaches them. */
    private static final float DEFAULT_BODY_TOP_MARGIN = 185f;
    private static final float NARROW_PAGE = 400f;
    private static final float MIN_BODY_HEIGHT = 120f;
    private static final float SIGNATURE_HEIGHT = 40f;
    private static final float BELOW_SIGNATURE_LINE = 30f;
    private static final float BOTTOM_CLEARANCE = 8f;

    private final PrintedPrescription content;
    private final boolean showBirthDate;
    private final Locale locale;
    private final PharmacyInfo pharmacy;
    private final byte[] signature;
    private final PdfPTable reprintFooter;
    private final BaseFont plain;
    private final BaseFont bold;
    private final PdfPTable disclaimer = new PdfPTable(1);
    private Paragraph overflowDisclaimer;
    private PdfPTable flowingPharmacy;
    private int pharmacyEndPage;
    private float pharmacyBottom;

    /**
     * @param pharmacy {@code null} for a prescription that is not addressed to one
     * @param signature {@code null} leaves room to sign by hand
     * @param reprintFooter {@code null} for a first print
     */
    RxPrescriptionPageFrame(PrintedPrescription content, boolean showBirthDate, Locale locale, PharmacyInfo pharmacy,
                            byte[] signature, PdfPTable reprintFooter) throws IOException {
        this.content = content;
        this.showBirthDate = showBirthDate;
        this.locale = locale;
        this.pharmacy = pharmacy;
        this.signature = signature;
        this.reprintFooter = reprintFooter;
        this.plain = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        this.bold = PdfFonts.createFont(BaseFont.HELVETICA_BOLD, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
    }

    /** @return the disclaimer that belongs behind the prescription, because it is too long for the foot of every sheet */
    Paragraph overflowDisclaimer() {
        return overflowDisclaimer;
    }

    /** Puts a pharmacy that is too long for the top of every sheet before the drugs, once. */
    void addPharmacy(Document document, PdfWriter writer) {
        if (flowingPharmacy == null) {
            return;
        }
        document.add(flowingPharmacy);
        pharmacyEndPage = writer.getPageNumber();
        pharmacyBottom = writer.getVerticalPosition(true);
    }

    private Font font(float size) {
        return new Font(plain, size);
    }

    private String label(String key) {
        return LocaleUtils.getMessage(locale, key);
    }

    private static String text(String value) {
        return Objects.toString(value, "");
    }

    /** A wrapping block, so that its height can be reserved above the drugs on narrow paper. */
    private PdfPTable pharmacyTable(Rectangle page) {
        List<String> lines = new ArrayList<>();
        lines.add("ATTENTION:");
        lines.add(pharmacy.getName());
        lines.add(pharmacy.getAddress());
        lines.add(Stream.of(pharmacy.getCity(), pharmacy.getProvince(), pharmacy.getPostalCode()).filter(Objects::nonNull)
                .map(String::trim).filter(value -> !value.isEmpty()).collect(Collectors.joining(", ")));
        String phone = RxPharmacyService.composePharmacyPhone(pharmacy);
        if (!phone.isEmpty()) {
            lines.add(label(TELEPHONE_LABEL) + ": " + phone);
        }
        lines.add(pharmacy.getFax());
        PdfPTable table = new PdfPTable(1);
        // Narrow paper uses a 15pt left origin; keep the same margin on the right.
        table.setTotalWidth(page.getWidth() < NARROW_PAGE ? Math.min(272f, page.getWidth() - 30f) : page.getWidth() - 313f);
        for (String line : lines) {
            // What is not on file neither takes room nor prints as "null".
            if (line != null && !line.isBlank()) {
                PdfPCell cell = new PdfPCell(PdfFonts.phrase(line, font(10)));
                cell.setBorder(0);
                cell.setPadding(0);
                cell.setLeading(11f, 0);
                table.addCell(cell);
            }
        }
        return table;
    }

    /** The date and the patient, 272 points wide, so that the height is known before it is drawn. */
    private PdfPTable patientTable() {
        PrintedPrescription.Patient patient = content.patient();
        String newline = System.lineSeparator();
        PdfPTable table = new PdfPTable(1);

        PdfPCell date = new PdfPCell(PdfFonts.phrase(content.date(), new Font(bold, 10)));
        date.setBorder(0);
        date.setHorizontalAlignment(Element.ALIGN_RIGHT);
        table.addCell(date);

        // A sheet without a name is refused here, it must not be printed.
        StringBuilder heading = new StringBuilder(Objects.requireNonNull(patient.name(), "patient name"));
        if (showBirthDate && patient.birthDate() != null && !patient.birthDate().isEmpty()) {
            heading.append(newline).append(label("RxPreview.msgDOB")).append(": ").append(patient.birthDate());
        }
        heading.append(newline).append(text(patient.address())).append(newline).append(text(patient.cityPostal()))
                .append(newline).append(text(patient.phone()));
        // The preview hides the number by the same setting.
        String healthNumber = "false".equals(CarlosProperties.getInstance().getProperty("showRxHin", "")) ? ""
                : text(patient.healthNumber());
        if (!healthNumber.trim().isEmpty()) {
            heading.append(newline).append(label("io.github.carlos_emr.carlos.rx.hin")).append(" ").append(healthNumber);
        }
        if (patient.chartNo() != null && !patient.chartNo().isEmpty()) {
            heading.append(newline).append(label("io.github.carlos_emr.carlos.rx.chartNo")).append(patient.chartNo());
        }
        table.addCell(PdfFonts.phrase(heading.toString(), font(10)));
        table.setTotalWidth(272f);
        return table;
    }

    private float patientBottom() {
        return PATIENT_HEADER_TOP_OFFSET + patientTable().getTotalHeight();
    }

    /** Distance from the page top to the pharmacy on a narrow sheet. A long patient heading moves it down. */
    private float narrowPharmacyTopOffset() {
        return Math.max(NARROW_PHARMACY_TOP_OFFSET, patientBottom() + NARROW_PHARMACY_GAP);
    }

    /**
     * Top margin of the drugs. A long patient heading moves them down. On A6 and half letter the pharmacy is below the patient,
     * and the drugs start below the pharmacy.
     */
    float bodyTopMargin(Rectangle page) {
        if (pharmacy == null || page.getWidth() >= NARROW_PAGE) {
            return Math.max(DEFAULT_BODY_TOP_MARGIN, patientBottom() + NARROW_PHARMACY_GAP);
        }
        float pharmacyTop = narrowPharmacyTopOffset();
        PdfPTable table = pharmacyTable(page);
        float clearance = DEFAULT_BODY_TOP_MARGIN - NARROW_PHARMACY_TOP_OFFSET;
        float margin = pharmacyTop + table.getTotalHeight() + clearance;
        if (page.getHeight() - margin - fixedFooterHeight() < MIN_BODY_HEIGHT) {
            // On every sheet the pharmacy would leave too little room for even one QR code on A6. It goes before the drugs
            // once; the patient and the signature stay on every sheet.
            table.setWidthPercentage(100f);
            table.setSpacingAfter(clearance);
            flowingPharmacy = table;
            return pharmacyTop;
        }
        return margin;
    }

    private float signatureLineOffset() {
        // Room above and below the picture. An unsigned copy keeps its room to write.
        return signature == null ? 30f : SIGNATURE_HEIGHT + 8f;
    }

    private float belowSignatureLine() {
        return reprintFooter == null ? BELOW_SIGNATURE_LINE
                : Math.max(BELOW_SIGNATURE_LINE, 16f + reprintFooter.getTotalHeight());
    }

    private float fixedFooterHeight() {
        return signatureLineOffset() + belowSignatureLine() + BOTTOM_CLEARANCE;
    }

    /** Reserves the signature and the footer on every page, also on one that ends with a QR code. */
    float prepareFooter(Rectangle page, float topMargin) {
        String notice = CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "");
        disclaimer.setTotalWidth(page.getWidth() - 25f);
        if (!notice.isBlank()) {
            PdfPCell cell = new PdfPCell(PdfFonts.phrase(notice, font(9)));
            cell.setBorder(Rectangle.NO_BORDER);
            cell.setHorizontalAlignment(Element.ALIGN_CENTER);
            cell.setLeading(10f, 0);
            cell.setPaddingTop(4f);
            disclaimer.addCell(cell);
        }
        float fixedHeight = fixedFooterHeight();
        // Keeps room for the drugs and a legible QR code on narrow paper. A long disclaimer goes behind the prescription
        // instead of taking a part of every sheet.
        if (disclaimer.getTotalHeight() > 0
                && page.getHeight() - topMargin - fixedHeight - disclaimer.getTotalHeight() < MIN_BODY_HEIGHT) {
            disclaimer.deleteBodyRows();
            overflowDisclaimer = new Paragraph(PdfFonts.phrase(notice, font(9)));
            overflowDisclaimer.setAlignment(Element.ALIGN_CENTER);
            overflowDisclaimer.setSpacingBefore(4f);
            return fixedHeight;
        }
        return fixedHeight + disclaimer.getTotalHeight();
    }

    private PdfPTable prescriberTable() {
        PrintedPrescription.Clinic clinic = content.clinic();
        String newline = System.lineSeparator();
        StringBuilder heading = new StringBuilder(text(content.prescriber()));
        if (!text(content.practitionerNo()).isEmpty()) {
            heading.append(newline).append("College ID: ").append(content.practitionerNo());
        }
        heading.append(newline).append(newline).append(text(clinic.name()));
        if (!text(clinic.phone()).isEmpty()) {
            heading.append(newline).append(label(TELEPHONE_LABEL)).append(": ").append(clinic.phone());
        }
        // A setting of its own hides the number of the main clinic. It has nothing to do with the line that sends the fax.
        boolean showFax = clinic.satellite() || "yes".equals(CarlosProperties.getInstance().getProperty("RXFAX"));
        if (showFax && !text(clinic.fax()).isEmpty()) {
            heading.append(newline).append(label("RxPreview.msgFax")).append(": ").append(clinic.fax());
        }
        PdfPTable table = new PdfPTable(1);
        table.setTotalWidth(180f);
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(heading.toString(), font(10)));
        cell.setBorder(0);
        table.addCell(cell);
        return table;
    }

    @Override
    public void onEndPage(PdfWriter writer, Document document) {
        try {
            drawFrame(writer, document);
        } catch (IOException | RuntimeException failure) {
            // Never release a partially drawn prescription as a completed print or fax.
            throw new DocumentException(failure);
        }
    }

    private void drawFrame(PdfWriter writer, Document document) throws IOException {
        Rectangle page = document.getPageSize();
        float height = page.getHeight();
        PdfContentByte canvas = writer.getDirectContent();

        // The logo at the top left.
        PdfFonts.showTextAligned(canvas, Element.ALIGN_LEFT, "c a r l o s", font(12), 21, height - 60, 90);
        PdfFonts.showTextAligned(canvas, Element.ALIGN_LEFT, "P", font(50), 24, height - 53, 0);
        PdfFonts.showTextAligned(canvas, Element.ALIGN_LEFT, "X", font(43), 38, height - 69, 0);

        if (pharmacy != null && flowingPharmacy == null) {
            boolean narrow = page.getWidth() < NARROW_PAGE;
            pharmacyTable(page).writeSelectedRows(0, -1, narrow ? 15 : 300,
                    narrow ? height - narrowPharmacyTopOffset() : height - 16f, canvas);
        }
        prescriberTable().writeSelectedRows(0, -1, 80f, height - 13f, canvas);
        patientTable().writeSelectedRows(0, -1, 13f, height - PATIENT_HEADER_TOP_OFFSET, canvas);

        if (!hasOnlyThePharmacy(writer)) {
            drawSignature(writer, document, canvas, height);
        }
        disclaimer.writeSelectedRows(0, -1, 13f, disclaimer.getTotalHeight() + BOTTOM_CLEARANCE, canvas);
    }

    /** The first drug can move to the next sheet as a whole. The address of a pharmacy alone never gets a signature. */
    private boolean hasOnlyThePharmacy(PdfWriter writer) {
        return flowingPharmacy != null && (pharmacyEndPage == 0
                || writer.getPageNumber() == pharmacyEndPage && writer.getVerticalPosition(true) >= pharmacyBottom);
    }

    private void drawSignature(PdfWriter writer, Document document, PdfContentByte canvas, float height) throws IOException {
        // While OpenPDF divides a flowing paragraph it reports the baseline before. The reserved margin keeps the last line
        // of such a sheet clear.
        float signatureLine = (overflowDisclaimer == null ? writer.getVerticalPosition(true) : document.bottom())
                - signatureLineOffset();
        float frameBottom = signatureLine - belowSignatureLine();
        canvas.setRGBColorStrokeF(0f, 0f, 0f);
        canvas.setLineWidth(0.5f);
        canvas.rectangle(13f, frameBottom, 272f, height - 15f - frameBottom);
        canvas.moveTo(75f, signatureLine);
        canvas.lineTo(280f, signatureLine);
        canvas.stroke();

        PdfFonts.showTextAligned(canvas, Element.ALIGN_LEFT, label("RxPreview.msgSignature"), font(10), 20f, signatureLine, 0);
        if (signature != null) {
            canvas.addImage(Image.getInstance(signature), 185f, 0, 0, SIGNATURE_HEIGHT, 75f, signatureLine + 2f);
        }
        PdfFonts.showTextAligned(canvas, Element.ALIGN_LEFT, text(content.prescriber()), font(10), 90, signatureLine - 10f, 0);
        if (reprintFooter != null) {
            reprintFooter.writeSelectedRows(0, -1, 18f, signatureLine - 13f, canvas);
        }
        PdfFonts.showTextAligned(canvas, Element.ALIGN_RIGHT, String.valueOf(writer.getPageNumber()), font(10), 280,
                frameBottom + 3f, 0);
    }
}
