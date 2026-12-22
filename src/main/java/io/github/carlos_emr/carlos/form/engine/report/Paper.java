/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfGState;
import org.openpdf.text.pdf.PdfImportedPage;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfString;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfWriter;

/**
 * The document that is being printed. A sheet is one page drawn by coordinates; a flow is as many pages as its tables need,
 * each with the same heading. Page numbers and the notes at the foot are written last, when the number of pages is known.
 */
final class Paper extends PdfPageEventHelper {
    static final int MAX_PAGES = 300;
    private static final float MARGIN = 36;
    private static final float FOOT = 14;
    private static final float DESCENT = 4;

    /** More pages than one report may have. */
    static final class TooLong extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLong() {
            super("More than " + MAX_PAGES + " pages");
        }
    }

    /** Where the page number and the notes of a page stand: the point of alignment on the baseline. */
    record FootLine(float x, float y, int align) { }

    private record Foot(PdfTemplate area, boolean numbered, FootLine line) { }

    private final ReportValues values;
    private final String title;
    private final List<String> watermarks;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final Document document = new Document();
    private final PdfWriter writer = PdfWriter.getInstance(document, bytes);
    private final Set<PdfReader> readers = new LinkedHashSet<>();
    private final List<Foot> feet = new ArrayList<>();
    private PdfPTable heading;
    private boolean numbered;
    private FootLine line;
    private int continuation;

    Paper(ReportValues values, String title, List<String> watermarks) {
        this.values = values;
        this.title = title;
        this.watermarks = watermarks;
        writer.setPageEvent(this);
    }

    /** Starts one page for drawing by coordinates. @param place of the line at the foot, null for the middle of the lower edge */
    PdfContentByte sheet(float width, float height, boolean number, FootLine place) {
        begin(width, height, null, 0, number);
        line = place;
        writer.setPageEmpty(false);
        return canvas();
    }

    /** Starts pages for tables. */
    void flow(float width, float height, PdfPTable repeated) {
        repeated.setTotalWidth(width - 2 * MARGIN);
        begin(width, height, repeated, repeated.getTotalHeight() + 8, true);
    }

    /** From here on the pages belong to the continuation, which the sheets refer to. */
    void continuation(float width, float height, PdfPTable repeated) {
        flow(width, height, repeated);
        continuation = feet.size() + 1;
    }

    private void begin(float width, float height, PdfPTable repeated, float top, boolean number) {
        document.setPageSize(new Rectangle(width, height));
        document.setMargins(MARGIN, MARGIN, MARGIN + top, MARGIN);
        if (document.isOpen()) document.newPage();
        else document.open();
        // The previous page ends inside newPage(), with its own heading and foot.
        heading = repeated;
        numbered = number;
        line = null;
    }

    void add(Element element) {
        try {
            document.add(element);
        } catch (DocumentException error) {
            // OpenPDF wraps what a page event throws.
            throw error.getCause() instanceof TooLong tooLong ? tooLong : error;
        }
    }

    PdfContentByte canvas() {
        return writer.getDirectContent();
    }

    PdfImportedPage imported(PdfReader reader, int page) {
        readers.add(reader);
        return writer.getImportedPage(reader, page);
    }

    float width() {
        return document.getPageSize().getWidth();
    }

    float height() {
        return document.getPageSize().getHeight();
    }

    @Override
    public void onStartPage(PdfWriter target, Document source) {
        if (feet.size() >= MAX_PAGES) throw new TooLong();
    }

    @Override
    public void onEndPage(PdfWriter target, Document source) {
        PdfContentByte canvas = target.getDirectContent();
        float width = width();
        float height = height();
        if (heading != null) heading.writeSelectedRows(0, -1, MARGIN, height - MARGIN, canvas);
        for (int i = 0; i < watermarks.size(); i++) {
            canvas.saveState();
            var pale = new PdfGState();
            pale.setFillOpacity(0.25f);
            canvas.setGState(pale);
            float size = Math.min(48, width / (0.62f * watermarks.get(i).length()));
            PdfFonts.showTextAligned(canvas, Element.ALIGN_CENTER, watermarks.get(i), PdfFonts.getFont(BaseFont.HELVETICA_BOLD, size, Font.NORMAL, Color.GRAY),
                    width / 2, height / 2 - i * 60, 30);
            canvas.restoreState();
        }
        var place = line == null ? new FootLine(width / 2, 7, Element.ALIGN_CENTER) : line;
        PdfTemplate foot = canvas.createTemplate(width, FOOT);
        canvas.addTemplate(foot, 0, place.y() - DESCENT);
        feet.add(new Foot(foot, numbered, place));
    }

    @Override
    public void onCloseDocument(PdfWriter target, Document source) {
        for (int i = 0; i < feet.size(); i++) {
            Foot foot = feet.get(i);
            var notes = new ArrayList<String>(watermarks);
            if (foot.numbered()) notes.add(title);
            if (foot.numbered() || continuation > 0) notes.add(values.word("page", i + 1, feet.size()));
            if (continuation > i + 1) notes.add(values.word("continued", continuation));
            Font font = PdfFonts.getFont(BaseFont.HELVETICA, 6.5f);
            PdfFonts.showTextAligned(foot.area(), foot.line().align(), String.join(" \u00b7 ", notes), font, foot.line().x(), DESCENT, 0);
        }
        // One reader after the other, so that the objects always have the same order in the file.
        readers.forEach(this::release);
    }

    private void release(PdfReader reader) {
        try {
            writer.freeReader(reader);
        } catch (java.io.IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    /** @param date day of the printed revision, null when there is none */
    byte[] finish(LocalDate date) {
        writer.getInfo().put(PdfName.TITLE, new PdfString(title, org.openpdf.text.pdf.PdfObject.TEXT_UNICODE));
        writer.getInfo().remove(PdfName.MODDATE);
        if (date == null) writer.getInfo().remove(PdfName.CREATIONDATE);
        else writer.getInfo().put(PdfName.CREATIONDATE, new PdfString(DateTimeFormatter.ofPattern("'D:'uuuuMMdd'000000Z'").format(date)));
        document.close();
        return StablePdf.of(bytes.toByteArray());
    }
}
