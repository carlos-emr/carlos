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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.pdf.PdfReader;

import java.time.LocalDate;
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
        return NativeOrderWorkflow.materialize(form, chart, LocalDate.of(2026, 1, 31), null);
    }

    private static NativeRowSnapshot row(NativeRowForm form, Map<String, String> values) {
        values.put(form.primary, "8");
        return new NativeRowSnapshot(form, 11, 8, 8, values, Map.of("familyTitle", "Family Physician:"));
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
            assertEquals(LocalDate.of(2024, 2, 29), NativeRowSnapshot.date("2024-02-29", order));
            assertEquals(LocalDate.of(2024, 2, 29), NativeRowSnapshot.date("2024/2/29", order));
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
        try (var reader = new PdfReader(NativeRowPdf.render(row(form, raw)))) {
            assertEquals(1, reader.getNumberOfPages());
        }
        raw.put("b_glucose", "7");
        assertEquals(NativeReportIssue.Reason.AMBIGUOUS_ORDER,
                assertThrows(NativeReportIssue.class, () -> NativeRowPdf.render(row(form, raw))).reason());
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
    void letterheadSelectionUsesOnlyTheServerDirectory() {
        var choices = List.of(new NativeLetterheads.Entry("14", "Clinician", "", "Address", "City", "Postal"));
        var candidate = new HashMap<String, String>();
        NativeLetterheads.apply(candidate, choices, "14");
        assertEquals("Address", candidate.get("clinicAddress"));
        assertThrows(IllegalArgumentException.class, () -> NativeLetterheads.apply(candidate, choices, "15"));
        assertEquals("14", candidate.get("letterhead"));
    }
}
