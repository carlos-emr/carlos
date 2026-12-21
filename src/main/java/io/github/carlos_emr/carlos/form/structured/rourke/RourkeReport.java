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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.SequencedMap;
import java.util.Set;

/** Draw the pinned edition's inert placements. Never execute report expressions supplied by a package. */
public final class RourkeReport {
    private static final String PAGES = "pages";
    private static final String PLACEMENTS = "placements";
    private static final String FIELD = "field";
    private static final String CHECK = "check";
    private static final String CROSS = "cross";
    private static final String SUPPLEMENTAL = "supplemental";
    private static final String ITEMS = "items";
    private static final String UNPLACED_LABELS = "unplacedLabels";
    private static final String POSTAL_METADATA = "c_fsa";

    private static final String FONT = "/net/sf/jasperreports/fonts/dejavu/DejaVuSans.ttf";
    private static final String PNG = "data:image/png;base64,";
    private static final int WIDTH = 1700;
    private static final int HEIGHT = 2200;
    private static final int MINIMUM = 8;
    private static final int NOTE_LINES = 43;

    private RourkeReport() {}

    /** Validate bounds once using the same typed coordinates as the PDF drawing path. */
    private record Placement(int x, int y, int width, int height) {
        static Placement read(JsonNode item) throws IOException {
            var box = new Placement(integer(item, "x"), integer(item, "y"),
                    integer(item, "width"), integer(item, "height"));
            if (box.x < 0 || box.y < 0 || box.width <= 0 || box.height <= 0
                    || box.x > WIDTH - box.width || box.y > HEIGHT - box.height) {
                throw new IOException("Invalid report bounds");
            }
            return box;
        }

        Placement pdfCoordinates() {
            return new Placement(x, HEIGHT - y - height, width, height);
        }
    }

    private static int integer(JsonNode node, String key) throws IOException {
        var value = node.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) throw new IOException("Invalid report integer");
        return value.intValue();
    }

    private static int fontSize(JsonNode item) throws IOException {
        var value = item.path("fontSize");
        // Published editions encode font sizes such as 16.0 as JSON decimals.
        if (!value.isNumber() || !value.canConvertToExactIntegral() || !value.canConvertToInt()
                || value.intValue() < MINIMUM || value.intValue() > 72) throw new IOException("Invalid report font");
        return value.intValue();
    }

    static JsonNode verify(Definition definition) throws IOException {
        var layout = definition.asset("assets/print.json");
        if (layout == null || integer(layout, "format") != 1 || !layout.path(PAGES).isArray()
                || layout.path(PAGES).size() != 4
                || !"DejaVu Sans".equals(layout.path("font").textValue())
                || integer(layout, "minimumFontSize") != MINIMUM) {
            throw new IOException("Unrecognized report format");
        }
        var text = new HashSet<>(Set.of("c_male", "c_female", "c_gestationalAge"));
        var flags = new HashSet<String>();
        for (var field : definition.bindings().fields()) (field.kind().flag() ? flags : text).add(field.key());
        var notes = new HashSet<>(RourkeSchema.NOTES);
        int index = 0;
        for (var page : layout.path(PAGES)) {
            verifyPage(page, ++index, text, flags, notes);
        }
        var supplemental = supplementalFields(definition, layout);
        notes.removeAll(supplemental);
        if (!notes.isEmpty()) throw new IOException("Missing report notes");
        verifyOmissions(definition, layout);
        for (String name : List.of("page1", "page2", "page3", "page4", CHECK, CROSS)) {
            if (!definition.assets().getOrDefault("assets/" + name + ".png", "").startsWith(PNG)) {
                throw new IOException("Missing report asset");
            }
        }
        return layout;
    }

    private static void verifyPage(JsonNode page, int index, Set<String> text, Set<String> flags,
                                   Set<String> notes) throws IOException {
        if (integer(page, "page") != index || integer(page, "width") != WIDTH
                || integer(page, "height") != HEIGHT
                || !("page" + index + ".png").equals(page.path("background").textValue())
                || !page.path(PLACEMENTS).isArray() || page.path(PLACEMENTS).isEmpty()) {
            throw new IOException("Invalid report page");
        }
        for (var item : page.path(PLACEMENTS)) {
            Placement.read(item);
            switch (item.path("kind").asText()) {
                case "text" -> {
                    String name = item.path(FIELD).textValue();
                    if (!text.contains(name)) throw new IOException("Invalid report text");
                    fontSize(item);
                    if (("p" + index + "_immunization").equals(name)) notes.remove(name);
                }
                case "mark" -> verifyMark(item, flags);
                    default -> throw new IOException("Unsupported report placement");
                }
            }
    }

    private static void verifyMark(JsonNode item, Set<String> flags) throws IOException {
        for (String mark : List.of(CHECK, CROSS)) {
            if (!item.path(mark).isArray() || item.path(mark).isEmpty()) {
                throw new IOException("Invalid report mark");
            }
            for (var key : item.path(mark)) {
                if (!flags.contains(key.textValue())) throw new IOException("Unknown report mark");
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
        var sheets = layout.path(SUPPLEMENTAL);
        if (!sheets.isMissingNode() && (!sheets.isArray() || sheets.size() > 4)) {
            throw new IOException("Invalid supplemental report sheets");
        }
        var pages = new HashSet<Integer>();
        for (var sheet : sheets) {
            int page = integer(sheet, "page");
            if (!pages.add(page) || page < 1 || page > 4 || !sheet.path(ITEMS).isArray()
                    || sheet.path(ITEMS).isEmpty() || !label(sheet.path("title"))) {
                throw new IOException("Invalid supplemental report page");
            }
            checkSheet(sheet, page, eligible, seen);
        }
        return seen;
    }

    private static void checkSheet(JsonNode sheet, int page, java.util.Map<String, Integer> eligible,
                                   Set<String> seen) throws IOException {
        for (var item : sheet.required(ITEMS)) {
            String key = item.path(FIELD).textValue();
            if (!Integer.valueOf(page).equals(eligible.get(key)) || !seen.add(key)
                    || !label(item.path("label"))) throw new IOException("Invalid supplemental field");
        }
    }

    private static boolean label(JsonNode node) {
        return node.isTextual() && !node.textValue().isBlank() && node.textValue().length() <= 120
                && node.textValue().chars().noneMatch(Character::isISOControl);
    }

    private static Set<String> mapped(JsonNode layout, java.util.function.Predicate<JsonNode> drawn) {
        var keys = new HashSet<String>();
        for (var page : layout.required(PAGES)) {
            addPlacements(keys, page, drawn);
        }
        for (var sheet : layout.path(SUPPLEMENTAL)) {
            for (var item : sheet.path(ITEMS)) keys.add(item.required(FIELD).textValue());
        }
        return keys;
    }

    private static void addPlacements(Set<String> keys, JsonNode page, java.util.function.Predicate<JsonNode> drawn) {
        for (var item : page.required(PLACEMENTS)) {
            if (item.has(FIELD)) keys.add(item.required(FIELD).textValue());
            for (String kind : List.of(CHECK, CROSS)) {
                var members = item.path(kind);
                if (drawn.test(members)) for (var key : members) keys.add(key.textValue());
            }
        }
    }

    private static void verifyOmissions(Definition definition, JsonNode layout) throws IOException {
        if (!layout.has(UNPLACED_LABELS)) return; // Archived guides predate explicit labels.
        var coverage = mapped(layout, members -> true);
        var labels = layout.required(UNPLACED_LABELS);
        if (!labels.isObject() || layout.path("demographicMetadata").size() != 1
                || !POSTAL_METADATA.equals(layout.at("/demographicMetadata/0").asText())
                || layout.path("unsetValues").size() != 2
                || !"-1".equals(layout.at("/unsetValues/c_APGAR1min").asText())
                || !"-1".equals(layout.at("/unsetValues/c_APGAR5min").asText())) {
            throw new IOException("Invalid print disclosure policy");
        }
        int count = 0;
        for (var field : definition.bindings().fields()) {
            if (coverage.contains(field.key()) || field.semantics().emptyHint() || POSTAL_METADATA.equals(field.key())) continue;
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
        return disclosures(definition.bindings(), values, definition.asset("assets/print.json")).labels();
    }

    /** Positions in the full legacy list, never inferred from words in a translated label. */
    record Omitted(List<String> labels, List<Integer> defaults) {
        Omitted {
            labels = List.copyOf(labels);
            defaults = List.copyOf(defaults);
        }

        private static Omitted ordered(SequencedMap<String, Boolean> entries) {
            var labels = new ArrayList<String>();
            var defaults = new ArrayList<Integer>();
            entries.forEach((text, initial) -> {
                if (initial) defaults.add(labels.size());
                labels.add(text);
            });
            return new Omitted(labels, defaults);
        }
    }

    private static Set<String> conflictingChoices(FormBindings bindings, LegacyFormValues values) {
        // Never collapse a conflicting stored selection into a group of routine choices.
        var conflicts = new HashSet<String>();
        for (var group : bindings.groups()) {
            if (group.stream().filter(key -> Boolean.TRUE.equals(values.flags().get(key))).count() > 1) {
                conflicts.addAll(group);
            }
        }
        return conflicts;
    }

    static Omitted disclosures(FormBindings bindings, LegacyFormValues values, JsonNode layout) {
        // Union the symbols actually drawn. A partial composite cannot hide an omission,
        // and an independent printed symbol still covers its answer.
        var mapped = mapped(layout, members -> allSelected(members, values));
        var labels = layout.path(UNPLACED_LABELS);
        var remaining = new HashSet<>(values.flags().keySet());
        var conflicts = conflictingChoices(bindings, values);
        var result = new LinkedHashMap<String, Boolean>();
        for (var field : bindings.fields()) {
            String key = field.key();
            if (field.kind().flag()) remaining.remove(key);
            // Visual suggestions are absent from values.flags(). An explicitly saved answer
            // with the same key still needs disclosure if it has no visible mark.
            if (mapped.contains(key) || POSTAL_METADATA.equals(key) || !hasAnswer(field, values)) continue;
            String label = labels.path(key).textValue();
            // Older pinned releases have the same identifiers, but no label catalogue.
            if (label == null) label = key.replaceFirst("^[pc][0-4]?_", "")
                    .replaceFirst("(OkConcerns|Ok|No)$", "").replaceAll("([a-z])([A-Z0-9])", "$1 $2");
            // A shared label belongs in the main list if even one of its answers is not a default.
            boolean initial = field.kind().flag() && field.semantics().emptyHint() && !conflicts.contains(key);
            result.merge("Page " + field.page() + " – " + label, initial, Boolean::logicalAnd);
        }
        if (FieldValueRules.hasText(values.columns().get("c_riskFactors"))) result.put("Historical risk factors", false);
        if (values.columns().entrySet().stream().anyMatch(entry ->
                entry.getKey().startsWith("p5_") && FieldValueRules.hasText(entry.getValue()))) {
            result.put("Historical Guide V immunization data", false);
        }
        if (remaining.stream().anyMatch(key -> Boolean.TRUE.equals(values.flags().get(key)))) {
            result.put("Additional historical selections", false);
        }
        return Omitted.ordered(result);
    }

    private static boolean hasAnswer(FormBindings.Field field, LegacyFormValues values) {
        String key = field.key();
        if (field.kind().flag()) return Boolean.TRUE.equals(values.flags().get(key));
        String value = values.columns().get(key);
        if (!FieldValueRules.hasText(value)) return false;
        return !"-1".equals(value) || !("c_APGAR1min".equals(key) || "c_APGAR5min".equals(key));
    }

    /** Fully render all requested pages before sending any bytes to the clinician. */
    public static void write(OutputStream output, Definition definition, Properties values, List<Integer> pages)
            throws IOException {
        var print = RourkeReprint.forPrint(definition, verify(definition));
        var specification = print.layout();
        verifySelection(definition, values, pages);
        var layout = specification.required(PAGES);
        var buffer = new ByteArrayOutputStream();
        try (var document = new PDDocument(); var stream = RourkeReport.class.getResourceAsStream(FONT)) {
            if (stream == null) throw new RenderingException(Reason.FONT_UNAVAILABLE, "Rourke Baby Record");
            print.identify(document.getDocumentInformation(), definition.digest());
            var font = PDType0Font.load(document, stream);
            var symbols = new Symbols(image(document, definition, "check.png"), image(document, definition, "cross.png"));
            for (int number : pages) {
                var page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (var canvas = new PDPageContentStream(document, page)) {
                    // The package coordinates are 200 dpi pixels. PDF dimensions are 72 points/inch.
                    // Transform the background, text and marks together to the original Letter sheet.
                    canvas.transform(Matrix.getScaleInstance(
                            PDRectangle.LETTER.getWidth() / WIDTH, PDRectangle.LETTER.getHeight() / HEIGHT));
                    canvas.drawImage(image(document, definition, "page" + number + ".png"), 0, 0, WIDTH, HEIGHT);
                    drawItems(canvas, font, symbols, layout.get(number - 1), values);
                }
            }
            for (var sheet : specification.path(SUPPLEMENTAL)) {
                if (pages.contains(sheet.required("page").intValue())) writeNotes(document, font, sheet, values);
            }
            document.save(buffer);
        } catch (IllegalArgumentException _) {
            throw new RenderingException(Reason.UNSUPPORTED_CHARACTER, "Rourke Baby Record");
        }
        buffer.writeTo(output);
    }

    private static void verifySelection(Definition definition, Properties values, List<Integer> pages) throws IOException {
        if (pages.isEmpty() || pages.size() > 4 || new HashSet<>(pages).size() != pages.size()
                || !Set.of(1, 2, 3, 4).containsAll(pages)) throw new IOException("Invalid page selection");
        for (var group : definition.bindings().groups()) {
            if (group.stream().filter(key -> "checked='checked'".equals(values.getProperty(key))).count() > 1) {
                throw new IOException("Conflicting report selections");
            }
        }
    }

    private record Symbols(PDImageXObject check, PDImageXObject cross) {}

    private static void drawItems(PDPageContentStream canvas, PDType0Font font, Symbols symbols, JsonNode page,
                                  Properties values) throws IOException {
        for (var item : page.required(PLACEMENTS)) {
            var placement = Placement.read(item).pdfCoordinates();
            if ("mark".equals(item.required("kind").textValue())) {
                drawMark(canvas, symbols, item, values, placement);
            } else {
                String value = values.getProperty(item.required(FIELD).textValue(), "");
                if (!value.isEmpty()) draw(canvas, font, fontSize(item), value, placement);
            }
        }
    }

    private static void drawMark(PDPageContentStream canvas, Symbols symbols, JsonNode item, Properties values,
                                 Placement box) throws IOException {
        boolean yes = allSelected(item.required(CHECK), values);
        boolean no = allSelected(item.required(CROSS), values);
        if (yes && no) throw new IOException("Conflicting report marks");
        if (yes || no) canvas.drawImage(yes ? symbols.check() : symbols.cross(),
                (float) box.x(), (float) box.y(), (float) box.width(), (float) box.height());
    }

    /** Render complete notes on extra sheets with repeated identifiers and continuation labels. */
    private static void writeNotes(PDDocument document, PDType0Font font, JsonNode sheet, Properties values)
            throws IOException {
        var lines = new ArrayList<String>();
        int number = 1;
        for (var item : sheet.required(ITEMS)) {
            var text = values.getProperty(item.required(FIELD).textValue(), "");
            if (!FieldValueRules.hasText(text)) continue;
            var content = wrap(font, printable(text), 1000f * 540 / 11, 65536)
                    .orElseThrow(() -> new RenderingException(Reason.TEXT_OVERFLOW, "Rourke Baby Record"));
            boolean heading = true;
            for (String line : content) {
                if (!fitsOnSheet(lines.size(), heading)) {
                    writeSheet(document, font, sheet, values, number++, lines);
                    lines.clear();
                    heading = true;
                }
                if (heading) lines.add(item.required("label").textValue());
                heading = false;
                lines.add(line);
            }
            if (lines.size() < NOTE_LINES) lines.add("");
        }
        if (!lines.isEmpty()) writeSheet(document, font, sheet, values, number, lines);
    }

    private static boolean fitsOnSheet(int lineCount, boolean heading) {
        // Never place a heading on a sheet without its first line of text.
        return lineCount + (heading ? 2 : 1) <= NOTE_LINES;
    }

    private static String printable(String value) {
        return value.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ");
    }

    private static void writeSheet(PDDocument document, PDType0Font font, JsonNode sheet, Properties values,
                                   int number, List<String> lines) throws IOException {
        var page = new PDPage(PDRectangle.LETTER);
        document.addPage(page);
        try (var canvas = new PDPageContentStream(document, page)) {
            draw(canvas, font, 14, sheet.required("title").textValue(), new Placement(36, 736, 540, 20));
            draw(canvas, font, 11, values.getProperty("c_pName", ""), new Placement(36, 712, 540, 18));
            draw(canvas, font, 11, "Date of birth: " + values.getProperty("c_birthDate", ""), new Placement(36, 692, 540, 18));
            int y = 666;
            for (String line : lines) {
                if (!line.isEmpty()) draw(canvas, font, 11, line, new Placement(36, y, 540, 14));
                y -= 14;
            }
            draw(canvas, font, 9, "Notes " + number, new Placement(36, 36, 540, 16));
        }
    }

    private static boolean allSelected(JsonNode keys, LegacyFormValues values) {
        for (var key : keys) {
            if (!Boolean.TRUE.equals(values.flags().get(key.textValue()))) return false;
        }
        return true;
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
                             Placement box) throws IOException {
        String text = printable(value);
        for (int size = maximum; size >= MINIMUM; size--) {
            float leading = size * 1.2f;
            int limit = (int) (box.height() / leading);
            var lines = wrap(font, text, 1000f * box.width() / size, limit);
            if (lines.isEmpty()) continue;
            canvas.beginText();
            canvas.setFont(font, (float) size);
            canvas.setLeading(leading);
            canvas.newLineAtOffset((float) box.x(), (float) box.y() + box.height() - size);
            for (String line : lines.orElseThrow()) {
                canvas.showText(line);
                canvas.newLine();
            }
            canvas.endText();
            return;
        }
        throw new RenderingException(Reason.TEXT_OVERFLOW, "Rourke Baby Record");
    }

    /** Empty means overflow. A present result can contain an intentionally blank line. */
    private static Optional<List<String>> wrap(PDType0Font font, String text, float width, int maxLines)
            throws IOException {
        var lines = new ArrayList<String>();
        int start = 0;
        float used = 0;
        int i = 0;
        while (i < text.length()) {
            int point = text.codePointAt(i);
            int next = i + Character.charCount(point);
            float glyph = point == '\n' ? 0 : font.getStringWidth(text.substring(i, next));
            if (glyph > width) return Optional.empty();
            if (point == '\n' || used + glyph > width) {
                lines.add(text.substring(start, i));
                if (lines.size() >= maxLines) return Optional.empty();
                start = point == '\n' ? next : i;
                used = 0;
            }
            used += glyph;
            i = next;
        }
        lines.add(text.substring(start));
        return lines.size() <= maxLines ? Optional.of(lines) : Optional.empty();
    }
}
