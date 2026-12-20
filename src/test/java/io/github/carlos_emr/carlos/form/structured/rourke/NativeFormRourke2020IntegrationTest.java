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
import io.github.carlos_emr.carlos.form.FrmRourke2020Record;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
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
import java.time.Month;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@Tag("integration")
@Tag("form")
class NativeFormRourke2020IntegrationTest {
    @Test
    void initialAgeUnitUsesCompletedMonthsAndValidatesThresholds() throws IOException {
        var mapper = new ObjectMapper();
        var rules = mapper.createObjectNode().put("monthsFrom", 1).put("yearsFromMonths", 24);
        var display = RourkeAdapter.AgeDisplay.read(rules);
        var birth = LocalDate.of(2024, Month.JANUARY, 31);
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
    void recordPrintUsesTheSelectedReleaseAndOnlyTheRequestedRevisionAndPages() throws IOException {
        var definition = syntheticReport(3);
        var actor = mock(LoggedInInfo.class);
        var historical = new Properties();
        historical.setProperty("c_birthDate", "07/08/2020");
        historical.setProperty("p3_immunization", "Recorded visit");
        historical.setProperty("p4_immunization", "Other visit");
        var output = new ByteArrayOutputStream();
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected2020(actor, 7, 42)).thenReturn(Optional.of(definition));
            selection.when(() -> RourkeAdapter.report(actor, definition, 7, 42)).thenReturn(historical);
            var formRecord = mock(FrmRourke2020Record.class, CALLS_REAL_METHODS);
            formRecord.PrintJasperPdf(output, actor, 7, 42, List.of(3));
        }
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            assertEquals(2, pdf.getNumberOfPages());
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("07/08/2020"));
            assertTrue(text.contains("Recorded visit"));
            assertFalse(text.contains("Other visit"));
        }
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
        var invalidDefinition = syntheticReport(2);
        assertThrows(IOException.class, () -> RourkeReport.write(bytes, invalidDefinition, values, List.of(2)));
        assertEquals(0, bytes.size());
    }

    @Test
    void invalidHistoricalGestationIsUnavailableWithoutDamagingSavedDatesOrPermittingInvalidEdits() {
        for (String start : List.of("02/03/2024", "0000-00-00", "not a date", "01/02/2024")) {
            var values = new LegacyFormValues(Map.of("c_birthDate", "01/03/2024", "c_startOfGestation", start,
                    "archived", "0"), Map.of(), Map.of());
            var saved = new RourkeSnapshot(1, 1, 1, values, Map.of(), EDITION);
            var report = saved.report(BINDINGS);
            assertEquals("01/03/2024", report.getProperty("c_birthDate"));
            assertEquals(start, report.getProperty("c_startOfGestation"));
            assertEquals("01/02/2024".equals(start) ? "4 weeks" : "", report.getProperty("c_gestationalAge"));
            var posted = Map.of("formCreated", "", "studyID", "", "confirmedIncomplete", "",
                    "c_startOfGestation", "03/03/2024");
            var savedFingerprint = saved.fingerprint();
            assertThrows(IllegalArgumentException.class, () -> saved.patch(BINDINGS, savedFingerprint, posted));
        }
    }

    private static Definition customLayout(Definition base, FormBindings bindings, String layout) {
        var assets = new HashMap<>(base.assets());
        assets.put("assets/print.json", layout);
        return new Definition(base.family(), base.view(), base.formClass(), base.table(), bindings,
                base.digest(), base.title(), base.json(), assets, null, base.views());
    }

    @Test
    void malformedPageContainersAndCoordinatesAreRejectedBeforeOutput() throws IOException {
        var valid = syntheticReport(3);
        var mapper = new ObjectMapper();
        var layout = (com.fasterxml.jackson.databind.node.ObjectNode) valid.asset("assets/print.json");
        var item = (com.fasterxml.jackson.databind.node.ObjectNode) layout.at("/pages/0/placements/0");
        item.put("x", 600);
        RourkeReport.verify(customLayout(valid, BINDINGS, layout.toString()));
        for (String key : List.of("x", "y", "width", "height")) {
            var original = item.get(key);
            for (var invalid : List.of(mapper.getNodeFactory().textNode("600"),
                    mapper.getNodeFactory().numberNode(3.5), mapper.getNodeFactory().numberNode(4294967896L))) {
                item.set(key, invalid);
                var report = customLayout(valid, BINDINGS, layout.toString());
                var out = new ByteArrayOutputStream();
                assertThrows(IOException.class, () -> RourkeReport.write(out, report, new Properties(), List.of(1)));
                assertEquals(0, out.size());
            }
            item.set(key, original);
        }
        var keyed = mapper.createObjectNode();
        for (var page : layout.get("pages")) keyed.set(page.get("page").asText(), page);
        layout.set("pages", keyed);
        assertThrows(IOException.class, () -> RourkeReport.verify(customLayout(valid, BINDINGS, layout.toString())));
    }

    @Test
    void onlyDrawnSymbolsCoverSelectionsIncludingSeparateMarksInAPartialComposite() throws IOException {
        var valid = syntheticReport(3);
        var fields = List.of(new Field("first", Kind.CHECKBOX, 1, false, null, List.of()),
                new Field("second", Kind.CHECKBOX, 1, false, null, List.of()));
        var bindings = new FormBindings("rourke-2020", "2020", fields, List.of());
        var partial = new LegacyFormValues(Map.of(), Map.of("first", true, "second", false), Map.of());
        var complete = new LegacyFormValues(Map.of(), Map.of("first", true, "second", true), Map.of());
        for (String mark : List.of("check", "cross")) {
            var layout = new ObjectMapper().createObjectNode();
            var placements = layout.putArray("pages").addObject().putArray("placements");
            placements.addObject().putArray(mark).add("first").add("second");
            var combined = customLayout(valid, bindings, layout.toString());
            assertEquals(List.of("Page 1 – first"), RourkeReport.omissions(combined, partial));
            assertTrue(RourkeReport.omissions(combined, complete).isEmpty());
            placements.addObject().putArray(mark).add("first");
            assertTrue(RourkeReport.omissions(customLayout(valid, bindings, layout.toString()), partial).isEmpty());
        }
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
            var archivedFingerprint = archived.fingerprint();
            assertThrows(IllegalArgumentException.class, () -> archived.patch(BINDINGS, archivedFingerprint, edits));
            var selectedFingerprint = selected.fingerprint();
            for (String reserved : List.of("p5_2LotNHib", "archived", "c_birthDate", "start_of_gestation")) {
                edits.put(reserved, "1");
                assertThrows(IllegalArgumentException.class, () -> selected.patch(BINDINGS, selectedFingerprint, edits));
                edits.remove(reserved);
            }
        }
    }
}
