/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import jakarta.servlet.http.HttpServletRequest;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The answers of one print of an original form, at their places on the paper.
 *
 * <p>An answer that fits is drawn exactly as the print list says. One that does not fit is set in smaller letters, down to
 * {@link FrmPDFServlet#MIN_FIT_FONT_SIZE}. If there is still no room, its place shows the beginning and "See (a)", and the
 * whole answer stands under that letter on a page behind the form. So no word is missing on the paper without a sign.</p>
 *
 * <p>One instance serves one print, also one that is made of several parts: each letter is used once. It holds clinical text
 * and must not be kept.</p>
 */
final class PrintedAnswers {
    /** Printers do not reach the edge of the sheet. */
    private static final float MARGIN = 12f;
    private static final float ADDED_PAGE_MARGIN = 36f;
    /** Lines so many letter sizes apart stand on the printed lines of the paper. */
    private static final float RULED = 2f;
    private static final float STEP = 0.5f;
    private static final float LINE_STEP = 0.05f;
    private static final float ROUNDING = 0.05f;

    /**
     * The names under which the print lists have the patient, surname first. They are listed here and not declared in the
     * print lists, because other programs read the same lists and refuse a line that they do not know.
     */
    private static final List<List<String>> PATIENT = List.of(List.of("c_surname", "c_givenName"),
            List.of("c_lastName", "c_firstName"), List.of("patientLastName", "patientFirstName"),
            List.of("clientLastName", "clientFirstName"), List.of("student_surname", "student_firstname"),
            List.of("c_pName"), List.of("patientName"), List.of("pg1_patientName"), List.of("clientName"), List.of("p_name"),
            List.of("staffName"));

    /** An answer without enough room, with the drawing that puts its beginning and the given sign at its place. */
    private record Cut(float x, float y, String answer, Consumer<String> beginning) { }

    private record Added(String letter, String place, String answer) { }

    private final List<Cut> cuts = new ArrayList<>();
    private final List<Added> added = new ArrayList<>();
    private PdfContentByte canvas;
    private Rectangle sheet;
    private String place;
    private int pages;
    private String patient = "";

    /** The answers of the print that this part belongs to. The servlet draws a print of several parts with one request. */
    static PrintedAnswers of(HttpServletRequest request, int part) {
        String name = PrintedAnswers.class.getName();
        if (part > 0 && request.getAttribute(name) instanceof PrintedAnswers answers) return answers;
        var answers = new PrintedAnswers();
        request.setAttribute(name, answers);
        return answers;
    }

    /**
     * Begins a page of the form.
     *
     * @param canvas the drawing of the page
     * @param sheet the size of the paper
     * @param title the title of the form, or null
     * @param printList the places of the page, or null when it has none
     * @param answers all answers of the record
     */
    void startPage(PdfContentByte canvas, Rectangle sheet, String title, Properties printList, Properties answers) {
        this.canvas = canvas;
        this.sheet = sheet;
        place = (title == null || title.isBlank() ? "page " : title.strip() + ", page ") + ++pages + " of this print";
        if (patient.isEmpty() && printList != null) {
            patient = PATIENT.stream().filter(names -> names.stream().anyMatch(printList::containsKey))
                    .map(names -> names.stream().map(answers::getProperty).filter(Objects::nonNull).map(String::strip)
                            .filter(name -> !name.isEmpty()).collect(Collectors.joining(", ")))
                    .filter(name -> !name.isEmpty()).findFirst().orElse("");
        }
    }

    /**
     * Draws an answer on one line that may go on to the edge of the paper. Several lines stand behind each other.
     *
     * <p>An answer that ends in the margin of the printers gets smaller letters, but it is never cut for that: at the size
     * of the print list it is whole on the sheet.</p>
     *
     * @param y the baseline
     */
    void line(int alignment, String answer, Font font, float x, float y) {
        float left = x;
        float right = sheet.getWidth() - x;
        float edge = switch (alignment) {
            case Element.ALIGN_LEFT -> right;
            case Element.ALIGN_RIGHT -> left;
            default -> 2 * Math.min(left, right);
        };
        float margin = alignment == Element.ALIGN_CENTER ? 2 * MARGIN : MARGIN;
        line(alignment, answer, font, x, y, edge - margin, edge);
    }

    /** Draws an answer on one line that has {@code width} points of room. */
    void line(int alignment, String answer, Font font, float x, float y, float width) {
        line(alignment, answer, font, x, y, width, width);
    }

    private void line(int alignment, String answer, Font font, float x, float y, float width, float edge) {
        String text = inOneLine(answer);
        if (text.isEmpty()) return;
        // A print list can ask for less than the smallest size of fittedFontSize.
        float size = Math.min(font.getSize(), FrmPDFServlet.fittedFontSize(font.getBaseFont(), text, font.getSize(), width));
        // The width of each letter is rounded, so the size that fills the room can measure wider than the room.
        while (size > FrmPDFServlet.MIN_FIT_FONT_SIZE && size < font.getSize() && width(text, sized(font, size)) > width) {
            size = Math.max(FrmPDFServlet.MIN_FIT_FONT_SIZE, size - LINE_STEP);
        }
        Font fitted = sized(font, size);
        if (width(text, fitted) <= width + ROUNDING || width(text, font) <= edge) {
            PdfFonts.showTextAligned(canvas, alignment, text, fitted, x, y, 0);
            return;
        }
        cuts.add(new Cut(x, y, answer, sign -> {
            String beginning = beginning(text, sign, part -> width(part, fitted) <= width);
            // Where there is no room even for the sign, it goes to the left until it is on the paper.
            float start = alignment != Element.ALIGN_LEFT ? x
                    : Math.min(x, sheet.getWidth() - MARGIN - width(beginning, fitted));
            PdfFonts.showTextAligned(canvas, alignment, beginning, fitted, start, y, 0);
        }));
    }

    /**
     * Draws an answer in a box, with its own lines. Smaller letters bring the lines closer together, except on the printed
     * lines of the paper: there they would run through the words.
     *
     * @param box left, bottom, right and top; a side beyond the paper ends at the last place that a printer reaches
     * @param leading the distance of the lines at the size of the font
     * @param oneLine the baseline of an answer that has one line only, or NaN when it stands on the first line of the box
     */
    void box(int alignment, String answer, Font font, Rectangle box, float leading, float oneLine) throws DocumentException {
        float left = Math.min(box.getLeft(), box.getRight());
        float right = Math.max(box.getLeft(), box.getRight());
        float bottom = Math.min(box.getBottom(), box.getTop());
        var room = new Rectangle(left, bottom < 0 ? MARGIN : bottom,
                right > sheet.getWidth() ? sheet.getWidth() - MARGIN : right, Math.max(box.getBottom(), box.getTop()));
        // An empty line at the end needs no room, and one at the beginning only when there is some.
        String text = answer.strip();
        float x = switch (alignment) {
            case Element.ALIGN_LEFT -> left;
            case Element.ALIGN_RIGHT -> room.getRight();
            default -> (left + room.getRight()) / 2;
        };
        if (!Float.isNaN(oneLine) && text.lines().count() == 1 && width(text, font) <= room.getWidth()) {
            PdfFonts.showTextAligned(canvas, alignment, text, font, x, oneLine, 0);
            return;
        }
        if (widestWord(text, font) <= room.getWidth() && fits(answer.stripTrailing(), font, room, leading)) {
            column(answer, font, room, leading, alignment).go();
            return;
        }
        float smallest = Math.min(FrmPDFServlet.MIN_FIT_FONT_SIZE, font.getSize());
        boolean ruled = leading >= RULED * font.getSize();
        for (float size = font.getSize(); size >= smallest; size -= STEP) {
            float distance = ruled ? leading : leading * size / font.getSize();
            Font smaller = sized(font, size);
            // A word that is wider than the box would be broken. Only the smallest letters may do that.
            if ((size - STEP < smallest || widestWord(text, smaller) <= room.getWidth()) && fits(text, smaller, room, distance)) {
                column(text, smaller, room, distance, alignment).go();
                return;
            }
        }
        Font smaller = sized(font, smallest);
        float distance = ruled ? leading : leading * smallest / font.getSize();
        cuts.add(new Cut(left, room.getTop(), answer, sign -> {
            String beginning = beginning(text, sign, part -> fits(part, smaller, room, distance));
            if (fits(beginning, smaller, room, distance)) {
                column(beginning, smaller, room, distance, alignment).go();
            } else {
                PdfFonts.showTextAligned(canvas, alignment, sign, smaller, x, room.getTop() - distance, 0);
            }
        }));
    }

    /** Ends a page of the form: the letters follow the order in which one reads the page. */
    void endPage() {
        cuts.sort(Comparator.comparing(Cut::y).reversed().thenComparing(Cut::x));
        for (var cut : cuts) {
            String letter = "(" + letters(added.size()) + ")";
            added.add(new Added(letter, place, cut.answer()));
            cut.beginning().accept("See " + letter);
        }
        cuts.clear();
    }

    /** Puts the whole answers behind the form. If none was cut, there is no added page. */
    void addPages(Document document, PdfContentByte canvas) throws DocumentException {
        if (added.isEmpty()) return;
        this.canvas = canvas;
        float y = 0;
        for (var answer : added) {
            // A heading does not stand alone at the end of a page.
            if (y < ADDED_PAGE_MARGIN + 60) y = addPage(document, "");
            var text = new ColumnText(canvas);
            text.addText(PdfFonts.phrase(answer.letter() + " " + answer.place() + "\n", PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10)));
            text.addText(PdfFonts.phrase(answer.answer().strip(), PdfFonts.getFont(BaseFont.HELVETICA, 10)));
            setTop(text, y);
            while (ColumnText.hasMoreText(text.go())) {
                if (text.getLinesWritten() == 0) throw new DocumentException("No room for an answer on an added page");
                setTop(text, addPage(document, answer.letter() + " continued"));
            }
            y = text.getYLine() - 12;
        }
    }

    /** Each added sheet says whose it is, because it can get lost. Returns the place where the text begins. */
    private float addPage(Document document, String continued) throws DocumentException {
        document.newPage();
        var heading = new ColumnText(canvas);
        heading.addText(PdfFonts.phrase("Continued answers", PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 13)));
        if (!patient.isEmpty()) heading.addText(PdfFonts.phrase("\nName: " + patient, PdfFonts.getFont(BaseFont.HELVETICA, 10)));
        if (!continued.isEmpty()) heading.addText(PdfFonts.phrase("\n" + continued, PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10)));
        setTop(heading, sheet.getHeight() - ADDED_PAGE_MARGIN);
        heading.go();
        return heading.getYLine() - (continued.isEmpty() ? 10 : 2);
    }

    private void setTop(ColumnText text, float top) {
        text.setSimpleColumn(ADDED_PAGE_MARGIN, ADDED_PAGE_MARGIN, sheet.getWidth() - ADDED_PAGE_MARGIN, top, 13, Element.ALIGN_LEFT);
    }

    private static Font sized(Font font, float size) {
        return size == font.getSize() ? font : new Font(font.getBaseFont(), size, font.getStyle(), font.getColor());
    }

    /** Measures what is drawn, with the fallback faces. */
    private static float width(String text, Font font) {
        return ColumnText.getWidth(PdfFonts.phrase(text, font));
    }

    private static float widestWord(String text, Font font) {
        float widest = 0;
        for (String word : text.split("\\s+")) widest = Math.max(widest, width(word, font));
        return widest - ROUNDING;
    }

    private boolean fits(String text, Font font, Rectangle room, float leading) {
        return !ColumnText.hasMoreText(column(text, font, room, leading, Element.ALIGN_LEFT).go(true));
    }

    private ColumnText column(String text, Font font, Rectangle room, float leading, int alignment) {
        var column = new ColumnText(canvas);
        column.setSimpleColumn(room.getLeft(), room.getBottom(), room.getRight(), room.getTop(), leading, alignment);
        column.setText(PdfFonts.phrase(12, text, font));
        return column;
    }

    /** The lines behind each other with "; ", or with a blank where the line ends with a punctuation mark. */
    static String inOneLine(String answer) {
        if (answer.indexOf('\n') < 0 && answer.indexOf('\r') < 0) return answer;
        var text = new StringBuilder();
        for (String line : answer.lines().map(String::strip).filter(part -> !part.isEmpty()).toList()) {
            if (!text.isEmpty()) text.append(".,;:!?".indexOf(text.charAt(text.length() - 1)) < 0 ? "; " : " ");
            text.append(line);
        }
        return text.toString();
    }

    /** The longest beginning of the text that has room together with the sign. It ends behind a word if the text has blanks. */
    private static String beginning(String text, String sign, Predicate<String> fits) {
        int fitting = 0;
        int tooLong = text.length();
        while (tooLong - fitting > 1) {
            int middle = (fitting + tooLong) / 2;
            if (fits.test(cut(text, middle, sign))) fitting = middle;
            else tooLong = middle;
        }
        return cut(text, fitting, sign);
    }

    private static String cut(String text, int length, String sign) {
        int end = length;
        while (end > 0 && !Character.isWhitespace(text.charAt(end))) end--;
        if (end == 0) end = length > 0 && Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length;
        String beginning = text.substring(0, end).stripTrailing();
        return beginning.isEmpty() ? sign : beginning + "\u2026 " + sign;
    }

    /** a to z, then aa, ab and so on. Not a digit: beside a printed unit it would be read as a value. */
    private static String letters(int index) {
        String last = Character.toString('a' + index % 26);
        return index < 26 ? last : letters(index / 26 - 1) + last;
    }
}
