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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Native WHO templates, selected rows and all usable observations in recorded slot order. */
final class NativeGrowthPdf {
    private static final String LENGTH = "length";
    private static final String STATURE = "stature";
    private static final String HEAD_CIRCUMFERENCE = "headCirc";
    private static final String WEIGHT = "weight";
    private static final String COMMENT = "comment";
    private static final String BIRTH_DATE = "dateOfBirth";
    private static final String PRINT_SUFFIX = "Print";
    private static final String FIRST_GRAPHIC = "Graphic";
    private static final String SECOND_GRAPHIC = "Graphic2";

    private NativeGrowthPdf() {}

    record Report(String template, String fields, List<Series> plots, List<String> columns, int start, int count) {}

    record Series(String settings, String horizontal, String vertical) {}

    record Point(float x, float y) {}

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("age", "Age"), Map.entry("date", "Date"), Map.entry(LENGTH, "Length (cm)"),
            Map.entry(HEAD_CIRCUMFERENCE, "Head circumference (cm)"), Map.entry(STATURE, "Stature (cm)"),
            Map.entry(WEIGHT, "Weight (kg)"), Map.entry("bmi", "BMI"), Map.entry(COMMENT, "Comment"),
            Map.entry("patientName", "Name"), Map.entry(BIRTH_DATE, "Birth date"), Map.entry("recordNo", "Record"),
            Map.entry("gestationalAge", "Gestation"), Map.entry("motherStature", "Mother's height"),
            Map.entry("fatherStature", "Father's height"));

    static Report report(NativeRowForm form, String sex, String selection) throws IOException {
        if (selection == null || !NativeGrowthWorkflow.selections(form).contains(selection)) {
            throw new IllegalArgumentException("Choose a growth report");
        }
        String reference = switch (sex) {
            case "F" -> "Girl";
            case "M" -> "Boy";
            default -> throw new IOException("A known sex is required for a growth reference");
        };
        String prefix = "growthChart" + reference;
        int group = selection.charAt(selection.length() - 1) - '1';
        return switch (selection.substring(0, selection.length() - 1)) {
            case STATURE -> new Report(prefix + "StatureWeight", prefix + PRINT_SUFFIX,
                    List.of(new Series(prefix + FIRST_GRAPHIC, "age", STATURE),
                            new Series(prefix + SECOND_GRAPHIC, "age", WEIGHT)),
                    List.of("date", "age", STATURE, WEIGHT, COMMENT), group * 7 + 1, 7);
            case "bmi" -> new Report(prefix + "BMI", prefix + "BMIPrint",
                    List.of(new Series(prefix + "GraphicBMI", "age", "bmi")),
                    List.of("date", "age", STATURE, WEIGHT, "bmi", COMMENT), group * 7 + 1, 7);
            case LENGTH -> {
                String name = "growth" + reference + "Length0_36";
                yield new Report(name, name + PRINT_SUFFIX, List.of(new Series(name + FIRST_GRAPHIC, "age", LENGTH),
                        new Series(name + SECOND_GRAPHIC, "age", WEIGHT)),
                        List.of("date", "age", LENGTH, WEIGHT, COMMENT), group * 10 + 1, 10);
            }
            case "head" -> {
                String name = "growth" + reference + "Head0_36";
                yield new Report(name, name + PRINT_SUFFIX, List.of(new Series(name + FIRST_GRAPHIC, "age", HEAD_CIRCUMFERENCE),
                        new Series(name + SECOND_GRAPHIC, LENGTH, WEIGHT)),
                        List.of("date", "age", LENGTH, WEIGHT, HEAD_CIRCUMFERENCE, COMMENT), group * 5 + 1, 5);
            }
            default -> throw new IOException("Growth report unavailable");
        };
    }

    private static Properties properties(String name) throws IOException {
        var settings = new Properties();
        try (var source = NativeRowPdf.resource(name + ".txt")) {
            settings.load(source);
        }
        return settings;
    }

    /** Coordinates in template points measured from the top-left, as in the native graph files. */
    record Axes(float x, float y, float width, float height, float minX, float maxX, float minY, float maxY) {
        static Axes load(Properties graph) throws IOException {
            return new Axes(number(graph, "__origX"), number(graph, "__origY"),
                    number(graph, "__nMaxPixX"), number(graph, "__nMaxPixY"),
                    number(graph, "__fStartX"), number(graph, "__fEndX"),
                    number(graph, "__fStartY"), number(graph, "__fEndY"));
        }

        private static float number(Properties graph, String key) throws IOException {
            String value = graph.getProperty(key, "").trim();
            if (!value.matches("\\d+(?:[.]\\d+)?")) throw new IOException("Missing growth axis");
            return Float.parseFloat(value);
        }

        Point map(double horizontal, double vertical) {
            if (!Double.isFinite(horizontal) || !Double.isFinite(vertical) || horizontal < minX || horizontal > maxX
                    || vertical < minY || vertical > maxY) return null;
            return new Point((float) (x + (horizontal - minX) * width / (maxX - minX)),
                    (float) (y - (vertical - minY) * height / (maxY - minY)));
        }
    }

    /** Never draw into the table cut-outs. The WHO 2–19 years template ends weight-for-age at ten. */
    static boolean onGrid(Series series, Point point, double horizontal, boolean infant) {
        if (point == null) return false;
        if (!infant && WEIGHT.equals(series.vertical())) return horizontal <= 10;
        if ("bmi".equals(series.vertical())) return point.x() >= 384 || point.y() >= 246;
        if (STATURE.equals(series.vertical())) return point.x() < 335 || point.y() <= 602;
        return onInfantGrid(series, point);
    }

    private static boolean onInfantGrid(Series series, Point point) {
        // Endpoints of the separating grid lines on the two original WHO head/weight templates.
        boolean boy = series.settings().startsWith("growthBoy");
        float slope = (point.x() - 124.8f) * 132.6f / 393.2f;
        if (LENGTH.equals(series.horizontal())) {
            return (point.x() < 265 || point.y() < 625) && point.y() >= (boy ? 380.7f : 369.8f) - slope;
        }
        if (HEAD_CIRCUMFERENCE.equals(series.vertical())) return point.y() <= (boy ? 368.2f : 363.8f) - slope;
        return point.x() < 255 || point.y() <= 592;
    }

    private static String answer(NativeRowSnapshot row, String key) {
        String value = row.raw().get(key);
        if (value == null) return "";
        return key.startsWith("date_") ? row.displayDate(value) : value;
    }

    private static void plot(PdfContentByte canvas, Series series, NativeRowSnapshot row,
                             StringBuilder appendix) throws IOException {
        var graph = properties(series.settings());
        var axes = Axes.load(graph);
        boolean infant = row.form() == NativeRowForm.GROWTH_INFANT;
        canvas.saveState();
        canvas.setLineWidth(1.5f);
        canvas.setRGBColorStroke(0, 0, 0);
        var grid = new Grid(series, graph, axes, infant);
        for (int slot = 1; slot <= NativeGrowthWorkflow.slots(infant); slot++) {
            plotObservation(canvas, row, appendix, grid, slot);
        }
        canvas.restoreState();
    }

    private record Grid(Series series, Properties graph, Axes axes, boolean infant) {}

    private static void plotObservation(PdfContentByte canvas, NativeRowSnapshot row, StringBuilder appendix,
                                         Grid grid, int slot) throws IOException {
        Series series = grid.series();
        boolean infant = grid.infant();
        String xKey = series.horizontal() + "_" + slot;
        String yKey = series.vertical() + "_" + slot;
        if (!yKey.equals(grid.graph().getProperty(xKey, "").trim())) throw new IOException("Unexpected growth axis mapping");
        String x = answer(row, xKey);
        String y = answer(row, yKey);
        if (y.isEmpty()) return;
        String age = answer(row, "age_" + slot);
        boolean numeric = !x.isEmpty() && NativeGrowthWorkflow.valid(xKey, x) && NativeGrowthWorkflow.valid(yKey, y);
        boolean outside = infant && !age.isEmpty() && (!NativeGrowthWorkflow.valid("age_" + slot, age)
                || Double.parseDouble(age) > 24);
        double horizontal = numeric ? Double.parseDouble(x) : Double.NaN;
        Point point = numeric ? grid.axes().map(horizontal, Double.parseDouble(y)) : null;
        if (outside || !onGrid(series, point, horizontal, infant)) {
            appendix.append("Row ").append(slot).append(" not plotted (")
                    .append(numeric ? "outside the reference grid" : "missing or invalid measurement")
                    .append("). ").append(LABELS.get(series.horizontal())).append(" = ")
                    .append(x.isEmpty() ? "missing" : x).append(", ")
                    .append(LABELS.get(series.vertical())).append(" = ").append(y).append('\n');
            return;
        }
        // Deliberately retain separate observations with the same age or length.
        canvas.circle(point.x(), 792 - point.y(), 1.5f);
        canvas.stroke();
    }

    private static float right(String field, float x, Report report) {
        if (BIRTH_DATE.equals(field)) return 477;
        if ("patientName".equals(field) || "recordNo".equals(field)) return 572;
        if ("motherStature".equals(field) || "fatherStature".equals(field)) return x + 105;
        if ("gestationalAge".equals(field)) return x + 50;
        if (report.columns().contains("bmi")) return switch (field) {
            case "date" -> 117;
            case "age" -> 163;
            case WEIGHT -> 211;
            case STATURE -> 257;
            case "bmi" -> 305;
            default -> 381;
        };
        return switch (field) {
            case "date" -> 383;
            case "age" -> 431;
            case STATURE -> 478;
            case WEIGHT -> 525;
            default -> 570;
        };
    }

    private static void fields(PdfContentByte canvas, Report report, NativeRowSnapshot row,
                               BaseFont face, StringBuilder appendix) throws IOException {
        var settings = properties(report.fields());
        var mapped = new HashSet<String>();
        for (String key : settings.stringPropertyNames()) {
            Label label = label(key, report);
            if (label == null) continue;
            String field = label.field();
            int slot = label.slot();
            String source = slot == 0 ? key : field + "_" + slot;
            mapped.add(source);
            String value = BIRTH_DATE.equals(source) ? row.details().getOrDefault("birthDate", "") : answer(row, source);
            if (!value.isEmpty()) {
                drawLabel(canvas, face, appendix, report, label, value, settings.getProperty(key));
            }
        }
        appendUnmapped(report, row, mapped, appendix);
    }

    private static void appendUnmapped(Report report, NativeRowSnapshot row, Set<String> mapped, StringBuilder appendix) {
        // The 0–36 length template has nine physical lines for each ten-observation print section.
        for (int slot = report.start(); slot < report.start() + report.count(); slot++) {
            for (String field : report.columns()) {
                String key = field + "_" + slot;
                String value = answer(row, key);
                if (!mapped.contains(key) && !value.isEmpty()) {
                    appendix.append("Row ").append(slot).append(' ').append(LABELS.get(field)).append(" = ")
                            .append(value).append('\n');
                }
            }
        }
    }

    private record Label(String field, int slot) {}

    private static Label label(String key, Report report) throws IOException {
        String[] parts = key.split("_", 2);
        String field = parts[0];
        if (!LABELS.containsKey(field)) throw new IOException("Unknown growth report field");
        int slot = 0;
        if (parts.length == 2) {
            int local = Integer.parseInt(parts[1]);
            if (local > report.count()) return null;
            if (local < 1 || !report.columns().contains(field)) throw new IOException("Invalid measurement row");
            slot = report.start() + local - 1;
        }
        return new Label(field, slot);
    }

    private static void drawLabel(PdfContentByte canvas, BaseFont face, StringBuilder appendix, Report report,
                                  Label label, String value, String setting) throws IOException {
        String field = label.field();
        int slot = label.slot();
        String[] spec = Arrays.stream(setting.split(",")).map(String::trim).toArray(String[]::new);
        if (spec.length != 6 && spec.length != 10) throw new IOException("Invalid growth label layout");
        float x = Float.parseFloat(spec[1]);
        float y = Float.parseFloat(spec[2]);
        float size = Float.parseFloat(spec[5]);
        boolean box = spec.length == 10;
        float right = box ? Float.parseFloat(spec[7]) : right(field, x, report);
        var font = new Font(face, size);
        float width = ColumnText.getWidth(PdfFonts.phrase(value, font));
        if (value.contains("\n") || value.contains("\r") || width > right - x - 1) {
            appendix.append(slot == 0 ? "" : "Row " + slot + " ").append(LABELS.get(field)).append(" = ")
                    .append(value).append('\n');
            value = "*";
        }
        PdfFonts.showTextAligned(canvas, box ? PdfContentByte.ALIGN_CENTER : PdfContentByte.ALIGN_LEFT,
                value, font, box ? (x + right) / 2 : x, 792 - y - (box ? size : 0), 0);
    }

    private static void continuation(PdfStamper stamper, NativeRowSnapshot row,
                                     StringBuilder notes, BaseFont face) throws IOException {
        if (notes.isEmpty()) return;
        var font = new Font(face, 10f);
        PdfFonts.showTextAligned(stamper.getOverContent(1), PdfContentByte.ALIGN_LEFT,
                "See following page for additional measurements, graph notes or * entries.",
                new Font(face, 8f), 72, 18, 0);
        var text = new ColumnText(null);
        text.setText(PdfFonts.phrase(13, notes.toString(), font));
        int page = 1;
        do {
            stamper.insertPage(++page, PageSize.LETTER);
            var canvas = stamper.getOverContent(page);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, "Growth chart  /  Age in " + (row.form() == NativeRowForm.GROWTH_INFANT ? "months" : "years")
                    + "  /  Patient " + row.patient()
                    + "  /  Page " + page, font, 50, 753, 0);
            text.setCanvas(canvas);
            text.setSimpleColumn(50, 40, 558, 727, 13, PdfContentByte.ALIGN_LEFT);
            int status = text.go();
            if (!ColumnText.hasMoreText(status)) break;
            if (text.getLinesWritten() == 0) throw new IOException("Cannot lay out growth chart continuation");
        } while (true);
    }

    static byte[] render(NativeRowSnapshot row, String selection) throws IOException {
        var report = report(row.form(), row.details().getOrDefault("sex", ""), selection);
        var output = new ByteArrayOutputStream();
        try (var source = NativeRowPdf.resource(report.template() + ".pdf"); var reader = new PdfReader(source)) {
            var page = reader.getPageSize(1);
            if (reader.getNumberOfPages() != 1 || reader.getPageRotation(1) != 0
                    || Math.abs(page.getWidth() - 612) > .01 || Math.abs(page.getHeight() - 792) > .01) {
                throw new IOException("Invalid growth template");
            }
            var face = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            var notes = new StringBuilder();
            try (var stamper = new PdfStamper(reader, output)) {
                var canvas = stamper.getOverContent(1);
                if (row.form() == NativeRowForm.GROWTH_INFANT && !answer(row, "edc").isBlank()) {
                    notes.append("Estimated due date for corrected age: ").append(answer(row, "edc")).append('\n');
                }
                fields(canvas, report, row, face, notes);
                for (var series : report.plots()) plot(canvas, series, row, notes);
                continuation(stamper, row, notes, face);
            }
        } catch (RuntimeException _) {
            throw new IOException("Invalid bundled growth report");
        }
        return output.toByteArray();
    }
}
