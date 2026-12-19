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
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The approved A4 template has a top-left origin. Copy only a background page's
 * paint operations into a fresh document. Never copy annotations, forms or scripts.
 */
final class NativeVisitPdf {
    private static final int WIDTH = 595;
    private static final int HEIGHT = 841;
    private static final Set<String> CHART = Set.of("c_male", "c_female");
    private static final Set<String> ATTRIBUTES = Set.of("field", "x", "y", "font", "fontSize", "italic", "rotation",
            "align", "endX", "endY", "lineHeight", "mark");

    private NativeVisitPdf() {}

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Incompatible visit guide report");
    }

    private static int number(JsonNode item, String key, int low, int high) throws IOException {
        var value = item.path(key);
        check(value.isInt() && value.intValue() >= low && value.intValue() <= high);
        return value.intValue();
    }

    private static byte[] background(Definition definition, String name) throws IOException {
        String value = definition.assets().get("assets/" + name);
        check(value != null && !value.isBlank());
        return Base64.getDecoder().decode(value);
    }

    private static void checkSize(PdfReader template, int count) throws IOException {
        check(template.getNumberOfPages() == count);
        for (int n = 1; n <= count; n++) {
            Rectangle box = template.getPageSize(n);
            check(template.getPageRotation(n) == 0 && box.getWidth() == WIDTH && box.getHeight() == HEIGHT);
        }
    }

    static void verify(Definition definition) throws IOException {
        var layout = definition.asset("assets/print.json");
        int count = definition.views().size();
        check(layout != null && number(layout, "format", 1, 1) == 1 && "pdf-overlay".equals(layout.path("layout").asText())
                && "all.pdf".equals(layout.path("combined").asText()) && layout.path("pages").isArray()
                && layout.get("pages").size() == count && layout.path("withoutPlacement").isArray()
                && layout.get("withoutPlacement").isEmpty() && layout.path("sourceOnly").isArray()
                && layout.get("sourceOnly").size() == CHART.size());
        var sources = new HashSet<>(CHART);
        for (var source : layout.get("sourceOnly")) check(sources.remove(source.textValue()));
        var fields = new HashMap<String, FormBindings.Field>();
        for (var f : definition.bindings().fields()) fields.put(f.key(), f);
        int n = 0;
        for (var page : layout.get("pages")) {
            n++;
            String name = "page" + n + ".pdf";
            check(number(page, "page", n, n) == n && name.equals(page.path("background").asText())
                    && page.path("placements").isArray());
            var expected = new HashSet<>(CHART);
            for (var f : fields.values()) if (f.page() == n) expected.add(f.key());
            for (var mirror : definition.bindings().mirrors()) if (mirror.page() == n) expected.add(mirror.key());
            for (var item : page.get("placements")) {
                String key = item.path("field").textValue();
                check(expected.remove(key) && item.propertyStream().allMatch(p -> ATTRIBUTES.contains(p.getKey())));
                var field = fields.get(key);
                String mark = CHART.contains(key) ? "x" : !field.kind().flag() ? ""
                        : field.kind() == FormBindings.Kind.RADIO && key.endsWith("No") ? "cross" : "check";
                String face = switch (mark) {
                    case "check", "cross" -> "ZAPFDINGBATS";
                    default -> "HELVETICA";
                };
                check(knownAlignment(item) && mark.equals(item.path("mark").asText(""))
                        && face.equals(item.path("font").textValue()) && number(item, "rotation", 0, 0) == 0
                        && item.path("italic").isBoolean());
                number(item, "fontSize", 6, 16);
                int x = number(item, "x", 0, WIDTH - 1);
                int y = number(item, "y", 1, HEIGHT);
                if (item.has("endX")) {
                    check(mark.isEmpty());
                    number(item, "endX", x + 1, WIDTH);
                    int top = number(item, "endY", 0, y - 1);
                    number(item, "lineHeight", 6, y - top);
                } else check(!item.has("endY") && !item.has("lineHeight"));
            }
            check(expected.isEmpty());
            try (var template = new PdfReader(background(definition, name))) {
                checkSize(template, 1);
            }
        }
        try (var template = new PdfReader(background(definition, "all.pdf"))) {
            checkSize(template, count);
        }
    }

    private static boolean knownAlignment(JsonNode item) {
        return List.of("left", "centre", "center").contains(item.path("align").asText());
    }

    static byte[] render(Definition definition, NativeVisitSnapshot snapshot, boolean all) throws IOException {
        if (snapshot.table() != NativeVisitTable.FOUR_GUIDE || !definition.view().equals(snapshot.view())) {
            throw new IllegalArgumentException("Incompatible visit guide");
        }
        var pages = definition.asset("assets/print.json").get("pages");
        int first = all ? 1 : definition.views().indexOf(snapshot.view()) + 1;
        int last = all ? pages.size() : first;
        check(first > 0);
        var output = new ByteArrayOutputStream();
        String background = all ? "all.pdf" : "page" + first + ".pdf";
        try (var template = new PdfReader(background(definition, background));
             var document = new Document(new Rectangle(WIDTH, HEIGHT))) {
            checkSize(template, last - first + 1);
            var writer = PdfWriter.getInstance(document, output);
            document.open();
            for (int n = first; n <= last; n++) {
                if (n != first) document.newPage();
                var canvas = writer.getDirectContent();
                canvas.addTemplate(writer.getImportedPage(template, n - first + 1), 0, 0);
                for (var item : pages.get(n - 1).get("placements")) draw(canvas, snapshot, item);
            }
        }
        return output.toByteArray();
    }

    private static void draw(PdfContentByte canvas, NativeVisitSnapshot snapshot, JsonNode item) throws IOException {
        String key = item.get("field").textValue();
        String value = switch (key) {
            case "c_male" -> "Male".equals(snapshot.sex()) ? "x" : null;
            case "c_female" -> "Female".equals(snapshot.sex()) ? "x" : null;
            default -> snapshot.display(key, snapshot.raw().get(key));
        };
        if (value == null || value.isEmpty()) return;
        String mark = item.path("mark").asText();
        boolean symbol = "check".equals(mark) || "cross".equals(mark);
        if (symbol) {
            if ("0".equals(value)) return;
            if (!"1".equals(value)) throw new IOException("Review the unrecognized selection before printing");
            value = "cross".equals(mark) ? "\u2715" : "\u2713";
        }
        String face = symbol ? BaseFont.ZAPFDINGBATS
                : item.get("italic").asBoolean() ? BaseFont.HELVETICA_OBLIQUE : BaseFont.HELVETICA;
        var base = PdfFonts.createFont(face, symbol ? BaseFont.ZAPFDINGBATS : BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        var font = new Font(base, item.get("fontSize").intValue());
        float x = item.get("x").floatValue();
        float y = HEIGHT - item.get("y").floatValue();
        int alignment = "left".equals(item.get("align").textValue()) ? PdfContentByte.ALIGN_LEFT : PdfContentByte.ALIGN_CENTER;
        if (item.has("endX")) {
            var text = new ColumnText(canvas);
            text.setSimpleColumn(x, y, item.get("endX").floatValue(), HEIGHT - item.get("endY").floatValue(),
                    item.get("lineHeight").floatValue(), alignment);
            text.setText(PdfFonts.phrase(value, font));
            if (ColumnText.hasMoreText(text.go())) throw overflow();
        } else {
            if (value.contains("\n") || value.contains("\r")
                    || ColumnText.getWidth(PdfFonts.phrase(value, font)) > WIDTH - x) throw overflow();
            PdfFonts.showTextAligned(canvas, alignment, value, font, x, y, 0);
        }
    }

    private static IOException overflow() {
        return new IOException("Answer does not fit its report box");
    }
}
