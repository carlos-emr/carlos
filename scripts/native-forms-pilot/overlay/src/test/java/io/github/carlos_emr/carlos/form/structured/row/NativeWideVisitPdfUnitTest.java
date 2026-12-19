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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic headings and backgrounds, with no licensed pages or clinical fixtures in this repository. */
@Tag("unit")
@Tag("form")
class NativeWideVisitPdfUnitTest {
    private static final String ORIGINAL = "assets/oscar19-page3.pdf";
    private static final String LABELS = "assets/continuation-labels.json";
    private static final String PRINT = "assets/print.json";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static String background(String name, int pages) {
        var bytes = new ByteArrayOutputStream();
        try (var document = new Document(PageSize.LETTER)) {
            PdfWriter.getInstance(document, bytes);
            document.open();
            for (int i = 1; i <= pages; i++) {
                if (i > 1) document.newPage();
                document.add(new Paragraph(name + " " + i));
            }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    private static ObjectNode place(ArrayNode items, String field, int y) {
        return items.addObject().put("field", field).put("align", "left").put("x", 48).put("y", y)
                .put("font", "HELVETICA").put("fontSize", 8).put("italic", false).put("rotation", 0);
    }

    private static Definition form() throws Exception {
        var assets = new HashMap<String, String>();
        assets.put(ORIGINAL, background("Historical guide", 1));
        assets.put("assets/all.pdf", background("Original guide", 4));
        var workflow = JSON.createObjectNode();
        var sha = MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(assets.get(ORIGINAL)));
        workflow.putObject("historicalPrint").put("page", 3).put("background", ORIGINAL)
                .put("sha256", HexFormat.of().formatHex(sha)).put("requiresVerifiedProvenance", true);
        assets.put("assets/workflow.json", workflow.toString());
        var layout = JSON.createObjectNode().put("format", 1).put("layout", "pdf-overlay").put("combined", "all.pdf");
        layout.putArray("sourceOnly").add("c_male").add("c_female").add("c_famHistory").add("p1_fontanelles1wOkConcerns");
        layout.putArray("withoutPlacement").add("p1_fontanelles1wNo").add("p1_testNotDiscussed")
                .add("p2_milkNo").add("p3_notes").add("c_APGAR1min");
        var pages = layout.putArray("pages");
        var single = background("Guide", 1);
        for (int n = 1; n <= 4; n++) {
            var file = "page" + n + ".pdf";
            assets.put("assets/" + file, n == 3 ? background("Corrected third guide", 1) : single);
            var items = pages.addObject().put("page", n).put("background", file).putArray("placements");
            place(items, "c_pName", 90);
            place(items, "c_birthDate", 110);
            place(items, "c_male", 130).put("mark", "x");
            place(items, "c_female", 150).put("mark", "x");
            place(items, "c_riskFactors", 180).put("endX", 167).put("endY", 217).put("lineHeight", 10);
            if (n == 1) place(items, "p1_fontanelles1wOkConcerns", 249).put("font", "ZAPFDINGBATS").put("mark", "cross");
            else place(items, "c_famHistory", 249);
            if (n == 3) place(items, "p3_date9m", 288).put("endX", 160).put("endY", 297).put("lineHeight", 10);
        }
        assets.put(PRINT, layout.toString());
        var fields = List.of(new Field("c_pName", Kind.TEXT, 1, true, null, List.of()),
                new Field("c_birthDate", Kind.TEXT, 1, true, null, List.of()),
                new Field("c_riskFactors", Kind.TEXTAREA, 1, false, null, List.of()),
                new Field("p1_fontanelles1wNo", Kind.RADIO, 1, false, "examination", List.of()),
                new Field("p1_testNotDiscussed", Kind.RADIO, 1, false, "test", List.of()),
                new Field("p2_milkNo", Kind.RADIO, 2, false, "milk", List.of()),
                new Field("p3_notes", Kind.TEXTAREA, 3, false, null, List.of()),
                new Field("p3_date9m", Kind.TEXT, 3, true, null, List.of()),
                new Field("c_APGAR1min", Kind.SELECT, 1, false, null, List.of("-1", "0", "1")));
        var labels = JSON.createObjectNode();
        fields.forEach(field -> labels.put(field.key(), "Label for " + field.key()));
        for (var key : List.of("c_famHistory", "p2_liquids6mNo", "p3_reachesOk", "p3_reachesNo")) labels.put(key, key);
        assets.put(LABELS, labels.toString());
        var bindings = new FormBindings("rourke-2009", "2009", fields, List.of());
        return new Definition("native-visit-row", "guide", "Rourke2009", "formRourke2009", bindings,
                "1".repeat(64), "Guide", "{}", assets, null, List.of("guide"));
    }

    private static Map<String, String> record(Definition d) {
        var raw = new HashMap<String, String>();
        d.bindings().fields().forEach(f -> raw.put(f.key(), null));
        for (var k : List.of("p2_liquids6mNo", "p3_reachesOk", "p3_reachesNo", "c_famHistory")) raw.put(k, null);
        raw.put("demographic_no", "33");
        raw.put("c_pName", "Test Example");
        raw.put("c_birthDate", "2020-02-29");
        raw.put("p3_date9m", "2020-11-29");
        raw.put("p1_fontanelles1wNo", "1");
        raw.put("c_APGAR1min", "-1");
        return raw;
    }

    @Test
    void printsCorrectedThirdGuideWithSavedAnswersForBothHistoricalAndNewRevisions() throws Exception {
        var d = form();
        NativeWideVisitPdf.verify(d);
        for (var oscar : List.of(false, true)) {
            try (var report = Loader.loadPDF(NativeWideVisitPdf.render(d, record(d), "Female", oscar))) {
                assertEquals(4, report.getNumberOfPages());
                var text = new PDFTextStripper().getText(report);
                assertTrue(text.contains("29/02/2020"));
                assertTrue(text.contains("29/11/2020"));
                assertFalse(text.contains("Historical guide 1"));
                assertFalse(text.contains("Original guide 3"));
                var third = new PDFTextStripper();
                third.setStartPage(3);
                third.setEndPage(3);
                var page = third.getText(report);
                assertTrue(page.contains("Corrected third guide 1"));
                assertTrue(page.contains("29/11/2020"));
                for (int i : List.of(1, 2, 4)) assertTrue(text.contains("Original guide " + i));
            }
        }
    }

    @Test
    void originalTemplateOmissionsHiddenFlagsAndOverflowRemainReadable() throws Exception {
        var d = form();
        var raw = record(d);
        raw.put("p2_milkNo", "1");
        raw.put("p1_testNotDiscussed", "1");
        raw.put("p3_reachesNo", "1");
        raw.put("c_APGAR1min", "0");
        raw.put("c_riskFactors", "Long text ".repeat(1050) + "FINALWORD");
        raw.put("p3_notes", "Additional findings");
        try (var report = Loader.loadPDF(NativeWideVisitPdf.render(d, raw, "Unknown", true))) {
            assertTrue(report.getNumberOfPages() > 5);
            var text = new PDFTextStripper().getText(report);
            for (var expected : List.of("See continuation", "Not discussed", "Label for p2_milkNo", "Additional findings",
                    "Label for c_APGAR1min", "p3_reachesNo", "FINALWORD")) assertTrue(text.contains(expected), expected);
            assertTrue(text.contains("OSCAR 19 source"));
            assertFalse(text.contains("OSCAR 19 background"));
            assertEquals(text.indexOf("FINALWORD"), text.lastIndexOf("FINALWORD"));
        }
    }

    @Test
    void rejectsWrongBackgroundMissingLabelsAndDuplicatePlacementsBeforeUse() throws Exception {
        var source = form();
        for (String bad : List.of("missing", "incorrect", "missing-third", "label", "duplicate", "mark")) {
            var assets = new HashMap<>(source.assets());
            switch (bad) {
                case "missing" -> assets.remove(ORIGINAL);
                case "missing-third" -> assets.remove("assets/page3.pdf");
                case "incorrect" -> assets.put(ORIGINAL, background("Wrong", 1));
                case "label" -> assets.put(LABELS, "{}");
                case "duplicate" -> assets.put(PRINT, assets.get(PRINT).replace("c_pName", "c_birthDate"));
                case "mark" -> assets.put(PRINT, assets.get(PRINT).replace("cross", "check"));
                default -> fail();
            }
            var changed = new Definition(source.family(), source.view(), source.formClass(), source.table(), source.bindings(),
                    source.digest(), source.title(), source.json(), assets, null, source.views());
            assertThrows(IOException.class, () -> NativeWideVisitPdf.verify(changed), bad);
            if ("missing-third".equals(bad)) {
                for (boolean historical : List.of(true, false)) {
                    assertThrows(IOException.class, () -> NativeWideVisitPdf.render(changed, record(source), "Male", historical));
                }
            } else if ("missing".equals(bad) || "incorrect".equals(bad)) {
                assertThrows(IOException.class, () -> NativeWideVisitPdf.render(changed, record(source), "Male", true));
            }
        }
    }
}
