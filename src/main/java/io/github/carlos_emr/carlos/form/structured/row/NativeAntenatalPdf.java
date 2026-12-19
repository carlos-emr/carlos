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
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Selection and ordering of the bundled BC antenatal record templates. No file paths come from a request or package. */
final class NativeAntenatalPdf {
    private NativeAntenatalPdf() {}

    enum Sheet {
        FIRST(1, "bcar1PrintCfgPg1"), SECOND(2, "bcar2PrintCfgPg1"), THIRD(3, "bcar2PrintCfgPg2"),
        RISK(0, "bcar1PrintCfgPg2"), SCORES(0, "bcar2PrintCfgScores");
        final int screen;
        final String fields;

        Sheet(int screen, String fields) {
            this.screen = screen;
            this.fields = fields;
        }
    }

    record Report(String template, String edition, List<Sheet> sheets) {}

    static Set<String> selections(NativeRowForm form, int page) {
        if (!form.antenatal() || page < 1 || page > 3) return Set.of();
        if (!form.screening()) return page == 1 ? Set.of("page", "risk") : Set.of("page");
        return switch (page) {
            case 1 -> Set.of("page", "pair", "all", "risk");
            case 2 -> Set.of("page", "pair", "all", "scores");
            default -> Set.of("page", "pair", "all");
        };
    }

    private static boolean hasThirdPage(NativeRowSnapshot row) {
        // A continuation with a missing first visit date can still contain important observations.
        return row.form().columns.values().stream().anyMatch(column -> {
            if (!column.name().startsWith("pg3_")) return false;
            String value = row.raw().get(column.name());
            return value != null && !value.isBlank() && !(column.flag() && "0".equals(value));
        });
    }

    static Report report(NativeRowSnapshot row, String selection) throws IOException {
        var form = row.form();
        if (selection == null || !selections(form, row.page()).contains(selection)) {
            throw new IOException("Unexpected antenatal report selection");
        }
        String edition = switch (form) {
            case BCAR -> "";
            case BCAR2007 -> "_2007";
            case BCAR2012 -> "_2012";
            default -> throw new IOException("Unexpected antenatal record");
        };
        return switch (selection) {
            case "page" -> new Report((row.page() == 1 ? "bcar1" : "bcar2") + edition, edition,
                    List.of(List.of(Sheet.FIRST, Sheet.SECOND, Sheet.THIRD).get(row.page() - 1)));
            case "risk" -> new Report(form.screening() ? "bcarRisk" + edition : "bcar22", edition, List.of(Sheet.RISK));
            case "scores" -> new Report("EPDS_TWEAK", edition, List.of(Sheet.SCORES));
            case "pair", "all" -> {
                var sheets = new ArrayList<>(List.of(Sheet.FIRST, Sheet.SECOND));
                boolean additional = hasThirdPage(row);
                if (additional) sheets.add(Sheet.THIRD);
                boolean includeScores = "all".equals(selection);
                if (includeScores) sheets.addAll(List.of(Sheet.RISK, Sheet.SCORES));
                yield new Report((includeScores ? "bcarAll" : "bcarARs") + (additional ? "1" : "2") + edition,
                        edition, List.copyOf(sheets));
            }
            default -> throw new IOException("Unknown antenatal report");
        };
    }

    static Properties settings(String name) throws IOException {
        var fields = new Properties();
        try (var input = NativeRowPdf.resource(name + ".txt")) {
            // The final pair of ultrasound coordinates supersedes the first in the 2012 page-two configuration.
            fields.load(input);
        }
        return fields;
    }

    static String answer(NativeRowSnapshot row, NativeRowForm.Column column) throws IOException {
        String value = row.raw().get(column.name());
        if (row.form().screening() && !NativeAntenatalScreening.validStored(column.name(), value, row.raw())) {
            throw new IOException("Review antenatal screening answers and totals before printing");
        }
        if (value == null || value.isBlank()) return "";
        if ("date".equals(column.type())) return row.displayDate(value);
        if ("tinyint(1)".equals(column.type())) {
            return switch (value) {
                case "0" -> "";
                case "1" -> "Yes";
                default -> throw new IOException("Review unrecognized antenatal checkbox before printing");
            };
        }
        return value;
    }

    private static final Map<String, String> EXTRA = Map.ofEntries(
            Map.entry("pg1_disFdSafety", "Food safety discussed"),
            Map.entry("ar2_labGGTDate", "Three-hour GGT date"), Map.entry("ar2_labGGTRes", "Three-hour GGT result"),
            Map.entry("ar2_labEdinN", "Edinburgh scale follow-up"),
            Map.entry("pg2_followUpCmnt", "Follow-up comments"),
            Map.entry("pg2_doula", "Doula"), Map.entry("pg2_doulaNo", "Doula number"),
            Map.entry("c_phoneAlt1", "Alternate phone"), Map.entry("c_phoneAlt2", "Cell phone"));

    static String label(String key) {
        if (key.matches("pg[23]_bmi[0-9]+")) return "Page " + key.charAt(2) + ", visit " + key.substring(7) + " BMI";
        if (key.matches("pg[23]_comment[0-9]+")) return "Page " + key.charAt(2) + ", visit " + key.substring(11) + " comments";
        return EXTRA.getOrDefault(key, key.replace("_", " ").replaceAll("([a-z])([A-Z])", "$1 $2"));
    }

    private static void supplemental(NativeRowSnapshot row, Report report, Set<String> seen,
                                     NativeReportContinuation notes) throws IOException {
        var pages = report.sheets().stream().map(sheet -> sheet.screen).toList();
        // Risk and screening have their own explicitly selectable sheets. Their answers do not belong
        // on a page-only or two-section report. Other populated fields missing from the template do.
        var separate = settings(Sheet.RISK.fields + report.edition());
        if (row.form().screening()) separate.putAll(settings(Sheet.SCORES.fields + report.edition()));
        for (var entry : row.form().controls.entrySet()) {
            var column = entry.getValue();
            if (!pages.contains(row.form().controlPages.get(entry.getKey())) || !seen.add(column.name())
                    || separate.containsKey(column.name())) continue;
            String value = answer(row, column);
            if (!value.isEmpty()) notes.add(label(column.name()), value);
        }
    }

    static byte[] render(NativeRowSnapshot row, String selection) throws IOException {
        var report = report(row, selection);
        int count = report.sheets().size();
        var output = new ByteArrayOutputStream();
        try (var input = NativeRowPdf.resource(report.template() + ".pdf"); var reader = new PdfReader(input)) {
            if (reader.getNumberOfPages() != count) throw new IOException("Missing antenatal sheet");
            var notes = new NativeReportContinuation();
            var seen = new HashSet<String>();
            try (var stamper = new PdfStamper(reader, output)) {
                for (int page = 1; page <= count; page++) {
                    var size = reader.getPageSize(page);
                    if (reader.getPageRotation(page) != 0 || Math.abs(size.getWidth() - 612) > .01
                            || Math.abs(size.getHeight() - 792) > .01) throw new IOException("Invalid antenatal template");
                    var sheet = report.sheets().get(page - 1);
                    var canvas = stamper.getOverContent(page);
                    var fields = settings(sheet.fields + report.edition());
                    NativeAntenatalStamps.draw(canvas, row, fields, seen, notes);
                    if (sheet == Sheet.SECOND || sheet == Sheet.THIRD) {
                        NativeAntenatalGraph.plot(canvas, row, sheet.screen, report.edition(), notes);
                    }
                }
                supplemental(row, report, seen, notes);
                if (!notes.isEmpty()) {
                    var face = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
                    for (int page = 1; page <= count; page++) {
                        PdfFonts.showTextAligned(stamper.getOverContent(page), PdfContentByte.ALIGN_LEFT,
                                "See continuation for additional answers, graph notes and * entries.",
                                new Font(face, 8), 45, 7, 0);
                    }
                    notes.append(stamper, count, "BC antenatal record", row);
                }
            }
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid bundled antenatal report");
        }
        return output.toByteArray();
    }
}
