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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.plan.Reports.Report;
import io.github.carlos_emr.carlos.form.engine.plan.Reports.Selection;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks reports and plots. A report has to account for every question, so a recorded answer is never left out silently. */
final class ReportCompiler {
    private static final int MAX_NESTED_ROWS = 2;

    private final Checker check;
    private final Cursor file;
    private final CommandCompiler commands;
    /** Questions that each plot shows. */
    private final Map<String, Set<String>> plots = new HashMap<>();

    ReportCompiler(Checker check, Cursor file, CommandCompiler commands) {
        this.check = check;
        this.file = file;
        this.commands = commands;
    }

    Reports compile() throws SpecException {
        for (var plot : file.at("plots").entries()) plots.put(plot.key(), plot(plot));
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
        var printed = new HashSet<String>();
        var sheets = new HashSet<String>();
        for (var sheet : report.at("sheets").entries()) {
            if (!sheets.add(sheet.text("id", null))) throw sheet.at("id").error(Code.REFERENCE, "is used by two sheets");
            sheet(sheet, printed);
        }
        unplaced(report.at("unplaced"), printed, sheets);
        for (var question : scope.names().questions().keySet()) {
            if (!printed.contains(question)) throw report.error(Code.COVERAGE, "\"" + question + "\" is neither printed nor listed in \"unplaced\"");
        }
        return new Report(report.key(), title, report.text("file", report.key()), "current".equals(report.text("shows", "saved")), report.node(),
                selections(report.at("selections"), sheets));
    }

    private void unplaced(Cursor list, Set<String> printed, Set<String> sheets) throws SpecException {
        for (var entry : list.entries()) {
            String item = check.question(entry.at("item")).linkId();
            if (!printed.add(item)) throw entry.error(Code.COVERAGE, "\"" + item + "\" has a place on the paper or is listed twice");
            check.message(entry.at("label"), check.scope());
            if ("omit".equals(entry.text("print", "list")) && entry.text("reason", "").isBlank()) throw entry.error(Code.COVERAGE, "needs the reason why a recorded answer is left out");
            known(entry.at("sheets"), sheets);
        }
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

    private void sheet(Cursor sheet, Set<String> printed) throws SpecException {
        var scope = check.scope();
        check.condition(sheet.at("when"), scope);
        background(sheet.at("background"));
        Styles.rules(sheet.at("styles"));
        boolean marks = sheet.at("marks").exists();
        boolean body = sheet.at("body").exists();
        if (marks && body) throw sheet.error(Code.SCHEMA, "has either \"marks\" or \"body\"");
        if (marks) {
            marks(sheet.at("marks"), scope, printed, 0);
        } else if (body) {
            var nodes = new NodeCompiler(check, commands, plots.keySet());
            nodes.nodes(sheet.at("body"), new NodeCompiler.Place(scope, NodeCompiler.Use.PAPER, null, false));
            printed.addAll(nodes.shown());
        } else {
            printed.addAll(scope.names().questions().keySet());
        }
    }

    private void background(Cursor background) throws SpecException {
        if (!background.exists()) return;
        var asset = check.asset(background.at("asset"), false);
        if (background.at("page").exists() && !asset.contentType().equals("application/pdf")) throw background.at("page").error(Code.TYPE, "belongs to a PDF file");
    }

    private void marks(Cursor marks, PackageScope scope, Set<String> printed, int depth) throws SpecException {
        for (var mark : marks.entries()) {
            Checker.questions(check.condition(mark.at("when"), scope), scope, printed);
            printed.addAll(check.questions(mark.at("item")));
            switch (mark.text("kind", "")) {
                case "text" -> Checker.questions(check.shown(mark.at("value"), scope), scope, printed);
                case "caption" -> check.message(mark.at("text"), scope);
                case "plot" -> {
                    var shown = plots.get(mark.text("plot", null));
                    if (shown == null) throw mark.at("plot").unknown("plot");
                    printed.addAll(shown);
                }
                case "rows" -> {
                    if (depth == MAX_NESTED_ROWS) throw mark.error(Code.LIMIT, "Rows can stand in rows only once");
                    marks(mark.at("marks"), row(mark.at("from"), scope), printed, depth + 1);
                }
                default -> { }
            }
        }
    }

    /** Rows of a repeating group also give their answers as items of the same row. */
    private PackageScope row(Cursor from, PackageScope scope) throws SpecException {
        var rows = check.rows(from, scope);
        var inside = scope.with("row", scope.rowOf(rows));
        for (var reference : rows.references()) {
            if (reference.kind() == io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind.GROUP) return inside.inside(reference.name());
        }
        return inside;
    }

    /** @return questions that the plot shows */
    private Set<String> plot(Cursor plot) throws SpecException {
        var scope = check.scope();
        var shown = new HashSet<String>();
        check.message(plot.at("title"), scope);
        background(plot.at("background"));
        for (var axis : List.of(plot.at("x"), plot.at("y"))) {
            check.message(axis.at("label"), scope);
            for (var end : List.of("min", "max")) coordinate(axis, axis.at(end));
            if (axis.at("min").node().equals(axis.at("max").node()) || axis.at("from").node().equals(axis.at("to").node())) throw axis.error(Code.SCHEMA, "has no length");
        }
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
                for (var point : points.entries()) point(plot, point, scope, shown);
            } else {
                point(plot, points, row(points.at("from"), scope), shown);
                Checker.questions(check.rows(points.at("from"), scope), scope, shown);
            }
        }
        return shown;
    }

    /** A date stands on a date axis only. */
    private static void coordinate(Cursor axis, Cursor value) throws SpecException {
        if (!value.node().isTextual()) return;
        if (!"date".equals(axis.text("type", "decimal"))) throw value.error(Code.TYPE, "is a date, but the axis is decimal");
        try {
            LocalDate.parse(value.text());
        } catch (DateTimeParseException invalid) {
            throw value.error(Code.TYPE, "is no date");
        }
    }

    private void point(Cursor plot, Cursor point, PackageScope scope, Set<String> shown) throws SpecException {
        for (var name : List.of("x", "y")) {
            var type = "date".equals(plot.at(name).text("type", "decimal")) ? ValueType.DATE : ValueType.DECIMAL;
            Checker.questions(check.expression(point.at(name), scope, type), scope, shown);
        }
        check.message(point.at("label"), scope);
    }
}
