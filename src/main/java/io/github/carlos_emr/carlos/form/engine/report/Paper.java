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
import io.github.carlos_emr.carlos.form.engine.report.FootLines.Area;
import io.github.carlos_emr.carlos.form.engine.report.FootLines.Block;
import io.github.carlos_emr.carlos.form.engine.report.FootLines.Point;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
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
 * each with the same heading. Every page has the confidentiality statement of the site and its number at the foot, where
 * nothing else is printed. The numbers are written last, when the number of pages is known.
 */
final class Paper extends PdfPageEventHelper implements AutoCloseable {
    static final int MAX_PAGES = 300;
    private static final float MARGIN = 36;
    /** The document begins 28 points below the upper edge, and many printers leave the first 10 white. */
    private static final float HEAD_TOP = 9;
    private static final float HEAD_ROOM = 16;
    private static final float HEAD = 8;
    private static final float SMALLEST_HEAD = 5;
    private static final Area MIDDLE = new Area(0, MARGIN, Float.MAX_VALUE, Float.MAX_VALUE);

    /** More pages than one report may have. */
    static final class TooLong extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLong() {
            super("More than " + MAX_PAGES + " pages");
        }
    }

    /** What is known of a page when it ends. Its lines are written when the number of pages is known. */
    private record Foot(String name, PdfTemplate page, boolean titled, PageInk ink, List<Area> taken, Point wanted) { }

    private final ReportValues values;
    private final String title;
    private final List<String> watermarks;
    private final String statement;
    private final String printed;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final Document document = new Document();
    private final PdfWriter writer = PdfWriter.getInstance(document, bytes);
    private final Set<PdfReader> readers = new LinkedHashSet<>();
    private final List<Foot> feet = new ArrayList<>();
    private final List<Area> taken = new ArrayList<>();
    private final List<String> crowded = new ArrayList<>();
    /** Of the page that is being drawn. The document already has the size of the next one when a page ends. */
    private Rectangle size = document.getPageSize();
    private PdfPTable heading;
    private boolean titled;
    private String name;
    private PageInk ink;
    private Point wanted;
    private int continuation;

    /**
     * @param statement confidentiality statement of the site, empty without one
     * @param today day of printing
     */
    Paper(ReportValues values, String title, List<String> watermarks, String statement, LocalDate today) {
        this.values = values;
        this.title = title;
        this.watermarks = watermarks;
        this.statement = statement;
        printed = values.word("printed", today.toString());
        writer.setPageEvent(this);
    }

    /**
     * Starts one page for drawing by coordinates.
     *
     * @param art what its background prints at the lower edge
     * @param place of the line with the number, null for the first free one
     */
    PdfContentByte sheet(String id, float width, float height, boolean title, PageInk art, Point place) {
        begin(width, height, null, 0, title);
        name = id;
        ink = art;
        wanted = place;
        writer.setPageEmpty(false);
        return canvas();
    }

    /** Writes into the upper margin of a page of a document, which {@code HtmlPdfRenderService} keeps free. */
    void head(String line) {
        ReportFont font = ReportFont.plain(HEAD);
        float points = HEAD;
        List<String> lines = font.wrap(line, (width() - 2 * MARGIN) / points);
        while (lines.size() * points > HEAD_ROOM && points > SMALLEST_HEAD) lines = font.wrap(line, (width() - 2 * MARGIN) / (points -= 0.5f));
        for (int i = 0; i < lines.size() && (i + 1) * points <= HEAD_ROOM; i++) {
            boolean cut = i + 1 < lines.size() && (i + 2) * points > HEAD_ROOM;
            PdfFonts.showTextAligned(canvas(), Element.ALIGN_LEFT, cut ? lines.get(i) + " \u2026" : lines.get(i), font.at(points), MARGIN, height() - HEAD_TOP - (i + 1) * points, 0);
        }
    }

    /** Something was drawn on the current page. */
    void taken(Area area) {
        if (area.bottom() < PageInk.STRIP) taken.add(area);
    }

    /** Sheets that have no room for the statement or the number. */
    List<String> crowded() {
        return crowded;
    }

    /** Starts pages for tables. */
    void flow(float width, float height, PdfPTable repeated) {
        repeated.setTotalWidth(width - 2 * MARGIN);
        begin(width, height, repeated, repeated.getTotalHeight() + 8, true);
        taken.add(MIDDLE);
    }

    /** From here on the pages belong to the continuation, which the sheets refer to. */
    void continuation(float width, float height, PdfPTable repeated) {
        flow(width, height, repeated);
        continuation = feet.size() + 1;
    }

    private void begin(float width, float height, PdfPTable repeated, float top, boolean title) {
        document.setPageSize(new Rectangle(width, height)); // that of the next page; the present one ends inside newPage()
        document.setMargins(MARGIN, MARGIN, MARGIN + top, MARGIN);
        if (document.isOpen()) document.newPage();
        else document.open();
        // The previous page has its own size, heading and foot.
        size = new Rectangle(width, height);
        heading = repeated;
        titled = title;
        name = "";
        ink = PageInk.none();
        wanted = null;
        taken.clear();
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

    /** Opens a file whose pages this report prints. It stays open until the report is finished or given up. */
    PdfReader reader(byte[] pdf) throws IOException {
        var reader = new PdfReader(pdf);
        readers.add(reader);
        return reader;
    }

    PdfImportedPage imported(PdfReader reader, int page) {
        return writer.getImportedPage(reader, page);
    }

    float width() {
        return size.getWidth();
    }

    float height() {
        return size.getHeight();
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
            float points = Math.min(48, width / (0.75f * watermarks.get(i).length())); // bold capitals are up to 0.77 wide
            PdfFonts.showTextAligned(canvas, Element.ALIGN_CENTER, watermarks.get(i), PdfFonts.getFont(BaseFont.HELVETICA_BOLD, points, Font.NORMAL, Color.GRAY),
                    width / 2, height / 2 - i * 60, 30);
            canvas.restoreState();
        }
        PdfTemplate foot = canvas.createTemplate(width, height);
        canvas.addTemplate(foot, 0, 0);
        feet.add(new Foot(name, foot, titled, ink, List.copyOf(taken), wanted));
    }

    private void write(Foot foot, int page) {
        var notes = new ArrayList<String>(watermarks);
        if (foot.titled()) notes.add(title);
        notes.add(values.word("page", page, feet.size()));
        if (continuation > page) notes.add(values.word("continued", continuation));
        notes.add(printed);
        FootLines.Result lines = new FootLines(foot.ink(), foot.taken(), foot.page().getWidth(), foot.wanted()).place(statement, String.join(FootLines.SEPARATOR, notes));
        for (Block block : lines.blocks()) {
            Font font = PdfFonts.getFont(BaseFont.HELVETICA, block.size());
            for (int i = 0; i < block.lines().size(); i++) PdfFonts.showTextAligned(foot.page(), block.first().align(), block.lines().get(i), font, block.first().x(), block.y(i), 0);
        }
        if (!lines.complete()) crowded.add(foot.name());
    }

    @Override
    public void onCloseDocument(PdfWriter target, Document source) {
        for (int i = 0; i < feet.size(); i++) {
            write(feet.get(i), i + 1);
        }
        // One reader after the other, so that the objects always have the same order in the file.
        readers.forEach(this::release);
    }

    private void release(PdfReader reader) {
        try {
            writer.freeReader(reader);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Override
    public void close() {
        readers.forEach(PdfReader::close);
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
