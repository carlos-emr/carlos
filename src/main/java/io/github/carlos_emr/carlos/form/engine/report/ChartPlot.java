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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import io.github.carlos_emr.carlos.form.engine.report.ReportValues.Holds;
import java.awt.Color;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import org.openpdf.text.pdf.PdfContentByte;

/**
 * Points of a plot on its page art. Positions are measured from the top left corner of the art, as the browser does with the
 * same definition. A value that the printed chart does not cover is never drawn at another place; it is reported instead.
 */
final class ChartPlot {
    private record Point(double x, double y) { }

    private record Series(Located source, List<Point> points) { }

    private final ReportValues values;
    private final Located plot;
    private final List<Series> series = new ArrayList<>();
    private final List<Continuation.Entry> notDrawn = new ArrayList<>();
    private boolean unread;

    static Located source(ReportValues values, String id) {
        return new Located(values.plan().reports().plots(), "/plots").at(id);
    }

    @SuppressWarnings("unchecked")
    ChartPlot(ReportValues values, Located plot, ReportContext scope, PrintedAnswers printed) {
        this.values = values;
        this.plot = plot;
        for (Located source : plot.at("series").items()) {
            var points = new ArrayList<Point>();
            series.add(new Series(source, points));
            Located wanted = source.at("points");
            if (wanted.node().isArray()) {
                for (Located point : wanted.items()) add(points, source, point, new RecordedValue(values, printed, scope, null), 0);
                continue;
            }
            Object rows = values.evaluate(wanted.at("from"), scope);
            if (rows == ReportValues.UNREAD) {
                unread = true;
                continue;
            }
            var found = rows == null ? List.<Map<String, Object>>of() : (List<Map<String, Object>>) rows;
            String group = MarkSheet.group(values.expression(wanted.at("from")));
            List<Row> keys = group == null ? List.of() : printed.rows(group, scope.rows(group), found);
            for (int i = 0; i < found.size(); i++) {
                add(points, source, wanted, new RecordedValue(values, printed, scope.inRow(found.get(i), "row", group != null), group == null ? null : keys.get(i)), i + 1);
            }
        }
    }

    /** Whether something is missing because it could not be read. */
    boolean isUnread() {
        return unread;
    }

    List<Continuation.Entry> notDrawn() {
        return notDrawn;
    }

    /**
     * A null in {@code points} interrupts a joined line: the gap of a visit without a value is part of the finding. A point whose
     * {@code when} does not hold belongs to another chart, so this one neither draws nor names it.
     */
    private void add(List<Point> points, Located source, Located point, RecordedValue recorded, int row) {
        ReportContext scope = recorded.scope();
        Holds belongs = values.holds(point, "when", scope);
        unread |= belongs == Holds.UNREAD;
        if (belongs != Holds.YES) return;
        Object x = values.evaluate(point.at("x"), scope);
        Object y = values.evaluate(point.at("y"), scope);
        unread |= x == ReportValues.UNREAD || y == ReportValues.UNREAD;
        if (y == null && !recorded.isKnown(values.expression(point.at("y")))) {
            points.add(null);
            return;
        }
        Double across = position(plot.at("x"), x);
        Double up = position(plot.at("y"), y);
        if (across != null && up != null && !outside(across, up)) {
            points.add(new Point(across, up));
            return;
        }
        points.add(null);
        String name = values.message(point.at("label"), scope);
        var label = new ArrayList<String>(List.of(values.message(plot.at("title"), scope), values.message(source.at("label"), scope),
                row == 0 || !name.isBlank() ? name : values.word("row", row)));
        label.removeIf(String::isBlank);
        notDrawn.add(new Continuation.Entry("", String.join(" \u00b7 ", label), axis("x", x, point, recorded) + ", " + axis("y", y, point, recorded)));
    }

    private String axis(String name, Object value, Located point, RecordedValue recorded) {
        String label = values.message(plot.at(name).at("label"), recorded.scope());
        String text = switch (value) {
            case null -> {
                Expression read = values.expression(point.at(name));
                if (!recorded.isKnown(read)) yield values.word("missing");
                String known = recorded.text(read);
                yield known.isEmpty() ? values.word("unusable") : known + " (" + values.word("unusable") + ")";
            }
            // A calculation may end in many digits. A recorded number is shown as it is.
            case BigDecimal number -> values.text(asWritten(number, point.at(name), recorded.scope()).orElse(number.scale() > 2 ? number.setScale(2, RoundingMode.HALF_UP) : number));
            default -> values.text(value);
        };
        return (label.isBlank() ? name : label) + " " + text;
    }

    /** The recorded number with this value, with the digits that somebody wrote: 0.1250 comes out of a calculation as 0.125. */
    private Optional<BigDecimal> asWritten(BigDecimal number, Located coordinate, ReportContext scope) {
        return values.expression(coordinate).references().stream().filter(reference -> PrintedAnswers.ANSWERS.contains(reference.kind())).map(Expression.Reference::name)
                .map(scope::item).filter(BigDecimal.class::isInstance).map(BigDecimal.class::cast).filter(answer -> answer.compareTo(number) == 0).findFirst();
    }

    /** Position in the values of the axis, or null when the value is missing or beyond the axis. */
    private static Double position(Located axis, Object value) {
        double position;
        if (value instanceof BigDecimal number && !"date".equals(axis.text("type", "decimal"))) position = number.doubleValue();
        else if (value instanceof LocalDate date && "date".equals(axis.text("type", "decimal"))) position = date.toEpochDay();
        else return null;
        double first = bound(axis.node().path("min"));
        double last = bound(axis.node().path("max"));
        return position >= Math.min(first, last) && position <= Math.max(first, last) ? position : null;
    }

    private static double bound(JsonNode value) {
        return value.isTextual() ? LocalDate.parse(value.asText()).toEpochDay() : value.asDouble();
    }

    /** Even-odd rule. A point on the edge of an area counts as outside the chart. */
    private boolean outside(double x, double y) {
        for (JsonNode outside : plot.node().path("outside")) {
            JsonNode area = outside.path("area");
            boolean within = false;
            for (int i = 0, j = area.size() - 1; i < area.size(); j = i++) {
                double xi = bound(area.get(i).get(0));
                double yi = bound(area.get(i).get(1));
                double xj = bound(area.get(j).get(0));
                double yj = bound(area.get(j).get(1));
                double cross = (x - xi) * (yj - yi) - (y - yi) * (xj - xi);
                if (Math.abs(cross) < 1e-9 && x >= Math.min(xi, xj) && x <= Math.max(xi, xj) && y >= Math.min(yi, yj) && y <= Math.max(yi, yj)) return true;
                if (yi > y != yj > y && x < (xj - xi) * (y - yi) / (yj - yi) + xi) within = !within;
            }
            if (within) return true;
        }
        return false;
    }

    /** Places on the art by series, in points from its upper left corner; null where a joined line is interrupted. */
    List<List<float[]>> places() {
        return series.stream().map(each -> each.points().stream().map(point -> point == null ? null : new float[] {place("x", point.x()), place("y", point.y())}).toList()).toList();
    }

    void draw(PdfContentByte canvas, float scaleX, float scaleY, float height) {
        var places = places().iterator();
        for (Series drawn : series) {
            float size = drawn.source().number("size", 3) * scaleY;
            Color colour = ReportFont.colour(drawn.source().text("colour", "#000000"));
            canvas.saveState();
            canvas.setColorStroke(colour);
            canvas.setColorFill(colour);
            canvas.setLineWidth(1);
            float[] last = null;
            for (float[] place : places.next()) {
                float[] here = place == null ? null : new float[] {place[0] * scaleX, height - place[1] * scaleY};
                if (here != null) {
                    if (last != null && drawn.source().flag("join", false)) {
                        canvas.moveTo(last[0], last[1]);
                        canvas.lineTo(here[0], here[1]);
                        canvas.stroke();
                    }
                    symbol(canvas, drawn.source().text("symbol", "dot"), here[0], here[1], size / 2);
                }
                last = here;
            }
            canvas.restoreState();
        }
    }

    private float place(String name, double value) {
        JsonNode axis = plot.node().get(name);
        double min = bound(axis.get("min"));
        double from = axis.get("from").asDouble();
        return (float) (from + (value - min) * (axis.get("to").asDouble() - from) / (bound(axis.get("max")) - min));
    }

    private static void symbol(PdfContentByte canvas, String symbol, float x, float y, float half) {
        switch (symbol) {
            case "cross" -> {
                canvas.moveTo(x - half, y - half);
                canvas.lineTo(x + half, y + half);
                canvas.moveTo(x - half, y + half);
                canvas.lineTo(x + half, y - half);
                canvas.stroke();
            }
            case "plus" -> {
                canvas.moveTo(x - half, y);
                canvas.lineTo(x + half, y);
                canvas.moveTo(x, y - half);
                canvas.lineTo(x, y + half);
                canvas.stroke();
            }
            case "circle" -> {
                canvas.circle(x, y, half);
                canvas.stroke();
            }
            case "square" -> {
                canvas.rectangle(x - half, y - half, 2 * half, 2 * half);
                canvas.stroke();
            }
            default -> {
                canvas.circle(x, y, half);
                canvas.fill();
            }
        }
    }
}
