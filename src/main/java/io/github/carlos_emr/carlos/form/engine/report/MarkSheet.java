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

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import io.github.carlos_emr.carlos.form.engine.report.ReportValues.Holds;
import java.awt.Color;
import java.text.Bidi;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.openpdf.text.Element;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfWriter;

/** One page drawn by coordinates over its page art. */
final class MarkSheet {
    /** A drawn line may leave the page by this much before it counts as cut off. */
    private static final float EDGE = 1;
    private static final float REFERENCE_SIZE = 7;
    private static final float SMALLEST = 4;
    private static final String REMARK = " " + PrintedAnswers.REMARK;
    /** Greatest width of text without a box that is not written level. */
    private static final float UNLIMITED = 10_000;
    private static final Color PAPER = Color.WHITE;

    private final ReportValues values;
    private final PrintedAnswers printed;
    private final Continuation continuation;
    private final Artwork artwork;
    private final Paper paper;
    private final Located report;
    private final Located background;
    private final PdfContentByte canvas;
    private final float width;
    private final float height;
    private final float scaleX;
    private final float scaleY;
    private final boolean fromTop;
    private final ChartNotices notices;
    private final List<FootLines.Area> plottedAreas = new ArrayList<>();

    /** Starts the page and draws its art. A plot brings its own art to a sheet that has none. */
    MarkSheet(ReportValues values, PrintedAnswers printed, Continuation continuation, Artwork artwork, Paper paper, Located report, Located sheet) {
        this.values = values;
        this.printed = printed;
        this.continuation = continuation;
        this.artwork = artwork;
        this.paper = paper;
        this.report = report;
        background = sheet.has("background") ? sheet.at("background") : plotArt(sheet);
        float[] art = background == null ? new float[] {612, 792} : artwork.size(background);
        width = sheet.has("size") ? (float) sheet.node().get("size").get(0).asDouble() : art[0];
        height = sheet.has("size") ? (float) sheet.node().get("size").get(1).asDouble() : art[1];
        fromTop = "top".equals(report.text("origin", "bottom"));
        if ("px".equals(report.text("unit", "pt"))) {
            var grid = background == null ? null : background.node().get("size");
            scaleX = width / (grid == null ? art[0] : (float) grid.get(0).asDouble());
            scaleY = height / (grid == null ? art[1] : (float) grid.get(1).asDouble());
        } else {
            scaleX = 1;
            scaleY = 1;
        }
        var foot = sheet.at("foot");
        canvas = paper.sheet(sheet.text("id", ""), width, height, false, edge -> background == null ? PageInk.none() : artwork.ink(background, width, height, edge), sheet.has("foot")
                ? new FootLines.Point(foot.number("x", 0) * scaleX, y(foot.number("y", 0)), align(foot, "center")) : null);
        if (background != null) artwork.draw(background, width, height);
        notices = new ChartNotices(values, continuation, width, height, this::isFree, paper::isFree, notice -> place(notice.text(), notice.font(), Located.NONE, notice.x(), notice.y(), "top"));
    }

    private boolean isFree(FootLines.Area area) {
        return paper.isFree(area) && (background == null || artwork.ink(background, width, height, PageInk.Edge.WHOLE).isFree(area.left(), area.bottom(), area.right(), area.top()));
    }

    private Located plotArt(Located sheet) {
        return sheet.at("marks").items().stream().filter(mark -> mark.has("plot")).map(mark -> ChartPlot.source(values, mark.text("plot", "")))
                .filter(plot -> plot.has("background")).map(plot -> plot.at("background")).findFirst().orElse(null);
    }

    void draw(Located marks, ReportContext scope) {
        draw(marks, scope, null, 0);
        notices.print();
        plottedAreas.forEach(paper::taken);
    }

    void drawPlot(String id, ReportContext scope) {
        plot(id, scope);
        notices.print();
        plottedAreas.forEach(paper::taken);
    }

    private void draw(Located marks, ReportContext scope, Row row, float shift) {
        for (Located mark : marks.items()) {
            String kind = mark.text("kind", "");
            float x = mark.number("x", 0) * scaleX;
            float y = y(mark.number("y", 0) + shift);
            Holds holds = values.holds(mark, "when", scope);
            if ("mark".equals(kind) || "text".equals(kind) && (holds != Holds.NO || printed.isAnswer(values.expression(mark.at("value"))))) reserve(mark, x, y);
            if (holds == Holds.UNREAD) unread(mark, shift);
            // An empty box does not say why it is empty.
            else if (holds == Holds.NO && "mark".equals(kind) && printed.isEmptyWithRemark(values.expression(mark.at("when")), row)) sign(mark, x, y);
            if (holds != Holds.YES) continue;
            switch (kind) {
                case "text" -> text(mark, scope, row, x, y);
                case "mark" -> tick(mark, row, x, y);
                case "caption" -> {
                    ReportFont font = font(mark, scaleY);
                    var caption = FittedText.of(values.message(mark.at("text"), scope), font, font.size, font.size, UNLIMITED, UNLIMITED, false);
                    if (place(caption, font, mark, x, y, "baseline") && !PAPER.equals(font.colour)) wording(mark, row);
                }
                case "note" -> {
                    sign(mark, x, y);
                    continuation.notes.add(values.message(mark.at("text"), scope));
                }
                case "line" -> stroke(mark, 1, () -> {
                    float toX = mark.number("x2", 0) * scaleX;
                    float toY = y(mark.number("y2", 0) + shift);
                    canvas.moveTo(x, y);
                    canvas.lineTo(toX, toY);
                    canvas.stroke();
                    paper.taken(new FootLines.Area(Math.min(x, toX), Math.min(y, toY), Math.max(x, toX), Math.max(y, toY)));
                });
                case "box" -> box(mark, row, x, y);
                case "plot" -> plot(mark.text("plot", ""), scope);
                case "rows" -> rows(mark, scope, row, shift);
                default -> throw new IllegalStateException("reports.json " + mark.pointer() + " has an unknown kind");
            }
        }
    }

    /** Keeps the place of an answer free of the lines at the edges of the paper, also when it is empty: a person may write there. */
    private void reserve(Located mark, float x, float y) {
        boolean text = mark.has("value");
        ReportFont font = text ? font(mark, scaleY) : ReportFont.plain(mark.number("size", 10) * scaleY);
        float wide = text ? mark.number("width", 0) * scaleX : font.size;
        float high = mark.has("height") ? mark.number("height", 0) * scaleY : font.size;
        float left = switch (align(mark, "left")) {
            case Element.ALIGN_RIGHT -> -wide;
            case Element.ALIGN_CENTER -> -wide / 2;
            default -> 0;
        };
        float top = switch (mark.text("anchor", "baseline")) {
            case "top" -> 0;
            case "bottom" -> high;
            case "middle" -> high / 2;
            default -> text ? font.ascent(font.size) : high;
        };
        double angle = Math.toRadians(mark.number("rotate", 0));
        taken(x, y, (float) Math.cos(angle), (float) Math.sin(angle), left, top - high, left + wide, top);
    }

    private float y(float coordinate) {
        return fromTop ? height - coordinate * scaleY : coordinate * scaleY;
    }

    private static int align(Located mark, String usual) {
        return switch (mark.text("align", usual)) {
            case "right" -> Element.ALIGN_RIGHT;
            case "center" -> Element.ALIGN_CENTER;
            default -> Element.ALIGN_LEFT;
        };
    }

    private ReportFont font(Located mark, float scale) {
        return ReportFont.of(report.node().path("font"), mark.node().path("font"), scale);
    }

    private void text(Located mark, ReportContext scope, Row row, float x, float y) {
        Located source = mark.at("value");
        Object value = values.evaluate(source, scope);
        if (value == ReportValues.UNREAD) {
            unread(mark, x, y);
            return;
        }
        String complete = ReportValues.trimmed(values.text(source, value)).replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ');
        Expression expression = values.expression(source);
        boolean remarked = printed.isRemarked(expression, row);
        if (complete.isEmpty()) {
            if (remarked) sign(mark, x, y);
            return;
        }
        ReportFont font = font(mark, scaleY);
        boolean wrap = mark.flag("wrap", mark.has("height"));
        String text = wrap ? complete : oneLine(complete);
        float rotate = mark.number("rotate", 0);
        float room = mark.has("width") ? mark.number("width", 0) * scaleX : rotate == 0 ? toEdge(mark, x) : UNLIMITED;
        float leading = mark.has("leading") ? mark.number("leading", 0) * scaleY : font.size * 1.2f;
        float smallest = Math.min(font.size, mark.has("minSize") ? Math.max(SMALLEST, mark.number("minSize", 0) * scaleY) : font.size);
        if (remarked) {
            // The sign may stand beyond the box, so that the value keeps all its room.
            text += REMARK;
            room += font.width(REMARK) * font.size;
        }
        float high = mark.has("height") ? mark.number("height", 0) * scaleY : UNLIMITED;
        var fitted = FittedText.of(text, font, smallest, leading, room, high, wrap);
        String overflow = mark.text("overflow", "continue");
        String anchor = mark.text("anchor", "baseline");
        List<PrintedAnswers.Place> answers = printed.about(mark, expression, row);
        if (fitted.fits() || "allow".equals(overflow)) {
            // Text beyond the edge of the paper or in its colour is not printed, so it proves nothing and the answer stays missing.
            if (place(fitted, font, mark, x, y, anchor) && !PAPER.equals(font.colour)) {
                printed.text(source.node(), scope, row);
                if (source.node().isTextual()) wording(mark, row);
            } else if (answers.isEmpty() && expression.references().stream().anyMatch(read -> read.kind() == Kind.VARIABLE || read.kind() == Kind.RESULT)) {
                continuation.keep("", complete); // nobody would miss a result of an operation
            }
            return;
        }
        if ("refuse".equals(overflow)) {
            continuation.refused.addAll(PrintedAnswers.ids(answers));
            if (answers.isEmpty()) continuation.refused.add(mark.pointer());
            return;
        }
        String label = answers.stream().map(place -> values.label(place.question())).distinct().collect(Collectors.joining(" / "));
        if (row != null) label += " (" + values.word("row", row.number()) + ")";
        String reference = continuation.keep(label, remarked ? complete + REMARK : complete);
        // A text that is not wrapped is one line, however high its box is.
        place(beginning(fitted, reference, font, smallest, room, wrap ? high : UNLIMITED), font, mark, x, y, anchor);
        printed.text(source.node(), scope, row);
    }

    /** The lines of an answer in a box for one line. A list of drugs, one on each line, must not read as one drug. */
    private static String oneLine(String text) {
        var line = new StringBuilder();
        for (String part : text.split("\n")) {
            String own = ReportValues.trimmed(part);
            if (own.isEmpty()) continue;
            if (!line.isEmpty()) line.append(line.charAt(line.length() - 1) == ',' || line.charAt(line.length() - 1) == ';' ? " " : "; ");
            line.append(own);
        }
        return line.toString();
    }

    /**
     * What a box shows of a text that stands complete behind the form. The box itself says so, because a reader of a list of allergies may
     * never look at the foot of the page: a box for several lines ends with a line about the rest, a box for one line has only the place.
     */
    private FittedText beginning(FittedText whole, String reference, ReportFont font, float smallest, float room, float high) {
        float available = Math.max(0f, room);
        float size = whole.size();
        int lines = high == UNLIMITED || whole.leading() <= 0 ? 1
                : Math.max(1, 1 + (int) Math.floor((high + 0.01f - font.ascent(size) - font.descent(size)) / whole.leading()));
        String rest = widest(List.of(values.word("more", reference), values.word("moreShort", reference)), font, size, available);
        if (!values.referenceOnlyOnOverflow() && lines > 1 && lines - 1 < whole.lines().size() && rest != null) {
            var shown = new ArrayList<>(whole.lines().subList(0, lines - 1));
            while (!shown.isEmpty() && shown.getLast().isBlank()) shown.removeLast();
            shown.add(rest);
            float width = (float) shown.stream().mapToDouble(font::width).max().orElse(0) * size;
            if (width <= available + 0.01f) {
                return new FittedText(shown, size, whole.leading(), width, font.ascent(size) + font.descent(size) + whole.leading() * Math.max(0, shown.size() - 1), true);
            }
        }
        float large = Math.min(font.size, REFERENCE_SIZE);
        String words = Objects.requireNonNullElse(widest(List.of(values.word("see", reference), values.word("seeShort", reference)), font, Math.min(smallest, large), available), reference);
        return FittedText.of(words, font.sized(large), Math.min(smallest, large), large, available, UNLIMITED, false);
    }

    /** The first of these words that fits, or null. */
    private static String widest(List<String> words, ReportFont font, float size, float room) {
        return words.stream().filter(text -> font.width(text) * size <= room).findFirst().orElse(null);
    }

    /** Fixed words that stand on the paper only for one answer are a mark for it. */
    private void wording(Located mark, Row row) {
        if (mark.has("when")) printed.tick(mark.at("when").node(), values.expression(mark.at("when")), row);
    }

    /** Says it at the place of a mark, or of the first one inside it. */
    private void unread(Located mark, float shift) {
        if (mark.has("plot")) lack(ChartPlot.source(values, mark.text("plot", "")), true);
        else if (mark.has("marks")) mark.at("marks").items().stream().findFirst().ifPresent(inner -> unread(inner, shift));
        else unread(mark, mark.number("x", 0) * scaleX, y(mark.number("y", 0) + shift));
    }

    /** A curve without some of its points looks complete. So the plot itself says that they are missing, and why when an operation tells it. */
    private void lack(Located plot, boolean isUnread) {
        String title = values.message(plot.at("title"), values.context());
        var words = new ArrayList<>(values.unshown(plot));
        if (isUnread) words.add((title.isBlank() ? "" : title + ": ") + values.word("chartUnread"));
        Located box = plot.at("notices");
        float x = box.number("x", 0);
        float y = box.number("y", 0);
        float points = (float) plot.at("series").items().stream().mapToDouble(series -> series.number("size", 3)).max().orElse(0) * scaleY(plot) / 2;
        notices.add(area(plot), points, plot.has("notices") ? area(plot, x, y, x + box.number("width", 0), y + box.number("height", 0)) : null, box.number("minSize", ChartNotices.SMALLEST),
                !title.isBlank() ? title : report.has("title") ? values.message(report.at("title"), values.context()) : values.plan().title(), words);
    }

    private float scaleY(Located plot) {
        return height / art(plot)[1];
    }

    /** Where the axes of a chart are on the paper. */
    private FootLines.Area area(Located plot) {
        return area(plot, plot.at("x").number("from", 0), plot.at("y").number("from", 0), plot.at("x").number("to", 0), plot.at("y").number("to", 0));
    }

    /** A part of the paper between two corners that are measured as the axes are: from the upper left corner of the art. */
    private FootLines.Area area(Located plot, float x, float y, float toX, float toY) {
        float[] art = art(plot);
        float across = width / art[0];
        float down = scaleY(plot);
        return new FootLines.Area(Math.min(x, toX) * across, height - Math.max(y, toY) * down, Math.max(x, toX) * across, height - Math.min(y, toY) * down);
    }

    /**
     * An empty place would mean "none" when something could not be read. The words may run over the art next to them. What could
     * not be read, and why, stands on the last page.
     */
    private void unread(Located mark, float x, float y) {
        ReportFont font = ReportFont.plain(REFERENCE_SIZE);
        float room = mark.has("width") ? mark.number("width", 0) * scaleX : toEdge(mark, x);
        place(FittedText.of(values.word("unread"), font, SMALLEST, font.size, room, UNLIMITED, false), font, mark, x, y, mark.text("anchor", "baseline"));
    }

    private void sign(Located mark, float x, float y) {
        ReportFont font = ReportFont.plain(mark.number("size", REFERENCE_SIZE) * scaleY);
        place(FittedText.of(PrintedAnswers.REMARK, font, font.size, font.size, UNLIMITED, UNLIMITED, false), font, mark, x, y, mark.text("anchor", "baseline"));
    }

    private float toEdge(Located mark, float x) {
        return switch (mark.text("align", "left")) {
            case "right" -> x;
            case "center" -> 2 * Math.min(x, width - x);
            default -> width - x;
        };
    }

    /** Draws the lines and tells whether all of them are on the paper. */
    private boolean place(FittedText text, ReportFont font, Located mark, float x, float y, String anchor) {
        int align = align(mark, "left");
        float ascent = font.ascent(text.size());
        float first = switch (anchor) {
            case "top" -> -ascent;
            case "bottom" -> text.height() - ascent;
            case "middle" -> text.height() / 2 - ascent;
            default -> 0;
        };
        double angle = Math.toRadians(mark.number("rotate", 0));
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        canvas.saveState();
        canvas.concatCTM(cos, sin, -sin, cos, x, y);
        for (int i = 0; i < text.lines().size(); i++) {
            line(canvas, align, Paper.phrase(text.lines().get(i), font.at(text.size())), text.lines().get(i), first - i * text.leading());
        }
        canvas.restoreState();
        float left = align == Element.ALIGN_LEFT ? 0 : align == Element.ALIGN_RIGHT ? -text.width() : -text.width() / 2;
        float low = first + ascent - text.height();
        taken(x, y, cos, sin, left, low, left + text.width(), first + ascent);
        return inside(x, y, cos, sin, left, first) && inside(x, y, cos, sin, left + text.width(), first)
                && inside(x, y, cos, sin, left, low) && inside(x, y, cos, sin, left + text.width(), low);
    }

    /** The part of the page that a turned box covers. */
    private void taken(float x, float y, float cos, float sin, float left, float low, float right, float high) {
        float wide = Math.abs(cos * (right - left)) + Math.abs(sin * (high - low));
        float tall = Math.abs(sin * (right - left)) + Math.abs(cos * (high - low));
        float middleX = x + cos * (left + right) / 2 - sin * (low + high) / 2;
        float middleY = y + sin * (left + right) / 2 + cos * (low + high) / 2;
        paper.taken(new FootLines.Area(middleX - wide / 2, middleY - tall / 2, middleX + wide / 2, middleY + tall / 2));
    }

    private static void line(PdfContentByte canvas, int align, Phrase phrase, String text, float y) {
        char[] characters = text.toCharArray();
        if (Bidi.requiresBidi(characters, 0, characters.length)) ColumnText.showTextAligned(canvas, align, phrase, 0, y, 0, PdfWriter.RUN_DIRECTION_DEFAULT, 0);
        else ColumnText.showTextAligned(canvas, align, phrase, 0, y, 0);
    }

    private boolean inside(float x, float y, float cos, float sin, float along, float up) {
        float pageX = x + along * cos - up * sin;
        float pageY = y + along * sin + up * cos;
        return pageX >= -EDGE && pageX <= width + EDGE && pageY >= -EDGE && pageY <= height + EDGE;
    }

    private void tick(Located mark, Row row, float x, float y) {
        float size = mark.number("size", 10) * scaleY;
        String symbol = mark.text("symbol", "check");
        boolean onPaper;
        if ("dot".equals(symbol) || "circle".equals(symbol)) {
            float middle = switch (mark.text("anchor", "baseline")) {
                case "top" -> y - size / 2;
                case "middle" -> y;
                default -> y + size / 2;
            };
            float centre = switch (mark.text("align", "left")) {
                case "right" -> x - size / 2;
                case "center" -> x;
                default -> x + size / 2;
            };
            canvas.saveState();
            canvas.setColorFill(ReportFont.colour(mark.text("colour", "#000000")));
            canvas.setColorStroke(ReportFont.colour(mark.text("colour", "#000000")));
            canvas.circle(centre, middle, size / 2);
            if ("dot".equals(symbol)) canvas.fill();
            else canvas.stroke();
            canvas.restoreState();
            paper.taken(new FootLines.Area(centre - size / 2, middle - size / 2, centre + size / 2, middle + size / 2));
            onPaper = centre >= 0 && centre <= width && middle >= 0 && middle <= height;
        } else {
            String drawn = switch (symbol) {
                case "cross" -> "\u2715";
                case "x" -> "X";
                default -> "\u2713";
            };
            ReportFont font = ReportFont.plain(size, ReportFont.colour(mark.text("colour", "#000000")));
            onPaper = place(FittedText.of(drawn, font, size, size, UNLIMITED, UNLIMITED, false), font, mark, x, y, mark.text("anchor", "baseline"));
        }
        Expression condition = values.expression(mark.at("when"));
        if (printed.isRemarked(condition, row)) sign(mark, x + size, y);
        if (onPaper && !PAPER.equals(ReportFont.colour(mark.text("colour", "#000000")))) printed.tick(mark.at("when").node(), condition, row);
    }

    private void stroke(Located mark, double weight, Runnable path) {
        canvas.saveState();
        canvas.setColorStroke(ReportFont.colour(mark.text("colour", "#000000")));
        canvas.setLineWidth(mark.number("weight", weight) * scaleY);
        path.run();
        canvas.restoreState();
    }

    /** x and y are the corner nearest to the origin. A box that is filled in under a condition is a mark like any other. */
    private void box(Located mark, Row row, float x, float y) {
        float wide = mark.number("width", 0) * scaleX;
        float high = mark.number("height", 0) * scaleY;
        float bottom = fromTop ? y - high : y;
        paper.taken(new FootLines.Area(x, bottom, x + wide, bottom + high));
        if (mark.has("fill")) {
            canvas.saveState();
            canvas.setColorFill(ReportFont.colour(mark.text("fill", "")));
            canvas.rectangle(x, bottom, wide, high);
            canvas.fill();
            canvas.restoreState();
        }
        if (mark.has("weight") ? mark.number("weight", 1) > 0 : mark.has("colour") || !mark.has("fill")) stroke(mark, 1, () -> {
            canvas.rectangle(x, bottom, wide, high);
            canvas.stroke();
        });
        boolean visible = mark.has("fill") && !PAPER.equals(ReportFont.colour(mark.text("fill", ""))) && x + wide > 0 && x < width && bottom + high > 0 && bottom < height;
        if (visible && mark.has("when")) printed.tick(mark.at("when").node(), values.expression(mark.at("when")), row);
    }

    private void plot(String id, ReportContext scope) {
        Located source = ChartPlot.source(values, id);
        float[] art = art(source);
        var plot = new ChartPlot(values, source, scope, printed);
        plot.draw(canvas, width / art[0], height / art[1], height);
        var area = area(source);
        float pad = (float) source.at("series").items().stream().mapToDouble(series -> series.number("size", 3)).max().orElse(0) * scaleY(source) / 2;
        plottedAreas.add(new FootLines.Area(Math.max(0, area.left() - pad), Math.max(0, area.bottom() - pad),
                Math.min(width, area.right() + pad), Math.min(height, area.top() + pad)));
        lack(source, plot.isUnread() && (values.unshown(source).isEmpty() || values.isUntold(source)));
        // Nobody can see on a chart that a point is missing, so the upper left corner has a sign for the list on the last page.
        if (!plot.notDrawn().isEmpty()) {
            sign(Located.NONE, area.left() + 2, area.top() - REFERENCE_SIZE);
        }
        continuation.notOnChart.addAll(plot.notDrawn());
    }

    private float[] art(Located plot) {
        return plot.has("background") ? artwork.size(plot.at("background")) : new float[] {width, height};
    }

    @SuppressWarnings("unchecked")
    private void rows(Located mark, ReportContext scope, Row outer, float shift) {
        Object found = values.evaluate(mark.at("from"), scope);
        if (found == ReportValues.UNREAD) {
            unread(mark, shift);
            return;
        }
        var rows = found == null ? List.<Map<String, Object>>of() : (List<Map<String, Object>>) found;
        String group = group(values.expression(mark.at("from")));
        List<Row> keys = group == null ? List.of() : printed.rows(group, scope.rows(group), rows);
        if (rows.isEmpty() && group != null && !printed.remarked(group).isEmpty()) mark.at("marks").items().stream().findFirst()
                .ifPresent(inner -> sign(inner, inner.number("x", 0) * scaleX, y(inner.number("y", 0) + shift)));
        int most = Math.min(mark.node().path("max").asInt(Integer.MAX_VALUE), onPaper(mark, rows.size(), shift));
        boolean refuse = "refuse".equals(mark.text("overflow", "continue"));
        // The last line of a full table says that there is more, so that nobody takes the table for all of them.
        if (rows.size() > most && most > 1 && !refuse) {
            most--;
            moreRows(mark, rows.size() - most, shift + most * mark.number("step", 0));
        }
        for (int i = 0; i < rows.size(); i++) {
            ReportContext inside = scope.inRow(rows.get(i), "row", group != null);
            if (i < most) draw(mark.at("marks"), inside, group == null ? outer : keys.get(i).inside(outer), shift + i * mark.number("step", 0));
            else if (refuse) continuation.refused.add(group == null ? mark.pointer() : group);
            // A row of answers that has no line on the paper is found missing in the end; a row of an operation is kept here.
            else if (group == null) continuation.keep(values.word("row", i + 1), mark.at("marks").items().stream().map(inner -> inWords(inner, inside))
                    .filter(text -> !text.isBlank()).collect(Collectors.joining(" \u00b7 ")));
        }
    }

    /** How many of these rows are on the paper from their first text to the last. The others are treated as rows beyond the end of the table. */
    private int onPaper(Located mark, int rows, float shift) {
        float step = mark.number("step", 0);
        for (int i = 0; i < rows; i++) {
            for (Located inner : mark.at("marks").items()) {
                if (!inner.has("y") || "line".equals(inner.text("kind", ""))) continue;
                float y = y(inner.number("y", 0) + shift + i * step);
                if (y < 0 || y > height) return i;
            }
        }
        return rows;
    }

    /** What a row says that has no line on the sheet. The compiler asks for words where a row has a tick. */
    private String inWords(Located mark, ReportContext scope) {
        Holds holds = values.holds(mark, "when", scope);
        if (holds == Holds.UNREAD) return values.word("unread");
        if (holds == Holds.NO) return "";
        return switch (mark.text("kind", "")) {
            case "text" -> values.text(mark.at("value"), scope);
            case "caption", "note" -> values.message(mark.at("text"), scope);
            default -> "";
        };
    }

    /** Writes how many rows follow behind the form, over the width of the texts of one row. */
    private void moreRows(Located mark, int count, float shift) {
        List<Located> texts = mark.at("marks").items().stream().filter(inner -> "text".equals(inner.text("kind", ""))).toList();
        if (texts.isEmpty()) return;
        Located first = texts.getFirst();
        float x = first.number("x", 0) * scaleX;
        float right = (float) texts.stream().mapToDouble(inner -> (inner.number("x", 0) + inner.number("width", 0)) * scaleX).max().orElse(x);
        ReportFont font = font(first, scaleY);
        float room = right > x ? right - x : toEdge(first, x);
        place(FittedText.of(values.word("moreRows", count), font, Math.min(font.size, SMALLEST), font.size, Math.max(room, 1), UNLIMITED, false), font,
                Located.NONE, x, y(first.number("y", 0) + shift), "baseline");
    }

    /** The repeating group that an expression lists, or null when the rows come from an operation. */
    static String group(Expression from) {
        Expression.Reference source = from.source();
        return source.kind() == Kind.GROUP ? source.name() : null;
    }
}
