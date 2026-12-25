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
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao.Stored;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativePassportWorkflowUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.HEALTH_PASSPORT;

    private static Map<String, String> fresh() {
        var chart = new Demographic(12, "Ada", "Example");
        chart.setHin("1234567890");
        return NativeRowPrefill.fresh(FORM, chart, null, LocalDate.of(2024, Month.FEBRUARY, 29));
    }

    private static NativeRowSnapshot open(Map<String, String> row, int page, Map<String, String> notices) {
        return new NativeRowSnapshot(FORM, 12, 0, 0, row, notices, false, false, Map.of(), page);
    }

    private static RecordedPrevention event(String code, String status, int day) {
        return event(code, status, Date.valueOf(LocalDate.of(2024, Month.JANUARY, day)), null);
    }

    private static RecordedPrevention event(String code, String status, Date date, String format) {
        return new RecordedPrevention(new Stored(1, code, null, date, null, "101", status, "0", Map.of("cdsDatePrecision", "PARTIAL")), PreventionDateDTO.from(date, format));
    }

    private static Map<String, String> catalogue(String code) {
        return switch (code) {
            case "FOBT", "PAP", "Tuberculosis", "Smoking" -> Map.of("headingName", "Screenings",
                    "layout", switch (code) {
                        case "Tuberculosis" -> "injection";
                        case "Smoking" -> "history";
                        default -> "PAPMAM";
                    });
            case "OtherA", "OtherB" -> Map.of("name", code, "headingName", "Other",
                    "layout", "OtherA".equals(code) ? "injection" : "PAPMAM");
            case "unknown" -> null;
            case "ambiguous" -> Map.of("headingName", "Screenings", "layout", "injection", "healthCanadaType", "X");
            case "generic" -> Map.of("layout", "injection");
            // As PreventionDisplayConfig describes a recorded name for which the vaccine catalogue has no unique code.
            case "uncertain" -> Map.of("name", code, "desc", PreventionDisplayConfig.CATALOGUE_WARNING, "layout", "injection",
                    "resultDesc", "", "showIfMinRecordNum", "1", "catalogueUncertain", "true");
            case "H1N1" -> Map.of("healthCanadaType", "Inf", "layout", "h1n1");
            default -> Map.of("healthCanadaType", code, "layout", "injection");
        };
    }

    private static Drug drug(int index) {
        var prescription = new Drug();
        prescription.setDemographicId(12);
        prescription.setBrandName(index == 15 ? "null" : "Dose" + index);
        prescription.setCustomName("Custom" + index);
        prescription.setCdsDoseText("0.5");
        prescription.setFreqCode("BID");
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
        var drugs = IntStream.rangeClosed(1, 28).mapToObj(NativePassportWorkflowUnitTest::drug).toList();
        drugs.get(0).setFreqCode(null);
        assertTrue(NativePassportWorkflow.populate(draft, 12, true, true, () -> drugs, List::of, NativePassportWorkflowUnitTest::catalogue).isEmpty());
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
        assertEquals("BID", draft.get("pg2_howOften14"));
        var edited = open(draft, 2, Map.of()).apply(bindings(FORM), Map.of("pg2_reason14", "Review"), "500");
        assertEquals("Review", edited.get("pg2_reason14"));
        assertEquals("Dose28", edited.get("pg2_medName14"));
        assertEquals("pg2", edited.get("c_lastVisited"));
        assertEquals("formbchppg2", NativeRowAdapter.landing(FORM, edited.get("c_lastVisited")));
        var secondPage = open(draft, 2, Map.of());
        var bindings = bindings(FORM);
        var editedName = Map.of("pg1_patientName", "substituted");
        assertThrows(IllegalArgumentException.class, () -> secondPage.apply(bindings, editedName, "500"));
    }

    @Test
    void onlyPerformedImmunizationsCountAndRetiredCodesJoinCurrentRows() {
        var draft = fresh();
        var events = new ArrayList<RecordedPrevention>();
        events.add(event("Flu", "1", 24));
        events.add(event("Inf", "2", 25));
        for (int day = 1; day <= 8; day++) events.add(event(day % 2 == 0 ? "Flu" : "Inf", "0", day));
        events.add(event("HepA", "3", 9));
        events.add(event("HA", "0", 10));
        events.add(event("HepB", "0", 11));
        events.add(event("Td", "0", 12));
        events.add(event("Pneu-C", "0", 13));
        for (var code : List.of("OtherA", "OtherA", "MMR", "Rab", "VZ", "H1N1")) {
            events.add(event(code, "0", 14));
        }
        for (int day = 15; day <= 21; day++) events.add(event("IPV", "0", day));
        assertTrue(NativePassportWorkflow.populate(draft, 12, true, true, List::of, () -> events, NativePassportWorkflowUnitTest::catalogue).isEmpty());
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
        assertEquals("MMR", draft.get("pg2_otherVac1"));
        assertEquals("IPV", draft.get("pg2_otherVac5"));
        assertEquals("2024-01-21", draft.get("pg2_other5Date7"));
        assertEquals(FORM.columns.keySet(), draft.keySet());
    }

    @Test
    void screeningsDoNotConsumeVaccineSlotsAndUnclassifiedRecordsRequireReview() {
        var draft = fresh();
        var events = new ArrayList<RecordedPrevention>();
        for (var code : List.of("FOBT", "PAP", "Tuberculosis", "Smoking", "OtherB")) {
            events.add(event(code, "0", 14));
            events.add(event(code, "3", 15));
        }
        events.add(event("HPV Vaccine", "3", 16));
        events.add(event("HPV", "0", 17));
        var notices = NativePassportWorkflow.populate(draft, 12, true, true, List::of,
                () -> events, NativePassportWorkflowUnitTest::catalogue);
        assertTrue(notices.isEmpty());
        assertEquals("HPV", draft.get("pg1_otherVac"));
        assertEquals("2024-01-16", draft.get("pg1_otherDate1"));
        assertEquals("2024-01-17", draft.get("pg1_otherDate2"));
        assertEquals("", draft.get("pg2_otherVac1"));
        for (var type : List.of("unknown", "ambiguous", "generic")) {
            var uncertain = fresh();
            var warning = NativePassportWorkflow.populate(uncertain, 12, true, true, List::of,
                    () -> List.of(event(type, "0", 14)), NativePassportWorkflowUnitTest::catalogue);
            assertTrue(warning.containsKey("unclassified"));
            assertEquals("", uncertain.get("pg1_otherVac"));
            assertNull(uncertain.get("pg1_otherDate1"));
        }
        var oldCodes = fresh();
        assertTrue(NativePassportWorkflow.populate(oldCodes, 12, true, true, List::of,
                () -> List.of(event("Flu", "0", 18)), code -> "Flu".equals(code) ? catalogue(code) : null).isEmpty());
        assertEquals("2024-01-18", oldCodes.get("pg1_fluDate1"));
    }

    @Test
    void shouldListDoseUnderItsRecordedName_whenTheCatalogueMatchIsUncertain() {
        var draft = fresh();
        var notices = NativePassportWorkflow.populate(draft, 12, true, true, List::of,
                () -> List.of(event("uncertain", "1", 13), event("uncertain", "0", 14), event("uncertain", "3", 15)),
                NativePassportWorkflowUnitTest::catalogue);
        assertEquals(Set.of("unclassified"), notices.keySet());
        assertEquals("uncertain", draft.get("pg1_otherVac"));
        assertEquals("2024-01-14", draft.get("pg1_otherDate1"));
        assertEquals("2024-01-15", draft.get("pg1_otherDate2"));
        assertNull(draft.get("pg1_otherDate3"));
    }

    @Test
    void preservesAsNeededDirectionsWithOrWithoutFrequencyOnBothPages() throws IOException {
        var draft = fresh();
        var drugs = IntStream.rangeClosed(1, 15).mapToObj(NativePassportWorkflowUnitTest::drug).toList();
        drugs.get(0).setPrn(true);
        drugs.get(0).setTakeMin(1);
        drugs.get(0).setTakeMax(2);
        drugs.get(1).setPrn(true);
        drugs.get(1).setFreqCode("BID prn");
        drugs.get(2).setPrn(true);
        drugs.get(2).setFreqCode(null);
        drugs.get(2).setTakeMin(1);
        drugs.get(2).setTakeMax(1);
        drugs.get(14).setPrn(true);
        drugs.get(14).setFreqCode(null);
        assertTrue(NativePassportWorkflow.populate(draft, 12, true, true, () -> drugs, List::of,
                NativePassportWorkflowUnitTest::catalogue).isEmpty());
        assertEquals("1-2 BID PRN", draft.get("pg1_howOften1"));
        assertEquals("BID prn", draft.get("pg1_howOften2"));
        assertEquals("1 PRN", draft.get("pg1_howOften3"));
        assertEquals("BID", draft.get("pg1_howOften4"));
        assertEquals("PRN", draft.get("pg2_howOften1"));
        var snapshot = open(draft, 1, Map.of());
        try (var pdf = Loader.loadPDF(NativeRowPdf.render(snapshot))) {
            var text = new PDFTextStripper();
            for (int page : List.of(1, 2)) {
                text.setStartPage(page);
                text.setEndPage(page);
                assertTrue(text.getText(pdf).contains("PRN"));
            }
        }
    }

    @Test
    void missingDoseDoesNotBecomeAnExplicitZero() {
        var missing = drug(1);
        missing.setCdsDoseText(null);
        org.springframework.test.util.ReflectionTestUtils.setField(missing, "takeMin", null);
        org.springframework.test.util.ReflectionTestUtils.setField(missing, "takeMax", null);
        var zero = drug(2);
        zero.setCdsDoseText(null);
        zero.setTakeMin(0);
        zero.setTakeMax(0);
        var draft = fresh();
        var notices = NativePassportWorkflow.populate(draft, 12, true, true,
                () -> List.of(missing, zero), List::of, NativePassportWorkflowUnitTest::catalogue);
        assertTrue(notices.containsKey("dose"));
        assertEquals("", draft.get("pg1_dose1"));
        assertEquals("BID", draft.get("pg1_howOften1"));
        assertEquals("0", draft.get("pg1_dose2"));
        assertEquals("0 BID", draft.get("pg1_howOften2"));
    }

    @Test
    void incompleteOrUnavailableSourcesAreNeverReportedAsEmptySuccessfulReads() {
        var draft = fresh();
        var failed = NativePassportWorkflow.populate(draft, 12, true, true,
                () -> java.util.Arrays.asList(drug(1), null), () -> { throw new IllegalStateException("Unavailable"); }, NativePassportWorkflowUnitTest::catalogue);
        assertEquals("", draft.get("pg1_medName1"));
        assertEquals(2, failed.size());
        var snapshot = open(draft, 1, failed);
        assertTrue(snapshot.opening().context().containsKey("launchWarnings"));
        assertNotEquals(snapshot.fingerprint(), open(draft, 1, Map.of()).fingerprint());
        var denied = NativePassportWorkflow.populate(draft, 12, false, false, () -> fail("Rx queried"),
                () -> fail("Vaccines queried"), code -> fail("Catalogue queried"));
        assertEquals(2, denied.size());
        var partial = NativePassportWorkflow.populate(draft, 12, true, true,
                () -> IntStream.rangeClosed(1, 29).mapToObj(NativePassportWorkflowUnitTest::drug).toList(),
                () -> List.of(event("Td", "0", Date.valueOf("2024-01-01"), "YYYY"),
                        event("HepA", "yes", 20), event("HA", "", 21), event("HA", null, 22)), NativePassportWorkflowUnitTest::catalogue);
        assertEquals(2, partial.size());
        assertNull(draft.get("pg1_tdDate1"));
        assertNull(draft.get("pg1_hepaDate1"));
        var foreign = drug(1);
        foreign.setDemographicId(33);
        assertThrows(SecurityException.class, () -> NativePassportWorkflow.populate(draft, 12, true, true,
                () -> List.of(foreign), List::of, NativePassportWorkflowUnitTest::catalogue));
        assertThrows(SecurityException.class, () -> NativePassportWorkflow.populate(draft, 33, false, false,
                List::of, List::of, NativePassportWorkflowUnitTest::catalogue));
    }

    @Test
    void shouldNotFabricateDayOne_forNonCdsPartialPreventionDates() {
        var yearOnly = new RecordedPrevention(new Stored(1, "Td", null, Date.valueOf("2024-01-01"), null, "101", "0", "0", Map.of()),
                PreventionDateDTO.from(Date.valueOf("2024-01-01"), "YYYY"));
        var yearMonth = new RecordedPrevention(new Stored(2, "HepA", null, Date.valueOf("2024-03-01"), null, "101", "0", "0", Map.of()),
                PreventionDateDTO.from(Date.valueOf("2024-03-01"), "YYYY-MM"));
        assertNull(yearOnly.day());
        assertEquals("2024", yearOnly.dateText());
        assertNull(yearMonth.day());
        assertEquals("2024-03", yearMonth.dateText());

        var draft = fresh();
        var notices = NativePassportWorkflow.populate(draft, 12, true, true, List::of,
                () -> List.of(yearOnly, yearMonth), NativePassportWorkflowUnitTest::catalogue);
        assertFalse(notices.isEmpty());
        assertNull(draft.get("pg1_tdDate1"));
        assertNull(draft.get("pg1_hepaDate1"));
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
        var formRecord = new NativeRowSnapshot(FORM, 12, 7, 7, raw, Map.of(), false, false, Map.of(), 2);
        assertEquals("03/02/1990", formRecord.opening().values().columns().get("pg2_other5Date7"));
        var edits = formRecord.apply(bindings(FORM), Map.of("pg2_dose3", "3"), "500");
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
