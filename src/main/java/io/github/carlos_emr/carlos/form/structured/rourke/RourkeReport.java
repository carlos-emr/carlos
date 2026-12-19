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
package io.github.carlos_emr.carlos.form.structured.rourke;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport.RenderingException;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport.RenderingException.Reason;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/** Draw the pinned edition's inert placements. Never execute report expressions supplied by a package. */
public final class RourkeReport {
    private static final String FONT = "/net/sf/jasperreports/fonts/dejavu/DejaVuSans.ttf";
    private static final String PNG = "data:image/png;base64,";
    private static final int WIDTH = 1700;
    private static final int HEIGHT = 2200;
    private static final int MINIMUM = 8;

    private RourkeReport() {}

    static void verify(Definition definition) throws IOException {
        var layout = definition.asset("assets/print.json");
        if (layout == null || layout.path("format").asInt() != 1 || layout.path("pages").size() != 4
                || !"DejaVu Sans".equals(layout.path("font").textValue())
                || layout.path("minimumFontSize").asInt() != MINIMUM) {
            throw new IOException("Unrecognized report format");
        }
        var text = new HashSet<>(Set.of("c_male", "c_female", "c_gestationalAge"));
        var flags = new HashSet<String>();
        for (var field : definition.bindings().fields()) (field.kind().flag() ? flags : text).add(field.key());
        var notes = new HashSet<>(RourkeSchema.NOTES);
        int index = 0;
        for (var page : layout.path("pages")) {
            if (page.path("page").asInt() != ++index || page.path("width").asInt() != WIDTH
                    || page.path("height").asInt() != HEIGHT
                    || !("page" + index + ".png").equals(page.path("background").textValue())
                    || !page.path("placements").isArray() || page.path("placements").isEmpty()) {
                throw new IOException("Invalid report page");
            }
            for (var item : page.path("placements")) {
                int x = item.path("x").asInt(-1);
                int y = item.path("y").asInt(-1);
                int w = item.path("width").asInt();
                int h = item.path("height").asInt();
                if (x < 0 || y < 0 || w <= 0 || h <= 0 || x > WIDTH - w || y > HEIGHT - h) {
                    throw new IOException("Invalid report bounds");
                }
                switch (item.path("kind").asText()) {
                    case "text" -> {
                        String name = item.path("field").textValue();
                        if (!text.contains(name) || item.path("fontSize").asInt() < MINIMUM
                                || item.path("fontSize").asInt() > 72) throw new IOException("Invalid report text");
                        if (("p" + index + "_immunization").equals(name)) notes.remove(name);
                    }
                    case "mark" -> {
                        for (String mark : List.of("check", "cross")) {
                            if (!item.path(mark).isArray() || item.path(mark).isEmpty()) {
                                throw new IOException("Invalid report mark");
                            }
                            for (var key : item.path(mark)) {
                                if (!flags.contains(key.textValue())) throw new IOException("Unknown report mark");
                            }
                        }
                    }
                    default -> throw new IOException("Unsupported report placement");
                }
            }
        }
        var supplemental = supplementalFields(definition, layout);
        notes.removeAll(supplemental);
        if (!notes.isEmpty()) throw new IOException("Missing report notes");
        verifyOmissions(definition, layout);
        for (String name : List.of("page1", "page2", "page3", "page4", "check", "cross")) {
            if (!definition.assets().getOrDefault("assets/" + name + ".png", "").startsWith(PNG)) {
                throw new IOException("Missing report asset");
            }
        }
    }

    /** Supplemental note sheets belong to one clinical page, never to an unrelated visit. */
    private static Set<String> supplementalFields(Definition definition, JsonNode layout) throws IOException {
        var eligible = new java.util.HashMap<String, Integer>();
        for (var field : definition.bindings().fields()) {
            if (field.kind() == FormBindings.Kind.TEXTAREA) {
                eligible.put(field.key(), field.page());
            }
        }
        var seen = new HashSet<String>();
        var sheets = layout.path("supplemental");
        if (!sheets.isMissingNode() && (!sheets.isArray() || sheets.size() > 4)) {
            throw new IOException("Invalid supplemental report sheets");
        }
        var pages = new HashSet<Integer>();
        for (var sheet : sheets) {
            int page = sheet.path("page").asInt();
            if (!pages.add(page) || page < 1 || page > 4 || !sheet.path("items").isArray()
                    || sheet.path("items").isEmpty() || !label(sheet.path("title"))) {
                throw new IOException("Invalid supplemental report page");
            }
            for (var item : sheet.required("items")) {
                String key = item.path("field").textValue();
                if (!Integer.valueOf(page).equals(eligible.get(key)) || !seen.add(key)
                        || !label(item.path("label"))) throw new IOException("Invalid supplemental field");
            }
        }
        return seen;
    }

    private static boolean label(JsonNode node) {
        return node.isTextual() && !node.textValue().isBlank() && node.textValue().length() <= 120
                && node.textValue().chars().noneMatch(Character::isISOControl);
    }

    private static Set<String> mapped(JsonNode layout) {
        var keys = new HashSet<String>();
        for (var page : layout.required("pages")) {
            for (var item : page.required("placements")) {
                if (item.has("field")) keys.add(item.required("field").textValue());
                for (String kind : List.of("check", "cross")) {
                    for (var key : item.path(kind)) keys.add(key.textValue());
                }
            }
        }
        for (var sheet : layout.path("supplemental")) {
            for (var item : sheet.path("items")) keys.add(item.required("field").textValue());
        }
        return keys;
    }

    private static void verifyOmissions(Definition definition, JsonNode layout) throws IOException {
        if (!layout.has("unplacedLabels")) return; // Archived guides predate explicit labels.
        var coverage = mapped(layout);
        var labels = layout.required("unplacedLabels");
        if (!labels.isObject() || layout.path("demographicMetadata").size() != 1
                || !"c_fsa".equals(layout.at("/demographicMetadata/0").asText())
                || layout.path("unsetValues").size() != 2
                || !"-1".equals(layout.at("/unsetValues/c_APGAR1min").asText())
                || !"-1".equals(layout.at("/unsetValues/c_APGAR5min").asText())) {
            throw new IOException("Invalid print disclosure policy");
        }
        int count = 0;
        for (var field : definition.bindings().fields()) {
            if (coverage.contains(field.key()) || field.semantics().emptyHint() || "c_fsa".equals(field.key())) continue;
            String label = labels.path(field.key()).textValue();
            if (label == null || label.isBlank() || label.length() > 160 || label.chars().anyMatch(Character::isISOControl)) {
                throw new IOException("Unclassified clinical print field");
            }
            count++;
        }
        if (count != labels.size()) throw new IOException("Unexpected print disclosure label");
    }

    /** Static labels only. Neither clinical values nor arbitrary imported field names enter the notice. */
    static List<String> omissions(Definition definition, LegacyFormValues values) {
        var layout = definition.asset("assets/print.json");
        var mapped = mapped(layout);
        // A composite symbol is printed only when all its answers agree. Alert
        // clinicians to a selected component that cannot be represented alone.
        for (var page : layout.path("pages")) {
            for (var item : page.path("placements")) {
                for (String kind : List.of("check", "cross")) {
                    var keys = item.path(kind);
                    if (keys.size() <= 1) continue;
                    boolean complete = true;
                    for (var node : keys) complete &= Boolean.TRUE.equals(values.flags().get(node.textValue()));
                    if (!complete) for (var node : keys) mapped.remove(node.textValue());
                }
            }
        }
        var labels = layout.path("unplacedLabels");
        var remaining = new HashSet<>(values.flags().keySet());
        var result = new LinkedHashSet<String>();
        for (var field : definition.bindings().fields()) {
            String key = field.key();
            if (field.kind().flag()) remaining.remove(key);
            if (mapped.contains(key) || field.semantics().emptyHint() || "c_fsa".equals(key)) continue;
            if (field.kind().flag()) {
                if (!Boolean.TRUE.equals(values.flags().get(key))) continue;
            } else {
                String value = values.columns().get(key);
                if (!FieldValueRules.hasText(value)) continue;
                if (("-1".equals(value) && ("c_APGAR1min".equals(key) || "c_APGAR5min".equals(key)))) continue;
            }
            String label = labels.path(key).textValue();
            // Older pinned releases have the same identifiers, but no label catalogue.
            if (label == null) label = key.replaceFirst("^[pc][0-4]?_", "")
                    .replaceFirst("(OkConcerns|Ok|No)$", "").replaceAll("([a-z])([A-Z0-9])", "$1 $2");
            result.add("Page " + field.page() + " – " + label);
        }
        if (FieldValueRules.hasText(values.columns().get("c_riskFactors"))) result.add("Historical risk factors");
        if (values.columns().entrySet().stream().anyMatch(entry ->
                entry.getKey().startsWith("p5_") && FieldValueRules.hasText(entry.getValue()))) {
            result.add("Historical Guide V immunization data");
        }
        if (remaining.stream().anyMatch(key -> Boolean.TRUE.equals(values.flags().get(key)))) {
            result.add("Additional historical selections");
        }
        return List.copyOf(result);
    }

    /** Fully render all requested pages before sending any bytes to the clinician. */
    public static void write(OutputStream output, Definition definition, Properties values, List<Integer> pages)
            throws IOException {
        verify(definition);
        if (pages.isEmpty() || pages.size() > 4 || new HashSet<>(pages).size() != pages.size()
                || !Set.of(1, 2, 3, 4).containsAll(pages)) throw new IOException("Invalid page selection");
        for (var group : definition.bindings().groups()) {
            if (group.stream().filter(key -> "checked='checked'".equals(values.getProperty(key))).count() > 1) {
                throw new IOException("Conflicting report selections");
            }
        }
        var specification = definition.asset("assets/print.json");
        var layout = specification.required("pages");
        var buffer = new ByteArrayOutputStream();
        try (var document = new PDDocument(); var stream = RourkeReport.class.getResourceAsStream(FONT)) {
            if (stream == null) throw new RenderingException(Reason.FONT_UNAVAILABLE, "Rourke Baby Record");
            var font = PDType0Font.load(document, stream);
            var check = image(document, definition, "check.png");
            var cross = image(document, definition, "cross.png");
            for (int number : pages) {
                var page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (var canvas = new PDPageContentStream(document, page)) {
                    // The package coordinates are 200 dpi pixels. PDF dimensions are 72 points/inch.
                    // Transform the background, text and marks together to the original Letter sheet.
                    canvas.transform(Matrix.getScaleInstance(
                            PDRectangle.LETTER.getWidth() / WIDTH, PDRectangle.LETTER.getHeight() / HEIGHT));
                    canvas.drawImage(image(document, definition, "page" + number + ".png"), 0, 0, WIDTH, HEIGHT);
                    for (var item : layout.get(number - 1).required("placements")) {
                        int x = item.required("x").intValue();
                        int w = item.required("width").intValue();
                        int h = item.required("height").intValue();
                        int y = HEIGHT - item.required("y").intValue() - h;
                        if ("mark".equals(item.required("kind").textValue())) {
                            boolean yes = allSelected(item.required("check"), values);
                            boolean no = allSelected(item.required("cross"), values);
                            if (yes && no) throw new IOException("Conflicting report marks");
                            if (yes || no) canvas.drawImage(yes ? check : cross, x, y, w, h);
                        } else {
                            String value = values.getProperty(item.required("field").textValue(), "");
                            if (!value.isEmpty()) draw(canvas, font, item.required("fontSize").asInt(),
                                    value, x, y, w, h);
                        }
                    }
                }
            }
            for (var sheet : specification.path("supplemental")) {
                if (pages.contains(sheet.required("page").intValue())) writeNotes(document, font, sheet, values);
            }
            document.save(buffer);
        } catch (IllegalArgumentException _) {
            throw new RenderingException(Reason.UNSUPPORTED_CHARACTER, "Rourke Baby Record");
        }
        buffer.writeTo(output);
    }

    /** Render complete notes on extra sheets with repeated identifiers and continuation labels. */
    private static void writeNotes(PDDocument document, PDType0Font font, JsonNode sheet, Properties values)
            throws IOException {
        final int width = 540;
        final int size = 11;
        final int capacity = 43;
        var lines = new ArrayList<String>();
        int number = 1;
        for (var item : sheet.required("items")) {
            var text = values.getProperty(item.required("field").textValue(), "");
            if (!FieldValueRules.hasText(text)) continue;
            var content = wrap(font, text.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    "),
                    1000f * width / size, 65536);
            if (content == null) throw new RenderingException(Reason.TEXT_OVERFLOW, "Rourke Baby Record");
            boolean heading = true;
            for (String line : content) {
                if (lines.size() + (heading ? 2 : 1) > capacity) {
                    writeSheet(document, font, sheet, values, number++, lines);
                    lines.clear();
                    heading = true;
                }
                if (heading) lines.add(item.required("label").textValue());
                heading = false;
                lines.add(line);
            }
            if (lines.size() < capacity) lines.add("");
        }
        if (!lines.isEmpty()) writeSheet(document, font, sheet, values, number, lines);
    }

    private static void writeSheet(PDDocument document, PDType0Font font, JsonNode sheet, Properties values,
                                   int number, List<String> lines) throws IOException {
        var page = new PDPage(PDRectangle.LETTER);
        document.addPage(page);
        try (var canvas = new PDPageContentStream(document, page)) {
            draw(canvas, font, 14, sheet.required("title").textValue(), 36, 736, 540, 20);
            draw(canvas, font, 11, values.getProperty("c_pName", ""), 36, 712, 540, 18);
            draw(canvas, font, 11, "Date of birth: " + values.getProperty("c_birthDate", ""), 36, 692, 540, 18);
            int y = 666;
            for (String line : lines) {
                if (!line.isEmpty()) draw(canvas, font, 11, line, 36, y, 540, 14);
                y -= 14;
            }
            draw(canvas, font, 9, "Notes " + number, 36, 36, 540, 16);
        }
    }

    private static boolean allSelected(JsonNode keys, Properties values) {
        for (var key : keys) {
            if (!"checked='checked'".equals(values.getProperty(key.textValue()))) return false;
        }
        return true;
    }

    private static PDImageXObject image(PDDocument document, Definition definition, String name) throws IOException {
        var encoded = definition.assets().get("assets/" + name).substring(PNG.length());
        return PDImageXObject.createFromByteArray(document, Base64.getDecoder().decode(encoded), name);
    }

    private static void draw(PDPageContentStream canvas, PDType0Font font, int maximum, String value,
                             int x, int y, int width, int height) throws IOException {
        String text = value.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ");
        for (int size = maximum; size >= MINIMUM; size--) {
            float leading = size * 1.2f;
            int limit = (int) (height / leading);
            var lines = wrap(font, text, 1000f * width / size, limit);
            if (lines == null) continue;
            canvas.beginText();
            canvas.setFont(font, size);
            canvas.setLeading(leading);
            canvas.newLineAtOffset(x, y + height - size);
            for (String line : lines) {
                canvas.showText(line);
                canvas.newLine();
            }
            canvas.endText();
            return;
        }
        throw new RenderingException(Reason.TEXT_OVERFLOW, "Rourke Baby Record");
    }

    private static List<String> wrap(PDType0Font font, String text, float width, int maxLines) throws IOException {
        var lines = new ArrayList<String>();
        int start = 0;
        float used = 0;
        for (int i = 0; i < text.length();) {
            int point = text.codePointAt(i);
            int next = i + Character.charCount(point);
            float glyph = point == '\n' ? 0 : font.getStringWidth(text.substring(i, next));
            if (glyph > width) return null;
            if (point == '\n' || used + glyph > width) {
                lines.add(text.substring(start, i));
                if (lines.size() >= maxLines) return null;
                start = point == '\n' ? next : i;
                used = 0;
            }
            used += glyph;
            i = next;
        }
        lines.add(text.substring(start));
        return lines.size() <= maxLines ? lines : null;
    }
}
