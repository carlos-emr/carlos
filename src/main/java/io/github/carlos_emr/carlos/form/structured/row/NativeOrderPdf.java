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
import io.github.carlos_emr.carlos.form.LegacyLabOrder;
import io.github.carlos_emr.carlos.form.structured.service.LabCoverage;
import io.github.carlos_emr.carlos.form.structured.service.NativeReportIssue;
import io.github.carlos_emr.carlos.form.structured.service.NativeReportIssue.Reason;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Project one saved revision into the host's bundled Ontario requisition. Layout files never supply
 * executable print handlers. Extra named orders share only the original free-text rectangle, and any
 * ambiguity or overflow aborts the entire PDF. The saved order is never changed by rendering.
 */
final class NativeOrderPdf {
    private NativeOrderPdf() {}

    private static final Set<String> HEPATITIS = Set.of("v_hepA", "v_hepB");
    private static final Set<String> ANCILLARY_FLAGS = Set.of("male", "female", "m_fecalOccultBlood");
    private static final Set<String> UNNUMBERED_EXTRAS = Set.of("h_otherC", "h_other", "i_otherC", "i_other");

    static Set<String> additional(NativeRowForm form) {
        return switch (form) {
            case LAB -> UNNUMBERED_EXTRAS;
            case LAB_2010 -> Set.of(NativeLetterheads.FIELD);
            default -> Set.of();
        };
    }

    static void render(PdfContentByte canvas, NativeRowSnapshot row, Properties settings, float height)
            throws IOException {
        var all = answers(row);
        for (String key : settings.stringPropertyNames()) {
            if (!all.containsKey(key)) throw new IOException("Unknown order report mapping");
            String value = all.get(key);
            if (value == null || value.isEmpty()) continue;
            drawAnswer(canvas, row, settings, height, key, value);
        }
    }

    private static void drawAnswer(PdfContentByte canvas, NativeRowSnapshot row, Properties settings,
                                   float height, String key, String value) throws IOException {
        String[] spec = mapping(settings.getProperty(key));
        float x = Float.parseFloat(spec[1]);
        float top = Float.parseFloat(spec[2]);
        float size = Float.parseFloat(spec[5]);
        int alignment = alignment(spec[0]);
        boolean flag = selection(row.form(), key);
        var face = flag ? BaseFont.ZAPFDINGBATS : BaseFont.HELVETICA;
        if (flag) {
            if ("0".equals(value)) return;
            if (!"1".equals(value)) throw new NativeReportIssue(Reason.AMBIGUOUS_ORDER);
            value = selectedMark(spec);
        }
        var base = PdfFonts.createFont(face, flag ? BaseFont.ZAPFDINGBATS : BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        var font = new Font(base, size);
        if (value.length() > 32768) throw new NativeReportIssue(Reason.CONTENT_TOO_LONG);
        var origin = new Origin(x, top, height, alignment);
        if (spec.length == 10) {
            drawBox(canvas, origin, font, size, value, spec);
        } else {
            // The historical mapping draws a checkmark over a free-text answer on these two lines.
            if (HEPATITIS.contains(key)) x = 105;
            var right = end(row.form(), key);
            if (!flag) font = fit(font, value, right - x);
            PdfFonts.showTextAligned(canvas, alignment, value, font, x, height - top, 0);
        }
    }

    private static String[] mapping(String setting) throws IOException {
        var spec = Arrays.stream(setting.split(",")).map(String::strip).toArray(String[]::new);
        if (spec.length != 6 && spec.length != 7 && spec.length != 10 || !"0".equals(spec[3])) {
            throw new IOException("Invalid order report mapping");
        }
        return spec;
    }

    private static boolean selection(NativeRowForm form, String key) {
        var column = form.columns.get(key);
        return column != null && (column.flag() || ANCILLARY_FLAGS.contains(key));
    }

    private static int alignment(String alignment) throws IOException {
        return switch (alignment) {
            case "left" -> PdfContentByte.ALIGN_LEFT;
            case "center" -> PdfContentByte.ALIGN_CENTER;
            case "right" -> PdfContentByte.ALIGN_RIGHT;
            default -> throw new IOException("Invalid order report alignment");
        };
    }

    private static String selectedMark(String[] spec) throws IOException {
        if (spec.length != 7 || !"BaseFont.ZAPFDINGBATS".equals(spec[4])) {
            throw new IOException("Missing order selection mapping");
        }
        return spec[6];
    }

    private record Origin(float x, float top, float height, int alignment) {}

    private static void drawBox(PdfContentByte canvas, Origin origin, Font font, float size, String value,
                                String[] spec) throws IOException {
        float x = origin.x();
        float top = origin.top();
        float height = origin.height();
        float right = Float.parseFloat(spec[7]);
        float bottom = Float.parseFloat(spec[8]);
        float leading = Float.parseFloat(spec[9]);
        if (Math.abs(top - bottom) < 2 * Math.max(leading, size)) {
            font = fit(font, value, right - x);
            leading = Math.min(Math.abs(top - bottom), Math.max(leading, font.getSize()));
        }
        var box = new ColumnText(canvas);
        box.setSimpleColumn(x, height - Math.max(top, bottom), right, height - Math.min(top, bottom), leading, origin.alignment());
        box.setText(PdfFonts.phrase(12, value, font));
        if (ColumnText.hasMoreText(box.go())) throw new NativeReportIssue(Reason.CONTENT_TOO_LONG);
    }

    private static Font fit(Font font, String value, float width) throws NativeReportIssue {
        if (value.contains("\n") || value.contains("\r") || width <= 0) {
            throw new NativeReportIssue(Reason.CONTENT_TOO_LONG);
        }
        float natural = ColumnText.getWidth(PdfFonts.phrase(value, font));
        if (natural <= width) return font;
        float size = font.getSize() * (width - 0.1f) / natural;
        if (size < 6f) throw new NativeReportIssue(Reason.CONTENT_TOO_LONG);
        return new Font(font.getBaseFont(), size);
    }

    private static float end(NativeRowForm form, String key) {
        return switch (key) {
            case "v_hepA", "v_hepB" -> 162;
            case "reqProvName", "provName", "clinicName", "clinicCity", "clinicPC", "clinicAddress",
                    "formDate", "b_dateSigned", "b_nameDrug1", "b_nameDrug2", "b_cliniciansTelNo",
                    "b_patientsTelNo", "b_childsAgeHours", "b_timeLastDose2", "b_timeNextDose2", "b_timeCollected2" -> 237;
            case "__familyTitle" -> form == NativeRowForm.LAB ? 237 : 89;
            case "healthNumber" -> 386;
            case "version" -> form == NativeRowForm.LAB ? 416 : 435;
            case "province" -> 270;
            case "patientLastName" -> form == NativeRowForm.LAB ? 461 : 592;
            case "patientFirstName" -> form == NativeRowForm.LAB ? 563 : 592;
            case "patientBirthYear" -> 476 + (form == NativeRowForm.LAB ? 0 : 62);
            case "patientBirthMth" -> form == NativeRowForm.LAB ? 503 : 570;
            case "b_timeLastDose1", "b_timeNextDose1", "b_timeCollected1", "b_childsAgeDays" -> 176;
            case "oprn", "orn", "m_gcSource", "m_woundSource", "m_otherSwabsSource",
                    "m_blankText", "m_chlamydiaSource", "m_specimenCollectionTime" -> 423;
            case "m_other" -> 322;
            default -> 596;
        };
    }

    static Map<String, String> answers(NativeRowSnapshot row) throws IOException {
        if (!NativeOrderWorkflow.unmapped(row.form(), row.raw()).isEmpty()) {
            throw new NativeReportIssue(Reason.HISTORICAL_FIELDS);
        }
        if (NativeOrderWorkflow.sexReview(row.form(), row.raw()) == LegacyLabOrder.SexReview.CONFLICT
                || LabCoverage.warning(row.form().formClass, row.raw()::get).isPresent()) {
            throw new NativeReportIssue(Reason.AMBIGUOUS_ORDER);
        }
        var values = new HashMap<>(row.raw());
        for (var key : row.form().dates.keySet()) values.put(key, row.displayDate(values.get(key)));
        values.put("__familyTitle", row.details().get("familyTitle"));
        values.put("clientRefNo", row.details().get("clientRefNo"));
        // A CPSO number and the Ontario billing identifier are different numbers.
        values.put("cpsoNo", null);
        var name = NativeOrderWorkflow.text(values.get("patientName")).split(",", 2);
        values.putIfAbsent("patientLastName", name[0].strip());
        values.putIfAbsent("patientFirstName", name.length == 2 ? name[1].strip() : "");
        values.putAll(NativeOrderWorkflow.birthDateForPrint(row.raw())
                .orElseThrow(() -> new NativeReportIssue(Reason.AMBIGUOUS_ORDER)));
        if (row.form() == NativeRowForm.LAB) values.put("otherTest", otherTests(values));
        return values;
    }

    static String otherTests(Map<String, String> raw) throws NativeReportIssue {
        var text = new StringBuilder(NativeOrderWorkflow.text(raw.get("otherTest")));
        additional(text, raw, "h_other", "Hematology");
        additional(text, raw, "i_other", "Immunology");
        return text.toString();
    }

    private static void additional(StringBuilder text, Map<String, String> raw, String key, String section)
            throws NativeReportIssue {
        String selected = raw.get(key + "C");
        String name = NativeOrderWorkflow.text(raw.get(key));
        if (name.isBlank() && (selected == null || "0".equals(selected))) return;
        if (!"1".equals(selected) || name.isBlank()) throw new NativeReportIssue(Reason.AMBIGUOUS_ORDER);
        if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') text.append('\n');
        text.append(section).append(" – ").append(name);
    }
}
