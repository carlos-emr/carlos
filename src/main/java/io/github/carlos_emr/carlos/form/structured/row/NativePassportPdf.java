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
import org.openpdf.text.Rectangle;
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
import java.util.regex.Pattern;

/** Two-page folding passport with an attachment only for answers that have no room on the template. */
final class NativePassportPdf {
    private static final float WIDTH = 396f;
    private static final float HEIGHT = 612f;
    private static final Pattern MEDICATION = Pattern.compile("pg([12])_(date|medName|dose|howOften|reason)(\\d+)");
    private static final Pattern OMITTED = Pattern.compile("pg1_(pneumoVaccDate[3-7]|tdDate[67]|hep[ab]Date[4-7])");
    private static final Map<String, String> MEDICATION_LABELS = Map.of("date", "date", "medName", "name",
            "dose", "dose", "howOften", "frequency", "reason", "reason");
    private static final Map<String, String> VACCINE_LABELS = Map.of("pneumoVacc", "Pneumococcal vaccine",
            "td", "Td", "hepa", "Hepatitis A", "hepb", "Hepatitis B");

    private NativePassportPdf() {}

    static byte[] render(PdfReader reader, NativeRowSnapshot snapshot, List<String> pages) throws IOException {
        var output = new ByteArrayOutputStream();
        var base = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        var pending = new HashSet<>(snapshot.form().controls.keySet());
        var extra = new StringBuilder();
        try (var stamper = new PdfStamper(reader, output)) {
            for (int page = 1; page <= 2; page++) {
                var size = reader.getPageSize(page);
                require(size.getWidth() == WIDTH && size.getHeight() == HEIGHT && reader.getPageRotation(page) == 0);
                var settings = new Properties();
                try (var stream = NativeRowPdf.resource(pages.get(page - 1) + ".txt")) {
                    settings.load(stream);
                }
                var canvas = stamper.getOverContent(page);
                for (String key : settings.stringPropertyNames().stream().sorted().toList()) {
                    // The original configuration includes an optional promotional footer, not a patient answer.
                    if (page == 1 && "forms_promotext".equals(key)) continue;
                    require(pending.remove(key) && snapshot.form().controlPages.get(key) == page);
                    draw(canvas, base, key, settings.getProperty(key), snapshot, extra);
                }
            }
            // The paper form prints advice where 15 additional vaccine dates can be recorded on screen.
            require(pending.size() == 15);
            for (String key : pending.stream().sorted().toList()) {
                require(OMITTED.matcher(key).matches());
                var raw = snapshot.raw().get(key);
                if (raw == null || raw.isEmpty()) continue;
                var vaccine = VACCINE_LABELS.get(key.substring(4, key.indexOf("Date")));
                extra.append(vaccine).append(", date ").append(key.charAt(key.length() - 1))
                        .append(" - ").append(snapshot.displayDate(raw)).append('\n');
            }
            if (!extra.isEmpty()) append(stamper, base, extra.toString(), snapshot.raw());
        }
        return output.toByteArray();
    }

    private static void draw(PdfContentByte canvas, BaseFont base, String key, String setting,
                             NativeRowSnapshot snapshot, StringBuilder extra) throws IOException {
        var column = snapshot.form().controls.get(key);
        var spec = placement(setting, column);
        float x = Float.parseFloat(spec[1]);
        float y = HEIGHT - Float.parseFloat(spec[2]);
        float size = Float.parseFloat(spec[5]);
        require(x > 0 && x < WIDTH && y > 0 && y < HEIGHT && (size == 6 || size == 8));
        String value = snapshot.raw().get(key);
        if (value == null || value.isBlank()) return;
        if ("date".equals(column.type())) value = snapshot.displayDate(value);
        if (column.flag()) {
            if ("0".equals(value)) return;
            if (!"1".equals(value)) throw new IOException("Review unrecognized checkbox before printing");
            value = "X";
        }
        float natural = ColumnText.getWidth(PdfFonts.phrase(value, new Font(base, size)));
        float room = rightEdge(key, x) - x;
        if (natural > room) size *= room / natural;
        if (size < 6 || value.contains("\n") || value.contains("\r")) {
            extra.append(label(key)).append(" - ").append(value).append('\n');
            value = "*";
            size = 8;
        }
        PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, value, new Font(base, size), x, y, 0);
    }

    private static String[] placement(String setting, NativeRowForm.Column column) throws IOException {
        var spec = Arrays.stream(setting.split(",")).map(String::strip).toArray(String[]::new);
        require(spec.length == (column.flag() ? 7 : 6) && "left".equals(spec[0]) && "0".equals(spec[3])
                && "BaseFont.HELVETICA".equals(spec[4]));
        if (spec.length == 7) require("X".equals(spec[6]));
        return spec;
    }

    private static float rightEdge(String key, float x) {
        var medication = MEDICATION.matcher(key);
        if (medication.matches()) {
            return switch (medication.group(2)) {
                case "date" -> 78;
                case "medName" -> 201;
                case "dose" -> 254;
                case "howOften" -> 307;
                default -> 376;
            };
        }
        if (key.contains("Date") && !"pg1_formDate".equals(key)) return x + 36;
        if (key.startsWith("pg2_otherVac")) return 101;
        return switch (key) {
            case "pg1_patientName", "pg1_phn", "pg1_emergContact", "pg1_msp" -> 266;
            case "pg1_md" -> 169;
            case "pg1_lowGFR" -> 322;
            case "pg1_otherVac" -> 77;
            default -> 376;
        };
    }

    private static String label(String key) {
        var match = MEDICATION.matcher(key);
        if (match.matches()) {
            int row = Integer.parseInt(match.group(3)) + ("2".equals(match.group(1)) ? 14 : 0);
            return "Medication " + row + ", " + MEDICATION_LABELS.get(match.group(2));
        }
        return "Page " + key.charAt(2) + ", " + key.substring(4).replaceAll("([a-z])([A-Z0-9])", "$1 $2");
    }

    private static void append(PdfStamper stamper, BaseFont base, String extra, Map<String, String> row)
            throws IOException {
        var heading = new Font(base, 9);
        for (int page = 1; page <= 2; page++) {
            PdfFonts.showTextAligned(stamper.getOverContent(page), PdfContentByte.ALIGN_LEFT,
                    "Additional answers attached. See continuation from page 3.", heading, 18, 6, 0);
        }
        int page = 2;
        var text = new ColumnText(null);
        text.addText(PdfFonts.phrase(extra, new Font(base, 9)));
        int status;
        do {
            if (++page > 128) throw new IOException("Passport attachment exceeds printable size");
            stamper.insertPage(page, new Rectangle(WIDTH, HEIGHT));
            var canvas = stamper.getOverContent(page);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                    "B.C. Health Passport - continuation - page " + page, heading, 18, HEIGHT - 22, 0);
            String patient = row.get("pg1_patientName");
            if (patient != null && !patient.isBlank() && !patient.contains("\n") && !patient.contains("\r")
                    && ColumnText.getWidth(PdfFonts.phrase(patient, heading)) <= WIDTH - 36) {
                PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, patient, heading, 18, HEIGHT - 36, 0);
            }
            text.setCanvas(canvas);
            text.setSimpleColumn(18, 18, WIDTH - 18, HEIGHT - 45, 12, PdfContentByte.ALIGN_LEFT);
            status = text.go();
        } while (ColumnText.hasMoreText(status));
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Incompatible health passport report");
    }
}
