/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Composes one PDF page's text in READING ORDER for the clinical summary reader.
 *
 * <p>PDFBox returns a page's text line by line across the whole page, so a two-column page (a report writer's
 * discharge summary, a journal-style letter) comes out as left-line plus right-line, left-line plus right-line: the
 * words of the two columns interleave and a sentence can no longer be quoted. This class reads such a page the way a
 * person does: a left column fully, then the right column, with a full-width line (a title, a heading, a footer) kept
 * where it is. The PDF's words are never changed, only the order of the lines they sit in.
 *
 * <p>A page is treated as two-column only when ALL of these hold; otherwise its text is exactly what the plain
 * {@code PDFTextStripper} returns, so a single-column document does not change at all (the rule is "when in doubt,
 * leave the text as PDFBox gave it"):
 * <ul>
 *   <li>a vertical gutter at least {@value #MIN_GUTTER} points wide lies in the middle 40 % of the text area, and
 *       no more than 15 % of the lines (a title, a heading or a footer line) have a word across it;</li>
 *   <li>at least three lines have text on both sides of it (a gutter with text on one side is only a short page);</li>
 *   <li>the text on each side is paragraph text, not a label and a value: the median line segment on each side is at
 *       least a quarter of the text width, so a two-cell form row ("Allergies   None") is never split.</li>
 * </ul>
 *
 * <p>Local, no network, no model; pure PDFBox geometry.
 */
final class PdfPageTextComposer {
    /** How a page is read; the measurement compares the three, the reader uses {@link #COLUMNS}. */
    enum Mode { AS_STORED, SORTED, COLUMNS }

    static final int MIN_GUTTER = 10;
    private static final double GUTTER_ZONE_FROM = 0.30;
    private static final double GUTTER_ZONE_TO = 0.70;
    private static final double MAX_CROSSING_ROWS = 0.15;
    private static final double MIN_SEGMENT_SHARE = 0.25;
    private static final int MIN_TWO_SIDED_ROWS = 3;
    private static final int MIN_ROWS = 6;

    private PdfPageTextComposer() { }

    /** One word with its place on the page (points; x grows to the right, y downward). */
    record Word(String text, float x0, float x1, float y, float height) { }

    /** The page's text in reading order (page numbers from 1). */
    static String pageText(PDDocument pdf, int page) throws IOException {
        return pageText(pdf, page, Mode.COLUMNS);
    }

    static String pageText(PDDocument pdf, int page, Mode mode) throws IOException {
        if (mode == Mode.AS_STORED) return plain(pdf, page, false);
        if (mode == Mode.SORTED) return plain(pdf, page, true);
        Capture capture = new Capture();
        capture.setStartPage(page);
        capture.setEndPage(page);
        capture.getText(pdf);
        String composed = compose(capture.words);
        return composed != null ? composed : plain(pdf, page, false);
    }

    private static String plain(PDDocument pdf, int page, boolean sort) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(sort);
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(pdf);
    }

    /** Collects each word PDFBox writes with its geometry; the text it builds is thrown away. */
    private static final class Capture extends PDFTextStripper {
        final List<Word> words = new ArrayList<>();

        Capture() throws IOException {
            setSortByPosition(true);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
            if (positions.isEmpty() || text.isBlank()) return;
            float x0 = Float.MAX_VALUE;
            float x1 = -Float.MAX_VALUE;
            float height = 0;
            for (TextPosition position : positions) {
                x0 = Math.min(x0, position.getXDirAdj());
                x1 = Math.max(x1, position.getXDirAdj() + position.getWidthDirAdj());
                height = Math.max(height, position.getHeightDir());
            }
            words.add(new Word(text.strip(), x0, x1, positions.get(0).getYDirAdj(), Math.max(height, 1f)));
        }
    }

    /**
     * The words in reading order as lines of text, or {@code null} when the page is not a two-column page (the
     * caller then keeps PDFBox's own text).
     */
    static String compose(List<Word> words) {
        return compose(words, false);
    }

    /**
     * {@code nested} is true when asking whether ONE column of a page is itself two columns (the page is then three columns and is
     * declined): the table-of-pairs test belongs to the whole page only and is not applied to a column.
     */
    private static String compose(List<Word> words, boolean nested) {
        List<List<Word>> rows = rows(words);
        if (rows.size() < MIN_ROWS) return null;
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        for (Word word : words) {
            minX = Math.min(minX, word.x0());
            maxX = Math.max(maxX, word.x1());
        }
        float width = maxX - minX;
        if (width < 100) return null;
        float[] gutter = gutter(rows, minX, width);
        if (gutter == null) return null;
        float cut = (gutter[0] + gutter[1]) / 2;
        List<Row> typed = new ArrayList<>();
        int crossing = 0;
        int both = 0;
        int leftRows = 0;
        int rightRows = 0;
        List<Float> leftWidths = new ArrayList<>();
        List<Float> rightWidths = new ArrayList<>();
        for (List<Word> row : rows) {
            List<Word> left = new ArrayList<>();
            List<Word> right = new ArrayList<>();
            boolean full = false;
            for (Word word : row) {
                if (word.x0() < gutter[0] && word.x1() > gutter[1]) full = true;
                else if (word.x1() <= cut) left.add(word);
                else if (word.x0() >= cut) right.add(word);
                else full = true;
            }
            if (full) {
                crossing++;
                typed.add(new Row(row, null, null));
                continue;
            }
            typed.add(new Row(row, left, right));
            if (!left.isEmpty()) {
                leftRows++;
                leftWidths.add(extent(left));
            }
            if (!right.isEmpty()) {
                rightRows++;
                rightWidths.add(extent(right));
            }
            if (!left.isEmpty() && !right.isEmpty()) both++;
        }
        if (crossing > rows.size() / 4) return null;
        if (both < MIN_TWO_SIDED_ROWS || leftRows < MIN_TWO_SIDED_ROWS || rightRows < MIN_TWO_SIDED_ROWS) return null;
        if (median(leftWidths) < MIN_SEGMENT_SHARE * width || median(rightWidths) < MIN_SEGMENT_SHARE * width) return null;
        // Three or more columns: a side that is itself two-column. Reading "left, then right" would mix the other two
        // columns row by row, which is worse than PDFBox's text, so the whole page is left as PDFBox gave it.
        List<Word> leftWords = new ArrayList<>();
        List<Word> rightWords = new ArrayList<>();
        for (Row row : typed) {
            if (row.left() == null) continue;
            leftWords.addAll(row.left());
            rightWords.addAll(row.right());
        }
        if (compose(leftWords, true) != null || compose(rightWords, true) != null) return null;
        // A table of PAIRS (Problem | Plan, Medication | Instruction): each cell of the left column belongs with the cell beside
        // it. Reading "all of the left, then all of the right" separates every pair, which is worse than PDFBox's own text.
        if (!nested && pairedTable(typed)) return null;
        separateTitleAndFooter(rows, typed);

        StringBuilder out = new StringBuilder();
        List<String> leftLines = new ArrayList<>();
        List<String> rightLines = new ArrayList<>();
        for (Row row : typed) {
            if (row.left() == null) {
                flush(out, leftLines, rightLines);
                out.append(line(row.all())).append('\n');
            } else {
                if (!row.left().isEmpty()) leftLines.add(line(row.left()));
                if (!row.right().isEmpty()) rightLines.add(line(row.right()));
            }
        }
        flush(out, leftLines, rightLines);
        return out.toString();
    }

    private record Row(List<Word> all, List<Word> left, List<Word> right) { }

    /** A gap wider than this many line pitches starts a new block (a table row, a paragraph) in one column. */
    private static final double PAIR_BLOCK_GAP = 1.4;
    /** Two block starts on one baseline when they differ by less than this many line pitches. */
    private static final double PAIR_ALIGNMENT = 0.5;

    /**
     * Whether the page is a table of pairs rather than two columns of running text: the blocks of the left column (separated by
     * a gap wider than a line pitch) start at the SAME heights as the blocks of the right column. Two columns of running text
     * have paragraphs that start wherever their own lengths put them, so their block starts do not line up; a table row
     * starts both of its cells on one baseline. At least two blocks after the first must line up on each side, and most of them.
     */
    static boolean pairedTable(List<Row> typed) {
        List<Float> left = new ArrayList<>();
        List<Float> right = new ArrayList<>();
        for (Row row : typed) {
            if (row.left() == null) continue;
            float y = row.all().get(0).y();
            if (!row.left().isEmpty()) left.add(y);
            if (!row.right().isEmpty()) right.add(y);
        }
        float pitch = Math.min(pitch(left), pitch(right));
        if (pitch <= 0) return false;
        List<Float> leftStarts = blockStarts(left, pitch);
        List<Float> rightStarts = blockStarts(right, pitch);
        if (leftStarts.size() < 2 || rightStarts.size() < 2) return false;
        int aligned = 0;
        for (float y : leftStarts) {
            for (float other : rightStarts) {
                if (Math.abs(other - y) <= PAIR_ALIGNMENT * pitch) {
                    aligned++;
                    break;
                }
            }
        }
        return aligned >= 2 && aligned >= 0.7 * Math.min(leftStarts.size(), rightStarts.size());
    }

    private static float pitch(List<Float> ys) {
        if (ys.size() < 3) return 0;
        List<Float> gaps = new ArrayList<>();
        for (int i = 1; i < ys.size(); i++) gaps.add(ys.get(i) - ys.get(i - 1));
        // The line pitch is the common SMALL gap: cells of two lines alternate a line gap and a cell gap, so the median would be the cell gap.
        gaps.sort(Comparator.naturalOrder());
        return gaps.get(gaps.size() / 4);
    }

    /** The heights at which a block begins after the first (a gap wider than {@value #PAIR_BLOCK_GAP} line pitches). */
    private static List<Float> blockStarts(List<Float> ys, float pitch) {
        List<Float> starts = new ArrayList<>();
        for (int i = 1; i < ys.size(); i++) {
            if (ys.get(i) - ys.get(i - 1) > PAIR_BLOCK_GAP * pitch) starts.add(ys.get(i));
        }
        return starts;
    }

    /** A gap of more than this many line pitches between two rows is a break between blocks, not between two lines. */
    private static final double BLOCK_GAP = 1.8;

    /**
     * A short title above the columns, or a short footer or closing line below them, fits in one column by its width but
     * is not part of it. When the rows before the first right-hand text, or after the last, are set apart from the
     * columns by a gap wider than {@value #BLOCK_GAP} line pitches, they are kept in place as full-width rows.
     */
    private static void separateTitleAndFooter(List<List<Word>> rows, List<Row> typed) {
        if (rows.size() < 3) return;
        List<Float> gaps = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) gaps.add(rows.get(i).get(0).y() - rows.get(i - 1).get(0).y());
        float pitch = median(gaps);
        if (pitch <= 0) return;
        int firstRight = -1;
        int lastRight = -1;
        for (int i = 0; i < typed.size(); i++) {
            if (typed.get(i).left() != null && !typed.get(i).right().isEmpty()) {
                if (firstRight < 0) firstRight = i;
                lastRight = i;
            }
        }
        if (firstRight < 0) return;
        for (int i = lastRight + 1; i < typed.size(); i++) {
            if (rows.get(i).get(0).y() - rows.get(i - 1).get(0).y() > BLOCK_GAP * pitch) {
                for (int k = i; k < typed.size(); k++) typed.set(k, new Row(typed.get(k).all(), null, null));
                break;
            }
        }
        for (int i = firstRight - 1; i >= 0; i--) {
            if (rows.get(i + 1).get(0).y() - rows.get(i).get(0).y() > BLOCK_GAP * pitch) {
                for (int k = 0; k <= i; k++) typed.set(k, new Row(typed.get(k).all(), null, null));
                break;
            }
        }
    }

    private static void flush(StringBuilder out, List<String> left, List<String> right) {
        for (String line : left) out.append(line).append('\n');
        for (String line : right) out.append(line).append('\n');
        left.clear();
        right.clear();
    }

    private static String line(List<Word> words) {
        StringBuilder line = new StringBuilder();
        for (Word word : words) {
            if (line.length() > 0) line.append(' ');
            line.append(word.text());
        }
        return line.toString();
    }

    private static float extent(List<Word> words) {
        return words.get(words.size() - 1).x1() - words.get(0).x0();
    }

    private static float median(List<Float> values) {
        List<Float> sorted = new ArrayList<>(values);
        sorted.sort(Comparator.naturalOrder());
        return sorted.get(sorted.size() / 2);
    }

    /** The words grouped into text rows, top to bottom, each row left to right. */
    private static List<List<Word>> rows(List<Word> words) {
        List<Word> sorted = new ArrayList<>(words);
        sorted.sort(Comparator.comparingDouble(Word::y).thenComparingDouble(Word::x0));
        List<List<Word>> rows = new ArrayList<>();
        List<Word> current = new ArrayList<>();
        float rowY = 0;
        float rowHeight = 0;
        for (Word word : sorted) {
            if (!current.isEmpty() && Math.abs(word.y() - rowY) > 0.6 * Math.min(rowHeight, word.height())) {
                rows.add(current);
                current = new ArrayList<>();
            }
            if (current.isEmpty()) {
                rowY = word.y();
                rowHeight = word.height();
            }
            current.add(word);
        }
        if (!current.isEmpty()) rows.add(current);
        for (List<Word> row : rows) row.sort(Comparator.comparingDouble(Word::x0));
        return rows;
    }

    /** The widest vertical band in the middle of the text area that almost no row has a word across, or null. */
    private static float[] gutter(List<List<Word>> rows, float minX, float width) {
        int bins = (int) Math.ceil(width) + 1;
        int[] covered = new int[bins];
        for (List<Word> row : rows) {
            boolean[] mark = new boolean[bins];
            for (Word word : row) {
                int from = Math.max(0, (int) Math.floor(word.x0() - minX));
                int to = Math.min(bins - 1, (int) Math.ceil(word.x1() - minX));
                for (int bin = from; bin <= to; bin++) mark[bin] = true;
            }
            for (int bin = 0; bin < bins; bin++) if (mark[bin]) covered[bin]++;
        }
        int limit = (int) Math.max(2, Math.floor(MAX_CROSSING_ROWS * rows.size()));
        int zoneFrom = (int) (GUTTER_ZONE_FROM * width);
        int zoneTo = Math.min(bins - 1, (int) (GUTTER_ZONE_TO * width));
        int bestFrom = -1;
        int bestLength = 0;
        int start = -1;
        for (int bin = zoneFrom; bin <= zoneTo + 1; bin++) {
            boolean empty = bin <= zoneTo && covered[bin] <= limit;
            if (empty && start < 0) start = bin;
            if (!empty && start >= 0) {
                if (bin - start > bestLength) {
                    bestLength = bin - start;
                    bestFrom = start;
                }
                start = -1;
            }
        }
        if (bestLength < MIN_GUTTER) return null;
        return new float[]{minX + bestFrom, minX + bestFrom + bestLength};
    }
}
