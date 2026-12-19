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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Tag("form")
class NativeFormRourke2020IntegrationTest {
    @Test
    void initialAgeUnitUsesCompletedMonthsAndValidatesThresholds() throws IOException {
        var mapper = new ObjectMapper();
        var rules = mapper.createObjectNode().put("monthsFrom", 1).put("yearsFromMonths", 24);
        var display = RourkeAdapter.AgeDisplay.read(rules);
        var birth = LocalDate.of(2024, 1, 31);
        assertEquals("day", display.unit(null, birth));
        assertEquals("day", display.unit(birth, birth.minusDays(1)));
        assertEquals("day", display.unit(birth, birth.plusDays(28)));
        assertEquals("month", display.unit(birth, birth.plusDays(29)));
        assertEquals("month", display.unit(birth, birth.plusYears(2).minusDays(1)));
        assertEquals("year", display.unit(birth, birth.plusYears(2)));
        assertThrows(IOException.class, () -> RourkeAdapter.AgeDisplay.read(rules.deepCopy().put("monthsFrom", 24)));
        assertThrows(IOException.class, () -> RourkeAdapter.AgeDisplay.read(rules.deepCopy().put("monthsFrom", "1")));
        assertThrows(IOException.class, () -> RourkeAdapter.AgeDisplay.read(rules.deepCopy().put("extra", 1)));
    }

    private static final RourkeEdition EDITION = RourkeEdition.GUIDE_2020;
    private static final FormBindings BINDINGS = new FormBindings("rourke-2020", "2020", List.of(
            new Field("c_birthDate", Kind.TEXT, 1, true, null, List.of()),
            new Field("c_startOfGestation", Kind.TEXT, 1, false, null, List.of()),
            new Field("p3_immunization", Kind.TEXTAREA, 3, false, null, List.of()),
            new Field("p4_immunization", Kind.TEXTAREA, 4, false, null, List.of())),
            List.of(), List.of(), 2, List.of(FormBindings.Action.SAVE), new FormBindings.Completion(0, 0));

    /** No external package, author artwork or clinical data is required for report regression tests. */
    private static Definition syntheticReport(int thirdPage) throws IOException {
        var mapper = new ObjectMapper();
        var layout = mapper.createObjectNode().put("format", 1).put("font", "DejaVu Sans").put("minimumFontSize", 8);
        var pages = layout.putArray("pages");
        var notes = layout.putArray("supplemental");
        var blank = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", blank));
        var png = "data:image/png;base64," + Base64.getEncoder().encodeToString(blank.toByteArray());
        var assets = new HashMap<>(Map.of("assets/check.png", png, "assets/cross.png", png));
        for (int i = 1; i <= 4; i++) {
            String image = "page" + i + ".png";
            assets.put("assets/" + image, png);
            pages.addObject().put("page", i).put("width", 1700).put("height", 2200).put("background", image)
                    .putArray("placements").addObject().put("kind", "text").put("field", "c_birthDate")
                    .put("x", 100).put("y", 100).put("width", 300).put("height", 30).put("fontSize", 12);
            if (i >= 3) {
                notes.addObject().put("page", i == 3 ? thirdPage : i).put("title", "Page " + i)
                        .putArray("items").addObject().put("field", "p" + i + "_immunization").put("label", "Visit");
            }
        }
        assets.put("assets/print.json", layout.toString());
        return new Definition("native-row-and-flags", EDITION.view, EDITION.form, EDITION.table,
                BINDINGS, "0".repeat(64), "Example", "{}", assets, null, List.of(EDITION.view));
    }

    @Test
    void selectedGuideIncludesItsOwnCompleteNotesOnlyAndSkipsBlankSheets() throws IOException {
        var definition = syntheticReport(3);
        var values = new Properties();
        values.setProperty("p3_immunization", "Répétition\n" + "Line\n".repeat(46) + "Last line");
        values.setProperty("p4_immunization", "Separate visit");
        var bytes = new ByteArrayOutputStream();
        RourkeReport.write(bytes, definition, values, List.of(3));
        try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
            assertEquals(3, pdf.getNumberOfPages());
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Répétition"));
            assertTrue(text.contains("Last line"));
            assertFalse(text.contains("Separate visit"));
        }
        bytes.reset();
        RourkeReport.write(bytes, definition, new Properties(), List.of(1, 2, 3, 4));
        try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
            assertEquals(4, pdf.getNumberOfPages());
        }
        bytes.reset();
        assertThrows(IOException.class, () -> RourkeReport.write(bytes, syntheticReport(2), values, List.of(2)));
        assertEquals(0, bytes.size());
    }

    @Test void editionsDoNotShareTableNamesOrDiscriminators() {
        var current = RourkeAdapter.for2020();
        var previous = new RourkeAdapter();
        assertTrue(current.supports("formrourke2020complete", "Rourke2020", "formRourke2020"));
        assertFalse(current.supports("formrourke2020complete", "Rourke2020", "formRourke2017"));
        assertFalse(previous.supports("formrourke2020complete", "Rourke2020", "formRourke2020"));
        assertEquals(348, EDITION.types.size());
        assertEquals(184, EDITION.types.keySet().stream().filter(k -> k.startsWith("p5_")).count());
        assertEquals("text", EDITION.types.get("p3_immunization"));
        assertTrue(EDITION.noteKeys.isEmpty());
        assertFalse(current.childTables().contains("native_form_note"));
        assertTrue(previous.childTables().contains("native_form_note"));
        assertEquals("formRourke2020", current.legacyTable("formrourke2020complete"));
        assertNull(current.legacyTable("formrourke2017complete"));
    }

    @Test void preserveImmunizationHistoryAndRawFlagsWhenEditingFourGuideRows() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=VALUE");
             var sql = connection.createStatement()) {
            var store = new RourkeStore(connection, EDITION);
            var columns = EDITION.types.entrySet().stream().map(entry -> entry.getKey() + " " + entry.getValue())
                    .collect(Collectors.joining(","));
            sql.execute("CREATE TABLE formRourke2020 (" + columns + ")");
            sql.execute("""
                    CREATE TABLE form_boolean_value
                    (form_name VARCHAR(50), form_id INT, field_name VARCHAR(50), value TINYINT)
                    """);
            sql.execute("""
                    INSERT INTO formRourke2020
                    (ID, demographic_no, formCreated, archived, c_birthDate, start_of_gestation, p3_immunization,
                     p4_immunization, p5_2CommentsHib, p5_2GiveDtHib, p5_2LotNHib)
                    VALUES (41, 101, '2025-07-01', 0, '2025-06-10', '2024-09-03', 'Prior', '', 'Hib', '2025-09-30', 'lot'),
                           (42, 101, '2025-07-01', 1, '2025-06-10', NULL, NULL, '', NULL, NULL, NULL)
                    """);
            sql.execute("""
                    INSERT INTO form_boolean_value VALUES
                      ('formRourke2020',41,'p4_BloodLeadOk',1),
                      ('formRourke2020',41,'Unrecognized',6),
                      ('formRourke2020',41,'Unanswered',NULL),
                      ('formRourke2017',41,'WrongEdition',1)
                    """);
            assertEquals(42, store.latest(101, false));
            var selected = store.read(101, 41, 42, false);
            assertThrows(SecurityException.class, () -> store.read(102, 41, 42, false));
            assertFalse(selected.values().flags().containsKey("WrongEdition"));
            assertTrue(selected.values().flags().containsKey("Unanswered"));
            assertNull(selected.values().flags().get("Unanswered"));
            assertEquals(Map.of("Unrecognized", 6), selected.unusual());
            assertEquals("30/09/2025", selected.values().columns().get("p5_2GiveDtHib"));
            assertEquals("03/09/2024", selected.values().columns().get("c_startOfGestation"));
            var edits = new HashMap<>(Map.of("formCreated", selected.created(), "studyID", "", "confirmedIncomplete", "",
                    "p3_immunization", "One\nTwo", "p4_immunization", "Suivi — 4"));
            var candidate = selected.patch(BINDINGS, selected.fingerprint(), edits);
            var expected = new HashMap<>(selected.values().columns());
            expected.put("p3_immunization", "One\nTwo");
            expected.put("p4_immunization", "Suivi — 4");
            assertEquals(expected, candidate.values().columns());
            assertTrue(candidate.values().extensions().isEmpty());
            assertEquals(selected.values().flags(), candidate.values().flags());
            assertEquals(selected.unusual(), candidate.unusual());
            assertEquals("Prior", selected.values().columns().get("p3_immunization"));
            assertEquals("", selected.values().columns().get("p4_immunization"));
            assertThrows(RehabSubmission.Stale.class, () -> selected.patch(BINDINGS, "changed", edits));
            var archived = store.read(101, 42, 42, false);
            assertThrows(IllegalArgumentException.class, () -> archived.patch(BINDINGS, archived.fingerprint(), edits));
            for (String reserved : List.of("p5_2LotNHib", "archived", "c_birthDate", "start_of_gestation")) {
                edits.put(reserved, "1");
                assertThrows(IllegalArgumentException.class, () -> selected.patch(BINDINGS, selected.fingerprint(), edits));
                edits.remove(reserved);
            }
        }
    }
}
