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

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport.RenderingException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.ByteArrayOutputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Run only on the disposable MariaDB fixture. It holds an unchanged synthetic OSCAR 19 row copied
 * into CARLOS storage, extra null/noncanonical flags, and a test trigger rejecting FAIL_TEST.
 * All writes roll back. No table, trigger, clinical record or grant is created by this test.
 */
@Tag("integration")
@Tag("dao")
@EnabledIfEnvironmentVariable(named = "RBR_QA_DATABASE", matches = "rbrqa[a-f0-9]{6}")
class RourkeStorageIntegrationTest {
    @Test void importedRevisionAppendReadBackAndLateFailure() throws Exception {
        var definition = NativeFormRegistry.resolve(RourkeSchema.VIEW).orElseThrow();
        String database = System.getenv("RBR_QA_DATABASE");
        String host = System.getenv("RBR_QA_HOST");
        assertTrue(host.matches("127[.]0[.]0[.]1|172[.]1[6-9][.][0-9]{1,3}[.][0-9]{1,3}"));
        String url = "jdbc:mariadb://" + host + ":3306/" + database;
        try (var connection = DriverManager.getConnection(url, database, System.getenv("RBR_QA_PASSWORD"))) {
            assertEquals(database, connection.getCatalog());
            connection.setAutoCommit(false);
            try {
                var store = new RourkeStore(connection);
                assertTrue(store.transactional());
                int patient = 555005;
                int base = store.latest(patient, true);
                assertEquals(1, base);
                assertThrows(SecurityException.class, () -> store.read(555001, base, base, false));
                var historical = store.read(patient, base, base, true);
                assertImportedValues(historical);
                var edits = new HashMap<String, String>();
                edits.put("formCreated", historical.created());
                edits.put("studyID", "");
                edits.put("confirmedIncomplete", "");
                edits.put("p3_immunization", "III test \"dose\" & follow-up");
                edits.put("p4_immunization", "IV test 'visit' & follow-up");
                edits.put("c_startOfGestation", "11/04/2025");
                var candidate = historical.patch(definition.bindings(), historical.fingerprint(), edits);
                int id = store.append(historical, candidate, "999998");
                assertTrue(id > base);
                var saved = store.read(patient, id, id, false);
                assertEquals(historical.values().flags(), saved.values().flags());
                assertEquals(historical.unusual(), saved.unusual());
                assertEquals(candidate.values().extensions(), saved.values().extensions());
                assertNoteAudit(connection, patient, id);
                assertEquals(historical, store.read(patient, base, base, false));
                assertSavedReport(saved.report(definition.bindings()), definition, edits);
                edits.put("p4_immunization", "FAIL_TEST");
                var failure = saved.patch(definition.bindings(), saved.fingerprint(), edits);
                var trigger = assertThrows(SQLException.class, () -> store.append(saved, failure, "999998"));
                assertEquals("45000", trigger.getSQLState());
            } finally {
                connection.rollback();
            }
            assertEquals(1, new RourkeStore(connection).latest(555005, false));
        }
    }

    private static void assertImportedValues(RourkeSnapshot historical) {
        assertEquals("DEMO, Sam", historical.values().columns().get("c_pName"));
        assertTrue(historical.values().extensions().isEmpty());
        assertEquals(7, historical.unusual().get("UnmappedRaw"));
        assertFalse(historical.values().flags().containsKey("wrong_discriminator"));
        assertTrue(historical.values().flags().containsKey("Archived_null"));
        assertNull(historical.values().flags().get("Archived_null"));
        assertEquals(false, historical.values().flags().get("ArchivedFalse"));
        assertEquals(true, historical.values().flags().get("ArchivedTrue"));
    }

    private static void assertNoteAudit(Connection connection, int patient, int id) throws SQLException {
        try (var audit = connection.prepareStatement("""
                SELECT COUNT(*) FROM native_form_note
                WHERE form_class='Rourke2017' AND demographic_no=? AND form_id=?
                  AND lastUpdateUser=? AND lastUpdateDate IS NOT NULL
                """)) {
            audit.setInt(1, patient);
            audit.setInt(2, id);
            audit.setString(3, "999998");
            try (var rows = audit.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1));
            }
        }
    }

    private static void assertSavedReport(Properties properties, Definition definition, Map<String, String> edits)
            throws Exception {
        assertEquals("40 weeks", properties.getProperty("c_gestationalAge"));
        try (var bytes = new ByteArrayOutputStream()) {
            RourkeReport.write(bytes, definition, properties, List.of(1, 2, 3, 4));
            try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
                assertEquals(4, pdf.getNumberOfPages());
                for (var page : pdf.getPages()) {
                    assertEquals(612, page.getMediaBox().getWidth());
                    assertEquals(792, page.getMediaBox().getHeight());
                }
                var text = new PDFTextStripper().getText(pdf);
                assertTrue(text.contains(edits.get("p3_immunization")));
                assertTrue(text.contains(edits.get("p4_immunization")));
                assertTrue(text.contains("40 weeks"));
                assertFalse(text.contains("null"));
            }
        }
        try (var empty = new ByteArrayOutputStream()) {
            properties.setProperty("p4_immunization", "X".repeat(6000));
            var selectedPages = List.of(3, 4);
            var overflow = assertThrows(RenderingException.class,
                    () -> RourkeReport.write(empty, definition, properties, selectedPages));
            assertEquals(RenderingException.Reason.TEXT_OVERFLOW, overflow.reason());
            assertFalse(overflow.getMessage().contains("XXXXX"));
            assertEquals(0, empty.size());
        }
    }

    @Test void allMarksUseTheSameLetterPageTransformAsTheBackground() throws Exception {
        var definition = NativeFormRegistry.resolve(RourkeSchema.VIEW).orElseThrow();
        var pages = definition.asset("assets/print.json").required("pages");
        for (String mark : List.of("check", "cross")) {
            var properties = new Properties();
            for (var page : pages) {
                for (var entry : page.required("placements")) {
                    for (var key : entry.path(mark)) properties.setProperty(key.textValue(), "checked='checked'");
                }
            }
            var bytes = new ByteArrayOutputStream();
            RourkeReport.write(bytes, definition, properties, List.of(1, 2, 3, 4));
            try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
                for (int index = 0; index < 4; index++) {
                    var page = pdf.getPage(index);
                    assertEquals(612, page.getMediaBox().getWidth());
                    assertEquals(792, page.getMediaBox().getHeight());
                    var bounds = new java.util.ArrayList<float[]>();
                    bounds.add(new float[] {0.36f, 0, 0, 0.36f, 0, 0});
                    bounds.add(new float[] {1700, 0, 0, 2200, 0, 0});
                    for (var item : pages.get(index).required("placements")) {
                        if (!item.has(mark)) continue;
                        int height = item.required("height").asInt();
                        bounds.add(new float[] {item.required("width").asInt(), 0, 0, height,
                                item.required("x").asInt(), 2200 - item.required("y").asInt() - height});
                    }
                    var tokens = new PDFStreamParser(page).parse();
                    int matrix = 0;
                    int images = 0;
                    for (int at = 0; at < tokens.size(); at++) {
                        if (!(tokens.get(at) instanceof Operator op)) continue;
                        if (op.getName().equals("Do")) images++;
                        if (!op.getName().equals("cm")) continue;
                        float[] expected = bounds.get(matrix++);
                        for (int k = 0; k < 6; k++) {
                            assertEquals(expected[k], ((COSNumber) tokens.get(at - 6 + k)).floatValue(), 0.0001f);
                        }
                    }
                    assertEquals(bounds.size(), matrix);
                    assertEquals(bounds.size() - 1, images);
                }
            }
        }
    }

    @Test void labelsDiscloseClinicalAnswersWithoutDisclosingValuesOrTransientSuggestions() throws Exception {
        var definition = NativeFormRegistry.resolve(RourkeSchema.VIEW).orElseThrow();
        String note = "Private test text";
        var omitted = RourkeReport.omissions(definition, new LegacyFormValues(
                Map.of("c_APGAR1min", "0", "p2_development2m", note, "c_startOfGestation", "11/04/2025"),
                Map.of("p2_breastFeeding2mNo", true, "p1_2ndhandsmoke", true), Map.of()));
        assertEquals(4, omitted.size());
        assertFalse(omitted.contains("Page 2 – Development notes (2 months)"));
        assertTrue(omitted.contains("Page 2 – Breastfeeding (2 months)"));
        assertTrue(omitted.contains("Page 1 – Apgar score at 1 minute"));
        assertTrue(omitted.contains("Page 1 – Second-hand smoke exposure"));
        assertTrue(omitted.contains("Page 1 – Gestation start date (only completed weeks appear on the guide)"));
        assertFalse(omitted.toString().contains(note));
        assertFalse(omitted.toString().contains("11/04/2025"));
        assertSelectedDevelopmentNote(definition, note);
        var covered = new LegacyFormValues(Map.of("c_fsa", "T1T", "c_APGAR1min", "-1", "c_APGAR5min", "-1"),
                Map.of("p2_formulaFeeding2mOkConcerns", true),
                Map.of("p3_immunization", "Recorded on paper"));
        assertTrue(RourkeReport.omissions(definition, covered).isEmpty());
        var explicitlyRecorded = new LegacyFormValues(covered.columns(),
                Map.of("p2_breastFeeding2mNotDiscussed", true), covered.extensions());
        assertEquals(1, RourkeReport.omissions(definition, explicitlyRecorded).size());
    }

    private static void assertSelectedDevelopmentNote(Definition definition, String note) throws Exception {
        var values = new Properties();
        values.setProperty("p1_development1w", "Unselected text");
        values.setProperty("p2_development2m", note);
        var output = new ByteArrayOutputStream();
        RourkeReport.write(output, definition, values, List.of(2));
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            assertEquals(2, pdf.getNumberOfPages());
            String text = new PDFTextStripper().getText(pdf);
            assertTrue(text.contains("Page II notes"));
            assertTrue(text.contains("2 months — Development"));
            assertEquals(1, text.lines().filter(note::equals).count());
            assertFalse(text.contains("Unselected text"));
        }
    }

    @Test void formulaFeedingAtTwoMonthsHasItsOwnCorrectlyPositionedMark() throws Exception {
        var definition = NativeFormRegistry.resolve(RourkeSchema.VIEW).orElseThrow();
        var page = definition.asset("assets/print.json").required("pages").get(1);
        var matches = new java.util.ArrayList<com.fasterxml.jackson.databind.JsonNode>();
        for (var item : page.required("placements")) {
            if ("p2_formulaFeeding2mOk".equals(item.at("/check/0").asText())) matches.add(item);
        }
        assertEquals(1, matches.size());
        var formula = matches.getFirst();
        assertEquals("p2_formulaFeeding2mOkConcerns", formula.at("/cross/0").asText());
        assertEquals(73, formula.required("x").asInt());
        assertEquals(738, formula.required("y").asInt());
    }
}
