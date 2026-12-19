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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Use generated pages and synthetic answers only. No licensed package is needed. */
@Tag("form")
class NativeVisitPdfUnitTest {
    private static final NativeVisitTable TABLE = NativeVisitTable.FOUR_GUIDE;
    private static final String VIEW = TABLE.pages.getFirst();
    private static final String REPORT = "assets/print.json";

    private static String template(int pages) {
        var buffer = new ByteArrayOutputStream();
        try (var doc = new Document(new Rectangle(595, 841))) {
            PdfWriter.getInstance(doc, buffer);
            doc.open();
            for (int i = 1; i <= pages; i++) {
                if (i > 1) doc.newPage();
                doc.add(new Paragraph("Test page " + i));
            }
        }
        return Base64.getEncoder().encodeToString(buffer.toByteArray());
    }

    private static ObjectNode put(ArrayNode panel, String field, int y) {
        return panel.addObject().put("field", field).put("x", 72).put("y", y)
                .put("font", "HELVETICA").put("fontSize", 10).put("align", "left")
                .put("rotation", 0).put("italic", false);
    }

    private static Definition form() {
        var assets = new HashMap<String, String>();
        var layout = new ObjectMapper().createObjectNode();
        layout.put("format", 1).put("layout", "pdf-overlay").put("combined", "all.pdf");
        layout.putArray("sourceOnly").add("c_male").add("c_female");
        layout.putArray("withoutPlacement");
        var pages = layout.putArray("pages");
        String one = template(1);
        assets.put("assets/all.pdf", template(4));
        for (int n = 1; n <= 4; n++) {
            String name = "page" + n + ".pdf";
            assets.put("assets/" + name, one);
            var panel = pages.addObject().put("page", n).put("background", name).putArray("placements");
            put(panel, "c_male", 100).put("mark", "x");
            put(panel, "c_female", 120).put("mark", "x");
            if (n == 1) {
                put(panel, "c_birthDate", 140);
                put(panel, "p1_breastFeeding1w", 160).put("mark", "check").put("font", "ZAPFDINGBATS");
                put(panel, "p1_carSeatNo", 180).put("mark", "cross").put("font", "ZAPFDINGBATS");
                put(panel, "c_birthRemarks", 260).put("endX", 220).put("endY", 190).put("lineHeight", 12);
            }
        }
        assets.put(REPORT, layout.toString());
        assets.put("assets/introduction.json", "{\"paragraphs\":[]}");
        assets.put("assets/workflow.json", "{\"toCentimetres\":[],\"toKilograms\":[]}");
        var bindings = new FormBindings("rourke-2006", "2006", List.of(
                new Field("c_birthDate", Kind.TEXT, 1, true, null, List.of()),
                new Field("p1_breastFeeding1w", Kind.CHECKBOX, 1, false, null, List.of()),
                new Field("p1_carSeatNo", Kind.RADIO, 1, false, "seat", List.of()),
                new Field("c_birthRemarks", Kind.TEXTAREA, 1, false, null, List.of())), List.of());
        return new Definition("native-visit-row", VIEW, TABLE.formClass, TABLE.schema.table(), bindings,
                "a".repeat(64), "Test", "{}", assets, null, TABLE.pages);
    }

    private static NativeVisitSnapshot visitSnapshot(String sex, Map<String, String> changes, boolean mismatch) {
        var raw = new HashMap<String, String>();
        TABLE.schema.columns().keySet().forEach(key -> raw.put(key, null));
        raw.put("ID", "42");
        raw.put("demographic_no", "12");
        raw.put("c_birthDate", "2020-02-29");
        raw.put("c_birthRemarks", "Routine visit");
        raw.put("p1_breastFeeding1w", "1");
        raw.put("p1_carSeatNo", "1");
        raw.putAll(changes);
        return new NativeVisitSnapshot(TABLE, VIEW, 12, 42, 42, raw, sex, mismatch);
    }

    @Test
    void rendersSelectedAndCombinedTemplatesWithDayFirstDates() throws Exception {
        var d = form();
        NativeVisitPdf.verify(d);
        var snapshot = visitSnapshot("Female", Map.of(), false);
        for (boolean all : List.of(false, true)) {
            try (var pdf = new PdfReader(NativeVisitPdf.render(d, snapshot, all))) {
                assertEquals(all ? 4 : 1, pdf.getNumberOfPages());
                String page = new PdfTextExtractor(pdf).getTextFromPage(1);
                assertTrue(page.contains("29/02/2020"));
                assertTrue(page.contains("Routine visit"));
            }
        }
    }

    @Test
    void incompatibleSelectionOrOverflowDoesNotPrintAPartialAnswer() throws Exception {
        var d = form();
        for (var change : List.of(Map.of("p1_breastFeeding1w", "3"),
                Map.of("c_birthRemarks", "Overflow ".repeat(250)),
                Map.of("c_birthDate", "Date\nwith line breaks"))) {
            var invalid = visitSnapshot("Male", change, false);
            assertThrows(IOException.class, () -> NativeVisitPdf.render(d, invalid, false));
        }
    }

    @Test
    void rejectsMissingDuplicateOrOutOfBoundsPlacementsAndInvalidTemplates() throws Exception {
        var d = form();
        var original = d.assets().get(REPORT);
        for (var replacing : List.of(
                original.replace("\"x\":72", "\"x\":595"),
                original.replace("\"c_birthDate\"", "\"c_female\""),
                original.replace("\"endX\":220", "\"endX\":72"),
                original.replace("\"mark\":\"cross\"", "\"mark\":\"check\""),
                original.replace("\"sourceOnly\"", "\"unapproved\""), original)) {
            var assets = new HashMap<>(d.assets());
            if (original.equals(replacing)) assets.put("assets/all.pdf", assets.get("assets/page1.pdf"));
            assets.put(REPORT, replacing);
            var bad = new Definition(d.family(), VIEW, d.formClass(), d.table(), d.bindings(), d.digest(),
                    d.title(), d.json(), assets, null, TABLE.pages);
            assertThrows(IOException.class, () -> NativeVisitPdf.verify(bad));
        }
    }

    @Test
    void reportsAndIdentityNoticesApplyToTheSelectedRecord() throws Exception {
        var d = form();
        var adapter = d.adapter();
        assertTrue(adapter.supportsPrint(VIEW, "preview"));
        assertTrue(adapter.supportsPrint(VIEW, "previewall"));
        assertFalse(adapter.supportsPrint(TABLE.entry, "preview"));
        assertFalse(adapter.supportsPrint(VIEW, "save"));
        assertFalse(NativeVisitRowAdapter.original().supportsPrint(VIEW, "previewall"));
        for (String sex : List.of("Male", "Female", "Unknown")) {
            var snapshot = visitSnapshot(sex, Map.of(), true);
            var opening = NativeVisitRowAdapter.guideSupport(d, snapshot, snapshot.opening(d.bindings()));
            assertEquals(true, opening.context().get("identityMismatch"));
            assertEquals("29/02/2020", opening.values().columns().get("c_birthDate"));
            assertNotEquals(snapshot.fingerprint(), visitSnapshot(sex, Map.of(), false).fingerprint());
            assertEquals(!"Unknown".equals(sex), opening.context().containsKey("headUrl"));
            if (!sex.equals("Unknown")) {
                String url = opening.context().get("headUrl").toString();
                assertTrue(url.contains("demographic_no=12&formId=42"));
                assertTrue(url.contains(sex.equals("Female") ? "Girls" : "Boys"));
            }
        }
    }
}
