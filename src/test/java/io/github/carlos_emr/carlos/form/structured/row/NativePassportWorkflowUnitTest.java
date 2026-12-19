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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativePassportWorkflowUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.HEALTH_PASSPORT;

    private static Map<String, String> fresh() {
        var chart = new Demographic(12, "Ada", "Example");
        chart.setHin("1234567890");
        return NativeRowPrefill.fresh(FORM, chart, null, LocalDate.of(2024, 2, 29));
    }

    private static NativeRowSnapshot open(Map<String, String> row, int page, Map<String, String> notices) {
        return new NativeRowSnapshot(FORM, 12, 0, 0, row, notices, false, false, Map.of(), page);
    }

    private static Map<String, Object> event(String code, String status, int day) {
        return Map.of("type", code, "refused", status,
                "prevention_date_asDate", Date.valueOf(LocalDate.of(2024, 1, day)));
    }

    private static Prescription drug(int index) {
        var prescription = new Prescription(index, "500", 12);
        prescription.setBrandName(index == 15 ? "null" : "Dose" + index);
        prescription.setCustomName("Custom" + index);
        prescription.setCdsDoseText("0.5");
        prescription.setFrequencyCode("BID");
        prescription.setRxDate(Date.valueOf("2024-02-01"));
        return prescription;
    }

    @Test
    void bothPagesPreserveMedicationOrderNamesAndIndependentReasons() {
        var draft = fresh();
        var doctor = new Provider();
        doctor.setLastName("Smith");
        doctor.setOhipNo("550055");
        NativePassportWorkflow.physician(draft, doctor);
        var drugs = IntStream.rangeClosed(1, 28).mapToObj(NativePassportWorkflowUnitTest::drug).toArray(Prescription[]::new);
        drugs[0].setFrequencyCode(null);
        assertTrue(NativePassportWorkflow.populate(draft, 12, true, true, () -> drugs, List::of).isEmpty());
        assertEquals("", draft.get("pg1_howOften1"));
        assertEquals("Example, Ada", draft.get("pg1_patientName"));
        assertEquals("1234567890", draft.get("pg1_phn"));
        assertEquals("Dr. Smith", draft.get("pg1_md"));
        assertEquals("550055", draft.get("pg1_msp"));
        assertEquals("29/02/2024", open(draft, 1, Map.of()).opening().values().columns().get("pg1_formDate"));
        assertEquals("Dose14", draft.get("pg1_medName14"));
        assertEquals("Custom15", draft.get("pg2_medName1"));
        assertEquals("Dose28", draft.get("pg2_medName14"));
        assertEquals("0.5", draft.get("pg2_dose14"));
        assertEquals(drugs[27].getFullFrequency(), draft.get("pg2_howOften14"));
        var edited = open(draft, 2, Map.of()).apply(bindings(FORM), Map.of("pg2_reason14", "Review"), "500");
        assertEquals("Review", edited.get("pg2_reason14"));
        assertEquals("Dose28", edited.get("pg2_medName14"));
        assertEquals("pg2", edited.get("c_lastVisited"));
        assertEquals("formbchppg2", NativeRowAdapter.landing(FORM, edited.get("c_lastVisited")));
        assertThrows(IllegalArgumentException.class, () ->
                open(draft, 2, Map.of()).apply(bindings(FORM), Map.of("pg1_patientName", "substituted"), "500"));
    }

    @Test
    void onlyPerformedImmunizationsCountAndRetiredCodesJoinCurrentRows() {
        var draft = fresh();
        var events = new ArrayList<Map<String, Object>>();
        events.add(event("Flu", "1", 24));
        events.add(event("Inf", "2", 25));
        for (int day = 1; day <= 8; day++) events.add(event(day % 2 == 0 ? "Flu" : "Inf", "0", day));
        events.add(event("HepA", "3", 9));
        events.add(event("HA", "0", 10));
        events.add(event("HepB", "0", 11));
        events.add(event("Td", "0", 12));
        events.add(event("Pneu-C", "0", 13));
        for (var code : List.of("OtherA", "OtherA", "OtherB", "OtherC", "OtherD", "OtherE")) {
            events.add(event(code, "0", 14));
        }
        for (int day = 15; day <= 21; day++) events.add(event("OtherF", "0", day));
        assertTrue(NativePassportWorkflow.populate(draft, 12, true, true, () -> new Prescription[0], () -> events).isEmpty());
        assertEquals("2024-01-01", draft.get("pg1_fluDate1"));
        assertEquals("2024-01-07", draft.get("pg1_fluDate7"));
        assertEquals("2024-01-08", draft.get("pg2_fluDate1"));
        assertNull(draft.get("pg2_fluDate2"));
        assertEquals("2024-01-09", draft.get("pg1_hepaDate1"));
        assertEquals("2024-01-10", draft.get("pg1_hepaDate2"));
        assertEquals("2024-01-11", draft.get("pg1_hepbDate1"));
        assertEquals("2024-01-12", draft.get("pg1_tdDate1"));
        assertEquals("2024-01-13", draft.get("pg1_pneumoVaccDate1"));
        assertEquals("OtherA", draft.get("pg1_otherVac"));
        assertEquals("OtherB", draft.get("pg2_otherVac1"));
        assertEquals("OtherF", draft.get("pg2_otherVac5"));
        assertEquals("2024-01-21", draft.get("pg2_other5Date7"));
        assertEquals(FORM.columns.keySet(), draft.keySet());
    }

    @Test
    void incompleteOrUnavailableSourcesAreNeverReportedAsEmptySuccessfulReads() {
        var draft = fresh();
        var failed = NativePassportWorkflow.populate(draft, 12, true, true,
                () -> new Prescription[]{drug(1), null}, () -> { throw new IllegalStateException("Unavailable"); });
        assertEquals("", draft.get("pg1_medName1"));
        assertEquals(2, failed.size());
        var snapshot = open(draft, 1, failed);
        assertTrue(snapshot.opening().context().containsKey("launchWarnings"));
        assertNotEquals(snapshot.fingerprint(), open(draft, 1, Map.of()).fingerprint());
        var denied = NativePassportWorkflow.populate(draft, 12, false, false, () -> fail("Rx queried"),
                () -> fail("Vaccines queried"));
        assertEquals(2, denied.size());
        var partial = NativePassportWorkflow.populate(draft, 12, true, true,
                () -> IntStream.rangeClosed(1, 29).mapToObj(NativePassportWorkflowUnitTest::drug).toArray(Prescription[]::new),
                () -> List.of(Map.of("type", "Td", "refused", "0", "prevention_date_no_time", "2024"),
                        event("HepA", "unknown", 20)));
        assertEquals(2, partial.size());
        assertNull(draft.get("pg1_tdDate1"));
        assertNull(draft.get("pg1_hepaDate1"));
        assertThrows(SecurityException.class, () -> NativePassportWorkflow.populate(draft, 12, true, true,
                () -> new Prescription[]{new Prescription(1, "500", 33)}, List::of));
        assertThrows(SecurityException.class, () -> NativePassportWorkflow.populate(draft, 33, false, false,
                () -> new Prescription[0], List::of));
    }

    @Test
    void sparseHistoryPreservesLateAnswersEvenWithBlankFirstIndicators() {
        var raw = fresh();
        raw.put("pg2_medName1", "");
        raw.put("pg2_fluDate1", null);
        raw.put("pg2_otherVac1", "");
        raw.put("pg2_reason14", "Historical");
        raw.put("pg2_other5Date7", "1990-02-03");
        raw.put("c_lastVisited", "pg2");
        raw.put(FORM.primary, "7");
        var record = new NativeRowSnapshot(FORM, 12, 7, 7, raw, Map.of(), false, false, Map.of(), 2);
        assertEquals("03/02/1990", record.opening().values().columns().get("pg2_other5Date7"));
        var edits = record.apply(bindings(FORM), Map.of("pg2_dose3", "3"), "500");
        assertEquals("Historical", edits.get("pg2_reason14"));
        assertEquals("1990-02-03", edits.get("pg2_other5Date7"));
        assertNull(edits.get("pg2_fluDate1"));
        assertEquals("", edits.get("pg2_medName1"));
        assertEquals("", edits.get("pg2_otherVac1"));
    }

    @Test
    void previewFromEitherScreenPrintsBothOriginalPagesThenAcceptsASave() throws IOException {
        var draft = fresh();
        draft.put("pg1_medName14", "FirstPage");
        draft.put("pg2_medName14", "SecondPage");
        draft.put("pg1_diabetes", "1");
        draft.put("pg2_other5Date7", "1990-02-03");
        for (int page : List.of(1, 2)) {
            var snapshot = open(draft, page, Map.of());
            try (var pdf = Loader.loadPDF(NativeRowPdf.render(snapshot))) {
                assertEquals(2, pdf.getNumberOfPages());
                var text = new PDFTextStripper().getText(pdf);
                for (var word : List.of("FirstPage", "SecondPage", "03/02/1990")) assertTrue(text.contains(word), word);
            }
        }
        var saved = open(draft, 2, Map.of()).apply(bindings(FORM), Map.of("pg2_reason14", "Review"), "500");
        assertEquals("FirstPage", saved.get("pg1_medName14"));
        assertEquals("Review", saved.get("pg2_reason14"));
        assertEquals("pg2", saved.get("c_lastVisited"));
    }

    @Test
    void omittedVaccineDatesAndOversizeEntriesProduceALabeledContinuation() throws IOException {
        var draft = fresh();
        draft.put("pg1_pneumoVaccDate7", "2024-01-12");
        draft.put("pg1_tdDate6", "2024-01-13");
        draft.put("pg1_hepaDate4", "2024-01-14");
        draft.put("pg1_hepbDate5", "2024-01-15");
        draft.put("pg2_reason14", "Very long indication for review that would overwrite an adjacent answer");
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(open(draft, 2, Map.of())))) {
            assertEquals(3, pdf.getNumberOfPages());
            var text = new PDFTextStripper().getText(pdf);
            for (var word : List.of("See continuation", "Pneumococcal vaccine", "12/01/2024", "13/01/2024",
                    "14/01/2024", "15/01/2024", "Medication 28", "adjacent answer")) assertTrue(text.contains(word), word);
        }
        draft.put("pg1_livingWillY", "2");
        assertThrows(IOException.class, () -> NativeRowPdf.render(open(draft, 1, Map.of())));
    }
}
