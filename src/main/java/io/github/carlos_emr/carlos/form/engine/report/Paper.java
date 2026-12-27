/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import io.github.carlos_emr.carlos.form.engine.report.PageInk.Edge;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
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
 * nothing else is printed, and says at the foot and at the upper edge when its answers are not saved. The numbers are written last, when the number of pages is known.
 */
final class Paper extends PdfPageEventHelper implements AutoCloseable {
    static final int MAX_PAGES = 300;
    private static final float MARGIN = 36;
    /** The document begins 28 points below the upper edge, and many printers leave the first 10 white. */
    private static final float HEAD_TOP = 9;
    private static final float HEAD_ROOM = 16;
    private static final float HEAD = 8;
    private static final float SMALLEST_HEAD = 5;

    /** More pages than one report may have. */
    static final class TooLong extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLong() {
            super("More than " + MAX_PAGES + " pages");
        }
    }

    /** What the fonts draw for a character that none of them has. */
    static final char REPLACEMENT = '\ufffd';

    /** Between two sentences. A short word with a full stop can be an abbreviation, and half a sentence says something else. */
    private static final Pattern SENTENCES = Pattern.compile("(?<=\\p{L}{5}[.!?])\\s+(?=\\p{Lu})");

    /** What is known of a page when it ends. Its lines are written when the number of pages is known. */
    private record Foot(String name, PdfTemplate page, boolean titled, Function<Edge, PageInk> ink, List<Area> taken, Point wanted, boolean replaced) { }

    private final ReportValues values;
    private final String title;
    /** What the reader has to know of the whole paper, empty when there is nothing. */
    private final String warning;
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
    private Function<Edge, PageInk> ink;
    private Point wanted;
    private boolean replaced;
    private int continuation;
    /** Page at whose foot the whole statement stands for the sheets that have no room for it, 0 without one. */
    private int whole;

    /**
     * @param warnings what the reader has to know of the whole paper, such as that its answers are not saved. These words never stand
     *        across the form: the sheet can be an official one, and a fax turns pale grey into dots over the answers
     * @param statement confidentiality statement of the site, empty without one
     * @param today day of printing
     */
    Paper(ReportValues values, String title, List<String> warnings, String statement, LocalDate today) {
        this.values = values;
        this.title = title;
        warning = String.join(FootLines.SEPARATOR, warnings);
        this.statement = statement;
        printed = values.word("printed", today.toString());
        writer.setPageEvent(this);
    }

    /**
     * Starts one page for drawing by coordinates.
     *
     * @param art what its background prints at an edge
     * @param place of the line with the number, null for the first free one
     */
    PdfContentByte sheet(String id, float width, float height, boolean title, Function<Edge, PageInk> art, Point place) {
        begin(width, height, null, 0, title);
        name = id;
        ink = art;
        wanted = place;
        writer.setPageEmpty(false);
        return canvas();
    }

    /** Text for any place on this paper. Its page explains the sign for a character that no font has. */
    static Phrase phrase(String text, Font font) {
        Phrase phrase = PdfFonts.phrase(text, font);
        for (Element part : phrase.getChunks()) if (part instanceof Chunk chunk && chunk.getContent().indexOf(REPLACEMENT) >= 0) chunk.setGenericTag(String.valueOf(REPLACEMENT));
        return phrase;
    }

    @Override
    public void onGenericTag(PdfWriter target, Document source, Rectangle place, String tag) {
        replaced();
    }

    /** The current page has the sign for a character that no font has. */
    void replaced() {
        replaced = true;
    }

    /** Writes into the upper margin of a page of a document, which {@code HtmlPdfRenderService} keeps free. */
    void head(String line) {
        ReportFont font = ReportFont.plain(HEAD);
        float points = HEAD;
        // The warning stands beside it.
        float room = width() - 2 * MARGIN - ReportFont.bold(1).width(warning) * FootLines.LARGEST_HEAD;
        List<String> lines = font.wrap(line, room / points);
        while (lines.size() * points > HEAD_ROOM && points > SMALLEST_HEAD) lines = font.wrap(line, room / (points -= 0.5f));
        taken(new Area(MARGIN, height() - HEAD_TOP - HEAD_ROOM, MARGIN + (float) lines.stream().mapToDouble(font::width).max().orElse(0) * points, height() - HEAD_TOP));
        for (int i = 0; i < lines.size() && (i + 1) * points <= HEAD_ROOM; i++) {
            boolean cut = i + 1 < lines.size() && (i + 2) * points > HEAD_ROOM;
            ColumnText.showTextAligned(canvas(), Element.ALIGN_LEFT, phrase(cut ? lines.get(i) + " \u2026" : lines.get(i), font.at(points)), MARGIN, height() - HEAD_TOP - (i + 1) * points, 0);
        }
    }

    /** Something was drawn on the current page. */
    void taken(Area area) {
        taken.add(area);
    }

    /** Whether nothing was drawn on this part of the current page. What its art prints there is not looked at. */
    boolean isFree(Area area) {
        return taken.stream().noneMatch(other -> other.left() < area.right() && other.right() > area.left() && other.bottom() < area.top() && other.top() > area.bottom());
    }

    /** Sheets that have no room for a sentence of the statement, or none for the number. */
    List<String> crowded() {
        return crowded;
    }

    /** Starts pages for tables. */
    void flow(float width, float height, PdfPTable repeated) {
        repeated.setTotalWidth(width - 2 * MARGIN);
        begin(width, height, repeated, repeated.getTotalHeight() + 8, true);
        taken(new Area(0, MARGIN, width, height - MARGIN));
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
        ink = _ -> PageInk.none();
        wanted = null;
        replaced = false;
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
        PdfTemplate foot = canvas.createTemplate(width, height);
        canvas.addTemplate(foot, 0, 0);
        // Only what is near the edges can be in the way of the lines there.
        List<Area> edges = taken.stream().filter(area -> area.bottom() < PageInk.STRIP || area.top() > height - PageInk.STRIP).toList();
        feet.add(new Foot(name, foot, titled, ink, edges, wanted, replaced));
    }

    /** The line with the number of a page, once the number of pages is known. */
    private String number(int page) {
        var notes = new ArrayList<String>();
        if (!warning.isEmpty()) notes.add(warning);
        if (feet.get(page - 1).titled()) notes.add(title);
        notes.add(values.word("page", page, feet.size()));
        if (continuation > page) notes.add(values.word("continued", continuation));
        notes.add(printed);
        return String.join(FootLines.SEPARATOR, notes);
    }

    private void write(int page) {
        Foot foot = feet.get(page - 1);
        String number = number(page);
        String elsewhere = whole > page ? values.word("statement", whole) : "";
        FootLines.Result lines = best(foot, statements(elsewhere), number);
        if (lines == null) {
            crowded.add(foot.name());
            String word = values.word("confidential");
            lines = best(foot, statement.isEmpty() ? List.of() : List.of(joined(word, elsewhere), word, ""), number);
        }
        if (lines == null) lines = place(foot, "", number);
        lines.blocks().forEach(block -> draw(foot.page(), block));
        if (warning.isEmpty()) return;
        // A package can have the line with the number in the upper margin.
        var around = Stream.concat(foot.taken().stream(), lines.areas().stream()).toList();
        Block head = FootLines.head(foot.ink().apply(Edge.UPPER), around, foot.page().getWidth(), foot.page().getHeight(), warning);
        // Better over the edge of the form than a paper that anybody takes for the record.
        if (head == null && lines.blocks().isEmpty()) head = FootLines.edge(foot.page().getWidth(), foot.page().getHeight(), warning);
        if (head != null) draw(foot.page(), head);
    }

    private FootLines.Result place(Foot foot, String words, String number) {
        return new FootLines(foot.ink().apply(Edge.LOWER), foot.taken(), foot.page().getWidth(), foot.wanted(), warning).place(words, number);
    }

    private void draw(PdfTemplate page, Block block) {
        Font plain = PdfFonts.getFont(BaseFont.HELVETICA, block.size());
        for (int i = 0; i < block.lines().size(); i++) {
            String line = block.lines().get(i);
            int strong = warning.isEmpty() ? -1 : line.lastIndexOf(warning);
            Phrase words = PdfFonts.phrase(strong < 0 ? line : line.substring(0, strong), plain);
            if (strong >= 0) {
                PdfFonts.addText(words, warning, PdfFonts.getFont(BaseFont.HELVETICA_BOLD, block.size()));
                PdfFonts.addText(words, line.substring(strong + warning.length()), plain);
            }
            ColumnText.showTextAligned(page, block.first().align(), words, block.first().x(), block.y(i), 0);
        }
    }

    /** The first of these statements that has room together with the number and with what the page has to explain, or null. */
    private FootLines.Result best(Foot foot, List<String> statements, String number) {
        String sign = foot.replaced() ? values.word("unprintable") : "";
        for (String words : statements) {
            FootLines.Result lines = place(foot, joined(sign, words), number);
            if (lines.complete()) return lines;
        }
        return null;
    }

    private static String joined(String... parts) {
        return Stream.of(parts).filter(part -> !part.isEmpty()).collect(Collectors.joining(FootLines.SEPARATOR));
    }

    /**
     * The whole statement, then as many whole sentences from its beginning as there may be room for. No page is added for the statement
     * alone, because an order has to stay one page.
     *
     * @param elsewhere names the page that has the whole statement, empty without one
     */
    private List<String> statements(String elsewhere) {
        var found = new ArrayList<>(List.of(statement));
        List<String> sentences = SENTENCES.splitAsStream(statement).toList();
        for (int count = sentences.size() - 1; count > 0; count--) found.add(joined(String.join(" ", sentences.subList(0, count)), elsewhere));
        if (sentences.size() > 1 && !elsewhere.isEmpty()) found.add(sentences.getFirst());
        return found;
    }

    @Override
    public void onCloseDocument(PdfWriter target, Document source) {
        if (continuation > 0 && best(feet.get(continuation - 1), List.of(statement), number(continuation)) != null) whole = continuation;
        for (int page = 1; page <= feet.size(); page++) write(page);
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
