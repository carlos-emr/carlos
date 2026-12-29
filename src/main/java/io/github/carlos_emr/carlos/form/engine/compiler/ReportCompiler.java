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
package io.github.carlos_emr.carlos.form.engine.compiler;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Choice;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.plan.Reports.Report;
import io.github.carlos_emr.carlos.form.engine.plan.Reports.Selection;
import io.github.carlos_emr.carlos.form.engine.report.RepeatedAnswers;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.awt.Dimension;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Checks reports and plots. A report has to account for every question, so a recorded answer is never left out silently. */
final class ReportCompiler {
    private static final int MAX_NESTED_ROWS = 2;
    private static final int LETTER_WIDTH = 612;
    private static final int LETTER_HEIGHT = 792;

    private final Checker check;
    private final Cursor file;
    private final CommandCompiler commands;
    private final AnswerNameValidator names;
    private final Set<String> plots = new HashSet<>();

    /** @param choices of yes or no questions, whose names on paper have to tell them apart */
    ReportCompiler(Checker check, Cursor file, CommandCompiler commands, List<Choice> choices) {
        this.check = check;
        this.file = file;
        this.commands = commands;
        names = new AnswerNameValidator(check, choices);
    }

    Reports compile() throws SpecException {
        for (var plot : file.at("plots").entries()) {
            plot(plot);
            plots.add(plot.key());
        }
        var reports = new LinkedHashMap<String, Report>();
        for (var report : file.at("reports").entries()) reports.put(report.key(), report(report));
        return new Reports(Collections.unmodifiableMap(reports), file.at("plots").node(), Collections.unmodifiableMap(check.compiled()));
    }

    private Report report(Cursor report) throws SpecException {
        var scope = check.scope();
        var title = check.message(report.at("title"), scope);
        for (var refusal : report.at("checks").entries()) {
            check.condition(refusal.at("refuseWhen"), scope);
            check.message(refusal.at("message"), scope);
        }
        for (var line : report.at("continuation").at("header").entries()) {
            check.message(line.at("label"), scope);
            check.shown(line.at("value"), scope);
        }
        check.message(report.at("continuation").at("title"), scope);
        for (var name : report.at("requires").entries()) {
            if (!scope.names().operations().containsKey(name.text())) throw name.unknown("operation");
            scope.names().read().use(name.text());
        }
        var paper = new OnPaper(new HashSet<>(), new HashSet<>(), new HashSet<>(), new ArrayList<>());
        var sheets = new HashSet<String>();
        for (var sheet : report.at("sheets").entries()) {
            if (!sheets.add(sheet.text("id", null))) throw sheet.at("id").error(Code.REFERENCE, "is used by two sheets");
            sheet(sheet, paper, report.at("font"), report);
        }
        paper.printed.addAll(RepeatedAnswers.ofValues(paper.values));
        paper.printed.addAll(paper.plain);
        var listed = unplaced(report.at("unplaced"), paper.plain, sheets);
        for (var question : scope.names().questions().keySet()) {
            if (!paper.printed.contains(question) && !paper.named.contains(question) && !listed.contains(question)) {
                throw report.error(Code.COVERAGE, "\"" + question + "\" is not repeated on the paper and not listed in \"unplaced\"");
            }
        }
        var selections = selections(report.at("selections"), sheets);
        var usual = report.at("defaultSelection");
        if (usual.exists() && !selections.containsKey(usual.text())) throw usual.unknown("selection of the report");
        return new Report(report.key(), title, report.text("file", report.key()), "current".equals(report.text("shows", "saved")), report.node(), selections);
    }

    private Set<String> unplaced(Cursor list, Set<String> plain, Set<String> sheets) throws SpecException {
        var listed = new HashSet<String>();
        for (var entry : list.entries()) {
            String item = check.question(entry.at("item")).linkId();
            if (plain.contains(item) || !listed.add(item)) throw entry.error(Code.COVERAGE, "\"" + item + "\" has a place on the paper or is listed twice");
            check.message(entry.at("label"), check.scope());
            check.condition(entry.at("when"), check.scope());
            if ("omit".equals(entry.text("print", "list")) && entry.text("reason", "").isBlank()) throw entry.error(Code.COVERAGE, "needs the reason why a recorded answer is left out");
            known(entry.at("sheets"), sheets);
        }
        names.validate(list);
        return listed;
    }

    private Map<String, Selection> selections(Cursor list, Set<String> sheets) throws SpecException {
        var result = new LinkedHashMap<String, Selection>();
        for (var entry : list.entries()) {
            known(entry.at("sheets"), sheets);
            result.put(entry.key(), new Selection(entry.key(), check.message(entry.at("label"), check.scope()), List.copyOf(entry.texts("sheets")),
                    check.condition(entry.at("when"), check.scope())));
        }
        return Collections.unmodifiableMap(result);
    }

    private static void known(Cursor names, Set<String> sheets) throws SpecException {
        for (var sheet : names.entries()) if (!sheets.contains(sheet.text())) throw sheet.unknown("sheet");
    }

    /**
     * What the sheets of a report do with the questions.
     *
     * @param printed repeated as they are, at least in some records
     * @param plain printed whenever they are recorded: the value of a text is this question and nothing else
     * @param named a text is about them; the renderer lists their answers when it does not repeat them
     * @param values shown values, which repeat a question alone or together, like the three parts of a date
     */
    private record OnPaper(Set<String> printed, Set<String> plain, Set<String> named, List<JsonNode> values) {
        /** A sign or fixed words that stand there only for one answer. */
        void sign(Cursor mark, Expression condition, PackageScope scope) {
            var read = new HashSet<String>();
            Checker.questions(condition, scope, read);
            if (read.size() == 1) printed.addAll(RepeatedAnswers.ofCondition(mark.at("when").node()));
        }
    }

    private static final double MIN_ANSWER_FONT_PT = 4.0;

    private void sheet(Cursor sheet, OnPaper paper, Cursor reportFont, Cursor report) throws SpecException {
        var scope = check.scope();
        check.condition(sheet.at("when"), scope);
        background(sheet.at("background"));
        Styles.rules(sheet.at("styles"));
        boolean marks = sheet.at("marks").exists();
        boolean body = sheet.at("body").exists();
        if (marks && body) throw sheet.error(Code.SCHEMA, "has either \"marks\" or \"body\"");
        if (marks) {
            double scaleY = scaleY(report, sheet);
            marks(sheet.at("marks"), scope, paper, 0, reportFont, scaleY);
            charts(sheet.at("marks"), "marks", size(sheet));
        } else if (body) {
            document(sheet);
            var nodes = new NodeCompiler(check, commands, plots);
            nodes.nodes(sheet.at("body"), new NodeCompiler.Place(scope, NodeCompiler.Use.PAPER, null, false));
            paper.plain.addAll(nodes.shown());
            charts(sheet.at("body"), "items", new Dimension(LETTER_WIDTH, LETTER_HEIGHT));
        } else {
            paper.plain.addAll(scope.names().questions().keySet());
        }
    }

    /** The document printer knows upright Letter paper only. A sheet that asks for anything else would come out differently without a word. */
    private static void document(Cursor sheet) throws SpecException {
        for (String property : List.of("background", "foot")) {
            if (sheet.at(property).exists()) throw sheet.at(property).error(Code.SCHEMA, "belongs to a sheet with \"marks\"");
        }
        var size = sheet.at("size");
        if (size.exists() && (size.node().get(0).asDouble() != LETTER_WIDTH || size.node().get(1).asDouble() != LETTER_HEIGHT)) {
            throw size.error(Code.SCHEMA, "is always [612, 792] with \"body\", because a document is printed on upright Letter paper; a sheet with \"marks\" can have any size");
        }
    }

    /** Size of a sheet with marks: its own, or the one of its art, which can also come from a chart. */
    private Dimension size(Cursor sheet) throws SpecException {
        var size = sheet.at("size");
        if (size.exists()) return new Dimension((int) Math.ceil(size.node().get(0).asDouble()), (int) Math.ceil(size.node().get(1).asDouble()));
        if (sheet.at("background").exists()) return art(sheet.at("background"));
        Cursor plotBackground = plotBackground(sheet);
        if (plotBackground != null) return art(plotBackground);
        return new Dimension(LETTER_WIDTH, LETTER_HEIGHT);
    }

    private Cursor plotBackground(Cursor sheet) {
        for (var mark : sheet.at("marks").entries()) {
            var background = file.at("plots").at(mark.text("plot", "")).at("background");
            if (background.exists()) return background;
        }
        return null;
    }

    /** Points per coordinate unit along Y on this marks sheet, matching {@code MarkSheet}. */
    private double scaleY(Cursor report, Cursor sheet) throws SpecException {
        if (!"px".equals(report.text("unit", "pt"))) return 1.0;
        Cursor background = sheet.at("background").exists() ? sheet.at("background") : plotBackground(sheet);
        double artHeight = background == null ? LETTER_HEIGHT : art(background).height;
        double height = sheet.at("size").exists() ? sheet.at("size").node().get(1).asDouble() : artHeight;
        double gridHeight = background != null && background.at("size").exists()
                ? background.at("size").node().get(1).asDouble()
                : artHeight;
        return gridHeight > 0.0 ? height / gridHeight : 1.0;
    }

    private Dimension art(Cursor background) throws SpecException {
        return check.size(background.at("asset"), background.node().path("page").asInt(1));
    }

    /** A chart without art of its own is measured on the sheet that it is drawn on. */
    private void charts(Cursor nodes, String inner, Dimension sheet) throws SpecException {
        for (var node : nodes.entries()) {
            charts(node.at(inner), inner, sheet);
            var plot = file.at("plots").at(node.text("plot", ""));
            if (plot.exists() && !plot.at("background").exists()) inside(plot, sheet);
        }
    }

    /** An axis that ends beside the paper is measured in other units than the paper. Its points would be drawn at a wrong place or not at all. */
    private static void inside(Cursor plot, Dimension paper) throws SpecException {
        inside(plot.at("x"), paper.width);
        inside(plot.at("y"), paper.height);
        var notices = plot.at("notices");
        if (!notices.exists()) return;
        boolean isBeside = isBeside(notices, "x", "width", plot.at("x"), paper.width);
        boolean isAboveOrBelow = isBeside(notices, "y", "height", plot.at("y"), paper.height);
        if (!isBeside && !isAboveOrBelow) throw notices.error(Code.LIMIT, "lies on the chart, whose points it would hide");
    }

    /** Whether the box for sentences ends before an axis begins, or begins behind it. */
    private static boolean isBeside(Cursor notices, String corner, String size, Cursor axis, int length) throws SpecException {
        double from = notices.at(corner).node().asDouble();
        double to = from + notices.at(size).node().asDouble();
        if (to > length) throw notices.at(size).error(Code.LIMIT, "ends beside the paper, which goes from 0 to " + length + " here");
        double first = axis.at("from").node().asDouble();
        double last = axis.at("to").node().asDouble();
        return to <= Math.min(first, last) || from >= Math.max(first, last);
    }

    private static void inside(Cursor axis, int length) throws SpecException {
        for (var end : List.of("from", "to")) {
            double place = axis.at(end).node().asDouble();
            if (place < 0 || place > length) throw axis.at(end).error(Code.LIMIT, "lies beside the paper, which goes from 0 to " + length + " here");
        }
    }

    private void background(Cursor background) throws SpecException {
        if (!background.exists()) return;
        var asset = check.asset(background.at("asset"), false);
        if (background.at("page").exists() && !asset.contentType().equals("application/pdf")) throw background.at("page").error(Code.TYPE, "belongs to a PDF file");
    }

    private void marks(Cursor marks, PackageScope scope, OnPaper paper, int depth, Cursor reportFont, double scaleY) throws SpecException {
        for (var mark : marks.entries()) {
            var condition = check.condition(mark.at("when"), scope);
            paper.named.addAll(check.questions(mark.at("item")));
            switch (mark.text("kind", "")) {
                case "text" -> {
                    check.shown(mark.at("value"), scope);
                    positive(mark.at("width"));
                    positive(mark.at("height"));
                    positive(mark.at("leading"));
                    positive(mark.at("minSize"));
                    double fontSize = mark.at("font").at("size").exists() ? mark.at("font").at("size").node().asDouble()
                            : reportFont.at("size").exists() ? reportFont.at("size").node().asDouble() : 10.0;
                    double scaledFontPt = fontSize * scaleY;
                    if (scaledFontPt + 1e-6 < MIN_ANSWER_FONT_PT) {
                        Cursor target = mark.at("font").at("size").exists() ? mark.at("font").at("size")
                                : reportFont.at("size").exists() ? reportFont.at("size") : mark;
                        throw target.error(Code.LIMIT, "is smaller than " + MIN_ANSWER_FONT_PT + " pt on paper");
                    }
                    double effectiveMinPt = scaledFontPt;
                    if (mark.at("minSize").exists()) {
                        double minSize = mark.at("minSize").node().asDouble();
                        if (minSize > fontSize) {
                            throw mark.at("minSize").error(Code.LIMIT, "is larger than the font size");
                        }
                        effectiveMinPt = minSize * scaleY;
                        if (effectiveMinPt + 1e-6 < MIN_ANSWER_FONT_PT) {
                            throw mark.at("minSize").error(Code.LIMIT, "is smaller than " + MIN_ANSWER_FONT_PT + " pt on paper");
                        }
                    }
                    if (mark.at("leading").exists() && mark.at("leading").node().asDouble() * scaleY + 1e-6 < effectiveMinPt * 0.8) {
                        throw mark.at("leading").error(Code.LIMIT, "is too tight for the smallest font size");
                    }
                    var value = mark.at("value").node();
                    paper.values.add(value);
                    if (value.path("item").isTextual() && condition == null) paper.plain.add(value.get("item").asText());
                    if (value.isTextual()) paper.sign(mark, condition, scope);
                }
                case "mark" -> {
                    positive(mark.at("size"));
                    paper.sign(mark, condition, scope);
                }
                case "line" -> positive(mark.at("weight"));
                case "box" -> {
                    positive(mark.at("width"));
                    positive(mark.at("height"));
                    nonNegative(mark.at("weight"));
                    paper.sign(mark, condition, scope);
                }
                case "caption" -> {
                    check.message(mark.at("text"), scope);
                    paper.sign(mark, condition, scope);
                }
                case "note" -> check.message(mark.at("text"), scope);
                case "plot" -> {
                    if (!plots.contains(mark.text("plot", null))) throw mark.at("plot").unknown("plot");
                }
                case "rows" -> {
                    if (depth == MAX_NESTED_ROWS) throw mark.error(Code.LIMIT, "Rows can stand in rows only once");
                    if (mark.at("step").node().asDouble() == 0.0) throw mark.at("step").error(Code.LIMIT, "must not be zero");
                    var inside = row(mark.at("from"), scope);
                    marks(mark.at("marks"), inside, paper, depth + 1, reportFont, scaleY);
                    if (Objects.equals(inside.group(), scope.group()) && !"refuse".equals(mark.text("overflow", "continue"))) inWords(mark.at("marks"));
                }
                default -> { }
            }
        }
    }

    private static void positive(Cursor value) throws SpecException {
        if (value.exists() && value.node().asDouble() <= 0.0) throw value.error(Code.LIMIT, "must be positive");
    }

    private static void nonNegative(Cursor value) throws SpecException {
        if (value.exists() && value.node().asDouble() < 0.0) throw value.error(Code.LIMIT, "must not be negative");
    }

    /**
     * A row of an operation that has no line on the sheet is continued in words. Nobody would miss a tick there, because it is no answer of
     * the form, so its meaning has to be a text or a caption.
     */
    private static void inWords(Cursor marks) throws SpecException {
        for (var mark : marks.entries()) {
            String kind = mark.text("kind", "");
            if ("mark".equals(kind) || "rows".equals(kind) || "plot".equals(kind) || ("box".equals(kind) || "line".equals(kind)) && mark.at("when").exists()) {
                throw mark.error(Code.COVERAGE, "is lost when the rows do not fit on the sheet. Print a text or a caption with this condition, or refuse the report with \"overflow\"");
            }
        }
    }

    /** Rows of a repeating group also give their answers as items of the same row. */
    private PackageScope row(Cursor from, PackageScope scope) throws SpecException {
        var rows = check.rows(from, scope);
        var inside = scope.with("row", scope.rowOf(rows));
        var source = rows.source();
        return source.kind() == io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind.GROUP ? inside.inside(source.name()) : inside;
    }

    private void plot(Cursor plot) throws SpecException {
        var scope = check.scope();
        check.message(plot.at("title"), scope);
        background(plot.at("background"));
        for (var axis : List.of(plot.at("x"), plot.at("y"))) {
            check.message(axis.at("label"), scope);
            for (var end : List.of("min", "max")) coordinate(axis, axis.at(end));
            if (sameCoordinate(axis.at("min").node(), axis.at("max").node()) || sameCoordinate(axis.at("from").node(), axis.at("to").node())) {
                throw axis.error(Code.SCHEMA, "has no length");
            }
        }
        if (plot.at("background").exists()) inside(plot, art(plot.at("background")));
        for (var outside : plot.at("outside").entries()) {
            for (var corner : outside.at("area").entries()) {
                var ends = corner.entries();
                coordinate(plot.at("x"), ends.getFirst());
                coordinate(plot.at("y"), ends.getLast());
            }
        }
        for (var series : plot.at("series").entries()) {
            check.message(series.at("label"), scope);
            var points = series.at("points");
            if (points.node().isArray()) {
                for (var point : points.entries()) point(plot, point, scope);
            } else {
                point(plot, points, row(points.at("from"), scope));
            }
        }
    }

    /** Numeric endpoints compare by value so 0 and 0.0 are equal. */
    private static boolean sameCoordinate(JsonNode first, JsonNode second) {
        if (first.isNumber() && second.isNumber()) return first.decimalValue().compareTo(second.decimalValue()) == 0;
        return first.equals(second);
    }

    /** A date axis has dates, any other axis has numbers. */
    private static void coordinate(Cursor axis, Cursor value) throws SpecException {
        boolean date = "date".equals(axis.text("type", "decimal"));
        if (value.node().isTextual() != date) throw value.error(Code.TYPE, date ? "is a number, but the axis has dates" : "is a date, but the axis has numbers");
        if (!date) return;
        try {
            LocalDate.parse(value.text());
        } catch (DateTimeParseException invalid) {
            throw value.error(Code.TYPE, "is no date");
        }
    }

    private void point(Cursor plot, Cursor point, PackageScope scope) throws SpecException {
        for (var name : List.of("x", "y")) {
            var type = "date".equals(plot.at(name).text("type", "decimal")) ? ValueType.DATE : ValueType.DECIMAL;
            check.expression(point.at(name), scope, type);
        }
        check.condition(point.at("when"), scope);
        check.message(point.at("label"), scope);
    }
}
