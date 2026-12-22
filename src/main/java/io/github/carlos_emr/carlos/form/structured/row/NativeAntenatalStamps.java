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
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/** Interpret only the approved host report coordinates. Never trim, clip or truncate a recorded answer to fit. */
final class NativeAntenatalStamps {
    private NativeAntenatalStamps() {}

    private record Stamp(String key, List<String> spec, float x, float y, int alignment) {
        static Stamp parse(String key, List<String> spec) throws IOException {
            if (spec.size() != 6 && spec.size() != 7 && spec.size() != 10 && spec.size() != 11) {
                throw new IOException("Invalid antenatal stamp");
            }
            // The eleventh column of a box is the baseline of an answer that has one line only.
            boolean oneLine = spec.size() == 11;
            float x = number(spec.get(1));
            if (oneLine && "center".equals(spec.get(0))) x = (x + number(spec.get(7))) / 2;
            var stamp = new Stamp(key, spec, x, 792 - number(spec.get(oneLine ? 10 : 2)), switch (spec.get(0)) {
                case "left" -> PdfContentByte.ALIGN_LEFT;
                case "center" -> PdfContentByte.ALIGN_CENTER;
                default -> throw new IOException("Unknown antenatal alignment");
            });
            float size = number(spec.get(5));
            if (!"0".equals(spec.get(3)) || stamp.x <= 0 || stamp.x >= 612 || stamp.y <= 0 || stamp.y >= 792
                    || size < 4 || size > 12) {
                throw new IOException("Invalid antenatal stamp");
            }
            return stamp;
        }

        Font font() throws IOException {
            String face = switch (spec.get(4)) {
                // The 2007 BMI entries spell this BaseFone.
                case "BaseFont.HELVETICA", "BaseFone.HELVETICA", "BaseFont.ZAPFDINGBATS" -> BaseFont.HELVETICA;
                case "BaseFont.HELVETICA_OBLIQUE" -> BaseFont.HELVETICA_OBLIQUE;
                case "BaseFont.TIMES_ROMAN" -> BaseFont.TIMES_ROMAN;
                default -> throw new IOException("Unknown antenatal font");
            };
            return new Font(PdfFonts.createFont(face, BaseFont.CP1252, BaseFont.NOT_EMBEDDED), number(spec.get(5)));
        }

        float available(List<Stamp> stamps) {
            float width = 600 - x;
            for (var other : stamps) {
                if (other == this || Math.abs(other.y - y) >= 5) continue;
                float distance = other.x - x;
                if (distance > 0) width = Math.min(width, distance - 1);
                else if (alignment == PdfContentByte.ALIGN_CENTER && distance < 0) width = Math.min(width, -distance - 1);
            }
            return width;
        }
    }

    private static float number(String value) throws IOException {
        float number = Float.parseFloat(value);
        if (!Float.isFinite(number)) throw new IOException("Invalid antenatal coordinate");
        return number;
    }

    private static void shape(PdfContentByte canvas, String key, List<String> spec) throws IOException {
        if (spec.size() != 5) throw new IOException("Invalid antenatal drawing");
        float x = number(spec.get(0));
        float y = number(spec.get(1));
        float right = number(spec.get(2));
        float top = number(spec.get(3));
        canvas.saveState();
        if (key.startsWith("__$rectangle") && "_".equals(spec.get(4))) {
            canvas.setRGBColorFill(255, 255, 255);
            canvas.rectangle(x, y, right - x, top - y);
            canvas.fill();
        } else if (key.startsWith("__$line")) {
            canvas.setLineWidth(number(spec.get(4)));
            canvas.moveTo(x, y);
            canvas.lineTo(right, top);
            canvas.stroke();
        } else throw new IOException("Unsupported antenatal drawing");
        canvas.restoreState();
    }

    private static boolean paragraph(PdfContentByte canvas, Stamp stamp, String value, Font font) throws IOException {
        var spec = stamp.spec();
        if (!"_".equals(spec.get(6))) throw new IOException("Undefined antenatal text bounds");
        float left = number(spec.get(1));
        float right = Math.min(601, number(spec.get(7)));
        if (spec.size() == 11 && value.strip().lines().count() == 1
                && ColumnText.getWidth(PdfFonts.phrase(value.strip(), font)) <= right - left) {
            PdfFonts.showTextAligned(canvas, stamp.alignment(), value.strip(), font, stamp.x(), stamp.y(), 0);
            return true;
        }
        float corner = 792 - number(spec.get(2));
        float other = 792 - number(spec.get(8));
        float leading = number(spec.get(9));
        if (right <= left || leading <= 0 || other < 0 || other > 792) {
            throw new IOException("Invalid antenatal paragraph");
        }
        var text = new ColumnText(canvas);
        text.setSimpleColumn(left, Math.min(corner, other), right, Math.max(corner, other),
                leading, spec.size() == 11 ? stamp.alignment() : PdfContentByte.ALIGN_LEFT);
        text.addText(PdfFonts.phrase(leading, value, font));
        if (ColumnText.hasMoreText(ColumnText.duplicate(text).go(true))) return false;
        if (ColumnText.hasMoreText(text.go())) throw new IOException("Incomplete antenatal paragraph");
        return true;
    }

    static void draw(PdfContentByte canvas, NativeRowSnapshot row, Properties properties, Set<String> seen,
                     NativeReportContinuation notes) throws IOException {
        var columns = new TreeMap<String, NativeRowForm.Column>(String.CASE_INSENSITIVE_ORDER);
        columns.putAll(row.form().columns);
        var stamps = new ArrayList<Stamp>();
        // Clear superseded printed labels before drawing any lines, captions or answers.
        for (String key : properties.stringPropertyNames().stream().sorted(java.util.Comparator.reverseOrder()).toList()) {
            if ("forms_promotext".equals(key)) continue; // Disabled in the host properties service.
            var spec = Arrays.stream(properties.getProperty(key).split(",")).map(String::trim).toList();
            if (key.startsWith("__$")) shape(canvas, key, spec);
            else stamps.add(Stamp.parse(key, spec));
        }
        for (var stamp : stamps) {
            drawStamp(canvas, row, seen, notes, columns, stamps, stamp);
        }
    }

    private static void drawStamp(PdfContentByte canvas, NativeRowSnapshot row, Set<String> seen,
                                  NativeReportContinuation notes, Map<String, NativeRowForm.Column> columns,
                                  List<Stamp> stamps, Stamp stamp) throws IOException {
        String key = stamp.key();
        List<String> spec = stamp.spec();
        var font = stamp.font();
        String value;
        if (key.startsWith("__")) {
            if (spec.size() != 7) throw new IOException("Invalid antenatal caption");
            value = spec.get(6);
        } else {
            var column = boundColumn(columns, stamp);
            seen.add(column.name());
            value = NativeAntenatalPdf.answer(row, column);
            if (value.isEmpty()) return;
            if (spec.size() == 7) {
                value = spec.get(6);
            } else {
                boolean wrapped = spec.size() >= 10;
                if (wrapped && paragraph(canvas, stamp, value, font)) return;
                value = fit(stamp, stamps, value, font, wrapped, column, notes);
            }
        }
        PdfFonts.showTextAligned(canvas, stamp.alignment(), value, font, stamp.x(), stamp.y(), 0);
    }

    private static NativeRowForm.Column boundColumn(Map<String, NativeRowForm.Column> columns, Stamp stamp)
            throws IOException {
        var column = columns.get(stamp.key());
        if (column == null || "tinyint(1)".equals(column.type()) != (stamp.spec().size() == 7)) {
            throw new IOException("Invalid antenatal report binding");
        }
        return column;
    }

    private static String fit(Stamp stamp, List<Stamp> stamps, String value, Font font, boolean wrapped,
                              NativeRowForm.Column column, NativeReportContinuation notes) {
        float width = stamp.available(stamps);
        float natural = value.length() > 1024 ? Float.MAX_VALUE : ColumnText.getWidth(PdfFonts.phrase(value, font));
        if (natural > width) font.setSize(font.getSize() * width / natural);
        if (wrapped || font.getSize() < 5.5f || value.contains("\n") || value.contains("\r")) {
            notes.add(NativeAntenatalPdf.label(column.name()), value);
            font.setSize(7f);
            value = "*";
        }
        return value;
    }
}
