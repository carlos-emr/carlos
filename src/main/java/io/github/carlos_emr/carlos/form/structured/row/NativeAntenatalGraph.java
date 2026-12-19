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

import org.openpdf.text.pdf.PdfContentByte;

import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Properties;

/** Fundal height in centimetres vs. gestational weeks from the recorded EDD. */
final class NativeAntenatalGraph {
    private NativeAntenatalGraph() {}

    record Point(float x, float y) {}

    record Axes(int x, int y, int width, int height) {
        Point position(LocalDate due, LocalDate visit, String heightCm) {
            if (due == null || visit == null || heightCm == null || heightCm.isBlank()
                    || !NativeAntenatalWorkflow.nonNegative(heightCm)) return null;
            float weeks = ChronoUnit.DAYS.between(due.minusDays(280), visit) / 7f;
            float cm = Float.parseFloat(heightCm);
            if (weeks < 16 || weeks > 40 || cm < 11 || cm > 40) return null;
            return new Point(x + (weeks - 16) * width / 24, 792 - y + (cm - 11) * height / 29);
        }
    }

    private static Axes axes(NativeRowForm form, Properties graph) throws IOException {
        Axes expected = switch (form) {
            case BCAR -> new Axes(52, 751, 120, 142);
            case BCAR2007 -> new Axes(50, 749, 111, 131);
            case BCAR2012 -> new Axes(63, 745, 129, 139);
            default -> throw new IOException("Unknown antenatal chart edition");
        };
        if (!"c_EDD".equals(graph.getProperty("__finalEDB")) || !"16".equals(graph.getProperty("__fStartX"))
                || !"11".equals(graph.getProperty("__fStartY")) || !"40".equals(graph.getProperty("__fEndX"))
                || !"40".equals(graph.getProperty("__fEndY")) || !"dd/MM/yyyy".equals(graph.getProperty("__dateFormat"))
                || !expected.equals(new Axes(Integer.parseInt(graph.getProperty("__origX")),
                Integer.parseInt(graph.getProperty("__origY")), Integer.parseInt(graph.getProperty("__nMaxPixX")),
                Integer.parseInt(graph.getProperty("__nMaxPixY"))))) {
            throw new IOException("Unexpected antenatal chart axes");
        }
        return expected;
    }

    private static LocalDate date(String sql) {
        return sql == null ? null : NativeRowSnapshot.date(sql, "year-first", 9900);
    }

    static void plot(PdfContentByte canvas, NativeRowSnapshot row, int page, String edition,
                     NativeReportContinuation notes) throws IOException {
        String series = row.form().screening() || page == 2 ? "1" : "2";
        var graph = NativeAntenatalPdf.settings("bcar2PrintGraphCfgPg" + series + edition);
        var axes = axes(row.form(), graph);
        LocalDate due = date(row.raw().get("c_EDD"));
        canvas.saveState();
        canvas.setLineWidth(1.5f);
        canvas.setRGBColorStroke(0, 0, 255);
        // In the two later editions the chart includes the full sequence of visits from both pages.
        int first = row.form().screening() ? 2 : page;
        int last = row.form().screening() ? 3 : page;
        for (int p = first; p <= last; p++) {
            plotVisits(canvas, row, notes, graph, axes, due, p);
        }
        canvas.restoreState();
    }

    private static void plotVisits(PdfContentByte canvas, NativeRowSnapshot row, NativeReportContinuation notes,
                                    Properties graph, Axes axes, LocalDate due, int p) throws IOException {
        int count = row.form().screening() ? 16 : 17;
        String prefix = "pg" + p + "_";
        for (int i = 1; i <= count; i++) {
            String key = prefix + "date" + i;
            String field = prefix + "ht" + i;
            if (!field.equals(graph.getProperty(key))) throw new IOException("Unexpected antenatal chart pair");
            String cm = row.raw().get(field);
            if (cm == null || cm.isBlank()) continue;
            var day = date(row.raw().get(key));
            var point = axes.position(due, day, cm);
            if (point == null) {
                String reason = unavailableReason(due, day);
                notes.add("Page " + p + ", visit " + i + " — fundal height not plotted (" + reason + ")", cm);
            } else {
                // Never reduce to a map keyed by week. Multiple observations can share an x-coordinate.
                canvas.circle(point.x(), point.y(), 1.5f);
                canvas.stroke();
            }
        }
    }

    private static String unavailableReason(LocalDate due, LocalDate day) {
        if (due == null) return "missing or invalid EDD";
        return day == null ? "missing or invalid visit date" : "invalid value or outside the chart axes";
    }
}
