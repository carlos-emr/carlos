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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.structured.service.NativeReportIssue;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.pdf.PdfReader;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class NativeOrderWorkflowUnitTest {
    private static Map<String, String> order(NativeRowForm form) {
        var chart = new Properties();
        chart.setProperty("demographic_no", "11");
        chart.setProperty("patientName", "Sample, Example");
        chart.setProperty("birthDate", "2020/04/03");
        chart.setProperty("hcType", "ON");
        chart.setProperty("province", "BC");
        return NativeOrderWorkflow.materialize(form, chart, LocalDate.of(2026, Month.JANUARY, 31), null);
    }

    private static NativeRowSnapshot row(NativeRowForm form, Map<String, String> values) {
        values.put(form.primary, "8");
        return new NativeRowSnapshot(form, 11, 8, 8, values, Map.of("familyTitle", "Family Physician:"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB_2007", "LAB_2010"})
    void contradictoryBirthDateComponentsWarnAndRefuseToPrintTheWrongDate(NativeRowForm form) {
        for (var change : Map.of("patientBirthYear", "1980", "patientBirthMth", "05", "patientBirthDay", "04").entrySet()) {
            var raw = order(form);
            raw.put(change.getKey(), change.getValue());
            var saved = row(form, raw);
            var original = new HashMap<>(raw);
            assertEquals("2020/04/03", NativeOrderWorkflow.details(form, raw, "Clinic", "ON", false, "").get("clientDOB"));
            assertTrue(saved.opening().context().get("launchWarnings").toString().contains("birth date"));
            assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                    assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(saved)).reason());
            assertEquals(original, saved.raw());
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB_2007", "LAB_2010"})
    void printFillsOnlyAbsentComponentsAndDoesNotRewriteStoredBirthDates(NativeRowForm form) throws Exception {
        var raw = order(form);
        raw.put("patientBirthYear", null);
        raw.put("patientBirthMth", "4");
        raw.put("patientBirthDay", " ");
        var saved = row(form, raw);
        var original = new HashMap<>(raw);
        assertFalse(saved.opening().context().containsKey("launchWarnings"));
        var answers = NativeOrderPdf.answers(saved);
        assertEquals("2020", answers.get("patientBirthYear"));
        assertEquals("4", answers.get("patientBirthMth"));
        assertEquals("03", answers.get("patientBirthDay"));
        assertEquals(original, saved.raw());
        try (var reader = new PdfReader(NativeRowPdf.render(saved))) {
            assertEquals(1, reader.getNumberOfPages());
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB_2007", "LAB_2010"})
    void historicalSplitBirthDateCanStandAloneButMustBeACalendarDate(NativeRowForm form) throws Exception {
        var raw = order(form);
        raw.put("birthDate", null);
        raw.put("patientBirthMth", "02");
        raw.put("patientBirthDay", "29");
        var saved = row(form, raw);
        assertFalse(saved.opening().context().containsKey("launchWarnings"));
        assertEquals("29", NativeOrderPdf.answers(saved).get("patientBirthDay"));
        raw.put("patientBirthYear", "2019");
        var invalid = row(form, raw);
        assertTrue(invalid.opening().context().get("launchWarnings").toString().contains("birth date"));
        assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(invalid));
    }

    @ParameterizedTest
    @CsvSource({"M,1,", "m,1,", "Male,1,", "F,,1", "f,,1", "Female,,1", "X,,", "U,,", "F-other,,", "'',,", ",,"})
    void new2010OrderUsesOnlyRecognizedChartCodesForThePrintedBoxes(String sex, String male, String female)
            throws Exception {
        var chart = new Properties();
        chart.setProperty("demographic_no", "11");
        if (sex != null) chart.setProperty("sex", sex);
        chart.setProperty("male", "on");
        chart.setProperty("female", "on");
        var form = NativeRowForm.LAB_2010;
        var raw = NativeOrderWorkflow.materialize(form, chart, LocalDate.of(2026, Month.JANUARY, 31), null);
        assertEquals(sex, raw.get("sex"));
        assertEquals(sex == null ? "" : sex,
                NativeOrderWorkflow.details(form, raw, "Clinic", "ON", false, "").get("clientSex"));
        var saved = row(form, raw);
        assertFalse(saved.opening().context().containsKey("launchWarnings"));
        var answers = NativeOrderPdf.answers(saved);
        assertEquals(male, answers.get("male"));
        assertEquals(female, answers.get("female"));
    }

    @ParameterizedTest
    @CsvSource({"F,1,0", "M,0,1", "X,1,1", ",1,1"})
    void conflicting2010MarkersWarnAndStopPrintingWithoutChangingHistory(String sex, String male, String female) {
        var form = NativeRowForm.LAB_2010;
        var raw = order(form);
        raw.put("sex", sex);
        raw.put("male", male);
        raw.put("female", female);
        var saved = row(form, raw);
        var original = new HashMap<>(raw);
        assertTrue(saved.opening().context().get("launchWarnings").toString().contains("Printing is unavailable"));
        assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(saved)).reason());
        assertEquals(original, saved.raw());
    }

    @ParameterizedTest
    @CsvSource({"X,1,", "U,0,1", ",1,0"})
    void unconfirmed2010MarkerRemainsPrintableWithReviewWarning(String sex, String male, String female)
            throws Exception {
        var form = NativeRowForm.LAB_2010;
        var raw = order(form);
        raw.put("sex", sex);
        raw.put("male", male);
        raw.put("female", female);
        var saved = row(form, raw);
        var original = new HashMap<>(raw);
        assertTrue(saved.opening().context().get("launchWarnings").toString().contains("cannot be verified"));
        var answers = NativeOrderPdf.answers(saved);
        assertEquals(male, answers.get("male"));
        assertEquals(female, answers.get("female"));
        try (var reader = new PdfReader(NativeRowPdf.render(saved))) {
            assertEquals(1, reader.getNumberOfPages());
        }
        assertEquals(original, saved.raw());
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB", "LAB_2007", "LAB_2010"})
    void savedOrderNeverInfersMissingMarkersFromText(NativeRowForm form) throws Exception {
        var raw = order(form);
        raw.put("sex", form == NativeRowForm.LAB_2010 ? "M" : "X");
        var saved = row(form, raw);
        assertFalse(saved.opening().context().containsKey("launchWarnings"));
        var answers = NativeOrderPdf.answers(saved);
        assertEquals(raw.get("sex"), answers.get("sex"));
        assertNull(answers.get("male"));
        assertNull(answers.get("female"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB", "LAB_2007", "LAB_2010"})
    void respectsTheStoredHeaderPreferenceAndYearFirstDateRules(NativeRowForm form) {
        var settings = mock(CarlosProperties.class);
        when(settings.getProperty("lab_req_override", "true")).thenReturn("true", "false");
        assertEquals(form == NativeRowForm.LAB, NativeOrderWorkflow.displayFamilyProvider(form, settings));
        assertTrue(NativeOrderWorkflow.displayFamilyProvider(form, settings));

        var fields = form == NativeRowForm.LAB ? List.of("formDate")
                : List.of("b_dateSigned", "o_specimenCollectionDate");
        var context = row(form, order(form)).opening().context();
        assertEquals(Map.of("fields", fields, "minYear", 1900, "maxYear", 3100), context.get("yearFirstDates"));
        for (String field : fields) {
            var order = form.dates.get(field);
            assertEquals("year-first", order);
            assertEquals(LocalDate.of(2024, Month.FEBRUARY, 29), NativeRowSnapshot.date("2024-02-29", order));
            assertEquals(LocalDate.of(2024, Month.FEBRUARY, 29), NativeRowSnapshot.date("2024/2/29", order));
            assertNull(NativeRowSnapshot.date("2026-02-29", order));
            assertNull(NativeRowSnapshot.date("2024/2-29", order));
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"LAB", "LAB_2007", "LAB_2010"})
    void allApprovedAnswersFitTheShippedSinglePageTemplate(NativeRowForm form) throws Exception {
        var raw = order(form);
        assertEquals(form.columns.keySet(), raw.keySet());
        assertEquals("2020-04-03", raw.get("birthDate"));
        if (form != NativeRowForm.LAB) {
            assertEquals("2026-01-31", raw.get("b_dateSigned"));
            assertNull(raw.get("o_specimenCollectionDate"));
        }
        try (var reader = new PdfReader(NativeRowPdf.render(row(form, raw)))) {
            assertEquals(1, reader.getNumberOfPages());
        }
        for (var field : form.controls.values()) {
            String text = field.flag() ? "1" : "date".equals(field.type()) ? "2026-01-31" : "X";
            raw.put(field.name(), text);
        }
        // Exercise both individually valid sets of coverage marks, on the same complete order.
        for (String choice : List.of("insured", "uninsured")) {
            for (String test : List.of("psa_", "vitd_")) {
                if (!raw.containsKey(test + choice)) continue;
                raw.put(test + "insured", choice.equals("insured") ? "1" : "0");
                raw.put(test + "uninsured", choice.equals("uninsured") ? "1" : "0");
            }
            try (var reader = new PdfReader(NativeRowPdf.render(row(form, raw)))) {
                assertEquals(1, reader.getNumberOfPages());
            }
        }
        raw.put("b_glucose", "7");
        assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(row(form, raw))).reason());
    }

    @ParameterizedTest
    @CsvSource({"LAB_2007,psa_insured,441,484", "LAB_2007,psa_uninsured,441,495",
            "LAB_2010,psa_insured,421,480", "LAB_2010,psa_uninsured,421,490",
            "LAB_2010,vitd_insured,421,518", "LAB_2010,vitd_uninsured,421,549"})
    void shouldPlaceExactlyOneMarkInTheCorrespondingBox_whenOrderingATest(
            NativeRowForm form, String field, int x, int y) throws Exception {
        var raw = order(form);
        raw.put(field, "1");
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(row(form, raw)))) {
            var marks = new ArrayList<Integer>();
            new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition glyph) {
                    if (Math.abs(glyph.getXDirAdj() - x) < 1f
                            && glyph.getFont().getName().contains("ZapfDingbats")) {
                        marks.add(Math.round(glyph.getYDirAdj()));
                    }
                    super.processTextPosition(glyph);
                }
            }.getText(pdf);
            assertEquals(List.of(y), marks);
        }
    }

    @Test
    void shouldRetainOpeningWarnings_whenReviewingThePrenatalOrder() {
        var form = NativeRowForm.LAB_2010;
        var values = order(form);
        values.put("patientBirthYear", "1988");
        var base = new NativeRowSnapshot(form, 11, 0, 0, values, Map.of()).opening();
        var draft = new Properties();
        draft.setProperty("vitd_uninsured", "on");
        var opened = NativeOrderWorkflow.initialize(form, base, null, true, draft, null);
        String warnings = opened.context().get("launchWarnings").toString();
        assertTrue(warnings.contains("Vitamin D"));
        assertTrue(warnings.contains("birth date"));
    }

    @ParameterizedTest
    @CsvSource({"LAB_2007,psa,PSA", "LAB_2010,psa,PSA", "LAB_2010,vitd,Vitamin D"})
    void shouldRetainTheOriginalAndRefuseAPrint_whenBothCoverageChoicesAreRecorded(
            NativeRowForm form, String prefix, String label) throws Exception {
        var raw = order(form);
        String covered = prefix + "_insured";
        String selfPay = prefix + "_uninsured";
        raw.put(covered, "1");
        raw.put(selfPay, "1");
        var saved = row(form, raw);
        var before = new HashMap<>(raw);
        var opened = saved.opening();
        assertTrue(opened.values().flags().get(covered));
        assertTrue(opened.values().flags().get(selfPay));
        assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(saved)).reason());
        assertTrue(opened.context().get("launchWarnings").toString().contains(label));
        assertTrue(((List<?>) opened.context().get("exclusiveGroups")).contains(List.of(covered, selfPay)));
        var fields = NativeRowStorageIntegrationTest.bindings(form);
        var unchanged = saved.apply(fields, Map.of("aci", "Other edits"), "145");
        assertEquals("1", unchanged.get(covered));
        assertEquals("1", unchanged.get(selfPay));
        var invalid = Map.of(covered, "on", selfPay, "on");
        assertThrows(IllegalArgumentException.class, () -> saved.apply(fields, invalid, "145"));

        for (String unset : List.of(covered, selfPay)) {
            var next = saved.apply(fields, Map.of(unset, ""), "145");
            assertEquals("0", next.get(unset));
            assertEquals("1", next.get(unset.equals(covered) ? selfPay : covered));
            var corrected = row(form, next);
            assertFalse(corrected.opening().context().containsKey("launchWarnings"));
            try (var report = new PdfReader(NativeRowPdf.render(corrected))) {
                assertEquals(1, report.getNumberOfPages());
            }
        }
        assertEquals(before, saved.raw());
    }

    @ParameterizedTest
    @CsvSource({"LAB_2007,psa", "LAB_2010,psa", "LAB_2010,vitd"})
    void shouldNeverPreselectCoverage_whenOpeningAPrenatalHandoff(NativeRowForm form, String prefix) {
        var draft = new Properties();
        draft.setProperty(prefix + "_insured", "checked='checked'");
        draft.setProperty("b_vitaminB12", "checked");
        var base = new NativeRowSnapshot(form, 11, 0, 0, order(form), Map.of()).opening();
        var opened = NativeOrderWorkflow.initialize(form, base, null, true, draft, null);
        assertEquals(List.of("b_vitaminB12"), opened.context().get("initialPatchKeys"));
        assertTrue(opened.values().flags().get("b_vitaminB12"));
        assertFalse(opened.values().flags().get(prefix + "_insured"));
        assertFalse(opened.values().flags().get(prefix + "_uninsured"));
        assertTrue(opened.context().get("launchWarnings").toString().contains("manually"));
        assertEquals("checked='checked'", draft.getProperty(prefix + "_insured"));
    }

    @Test
    void namedOrdersNeverReplaceOtherTestTextOrMutateTheStoredOrder() throws Exception {
        var order = order(NativeRowForm.LAB);
        order.put("otherTest", "  Preserve this \nNext test  ");
        order.put("h_other", "A");
        order.put("i_other", "B");
        order.put("h_otherC", "1");
        order.put("i_otherC", "1");
        String text = order.get("otherTest");
        String projected = NativeOrderPdf.otherTests(order);
        assertEquals(text + "\nHematology – A\nImmunology – B", projected);
        assertEquals(text, order.get("otherTest"));
        order.put("i_otherC", "0");
        assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                assertThrows(NativeReportIssue.class, () -> NativeOrderPdf.otherTests(order)).reason());
        order.put("i_otherC", "1");
        order.put("i_other", "");
        assertThrows(NativeReportIssue.class, () -> NativeOrderPdf.otherTests(order));
    }

    @Test
    void refuseTheEntireReportIfAnAdditionalLineWouldOverflow() {
        var order = order(NativeRowForm.LAB);
        order.put("otherTest", "Additional test\n".repeat(13));
        order.put("h_otherC", "1");
        order.put("h_other", "A");
        order.put("i_otherC", "1");
        order.put("i_other", "B");
        var before = order.get("otherTest");
        var saved = row(NativeRowForm.LAB, order);
        assertEquals(NativeReportIssue.Reason.CONTENT_TOO_LONG,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(saved)).reason());
        assertEquals(before, saved.raw().get("otherTest"));
    }

    @Test
    void doNotSilentlyDropExtraTestRowsFromAnOlderEdition() {
        var form = NativeRowForm.LAB_2010;
        var raw = order(form);
        raw.put("o_otherTests12", "A");
        var saved = row(form, raw);
        assertTrue(saved.opening().context().containsKey("launchWarnings"));
        assertEquals(NativeReportIssue.Reason.HISTORICAL_FIELDS,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(saved)).reason());
    }

    @Test
    void prenatalDefaultsAreDetachedAndCannotChangeChartOrAuthor() {
        var form = NativeRowForm.LAB_2007;
        var handoff = new Properties();
        handoff.setProperty("b_glucose", "checked=\"checked\"");
        handoff.setProperty("h_cbc", "unexpected");
        handoff.setProperty("aci", "  Note\nLine 2\t");
        handoff.setProperty("patientName", "Other");
        handoff.setProperty("provider_no", "100");
        var base = new NativeRowSnapshot(form, 11, 0, 0, order(form), Map.of()).opening();
        var result = NativeOrderWorkflow.initialize(form, base, "Alias", true, handoff, null);
        assertEquals(List.of("aci", "b_glucose"), result.context().get("initialPatchKeys"));
        assertEquals(2, ((List<?>)result.context().get("launchWarnings")).size());
        assertEquals("  Note\nLine 2\t", result.values().columns().get("aci"));
        assertTrue(result.values().flags().get("b_glucose"));
        assertFalse(result.values().columns().containsKey("patientName"));
        assertFalse(result.values().columns().containsKey("provider_no"));
        assertEquals(base.fingerprint(), result.fingerprint());
        assertEquals("checked=\"checked\"", handoff.getProperty("b_glucose"));
    }

    @Test
    void retiredLetterheadsStayVisibleUntilAClinicianSelectsAnAvailableReplacement() {
        var form = NativeRowForm.LAB_2010;
        var fields = NativeRowStorageIntegrationTest.bindings(form);
        var directory = List.of(new NativeLetterheads.Entry("14", "Clinician", "Clinic", "New address", "City", "A1A 1A1"));
        var imported = order(form);
        imported.put(form.primary, "8");
        imported.put(NativeLetterheads.FIELD, "15");
        imported.put("clinicAddress", "Recorded address");
        var saved = new NativeRowSnapshot(form, 11, 8, 8, imported, Map.of(), false, false,
                Map.of(), 1, NativeInrLabs.NONE, directory);
        var opened = saved.opening();
        assertEquals(Map.of(NativeLetterheads.FIELD, directory), opened.context().get("choiceLists"));
        assertEquals("15", opened.values().columns().get(NativeLetterheads.FIELD));
        assertEquals("unrecognized", opened.issues().get(NativeLetterheads.FIELD));

        var untouched = saved.apply(fields, Map.of("aci", "Other edit"), "123");
        assertEquals("Recorded address", untouched.get("clinicAddress"));
        assertEquals("15", untouched.get(NativeLetterheads.FIELD));
        var unavailable = Map.of(NativeLetterheads.FIELD, "15");
        assertThrows(IllegalArgumentException.class, () -> saved.apply(fields, unavailable, "123"));
        var replacement = saved.apply(fields, Map.of(NativeLetterheads.FIELD, "14"), "123");
        directory.getFirst().details().forEach((key, value) -> assertEquals(value, replacement.get(key)));
        assertEquals("14", replacement.get(NativeLetterheads.FIELD));
        assertEquals(imported, saved.raw());

        var reopened = new NativeRowSnapshot(form, 11, 8, 8, replacement, Map.of(), false, false,
                Map.of(), 1, NativeInrLabs.NONE, directory);
        assertFalse(reopened.opening().issues().containsKey(NativeLetterheads.FIELD));
    }

    @Test
    void letterheadSelectionUsesOnlyTheServerDirectory() {
        var choices = List.of(new NativeLetterheads.Entry("14", "Clinician", "", "Address", "City", "Postal"));
        var candidate = new HashMap<String, String>();
        NativeLetterheads.apply(candidate, choices, "14");
        assertEquals("Address", candidate.get("clinicAddress"));
        assertThrows(IllegalArgumentException.class, () -> NativeLetterheads.apply(candidate, choices, "15"));
        assertEquals("14", candidate.get("letterhead"));
    }
}
