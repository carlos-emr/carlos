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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeAntenatalWorkflowUnitTest {
    private static final NativeRowForm LATEST = NativeRowForm.BCAR2012;
    private static final LocalDate DUE = LocalDate.of(2024, Month.MAY, 31);

    static NativeRowSnapshot sample(NativeRowForm form, int page, Map<String, String> extra) {
        var chart = new Demographic(22, "Ada", "Example");
        chart.setYearOfBirth("1992");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("29");
        var row = NativeRowPrefill.fresh(form, chart, null, DUE);
        row.putAll(extra);
        return new NativeRowSnapshot(form, 22, 0, 0, row, Map.of(), false, false, Map.of(), page);
    }

    private static NativeRowSnapshot draftWithName(NativeRowForm form, String given, String surname) {
        var raw = NativeRowPrefill.fresh(form, new Demographic(22, given, surname), null, DUE);
        return new NativeRowSnapshot(form, 22, 0, 0, raw, Map.of(), false, false, Map.of(), 1);
    }

    @Test
    void previewWithoutASelectedPageCannotBeSubmittedAndRetainsAnInvalidHeightForReview() {
        var fields = bindings(LATEST);
        var row = sample(LATEST, 0, Map.of("pg2_ht1", "-2"));
        var opening = row.opening();
        assertEquals("-2", opening.values().columns().get("pg2_ht1"));
        assertEquals("unrecognized", opening.issues().get("pg2_ht1"));
        Map<String, String> noEdits = Map.of();
        var failure = assertThrows(IllegalArgumentException.class, () -> row.apply(fields, noEdits, "123"));
        assertEquals("Select an approved native page", failure.getMessage());
        assertEquals("-2", row.raw().get("pg2_ht1"));
    }

    private static final String BIRTH = "pg1_dateOfBirth";

    private static NativeRowSnapshot birthDraft(NativeRowForm form, String year, String month, String day) {
        var chart = new Demographic(22, "Ada", "Example");
        chart.setYearOfBirth(year);
        chart.setMonthOfBirth(month);
        chart.setDateOfBirth(day);
        return new NativeRowSnapshot(form, 22, 0, 0, NativeRowPrefill.fresh(form, chart, null, DUE), Map.of());
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void invalidChartBirthDateStaysVisibleUntilExplicitlyReviewed(NativeRowForm form) {
        var fields = bindings(form);
        var invalid = birthDraft(form, "2001", "2", "29");
        var partial = birthDraft(form, "2001", null, "29");
        assertNotEquals(invalid.fingerprint(), partial.fingerprint());
        assertEquals("2001-02-29", invalid.opening().values().columns().get(BIRTH));
        assertEquals("2001--29", partial.opening().values().columns().get(BIRTH));
        var unrelatedChange = Map.of("pg1_moName", "Reviewed");
        var invalidCorrection = Map.of(BIRTH, "31/04/2001");
        for (var row : List.of(invalid, partial, birthDraft(form, "0000", "0", "0"))) {
            var opening = row.opening();
            assertTrue(opening.issues().containsKey(BIRTH));
            var warning = (String) opening.context().get("chartWarning");
            assertTrue(warning.contains("date of birth"));
            assertFalse(warning.contains(row.raw().get(BIRTH)));
            var rejected = assertThrows(IllegalArgumentException.class,
                    () -> row.apply(fields, unrelatedChange, "123"));
            assertEquals(warning, rejected.getMessage());
            assertThrows(IllegalArgumentException.class,
                    () -> row.apply(fields, invalidCorrection, "123"));
            assertEquals("2000-02-29", row.apply(fields, Map.of(BIRTH, "29/02/2000"), "123").get(BIRTH));
            assertNull(row.apply(fields, Map.of(BIRTH, ""), "123").get(BIRTH));
        }
        assertEquals("2001-02-29", invalid.raw().get(BIRTH));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void validAbsentAndImportedBirthDatesKeepExistingSemantics(NativeRowForm form) {
        var fields = bindings(form);
        var valid = birthDraft(form, "2000", "2", "29");
        assertEquals("29/02/2000", valid.opening().values().columns().get(BIRTH));
        assertFalse(valid.opening().context().containsKey("chartWarning"));
        assertEquals("2000-02-29", valid.apply(fields, Map.of(), "123").get(BIRTH));
        var missing = birthDraft(form, null, "", " ");
        assertNull(missing.apply(fields, Map.of(), "123").get(BIRTH));
        assertFalse(missing.opening().context().containsKey("chartWarning"));
        var raw = new HashMap<>(valid.raw());
        raw.put(BIRTH, "0000-00-00");
        raw.put(form.primary, "4");
        var history = new NativeRowSnapshot(form, 22, 4, 4, raw, Map.of());
        assertFalse(history.opening().context().containsKey("chartWarning"));
        assertEquals("0000-00-00", history.apply(fields, Map.of("pg1_moName", "Reviewed"), "123").get(BIRTH));
        assertEquals(raw, history.raw());
    }

    @Test
    void invalidDateDoesNotHideNameWarnings() {
        var row = sample(LATEST, 1, Map.of(BIRTH, "2001-02-29", "c_surname", "x".repeat(31)));
        var warning = (String) row.opening().context().get("chartWarning");
        assertTrue(warning.contains("date of birth"));
        assertTrue(warning.contains("Surname"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void missingPartsDoNotLeaveNullTextOrDanglingSeparators(NativeRowForm form) {
        assertEquals("", draftWithName(form, null, null).raw().get("pg1_moName"));
        assertEquals("Ada", draftWithName(form, "Ada", "  ").raw().get("pg1_moName"));
        assertEquals("Example", draftWithName(form, null, "Example").raw().get("pg1_moName"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void longNamesStayIntactAndRequireExplicitResolution(NativeRowForm form) {
        var fields = bindings(form);
        String surname = "É".repeat(30);
        String given = "A".repeat(30);
        var exact = draftWithName(form, given.substring(2), surname);
        assertFalse(exact.opening().context().containsKey("chartWarning"));
        assertEquals(surname + ", " + given.substring(2), exact.apply(fields, Map.of(), "123").get("pg1_moName"));

        var combined = draftWithName(form, given, surname);
        assertEquals(surname + ", " + given, combined.raw().get("pg1_moName"));
        var warning = (String) combined.opening().context().get("chartWarning");
        assertTrue(warning.contains("Mother's Name (60 characters)"));
        assertFalse(warning.contains(surname));
        var error = assertThrows(IllegalArgumentException.class, () -> combined.apply(fields, Map.of(), "123"));
        assertEquals(warning, error.getMessage());
        var corrected = combined.apply(fields, Map.of("pg1_moName", "Reviewed display name"), "123");
        assertEquals("Reviewed display name", corrected.get("pg1_moName"));
        assertEquals(surname, corrected.get("c_surname"));
        assertEquals(given, corrected.get("c_givenName"));

        var over = draftWithName(form, given + "a", surname + "b");
        String message = (String) over.opening().context().get("chartWarning");
        assertTrue(message.contains("Surname (30 characters)"));
        assertTrue(message.contains("Given Name (30 characters)"));
        assertEquals(form == LATEST, message.contains("read-only"));
        assertFalse(message.contains(given));
        var otherEdit = Map.of("pg1_moName", "Reviewed");
        assertThrows(IllegalArgumentException.class, () -> over.apply(fields, otherEdit, "123"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void maternalNameDefaultsOnlyOnNewDrafts(NativeRowForm form) {
        var fields = bindings(form);
        var fresh = sample(form, 1, Map.of());
        assertEquals("Example, Ada", fresh.opening().values().columns().get("pg1_moName"));
        assertEquals("Example, Ada", fresh.apply(fields, Map.of("pg1_priCare", "New provider"), "123").get("pg1_moName"));
        for (String name : new String[]{null, "", "Historical, Name"}) {
            var imported = new HashMap<>(fresh.raw());
            imported.put("ID", "10");
            imported.put("pg1_moName", name);
            var prior = new NativeRowSnapshot(form, 22, 10, 10, imported, Map.of());
            assertEquals(name, prior.apply(fields, Map.of("pg1_priCare", "New provider"), "123").get("pg1_moName"));
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void aPageEditPreservesOtherPagesAndUsesTheCorrectPhysicalColumn(NativeRowForm form) {
        var original = sample(form, 1, Map.of("pg3_comment1", "Prior"));
        var context = original.opening().context();
        assertTrue(original.opening().issues().isEmpty());
        if (form.screening()) {
            for (int i = 1; i <= 5; i++) assertEquals("kg", original.raw().get("pg1_birthWeitUnits" + i));
        } else {
            assertEquals("nothing", original.raw().get("pg1_contrMethod"));
        }
        String select = form.screening() ? "pg1_birthWeitUnits1" : "pg1_contrMethod";
        var imported = new HashMap<>(original.raw());
        imported.put("ID", "10");
        imported.put(select, "");
        var prior = new NativeRowSnapshot(form, 22, 10, 10, imported, Map.of());
        assertEquals("", prior.apply(bindings(form), Map.of("pg1_priCare", "New provider"), "123").get(select));
        assertEquals("29/02/1992", original.opening().values().columns().get(BIRTH));
        assertEquals("Example", original.opening().values().columns().get("c_surname_3"));
        assertTrue(context.get("providerLookupUrl").toString().contains("fieldname=pg1_priCare"));
        assertEquals(!form.screening(), context.containsKey("secondaryProviderUrl"));
        assertEquals(form.screening(), context.containsKey("scores"));
        assertEquals(form != LATEST, context.containsKey("syncTargetsByPage"));
        var fields = bindings(form);
        var second = sample(form, 2, original.raw());
        var posted = new HashMap<>(Map.of("pg2_date1", "29/02/2024", "pg2_ht1", "26.5"));
        if (form.screening()) posted.put("ar2_topVbac", "on");
        if (form == NativeRowForm.BCAR2007) posted.put("pg2_fm1", "on");
        var changed = second.apply(fields, posted, "00244");
        assertEquals("2024-02-29", changed.get("pg2_date1"));
        assertEquals("26.5", changed.get("pg2_ht1"));
        assertEquals("Prior", changed.get("pg3_comment1"));
        assertEquals("pg2", changed.get("c_lastVisited"));
        if (form.screening()) assertEquals("1", changed.get("ar2_topVBAC"));
        if (form == NativeRowForm.BCAR2007) assertEquals("1", changed.get("pg2_FM1"));
        var negativeHeight = Map.of("pg2_ht1", "-2");
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, negativeHeight, "244"));
        var invalidDate = Map.of("pg2_date1", "31/04/2024");
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, invalidDate, "244"));
        var wrongPage = Map.of("pg3_comment1", "Other");
        assertThrows(IllegalArgumentException.class, () -> second.apply(fields, wrongPage, "244"));
        if (form == LATEST) {
            var invalidPostalCode = Map.of("c_postal_2", "A1");
            assertThrows(IllegalArgumentException.class, () -> second.apply(fields, invalidPostalCode, "244"));
        } else {
            assertEquals("A1", second.apply(fields, Map.of("c_postal_2", "A1"), "244").get("c_postal"));
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void screeningAnswersAreNullableSingleIntegersWithIndependentTotals(NativeRowForm form) {
        var fields = bindings(form);
        var empty = sample(form, 2, Map.of());
        for (int i = 1; i <= 10; i++) assertNull(empty.raw().get("ar2_EPDS" + i));
        assertNull(empty.raw().get("ar2_EPDSscore"));
        var edits = new HashMap<String, String>();
        for (int i = 1; i <= 10; i++) edits.put("ar2_EPDS" + i, "on");
        edits.put("ar2_EPDSscore", "21");
        edits.put("ar2_tweakT", "003");
        edits.put("ar2_tweakW", "Yes");
        edits.put("ar2_tweakE", "No");
        edits.put("ar2_tweakA", "Yes");
        edits.put("ar2_tweakK", "Yes");
        edits.put("pg1_tweakScore_2", "6");
        var changed = empty.apply(fields, edits, "1");
        assertEquals("21", changed.get("ar2_EPDSscore"));
        assertEquals("6", changed.get("pg1_tweakScore"));
        assertEquals("3", changed.get("ar2_tweakT"));
        assertEquals("0", changed.get("ar2_EPDS1"));
        assertEquals("3", changed.get("ar2_EPDS3"));
        assertEquals("0", changed.get("ar2_EPDS4"));
        var prior = sample(form, 2, changed);
        var flags = prior.opening().values().flags();
        assertEquals(Boolean.TRUE, flags.get("ar2_EPDS3"));
        assertEquals(Boolean.FALSE, flags.get("ar2_EPDS3_4"));
        var revised = prior.apply(fields, Map.of("ar2_EPDS3_4", "on", "ar2_EPDS3", "", "ar2_tweakT", ""), "1");
        assertEquals("0", revised.get("ar2_EPDS3"));
        assertEquals("18", revised.get("ar2_EPDSscore"));
        assertEquals("4", revised.get("pg1_tweakScore"));
        assertNull(revised.get("ar2_tweakT"));
        assertNull(prior.apply(fields, Map.of("ar2_EPDS3", ""), "1").get("ar2_EPDS3"));
        var editedEpdsTotal = Map.of("ar2_EPDSscore", "0");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, editedEpdsTotal, "1"));
        var editedTweakTotal = Map.of("pg1_tweakScore_2", "1");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, editedTweakTotal, "1"));
        edits.put("ar2_EPDSscore", "0");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, edits, "1"));
        var conflictingSelections = Map.of("ar2_EPDS3_4", "on", "ar2_EPDS3", "on");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields,
                conflictingSelections, "1"));
        for (var value : List.of("-1", "2.4", "2147483648", "two")) {
            var invalidResponse = Map.of("ar2_tweakT", value);
            assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, invalidResponse, "1"));
        }
        var malformed = sample(form, 2, Map.of("ar2_EPDS3", "7", "ar2_EPDSscore", "99"));
        assertTrue(malformed.opening().issues().containsKey("ar2_EPDS3"));
        var unchanged = malformed.apply(fields, Map.of("pg2_ht1", "22"), "1");
        assertEquals("7", unchanged.get("ar2_EPDS3"));
        assertEquals("99", unchanged.get("ar2_EPDSscore"));
        var incompleteRepair = Map.of("ar2_EPDS1", "on");
        assertThrows(IllegalArgumentException.class, () -> malformed.apply(fields, incompleteRepair, "1"));
        assertThrows(IOException.class, () -> NativeAntenatalPdf.render(malformed, "scores"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void clearingTheLastScreeningAnswerDoesNotReportANegativeScreen(NativeRowForm form) {
        var fields = bindings(form);
        var answered = sample(form, 2, Map.of("ar2_EPDS1", "0", "ar2_EPDSscore", "0",
                "ar2_tweakW", "No", "pg1_tweakScore", "0"));
        var cleared = answered.apply(fields, Map.of("ar2_EPDS1", "", "ar2_EPDSscore", "",
                "ar2_tweakW", "", "pg1_tweakScore_2", ""), "1");
        assertNull(cleared.get("ar2_EPDS1"));
        assertNull(cleared.get("ar2_EPDSscore"));
        assertEquals("", cleared.get("pg1_tweakScore"));
        var blank = sample(form, 2, cleared);
        var zero = blank.apply(fields, Map.of("ar2_EPDS1", "on", "ar2_tweakT", "0"), "1");
        assertEquals("0", zero.get("ar2_EPDSscore"));
        assertEquals("0", zero.get("pg1_tweakScore"));
        var clearedEpdsWithTotal = Map.of("ar2_EPDS1", "", "ar2_EPDSscore", "0");
        assertThrows(IllegalArgumentException.class, () -> answered.apply(fields,
                clearedEpdsWithTotal, "1"));
        var clearedTweakWithTotal = Map.of("ar2_tweakW", "", "pg1_tweakScore_2", "0");
        assertThrows(IllegalArgumentException.class, () -> answered.apply(fields,
                clearedTweakWithTotal, "1"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void selectingTheSameAnswerPreservesImportedTotals(NativeRowForm form) {
        var fields = bindings(form);
        var scoreOnly = sample(form, 2, Map.of("ar2_EPDSscore", "14", "pg1_tweakScore", "3"));
        var untouched = scoreOnly.apply(fields, Map.of("ar2_EPDS1_2", "", "ar2_tweakW", ""), "1");
        assertEquals("14", untouched.get("ar2_EPDSscore"));
        assertEquals("3", untouched.get("pg1_tweakScore"));
        var prior = sample(form, 2, Map.of("ar2_EPDS1", "1", "ar2_EPDSscore", "14",
                "ar2_tweakW", "NO", "ar2_tweakT", "1", "pg1_tweakScore", "3"));
        var selected = prior.apply(fields, Map.of("ar2_EPDS1_2", "on", "ar2_EPDS1", "",
                "ar2_EPDSscore", "14", "ar2_tweakW", "No", "ar2_tweakT", "001", "pg1_tweakScore_2", "3"), "1");
        assertEquals("14", selected.get("ar2_EPDSscore"));
        assertEquals("NO", selected.get("ar2_tweakW"));
        assertEquals("3", selected.get("pg1_tweakScore"));
        var changedEpdsTotal = Map.of("ar2_EPDS1_2", "on", "ar2_EPDSscore", "1");
        assertThrows(IllegalArgumentException.class, () -> prior.apply(fields, changedEpdsTotal, "1"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void reportsRejectInvalidScreeningAnswersAndContradictoryCompleteScores(NativeRowForm form) throws Exception {
        for (var entry : Map.of("ar2_EPDSscore", "99", "pg1_tweakScore", "82",
                "ar2_tweakT", "-9", "ar2_tweakW", "bad").entrySet()) {
            var row = sample(form, 2, Map.of(entry.getKey(), entry.getValue()));
            assertTrue(row.opening().issues().containsKey(entry.getKey()));
            assertThrows(IOException.class, () -> NativeAntenatalPdf.render(row, "scores"), entry.getKey());
        }
        var answers = new HashMap<String, String>();
        for (int i = 1; i <= 10; i++) answers.put("ar2_EPDS" + i, "3");
        answers.putAll(Map.of("ar2_EPDSscore", "0", "ar2_tweakT", "5", "ar2_tweakW", "Yes",
                "ar2_tweakE", "Yes", "ar2_tweakA", "Yes", "ar2_tweakK", "Yes", "pg1_tweakScore", "0"));
        var fields = bindings(form);
        var first = sample(form, 1, Map.of());
        assertEquals("4", first.apply(fields, Map.of("pg1_tweakScore", "4"), "1").get("pg1_tweakScore"));
        var invalidTotal = Map.of("pg1_tweakScore", "82");
        assertThrows(IllegalArgumentException.class, () -> first.apply(fields, invalidTotal, "1"));
        var completed = sample(form, 1, answers);
        var editedTotal = Map.of("pg1_tweakScore", "6");
        assertThrows(IllegalArgumentException.class, () -> completed.apply(fields, editedTotal, "1"));
        assertEquals("7", completed.apply(fields, Map.of("pg1_tweakScore", "7"), "1").get("pg1_tweakScore"));
        var contradictory = sample(form, 2, answers);
        var issues = contradictory.opening().issues();
        for (String key : List.of("ar2_EPDSscore", "pg1_tweakScore", "pg1_tweakScore_2")) {
            assertTrue(issues.containsKey(key), key);
        }
        var unrelated = contradictory.apply(bindings(form), Map.of("pg2_ht1", "22"), "1");
        assertEquals("0", unrelated.get("ar2_EPDSscore"));
        assertEquals("0", unrelated.get("pg1_tweakScore"));
        assertThrows(IOException.class, () -> NativeAntenatalPdf.render(contradictory, "scores"));
        answers.put("ar2_EPDSscore", "30");
        answers.put("pg1_tweakScore", "7");
        var consistent = sample(form, 2, answers);
        assertFalse(consistent.opening().issues().containsKey("ar2_EPDSscore"));
        assertFalse(consistent.opening().issues().containsKey("pg1_tweakScore_2"));
        assertTrue(NativeAntenatalPdf.render(consistent, "scores").length > 0);
    }

    @Test
    void chartCoordinatesPreserveCivilDayFractionsAndBothBoundaries() {
        var axes = new NativeAntenatalGraph.Axes(63, 745, 129, 139);
        assertEquals(new NativeAntenatalGraph.Point(63, 47), axes.position(DUE, DUE.minusWeeks(24), "11"));
        assertEquals(new NativeAntenatalGraph.Point(192, 186), axes.position(DUE, DUE, "40"));
        assertEquals(192 - 129f / 168, axes.position(DUE, DUE.minusDays(1), "34").x(), 0.001f);
        assertNull(axes.position(DUE, DUE.plusDays(1), "20"));
        assertNull(axes.position(DUE, DUE, "10.5"));
        assertNull(axes.position(null, DUE, "24"));
        assertNull(axes.position(DUE, DUE, "unknown"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR", "BCAR2007", "BCAR2012"})
    void everyApprovedTemplateAndPageIncludingUndatedContinuationIsRenderable(NativeRowForm form) throws Exception {
        var adapter = new NativeRowAdapter(form.navigation());
        for (int page = 1; page <= 3; page++) {
            var view = form.pages().get(page - 1);
            for (var selector : adapter.reportSelections(view)) {
                var row = sample(form, page, Map.of("c_EDD", DUE.toString(), "pg2_date1", "2024-03-01", "pg2_ht1", "26"));
                int expected = switch (selector) { case "pair" -> 2; case "all" -> 4; default -> 1; };
                assertEquals(expected, NativeAntenatalPdf.report(row, selector).sheets().size());
                try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, selector))) {
                    assertTrue(pdf.getNumberOfPages() >= expected, view + " " + selector);
                }
            }
        }
        var row = sample(form, 1, Map.of("pg3_comment1", "Additional visit"));
        assertThrows(IOException.class, () -> NativeAntenatalPdf.render(row, "scores"));
        if (form.screening()) {
            for (var selector : List.of("pair", "all")) {
                try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, selector))) {
                    assertTrue(pdf.getNumberOfPages() >= ("all".equals(selector) ? 5 : 3));
                    assertTrue(new PDFTextStripper().getText(pdf).contains("Additional visit"));
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            left,40                                      | Invalid antenatal stamp
            left,40,60,0,BaseFont.HELVETICA,8,_,100       | Invalid antenatal stamp
            right,40,60,0,BaseFont.HELVETICA,8            | Unknown antenatal alignment
            left,40,60,1,BaseFont.HELVETICA,8             | Invalid antenatal stamp
            left,0,60,0,BaseFont.HELVETICA,8              | Invalid antenatal stamp
            center,612,60,0,BaseFont.HELVETICA,8          | Invalid antenatal stamp
            left,40,0,0,BaseFont.HELVETICA,8              | Invalid antenatal stamp
            left,40,792,0,BaseFont.HELVETICA,8            | Invalid antenatal stamp
            left,NaN,60,0,BaseFont.HELVETICA,8            | Invalid antenatal coordinate
            left,40,60,0,BaseFont.HELVETICA,3.9           | Invalid antenatal stamp
            left,40,60,0,BaseFont.HELVETICA,12.1          | Invalid antenatal stamp
            left,40,60,0,BaseFont.UNKNOWN,8               | Unknown antenatal font
            left,40,60,0,BaseFont.HELVETICA,8,_,40,90,10  | Invalid antenatal paragraph
            left,40,60,0,BaseFont.HELVETICA,8,_,120,90,0  | Invalid antenatal paragraph
            """)
    void malformedStampCannotPrintOrDivertAnAnswer(String coordinate, String reason) throws Exception {
        var row = sample(LATEST, 1, Map.of("pg1_moName", "Example, Ada"));
        var properties = new Properties();
        properties.setProperty("pg1_moName", coordinate);
        var notes = new NativeReportContinuation();
        var document = new Document(PageSize.LETTER);
        var writer = PdfWriter.getInstance(document, new ByteArrayOutputStream());
        document.open();
        try {
            writer.setPageEmpty(false);
            var canvas = writer.getDirectContent();
            var failure = assertThrows(IOException.class,
                    () -> NativeAntenatalStamps.draw(canvas, row, properties, new HashSet<>(), notes));
            assertEquals(reason, failure.getMessage());
            assertEquals(0, canvas.getInternalBuffer().size());
            assertTrue(notes.isEmpty());
        } finally {
            document.close();
        }
    }

    @Test
    void overflowAndMissingLegacyCoordinatesProduceVisibleContinuation() throws Exception {
        var row = sample(LATEST, 2, Map.of("pg2_ht1", "18", "pg2_bmi1", "22.4",
                "pg2_followUpCmnt", "Review notes", "pg2_investigation", "Long note ".repeat(160) + "ENDMARK"));
        try (var pdf = Loader.loadPDF(NativeAntenatalPdf.render(row, "page"))) {
            var text = new PDFTextStripper().getText(pdf);
            assertTrue(pdf.getNumberOfPages() >= 2);
            for (var present : List.of("See continuation", "ENDMARK", "Review notes", "22.4", "missing or invalid EDD")) {
                assertTrue(text.contains(present), present);
            }
        }
    }
}
