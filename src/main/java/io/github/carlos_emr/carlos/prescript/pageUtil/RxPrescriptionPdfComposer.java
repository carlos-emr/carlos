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

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;

/** Draws a prescription as a PDF: the drugs and the notes inside a {@link RxPrescriptionPageFrame}, and the QR code. */
@Component
public class RxPrescriptionPdfComposer {

    private final RxPharmacyService pharmacies;

    public RxPrescriptionPdfComposer(RxPharmacyService pharmacies) {
        this.pharmacies = pharmacies;
    }

    /** @param pharmacy the number of the pharmacy that the prescription is addressed to; nothing for none */
    record Layout(String title, String paper, boolean showBirthDate, String pharmacy, Locale locale) {

        private Rectangle size() {
            return switch (paper) {
                case "PageSize.HALFLETTER" -> PageSize.HALFLETTER;
                case "PageSize.A6" -> PageSize.A6;
                case "PageSize.A4" -> PageSize.A4;
                case null, default -> PageSize.LETTER;
            };
        }
    }

    /**
     * @param signature {@code null} leaves room to sign by hand
     * @param prescription what the QR code is made of
     * @param user the one who prints; decides about the QR code and is named below a reprint
     */
    ByteArrayOutputStream compose(PrintedPrescription content, Layout layout, byte[] signature, Prescription prescription,
                                  LoggedInInfo user) throws IOException {
        boolean withQrCode = PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider(user.getLoggedInProviderNo());
        Rectangle paper = layout.size();
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        Document document = new Document();
        PdfWriter writer = PdfWriter.getInstance(document, pdf);
        document.setPageSize(paper);

        BaseFont font = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        PdfPTable reprintFooter = content.reprint() == null ? null : reprintFooter(content.reprint(), user, layout.locale(), font);
        RxPrescriptionPageFrame frame = new RxPrescriptionPageFrame(content, layout.showBirthDate(), layout.locale(),
                pharmacy(layout.pharmacy()), signature, reprintFooter);
        // The drugs are 270 points wide, also on wide paper.
        float topMargin = frame.bodyTopMargin(paper);
        document.setMargins(15, paper.getWidth() - 285f + 5f, topMargin, frame.prepareFooter(paper, topMargin));
        writer.setPageEvent(frame);
        document.addTitle(Objects.toString(layout.title(), "Unknown"));
        document.addSubject("");
        document.addKeywords("pdf");
        document.addCreator("CARLOS EMR");
        document.addAuthor("");
        document.addHeader("Expires", "0");

        document.open();
        document.newPage();
        writer.getDirectContent().setRGBColorStroke(0, 0, 255);
        frame.addPharmacy(document, writer);
        addDrugs(document, new Font(font, 10), content);
        // A short last part of the QR code must never overtake a larger part that was moved to the next sheet.
        writer.setStrictImageSequence(true);
        if (withQrCode) {
            addQrCode(document, prescription);
        }
        if (frame.overflowDisclaimer() != null) {
            // The last sheet of the prescription is finished with its signature first. The disclaimer never makes a signed
            // sheet without a drug.
            document.setMargins(15f, 15f, 20f, 20f);
            document.newPage();
            writer.setPageEvent(null);
            document.add(frame.overflowDisclaimer());
        }
        document.close();
        return pdf;
    }

    private PharmacyInfo pharmacy(String number) {
        return number == null || number.isEmpty() ? null : pharmacies.getPharmacy(number);
    }

    /** Names the one who prints now, which can be somebody else than the prescriber. */
    private static PdfPTable reprintFooter(PrintedPrescription.Reprint reprint, LoggedInInfo user, Locale locale, BaseFont font) {
        String name = RxReprintWorkspace.reprintedBy(user);
        if (name.isEmpty() || reprint.originalDate() == null || reprint.count() == null) {
            throw new DocumentException("Incomplete prescription reprint details");
        }
        String date = reprint.originalDate().isEmpty() ? LocaleUtils.getMessage(locale, "WriteScript.msgUnknown")
                : reprint.originalDate();
        String text = LocaleUtils.getMessage(locale, "RxPreview.msgReprintBy") + " " + name + "; "
                + LocaleUtils.getMessage(locale, "RxPreview.msgOrigPrinted") + ": " + date + "; "
                + LocaleUtils.getMessage(locale, "RxPreview.msgTimesPrinted") + ": " + reprint.count();
        // Wraps inside the border and leaves the page number clear, also on A6.
        PdfPTable footer = new PdfPTable(1);
        footer.setTotalWidth(236f);
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(text, new Font(font, 6)));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0);
        cell.setLeading(7f, 0);
        footer.addCell(cell);
        return footer;
    }

    /**
     * Divides the drugs at empty lines.
     *
     * <p>A text from a browser has two characters at each end of a line, and an empty line of it arrives here as a lone
     * carriage return. A line with one other character, such as the dose "1", is a line of its drug.</p>
     */
    static List<String> drugs(String text, String newline) {
        List<String> drugs = new ArrayList<>();
        if (text == null) {
            return drugs;
        }
        StringBuilder drug = new StringBuilder();
        for (String line : text.split(newline)) {
            if (line.isEmpty() || line.equals("\r")) {
                drugs.add(drug.toString());
                drug.setLength(0);
            } else {
                drug.append(line).append(newline);
            }
        }
        // split() drops empty texts at the end, so nothing follows the last drug.
        if (!drug.isEmpty()) {
            drugs.add(drug.toString());
        }
        return drugs;
    }

    private static void addDrugs(Document document, Font font, PrintedPrescription content) {
        // No room before the first one: it would move the cursor even when the whole drug moves to the next sheet.
        boolean first = true;
        for (String drug : drugs(content.medications(), System.lineSeparator())) {
            addWhole(document, drug, font, first ? 0f : 1f);
            first = false;
        }
        if (content.notes() != null && !content.notes().isEmpty()) {
            addWhole(document, content.notes(), font, first ? 0f : 10f);
        }
    }

    private static void addWhole(Document document, String text, Font font, float spaceBefore) {
        Paragraph paragraph = new Paragraph(PdfFonts.phrase(text, font));
        paragraph.setKeepTogether(true);
        if (spaceBefore > 0) {
            paragraph.setSpacingBefore(spaceBefore);
        }
        document.add(paragraph);
    }

    private static void addQrCode(Document document, Prescription prescription) throws IOException {
        byte[] picture = PrescriptionQrCodeUIBean.getReviewedQrCodeImage(prescription);
        if (picture == null) {
            throw new DocumentException("Could not generate the prescription QR code");
        }
        // The picture has opaque squares, one below the other, with transparent gaps. Each square is added alone, so that the
        // end of a sheet never shrinks or divides the whole stack.
        BufferedImage strip = ImageIO.read(new ByteArrayInputStream(picture));
        int top = 0;
        while (top < strip.getHeight()) {
            int bottom = top;
            while (bottom < strip.getHeight() && isOpaque(strip, bottom)) {
                bottom++;
            }
            int size = bottom - top;
            Image square = Image.getInstance(strip.getSubimage(0, top, size, size), null);
            // Even on a fresh page OpenPDF adds half a line of leading above the image.
            square.scaleToFit(Math.min(size, document.right() - document.left()), document.top() - document.bottom() - 8f);
            document.add(square);
            top = bottom;
            while (top < strip.getHeight() && !isOpaque(strip, top)) {
                top++;
            }
        }
    }

    private static boolean isOpaque(BufferedImage picture, int line) {
        return picture.getRGB(0, line) >>> 24 != 0;
    }
}
