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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Four visit-guide backgrounds plus labelled continuations. All licensed material stays in the installed package. */
final class NativeWideVisitPdf {
    private NativeWideVisitPdf() {}

    private static final String PRINT = "assets/print.json";
    static final String LEGEND = "assets/continuation-labels.json";
    private static final String HISTORICAL = "assets/oscar19-page3.pdf";
    private static final String GUIDE_THREE = "assets/page3.pdf";
    private static final String ORIGINAL_ALIAS = "p1_fontanelles1wOkConcerns";
    private static final String FONTANELLES = "p1_fontanelles1wNo";
    private static final Set<String> REPEATED = Set.of("c_pName", "c_birthDate", "c_riskFactors");
    private static final Set<String> SEX = Set.of("c_male", "c_female");
    private static final Set<String> HIDDEN = Set.of("p2_liquids6mNo", "p3_reachesOk", "p3_reachesNo");
    private static final Set<String> ATTRIBUTES = Set.of("field", "x", "y", "font", "fontSize", "italic", "rotation",
            "align", "mark", "endX", "endY", "lineHeight");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);

    private static void check(boolean accepted) throws IOException {
        if (!accepted) throw new IOException("Incompatible visit guide print package");
    }

    private static int number(JsonNode item, String key, int low, int high) throws IOException {
        var value = item.path(key);
        check(value.isInt() && value.intValue() >= low && value.intValue() <= high);
        return value.intValue();
    }

    private static PdfReader background(Definition d, String asset, int pages) throws IOException {
        String encoded = d.assets().get(asset);
        check(encoded != null && !encoded.isBlank());
        byte[] pdf;
        try {
            pdf = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid visit guide background");
        }
        if (HISTORICAL.equals(asset)) {
            JsonNode workflow = d.asset("assets/workflow.json");
            check(workflow != null);
            var history = workflow.path("historicalPrint");
            check(history.path("page").asInt() == 3 && HISTORICAL.equals(history.path("background").textValue())
                    && history.path("requiresVerifiedProvenance").isBoolean() && history.path("requiresVerifiedProvenance").booleanValue());
            try {
                var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
                check(hash.equals(history.path("sha256").textValue()));
            } catch (NoSuchAlgorithmException unavailable) {
                throw new IOException("Visit guide digest unavailable", unavailable);
            }
        }
        var reader = new PdfReader(pdf);
        boolean correct = reader.getNumberOfPages() == pages;
        for (int i = 1; correct && i <= pages; i++) {
            var box = reader.getPageSize(i);
            correct = reader.getPageRotation(i) == 0 && box.getWidth() == 612 && box.getHeight() == 792;
        }
        if (!correct) reader.close();
        check(correct);
        return reader;
    }

    static void verify(Definition d) throws IOException {
        var layout = d.asset(PRINT);
        var legend = d.asset(LEGEND);
        check(legend != null && legend.isObject() && layout != null && number(layout, "format", 1, 1) == 1
                && "pdf-overlay".equals(layout.path("layout").textValue()) && "all.pdf".equals(layout.path("combined").textValue())
                && layout.path("pages").isArray() && layout.path("pages").size() == 4
                && layout.path("sourceOnly").isArray() && layout.path("withoutPlacement").isArray());
        var special = new HashSet<>(Set.of("c_famHistory", "c_male", "c_female", ORIGINAL_ALIAS));
        for (var source : layout.path("sourceOnly")) check(special.remove(source.textValue()));
        check(special.isEmpty());
        var fields = new HashMap<String, FormBindings.Field>();
        var labels = new HashSet<>(HIDDEN);
        labels.add("c_famHistory");
        for (var field : d.bindings().fields()) {
            check(fields.put(field.key(), field) == null);
            if (!field.kind().flag()) labels.add(field.key());
        }
        var omitted = new HashSet<String>();
        for (var item : layout.path("withoutPlacement")) {
            String key = item.textValue();
            check(fields.containsKey(key) && omitted.add(key));
            labels.add(key);
        }
        check(omitted.contains(FONTANELLES) && labels.size() == legend.size());
        for (String key : labels) {
            var label = legend.path(key);
            check(label.isTextual() && !label.textValue().isBlank() && label.textValue().length() <= 160
                    && label.textValue().codePoints().noneMatch(Character::isISOControl));
        }
        int page = 0;
        for (var panel : layout.path("pages")) {
            page++;
            String name = "page" + page + ".pdf";
            check(number(panel, "page", page, page) == page && name.equals(panel.path("background").textValue())
                    && panel.path("placements").isArray());
            var required = new HashSet<>(SEX);
            required.addAll(REPEATED);
            required.add(page == 1 ? ORIGINAL_ALIAS : "c_famHistory");
            for (var field : fields.values()) {
                if (field.page() == page && !omitted.contains(field.key())) required.add(field.key());
            }
            for (var item : panel.path("placements")) {
                String key = item.path("field").textValue();
                check(required.remove(key) && item.propertyStream().allMatch(e -> ATTRIBUTES.contains(e.getKey())));
                boolean flag = ORIGINAL_ALIAS.equals(key) || fields.containsKey(key) && fields.get(key).kind().flag();
                String mark = SEX.contains(key) ? "x" : !flag ? ""
                        : key.endsWith("No") || key.endsWith("Concerns") ? "cross" : "check";
                check(mark.equals(item.path("mark").asText("")) && item.path("italic").isBoolean()
                        && (flag ? "ZAPFDINGBATS" : "HELVETICA").equals(item.path("font").textValue())
                        && Set.of("left", "centre", "center").contains(item.path("align").asText()));
                number(item, "rotation", 0, 0);
                number(item, "fontSize", 6, 12);
                int x = number(item, "x", 1, 604);
                int y = number(item, "y", 10, 782);
                if (item.has("endX")) {
                    check(mark.isEmpty());
                    number(item, "endX", x + 1, 612);
                    int bottom = number(item, "endY", y + 6, 792);
                    // Two original date boxes have a nine-point height and a ten-point leading.
                    number(item, "lineHeight", 6, bottom - y + 1);
                } else check(!item.has("endY") && !item.has("lineHeight"));
            }
            check(required.isEmpty());
            background(d, "assets/" + name, 1).close();
        }
        background(d, "assets/all.pdf", 4).close();
        background(d, HISTORICAL, 1).close();
    }

    static byte[] render(Definition d, Map<String, String> raw, String sex, boolean oscar) throws IOException {
        return render(d, raw, sex, oscar, NativeWideArchive.Supplement.NONE);
    }

    static byte[] render(Definition d, Map<String, String> raw, String sex, boolean oscar,
                         NativeWideArchive.Supplement supplement) throws IOException {
        check(sex != null && Set.of("Male", "Female", "Unknown").contains(sex));
        var labels = d.asset(LEGEND);
        var layout = d.asset(PRINT);
        check(labels != null && layout != null && raw.keySet().containsAll(HIDDEN) && raw.containsKey("c_famHistory"));
        var notes = new LinkedHashMap<String, String>();
        var fields = new HashMap<String, FormBindings.Field>();
        for (var field : d.bindings().fields()) {
            check(raw.containsKey(field.key()));
            fields.put(field.key(), field);
        }
        for (var missing : layout.path("withoutPlacement")) {
            String key = missing.textValue();
            if (FONTANELLES.equals(key)) continue; // The historical cross uses a misspelled placement alias.
            var value = raw.get(key);
            if (value == null || value.isBlank()) continue;
            if (fields.get(key).kind().flag()) {
                if ("0".equals(value)) continue;
                value = !"1".equals(value) ? "Unrecognized stored selection: " + value
                        : key.endsWith("NotDiscussed") ? "Not discussed" : key.endsWith("No") ? "No" : "Selected";
            } else if (key.startsWith("c_APGAR") && "-1".equals(value)) continue;
            notes.put(key, value);
        }
        for (String key : HIDDEN.stream().sorted().toList()) {
            String value = raw.get(key);
            if (value != null && !"0".equals(value)) {
                notes.put(key, "1".equals(value) ? "Selected in the historical row" : "Unrecognized stored selection: " + value);
            }
        }
        // Keep the source attestation. Its damaged Roman font hides clinical labels and its
        // bold character map corrupts extracted text. The pinned edition supplies the same
        // drawing instructions with intact fonts in page3.pdf for every revision.
        if (oscar) background(d, HISTORICAL, 1).close();
        var bytes = new ByteArrayOutputStream();
        try (var original = background(d, "assets/all.pdf", 4);
             var guideThree = background(d, GUIDE_THREE, 1);
             var document = new Document(PageSize.LETTER)) {
            var writer = PdfWriter.getInstance(document, bytes);
            document.open();
            for (int page = 1; page <= 4; page++) {
                if (page > 1) document.newPage();
                var canvas = writer.getDirectContent();
                // Import paint operations only, retaining the full original page and rights notices.
                canvas.addTemplate(page == 3 ? writer.getImportedPage(guideThree, 1)
                        : writer.getImportedPage(original, page), 0, 0);
                for (var item : layout.path("pages").path(page - 1).path("placements")) {
                    draw(canvas, item, raw, sex, notes);
                }
                if (!notes.isEmpty() || !supplement.values().isEmpty()) {
                    PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                            "See continuation for answers without a printed box and * entries.",
                            font(false, false, 7), 24, 7, 0);
                }
            }
            continuation(document, writer, raw, labels, notes, oscar, supplement);
        } catch (RuntimeException malformed) {
            throw new IOException("Cannot render visit guide report");
        }
        return bytes.toByteArray();
    }

    private static Font font(boolean symbol, boolean italic, int size) throws IOException {
        String face = symbol ? BaseFont.ZAPFDINGBATS : italic ? BaseFont.HELVETICA_OBLIQUE : BaseFont.HELVETICA;
        return new Font(PdfFonts.createFont(face, symbol ? BaseFont.ZAPFDINGBATS : BaseFont.CP1252, BaseFont.NOT_EMBEDDED), size);
    }

    private static void draw(PdfContentByte canvas, JsonNode item, Map<String, String> raw, String sex,
                             Map<String, String> notes) throws IOException {
        String source = item.path("field").textValue();
        String key = ORIGINAL_ALIAS.equals(source) ? FONTANELLES : source;
        String value = switch (key) {
            case "c_male" -> "Male".equals(sex) ? "x" : null;
            case "c_female" -> "Female".equals(sex) ? "x" : null;
            default -> raw.get(key);
        };
        if (value == null || value.isBlank()) return;
        String mark = item.path("mark").asText();
        boolean symbol = "check".equals(mark) || "cross".equals(mark);
        if (symbol) {
            if ("0".equals(value)) return;
            if (!"1".equals(value)) throw new IOException("Review the unrecognized selection before printing");
            value = "cross".equals(mark) ? "\u2715" : "\u2713";
        } else if ("c_birthDate".equals(key) || key.matches("p[1-4]_date[0-9]+[mw]")) {
            try {
                value = DISPLAY.format(LocalDate.parse(value));
            } catch (java.time.DateTimeException invalid) {
                notes.put(key, "Unrecognized stored date: " + value);
                value = "*";
            }
        }
        var font = font(symbol, item.path("italic").asBoolean(), item.path("fontSize").intValue());
        float x = item.path("x").floatValue();
        float y = 792 - item.path("y").floatValue();
        int align = "left".equals(item.path("align").asText()) ? PdfContentByte.ALIGN_LEFT : PdfContentByte.ALIGN_CENTER;
        if (item.has("endX")) {
            var block = new ColumnText(canvas);
            float bottom = 792 - item.path("endY").floatValue();
            float leading = Math.min(y - bottom, item.path("lineHeight").floatValue());
            block.setSimpleColumn(x, bottom, item.path("endX").floatValue(), y, leading, align);
            block.setText(PdfFonts.phrase(value, font));
            if (!ColumnText.hasMoreText(ColumnText.duplicate(block).go(true))) {
                check(!ColumnText.hasMoreText(block.go()));
                return;
            }
            y -= leading;
        } else {
            float end = switch (key) {
                case "c_pName" -> 429;
                case "c_birthDate" -> 542;
                case "c_length" -> 317;
                case "c_headCirc" -> 406;
                case "c_birthWeight" -> 506;
                default -> 598;
            };
            if (!value.contains("\n") && !value.contains("\r") && value.length() <= 1024
                    && ColumnText.getWidth(PdfFonts.phrase(value, font)) <= end - x) {
                PdfFonts.showTextAligned(canvas, align, value, font, x, y, 0);
                return;
            }
        }
        check(!symbol && !SEX.contains(key));
        notes.putIfAbsent(key, value);
        PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, "*", font, x, y, 0);
    }

    private static void continuation(Document document, PdfWriter writer, Map<String, String> raw, JsonNode labels,
                                     Map<String, String> notes, boolean oscar,
                                     NativeWideArchive.Supplement supplement) throws IOException {
        if (notes.isEmpty() && supplement.values().isEmpty()) return;
        String chart = raw.get("demographic_no");
        check(chart != null && chart.matches("[0-9]+"));
        var content = new StringBuilder();
        for (var entry : notes.entrySet()) {
            String key = entry.getKey();
            String label = labels.path(key).textValue();
            check(label != null && !label.isBlank());
            String section = key.startsWith("p") ? "Guide " + key.charAt(1) : "History";
            content.append(section).append("  /  ").append(label).append("  —  ").append(entry.getValue()).append("\n");
            check(content.length() <= 1_048_576);
        }
        if (!supplement.values().isEmpty()) {
            content.append("BC source revision ").append(supplement.ancestor())
                    .append(" — original read-only flags without a matching field on this guide.\n");
            for (var entry : supplement.entries(labels)) {
                content.append(entry.get("key")).append(" — ").append(entry.get("value"));
                if (!entry.get("topic").isEmpty()) content.append("  /  ").append(entry.get("topic"));
                content.append('\n');
            }
            check(content.length() <= 1_048_576);
        }
        var flow = new ColumnText(null);
        var text = font(false, false, 10);
        flow.addText(PdfFonts.phrase(13, content.toString(), text));
        int page = 4;
        do {
            check(++page <= 132 && document.newPage());
            var canvas = writer.getDirectContent();
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                    "Visit guide 2009  /  Chart " + chart + "  /  Page " + page
                            + (oscar ? "  /  OSCAR 19 source" : ""), text, 30, 761, 0);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                    "The source template lacks some answer boxes. Full answers and * entries follow.", text, 30, 743, 0);
            flow.setCanvas(canvas);
            flow.setSimpleColumn(30, 32, 582, 723, 13, PdfContentByte.ALIGN_LEFT);
            int status = flow.go();
            if (!ColumnText.hasMoreText(status)) break;
            check(flow.getLinesWritten() > 0);
        } while (true);
    }
}
