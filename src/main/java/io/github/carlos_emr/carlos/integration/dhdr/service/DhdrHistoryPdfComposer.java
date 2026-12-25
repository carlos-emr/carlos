/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventPatient;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventRow;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The DHDR printout (plan section 11.4, DHDR10). Every page carries the CARLOS and the DHDR
 * patient details, the print date and time, the disclaimer, the confidentiality statement and
 * "Page X of Y". The body lists every event, ungrouped, most recent first, drug dispenses and
 * then pharmacy services, each with all its summary and detail items, then the number of records.
 * An event DHDR marks as reversed or not completed is printed too, marked and struck out, and is
 * counted apart from the others.
 *
 * <p>Text goes through {@link PdfFonts}, so a name in any script prints with the bundled faces
 * and never depends on the host's fonts. The page numbers are stamped in a second pass, once the
 * number of pages is known.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrHistoryPdfComposer {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String KEY = "dhdr.history.";
    private static final float MARGIN = 36f;
    private static final float HEADER_HEIGHT = 150f;
    private static final float FOOTER_HEIGHT = 60f;
    /** The most the statement may take from each page, so the list keeps most of the page. */
    private static final float MAX_FOOTER_HEIGHT = 160f;
    /** Room between the statement and the list above it. */
    private static final float FOOTER_GAP = 6f;
    /** The statement's type sizes, largest first: a long statement is set smaller before it is shortened. */
    private static final float[] STATEMENT_SIZES = {7.5f, 7f, 6.5f, 6f};
    private static final String ELLIPSIS = "\u2026";
    private static final Color RULE = new Color(0x99, 0x99, 0x99);
    private static final Color LABEL_BACKGROUND = new Color(0xF0, 0xF0, 0xF0);
    /** Letter, landscape, drawn unrotated so both passes share one coordinate system. */
    private static final Rectangle LANDSCAPE_LETTER = new Rectangle(792f, 612f);

    private final Supplier<String> confidentialityStatement;

    /** The composer as Spring creates it: the clinic's statement comes from its properties. */
    public DhdrHistoryPdfComposer() {
        this(CarlosProperties::getConfidentialityStatement);
    }

    /**
     * @param confidentialityStatement Supplier&lt;String&gt; the clinic's statement, or {@code null} for none
     */
    DhdrHistoryPdfComposer(Supplier<String> confidentialityStatement) {
        this.confidentialityStatement = Objects.requireNonNull(confidentialityStatement, "confidentialityStatement");
    }

    /**
     * @param view          DhdrSearchResultViewModel the search as the page shows it, with both patients
     * @param disclaimerUrl String the disclaimer's address, or {@code null}
     * @param printedAt     String when it is printed, {@code yyyy-MM-dd HH:mm}
     * @param bundle        ResourceBundle the language of the labels
     * @return byte[] the PDF, starting with {@code %PDF-}
     */
    public byte[] compose(DhdrSearchResultViewModel view, String disclaimerUrl, String printedAt,
            ResourceBundle bundle) {
        Objects.requireNonNull(view, "view");
        String statement = Objects.toString(confidentialityStatement.get(), "").trim();
        if (statement.isEmpty()) {
            // The requirement is unconditional: a clinic with no statement of its own prints the standard one.
            statement = text(bundle, "print.confidentiality");
        }
        try {
            Header header = new Header(pageTop(view.identity(), text(bundle, "print.printedAt", printedAt),
                    disclaimer(disclaimerUrl), bundle), footer(statement));
            byte[] body = body(view, header, bundle);
            return withPageNumbers(body, bundle);
        } catch (DocumentException | IOException failure) {
            throw new IllegalStateException("the DHDR printout could not be built", failure);
        }
    }

    private byte[] body(DhdrSearchResultViewModel view, Header header, ResourceBundle bundle)
            throws DocumentException {
        Document document = new Document(LANDSCAPE_LETTER, MARGIN, MARGIN,
                MARGIN + HEADER_HEIGHT, MARGIN + header.footer.height());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(header);
        document.open();

        Font title = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 12);
        Font normal = PdfFonts.getFont(BaseFont.HELVETICA, 8);
        document.add(PdfFonts.paragraph(text(bundle, "print.title"), title));
        document.add(PdfFonts.paragraph(text(bundle, "print.period", view.periodText()), normal));
        document.add(PdfFonts.paragraph(text(bundle, "print.order"), normal));
        // The page's notices go on paper too (DHDR14.01): without them a list cut short at the
        // event limit or the deadline, or one whose patients differ, reads as a complete history.
        Font noticeFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8);
        for (DhdrNotice notice : view.notices()) {
            Paragraph line = PdfFonts.paragraph(noticeText(notice), noticeFont);
            line.setSpacingBefore(4f);
            document.add(line);
        }

        section(document, text(bundle, "print.drugs"), view.drugEvents(), false, bundle);
        section(document, text(bundle, "print.services"), view.serviceEvents(), true, bundle);

        Font countFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9);
        long records = counted(view.drugEvents()) + counted(view.serviceEvents());
        long notCompleted = view.drugEvents().size() + view.serviceEvents().size() - records;
        Paragraph count = PdfFonts.paragraph(text(bundle, "print.count", String.valueOf(records)), countFont);
        count.setSpacingBefore(8f);
        document.add(count);
        if (notCompleted > 0) {
            // Both numbers together are the events printed (DHDR13.01).
            document.add(PdfFonts.paragraph(text(bundle, "print.notCounted", String.valueOf(notCompleted)),
                    countFont));
        }
        // A partial list says so again beside its count, which may be pages after the first notice.
        for (DhdrNotice notice : view.notices()) {
            if ("PARTIAL".equals(notice.kind()) || "BLOCKED_PARTIAL".equals(notice.kind())) {
                document.add(PdfFonts.paragraph(noticeText(notice), noticeFont));
            }
        }
        document.close();
        return out.toByteArray();
    }

    /** The events that count: a reversed or uncompleted one is printed, but not as something the patient received. */
    private static long counted(List<DhdrEventRow> rows) {
        return rows.stream().filter(row -> !row.notCompleted()).count();
    }

    /** A notice's message followed by its items, such as why a list is partial. */
    private static String noticeText(DhdrNotice notice) {
        StringBuilder text = new StringBuilder(notice.text());
        for (String item : notice.items()) {
            text.append(' ').append(item);
        }
        return text.toString();
    }

    private static void section(Document document, String heading, List<DhdrEventRow> rows, boolean services,
            ResourceBundle bundle) throws DocumentException {
        Paragraph title = PdfFonts.paragraph(heading + " (" + counted(rows) + ")", PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10));
        title.setSpacingBefore(10f);
        title.setSpacingAfter(4f);
        document.add(title);
        for (DhdrEventRow row : rows) {
            document.add(eventTable(row, services, bundle));
        }
    }

    /** One event: how it is marked, if it is, and every item as label and value, four pairs to a line. */
    private static PdfPTable eventTable(DhdrEventRow row, boolean service, ResourceBundle bundle) {
        List<String[]> items = new ArrayList<>();
        items.add(pair(bundle, "col.dispensedDate", row.dispensedDate()));
        items.add(pair(bundle, "col.pickupDate", row.pickupDate()));
        if (service) {
            items.add(pair(bundle, "col.serviceType", row.serviceType()));
            items.add(pair(bundle, "col.serviceDescription", row.serviceDescription()));
            items.add(pair(bundle, "col.rxNumber", row.rxNumber()));
            items.add(pair(bundle, "col.pharmacy", row.pharmacyName()));
            items.add(pair(bundle, "col.pharmacist", row.pharmacist()));
            items.add(pair(bundle, "col.pharmacyFax", row.pharmacyFax()));
            items.add(pair(bundle, "col.genericName", row.genericName()));
            items.add(pair(bundle, "col.productName", row.productName()));
            items.add(pair(bundle, "col.prescriber", row.prescriber()));
        } else {
            items.add(pair(bundle, "col.genericName", row.genericName()));
            items.add(pair(bundle, "col.productName", row.productName()));
            items.add(pair(bundle, row.strengthIsProductDescription() ? "col.productDescription" : "col.strength",
                    row.strength()));
            items.add(pair(bundle, "col.dosageForm", row.dosageForm()));
            items.add(pair(bundle, "col.dose", row.dose()));
            items.add(pair(bundle, "col.frequency", row.frequency()));
            items.add(pair(bundle, "col.instructions", row.instructions()));
            items.add(pair(bundle, "col.route", row.route()));
            items.add(pair(bundle, "col.patientInstruction", row.patientInstruction()));
            items.add(pair(bundle, "col.daysSupply", row.daysSupply()));
            items.add(pair(bundle, "col.quantity", row.quantity()));
            items.add(pair(bundle, "col.refillsRemaining", row.refillsRemaining()));
            items.add(pair(bundle, "col.quantityRemaining", row.quantityRemaining()));
            items.add(pair(bundle, "col.prescriberFirstName", row.prescriberFirstName()));
            items.add(pair(bundle, "col.prescriberLastName", row.prescriberLastName()));
            items.add(pair(bundle, "col.prescriberPhone", row.prescriberPhone()));
            items.add(pair(bundle, "col.pharmacy", row.pharmacyName()));
            items.add(pair(bundle, "col.pharmacyFax", row.pharmacyFax()));
            items.add(new String[] {
                    text(bundle, "PIN".equals(row.drugIdentifierType()) ? "col.pin" : "col.din"),
                    row.drugIdentifier()});
            items.add(pair(bundle, "col.reasonsForUse", row.reasonsForUse()));
            items.add(pair(bundle, "col.rxNumber", joinedRx(row)));
            items.add(pair(bundle, "col.prescriberId", row.prescriberId()));
            items.add(pair(bundle, "col.regulatoryBody", row.regulatoryBody()));
            items.add(pair(bundle, "col.pharmacist", row.pharmacist()));
            items.add(pair(bundle, "col.pharmacyPhone", row.pharmacyPhone()));
        }
        if (!row.ingredients().isEmpty()) {
            items.add(pair(bundle, "col.ingredients", row.ingredients()));
        }
        if (!row.category().isEmpty()) {
            items.add(pair(bundle, "col.category", row.category()));
        }
        Font label = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 7);
        Font value = PdfFonts.getFont(BaseFont.HELVETICA, 7,
                row.notCompleted() ? Font.STRIKETHRU : Font.NORMAL, Color.BLACK);
        PdfPTable table = new PdfPTable(new float[] {1.1f, 2f, 1.1f, 2f, 1.1f, 2f, 1.1f, 2f});
        table.setWidthPercentage(100f);
        table.setSpacingAfter(6f);
        table.setKeepTogether(true);
        if (!row.status().isEmpty()) {
            PdfPCell mark = cell(row.status(), PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9), true);
            mark.setColspan(table.getNumberOfColumns());
            table.addCell(mark);
        }
        if (row.patient() != null) {
            PdfPCell patient = cell(patientText(row.patient()), PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8), true);
            patient.setColspan(table.getNumberOfColumns());
            table.addCell(patient);
        }
        for (String[] item : items) {
            table.addCell(cell(item[0], label, true));
            table.addCell(cell(item[1], value, false));
        }
        int filled = items.size() % 4;
        for (int i = filled == 0 ? 0 : filled; i > 0 && i < 4; i++) {
            table.addCell(cell("", label, true));
            table.addCell(cell("", value, false));
        }
        return table;
    }

    /** What is wrong with the event's patient, then each item DHDR sent with the event, marked where it differs. */
    private static String patientText(DhdrEventPatient patient) {
        String items = patient.items().stream().map(item -> item.label() + ": " + marked(item.value(), item.mark()))
                .collect(Collectors.joining(" | "));
        return items.isEmpty() ? patient.text() : patient.text() + " " + items;
    }

    private static String marked(String value, String mark) {
        if (mark.isEmpty()) {
            return value;
        }
        return value.isEmpty() ? mark : value + " (" + mark + ")";
    }

    private static String joinedRx(DhdrEventRow row) {
        return row.otherRxNumber().isEmpty() ? row.rxNumber() : row.rxNumber() + " / " + row.otherRxNumber();
    }

    private static PdfPCell cell(String text, Font font, boolean label) {
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(text, font));
        cell.setBorderColor(RULE);
        cell.setBorderWidth(0.25f);
        cell.setPadding(2f);
        if (label) {
            cell.setBackgroundColor(LABEL_BACKGROUND);
        }
        return cell;
    }

    private static String[] pair(ResourceBundle bundle, String key, String value) {
        return new String[] {text(bundle, key), Objects.toString(value, "")};
    }

    /** Stamps "Page X of Y" once the number of pages is known. */
    /**
     * Lays out the confidentiality statement for the foot of every page. The footer grows to
     * hold the statement, up to {@link #MAX_FOOTER_HEIGHT}; past that the type is set smaller.
     * A statement too long even then is shortened visibly, ending in an ellipsis, and a warning
     * is logged so the clinic can shorten it: it is never cut off without a mark.
     *
     * @param statement String the clinic's statement, or the standard one
     * @return Footer the text to print, its type size and the footer's height
     * @throws DocumentException when the statement cannot be laid out
     */
    static Footer footer(String statement) throws DocumentException {
        for (float size : STATEMENT_SIZES) {
            float used = statementHeight(statement, size);
            if (used >= 0) {
                return new Footer(statement, size, Math.max(FOOTER_HEIGHT, used + FOOTER_GAP + 1f));
            }
        }
        float size = STATEMENT_SIZES[STATEMENT_SIZES.length - 1];
        int fits = 0;
        int tooLong = statement.length();
        while (tooLong - fits > 1) {
            int middle = (fits + tooLong) >>> 1;
            if (statementHeight(statement.substring(0, middle).stripTrailing() + ELLIPSIS, size) >= 0) {
                fits = middle;
            } else {
                tooLong = middle;
            }
        }
        logger.warn("The clinic confidentiality statement ({} characters) is too long for the DHDR printout"
                + " footer; it is printed shortened", statement.length());
        return new Footer(statement.substring(0, fits).stripTrailing() + ELLIPSIS, size, MAX_FOOTER_HEIGHT);
    }

    /**
     * @return float the height the text takes in the footer at this size, or -1 when it does not fit
     */
    private static float statementHeight(String text, float size) throws DocumentException {
        float top = MAX_FOOTER_HEIGHT - FOOTER_GAP;
        ColumnText column = new ColumnText(null);
        column.setSimpleColumn(0f, 0f, LANDSCAPE_LETTER.getWidth() - 2 * MARGIN, top);
        column.addElement(PdfFonts.paragraph(text, PdfFonts.getFont(BaseFont.HELVETICA, size)));
        return ColumnText.hasMoreText(column.go(true)) ? -1f : top - column.getYLine();
    }

    /** The statement as it is printed on every page. */
    record Footer(String text, float fontSize, float height) {
    }

    private static byte[] withPageNumbers(byte[] body, ResourceBundle bundle) throws IOException, DocumentException {
        PdfReader reader = new PdfReader(body);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfStamper stamper = new PdfStamper(reader, out);
            int pages = reader.getNumberOfPages();
            Font font = PdfFonts.getFont(BaseFont.HELVETICA, 8);
            for (int page = 1; page <= pages; page++) {
                Rectangle size = reader.getPageSize(page);
                PdfContentByte over = stamper.getOverContent(page);
                PdfFonts.showTextAligned(over, Element.ALIGN_CENTER,
                        text(bundle, "print.page", String.valueOf(page), String.valueOf(pages)), font,
                        size.getWidth() / 2f, MARGIN / 2f, 0f);
            }
            stamper.close();
            return out.toByteArray();
        } finally {
            reader.close();
        }
    }

    private static String disclaimer(String url) {
        String address = url == null ? "" : url.trim();
        return DhdrMessages.disclaimerBeforeLink() + address + DhdrMessages.disclaimerAfterLink();
    }

    private static String text(ResourceBundle bundle, String key, String... values) {
        return DhdrText.get(bundle, KEY + key, values);
    }

    /**
     * What stands at the top of every page. The disclaimer and the print time are mandatory, and a
     * column drops without a word what does not fit it, so the text is measured first: patient
     * details too long to leave room for the rest are shortened, visibly, to the length that does.
     */
    private static List<Paragraph> pageTop(DhdrIdentityComparison identity, String printedAt, String disclaimer,
            ResourceBundle bundle) throws DocumentException {
        int longest = identity == null ? 0 : identity.items().stream()
                .mapToInt(item -> Math.max(item.emr().length(), item.dhdr().length())).max().orElse(0);
        List<Paragraph> whole = pageTop(identity, longest, printedAt, disclaimer, bundle);
        if (fitsPageTop(whole)) {
            return whole;
        }
        int fits = 0;
        int tooLong = longest;
        while (tooLong - fits > 1) {
            int middle = (fits + tooLong) >>> 1;
            if (fitsPageTop(pageTop(identity, middle, printedAt, disclaimer, bundle))) {
                fits = middle;
            } else {
                tooLong = middle;
            }
        }
        List<Paragraph> shortened = pageTop(identity, fits, printedAt, disclaimer, bundle);
        if (!fitsPageTop(shortened)) {
            // Only a disclaimer address longer than the header leaves nothing to shorten.
            throw new IllegalStateException("the DHDR printout header does not fit the page");
        }
        logger.warn("Patient details of up to {} characters are too long for the DHDR printout header;"
                + " they are printed shortened", longest);
        return shortened;
    }

    private static List<Paragraph> pageTop(DhdrIdentityComparison identity, int maxLength, String printedAt,
            String disclaimer, ResourceBundle bundle) {
        Font bold = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8);
        Font normal = PdfFonts.getFont(BaseFont.HELVETICA, 7.5f);
        Paragraph warning = PdfFonts.paragraph(disclaimer, normal);
        warning.setSpacingBefore(4f);
        return List.of(PdfFonts.paragraph(patientLine(identity, true, maxLength, bundle), bold),
                PdfFonts.paragraph(patientLine(identity, false, maxLength, bundle), bold),
                PdfFonts.paragraph(printedAt, normal), warning);
    }

    private static boolean fitsPageTop(List<Paragraph> lines) throws DocumentException {
        ColumnText column = pageTopColumn(null, LANDSCAPE_LETTER, lines);
        return !ColumnText.hasMoreText(column.go(true));
    }

    private static ColumnText pageTopColumn(PdfContentByte canvas, Rectangle page, List<Paragraph> lines) {
        ColumnText column = new ColumnText(canvas);
        column.setSimpleColumn(MARGIN, page.getHeight() - MARGIN - HEADER_HEIGHT + 6f, page.getWidth() - MARGIN,
                page.getHeight() - MARGIN);
        lines.forEach(column::addElement);
        return column;
    }

    /**
     * "CARLOS patient: Last, First; health card; gender; date of birth (age)", each item marked as
     * the page marks it (DHDR03.02): "Missing" on the side without a value, and "Does not match"
     * beside the DHDR value that is not the chart's.
     */
    private static String patientLine(
            DhdrIdentityComparison identity, boolean emr, int maxLength, ResourceBundle bundle) {
        List<String> values = new ArrayList<>();
        String age = "";
        if (identity != null) {
            for (DhdrIdentityComparison.Item item : identity.items()) {
                String value = emr ? item.emr() : item.dhdr();
                String mark = "";
                if (item.state() == DhdrIdentityComparison.State.MISSING && value.isEmpty()) {
                    mark = text(bundle, "label.identity.missing");
                } else if (item.state() == DhdrIdentityComparison.State.MISMATCH && !emr) {
                    mark = text(bundle, "label.identity.mismatch");
                }
                values.add(marked(shortened(value, maxLength), mark));
            }
            age = emr ? identity.emrAge() : identity.dhdrAge();
        }
        while (values.size() < 5) {
            values.add("");
        }
        return text(bundle, emr ? "print.emrPatient" : "print.dhdrPatient",
                values.get(1), values.get(0), values.get(2), values.get(3), values.get(4), age);
    }

    private static String shortened(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        boolean splitsCharacter = maxLength > 0 && Character.isHighSurrogate(value.charAt(maxLength - 1));
        return value.substring(0, splitsCharacter ? maxLength - 1 : maxLength).stripTrailing() + ELLIPSIS;
    }

    /** Draws the patient details, the disclaimer and the statement on every page. */
    private static final class Header extends PdfPageEventHelper {
        private final List<Paragraph> top;
        private final Footer footer;

        private Header(List<Paragraph> top, Footer footer) {
            this.top = top;
            this.footer = footer;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Rectangle page = document.getPageSize();
            goQuietly(pageTopColumn(writer.getDirectContent(), page, top));

            ColumnText bottom = new ColumnText(writer.getDirectContent());
            bottom.setSimpleColumn(MARGIN, MARGIN, page.getWidth() - MARGIN, MARGIN + footer.height() - FOOTER_GAP);
            bottom.addElement(PdfFonts.paragraph(footer.text(),
                    PdfFonts.getFont(BaseFont.HELVETICA, footer.fontSize())));
            goQuietly(bottom);
        }

        private static void goQuietly(ColumnText column) {
            try {
                column.go();
            } catch (DocumentException cannotDraw) {
                throw new IllegalStateException("the DHDR printout header could not be drawn", cannotDraw);
            }
        }
    }
}
