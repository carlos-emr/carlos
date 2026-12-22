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

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeOpeningDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeRowAdapterUnitTest {
    private static final LocalDate LEAP = LocalDate.of(2024, Month.FEBRUARY, 29);

    private static NativeRowSnapshot fresh(NativeRowForm form) {
        var person = new Demographic(12, "Ada", "Example");
        person.setYearOfBirth("2004");
        person.setMonthOfBirth("2");
        person.setDateOfBirth("9");
        person.setAddress("3 Road");
        person.setCity("Ottawa");
        person.setProvince("ON");
        person.setPostal("A1A 1A1");
        person.setHin("987654321");
        var clinic = new Clinic();
        clinic.setClinicName("Test Practice");
        var row = NativeRowPrefill.fresh(form, person, clinic, LEAP);
        return new NativeRowSnapshot(form, 12, 0, 0, row, NativeRowPrefill.details(form, row));
    }

    @ParameterizedTest
    @EnumSource(NativeRowForm.class)
    void approvedRoutesAndPrintCommandPerForm(NativeRowForm form) {
        var adapter = new NativeRowAdapter(form.navigation());
        var draft = fresh(form);
        for (var column : form.controls.values()) {
            if ("date".equals(column.type()) || "time".equals(column.type())) {
                assertNotEquals("", draft.raw().get(column.name()), column.name());
            }
        }
        var opening = draft.opening();
        assertEquals(LEAP, NativeOpeningDate.from(opening.fingerprint()).orElseThrow());
        assertEquals(Boolean.TRUE, opening.context().get("sparse"));
        assertFalse(opening.context().containsKey("pageNumber"));
        assertTrue(adapter.supports(form.view(), form.formClass, form.table));
        assertFalse(adapter.supports(form.view(), form.formClass, "unregistered"));
        assertFalse(adapter.supportsPrint(form.view(), "customReport"));
        assertFalse(adapter.autosave());
        assertTrue(adapter.sparse());
        assertEquals(form.pages().size(), adapter.screenCount(form.view()));
        for (String page : form.pages()) {
            assertTrue(adapter.supports(page, form.formClass, form.table));
            assertEquals(form.antenatal() || form.newborn() || form.birth() || form.growth() || form == NativeRowForm.HEALTH_PASSPORT || form == NativeRowForm.INVOICE
                            || form == NativeRowForm.POSITION_HAZARD,
                    adapter.supportsPrint(page, "preview"));
            assertEquals(!form.antenatal() && !form.newborn() && !form.birth() && !form.growth() && !form.browserPrint()
                    && form != NativeRowForm.HEALTH_PASSPORT && form != NativeRowForm.INVOICE
                    && form != NativeRowForm.POSITION_HAZARD && form != NativeRowForm.SELF_ASSESSMENT,
                    adapter.supportsPrint(page, "printall"));
        }
        assertEquals(form == NativeRowForm.MENTAL_HEALTH ? "catalogue"
                : form.browserPrint() ? "browser" : NativeRowPdf.action(form), opening.context().get("reportAction"));
        assertEquals(form == NativeRowForm.ADF_V2 || form.annual(), opening.context().containsKey("plannerUrl"));
        if (form.browserPrint()) assertFalse(adapter.supportsPrint(form.view(), "browser"));
        assertEquals(form.controls.size(), opening.values().columns().size() + opening.values().flags().size());
        assertEquals(form.controls.keySet().size(), bindings(form).fields().size());
    }

    @Test
    void prefillUsesChartForNewRowsAndKeepsTheOriginalClinicalHeadingOnHistory() {
        var first = fresh(NativeRowForm.MENTAL_1);
        assertEquals("Example, Ada", first.details().get("clientName"));
        assertEquals("3 Road Ottawa ON A1A 1A1", first.details().get("clientAddress"));
        var original = new HashMap<>(first.raw());
        original.put("id", "1");
        original.put("clientAddress", "Old address");
        original.put("threatened", null);
        original.put("attempted", "2");
        original.put("onDate", "2019-02-29");
        var history = new NativeRowSnapshot(first.form(), 12, 1, 2, original,
                NativeRowPrefill.details(first.form(), original));
        assertEquals("Old address", history.details().get("clientAddress"));
        assertNull(history.opening().values().flags().get("threatened"));
        assertTrue(history.opening().issues().containsKey("attempted"));
        assertTrue(history.opening().issues().containsKey("onDate"));
        var revised = history.apply(bindings(first.form()), Map.of("shown", "on", "behaved", ""), "900001");
        assertEquals("2", revised.get("attempted"));
        assertEquals("2019-02-29", revised.get("onDate"));
        assertEquals("1", revised.get("shown"));
        assertEquals("0", revised.get("behaved"));
        assertNull(revised.get("threatened"));
        assertFalse(history.toString().contains("Old address"));
        original.put("clientAddress", "Changed source");
        var changed = new NativeRowSnapshot(first.form(), 12, 1, 2, original, history.details());
        assertNotEquals(history.fingerprint(), changed.fingerprint());
        assertEquals("Old address", history.raw().get("clientAddress"));
        var form = first.form();
        var details = history.details();
        assertThrows(IllegalArgumentException.class, () ->
                new NativeRowSnapshot(form, 13, 1, 2, original, details));
    }

    @Test
    void mentalHealthDatesRemainTextWithTheirOriginalOrder() {
        var mental = fresh(NativeRowForm.MENTAL_14);
        assertEquals("2004/02/09", mental.details().get("clientDOB"));
        assertEquals(LEAP, NativeRowSnapshot.date("2024-2-29", "either"));
        assertEquals(LEAP, NativeRowSnapshot.date("29/2/2024", "either"));
        assertNull(NativeRowSnapshot.date("29/02/2024", "year-first"));
        assertNull(NativeRowSnapshot.date("29-02/2024", "either"));
        assertNull(NativeRowSnapshot.date("29/02/2023", "day-first"));
        assertNull(NativeRowSnapshot.date("1899-12-30", "year-first"));
        var fields = bindings(mental.form());
        assertEquals("29/2/2024", mental.apply(fields, Map.of("signatureDate", "29/2/2024"), "42").get("signatureDate"));
        var invalidDate = Map.of("signatureDate", "29/2/2023");
        assertThrows(IllegalArgumentException.class, () -> mental.apply(fields, invalidDate, "42"));
    }

    @Test
    void counselingKeepsTheDateControlIndependentOfItsReservedFormHeader() {
        var row = fresh(NativeRowForm.COUNSELING);
        var fields = bindings(row.form());
        assertEquals("Test Practice", row.details().get("clinicName"));
        assertEquals("2004-02-09", row.raw().get("p_birthdate"));
        assertEquals("987654321", row.raw().get("p_healthcard"));
        assertEquals("29/02/2024", row.opening().values().columns().get("visitCreated"));
        var change = row.apply(fields, Map.of("visitCreated", "31/3/2024", "formCreated", "ignored"), "007");
        assertEquals("2024-03-31", change.get("formCreated"));
        assertEquals("7", change.get("provider_no"));
        assertNull(row.apply(fields, Map.of("visitCreated", ""), "7").get("formCreated"));
        var changedDate = Map.of("visitCreated", "2024-02-29");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, changedDate, "7"));
        var changedName = Map.of("cl_name", "override");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, changedName, "7"));
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, Map.of(), "abc"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "1234567"})
    void everyRevisionRequiresAValidAuthorEvenWithoutClinicalEdits(String provider) {
        var row = fresh(NativeRowForm.POSITION_HAZARD);
        var fields = bindings(row.form());
        Map<String, String> unchanged = Map.of();
        var failure = assertThrows(IllegalArgumentException.class, () -> row.apply(fields, unchanged, provider));
        assertEquals("Missing native author", failure.getMessage());
    }

    @Test
    void positionHazardRevisionsKeepTheAuthorOfTheFirstAssessment() {
        var row = fresh(NativeRowForm.POSITION_HAZARD);
        var fields = bindings(row.form());
        var submitted = row.apply(fields, Map.of("Lead", "Y"), "000137");
        assertEquals("000137", submitted.get("formCreatedBy"));
        submitted.put(row.form().primary, "8");
        var saved = new NativeRowSnapshot(row.form(), 12, 8, 8, submitted, Map.of());
        var updated = saved.apply(fields, Map.of("Lead", "N"), "246");
        assertEquals("000137", updated.get("formCreatedBy"));
        assertEquals("N", updated.get("Lead"));
        assertEquals("Y", saved.raw().get("Lead"));
    }

    /** Migrations made these columns longer than the packages declare them. */
    @ParameterizedTest
    @CsvSource({"BCAR,pg1_deliType3,30,pg1_moName", "LAB,practitionerNo,40,aci", "LAB,healthNumber,20,aci",
            "LETTERHEAD,p_healthcard,40,comments", "COUNSELING,cl_phone,50,comments"})
    void shouldKeepALongStoredAnswer_whenAnotherAnswerChanges(NativeRowForm form, String name, int length, String other) {
        var fields = bindings(form);
        var row = new HashMap<>(fresh(form).raw());
        String stored = "FAKE" + "7".repeat(length - 4);
        row.put(name, stored);
        row.put(form.primary, "8");
        var saved = new NativeRowSnapshot(form, 12, 8, 8, row, Map.of());

        var updated = saved.apply(fields, Map.of(other, "FAKE-changed"), "137");

        assertEquals(stored, updated.get(name));
        assertEquals("FAKE-changed", updated.get(other));
        // The same length in a new record comes from the chart, and nobody has checked that the table holds it.
        row.remove(form.primary);
        row.put(form.primary, null);
        var draft = new NativeRowSnapshot(form, 12, 0, 8, row, Map.of());
        var edits = Map.of(other, "FAKE-changed");
        var failure = assertThrows(IllegalArgumentException.class, () -> draft.apply(fields, edits, "137"));
        assertEquals("Value exceeds native storage", failure.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"12,0,8", "13,8,8", "12,7,8", "12,8,7", "12,-1,8", "0,8,8"})
    void cannotTreatAStoredRowAsNewOrUseAnotherPatientOrRevision(int patient, int source, int latest) {
        var draft = fresh(NativeRowForm.SELF_ASSESSMENT);
        var form = draft.form();
        var stored = new HashMap<>(draft.raw());
        stored.put(form.primary, "8");
        Map<String, String> details = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new NativeRowSnapshot(form, patient, source, latest, stored, details));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 2})
    void singlePageRecordsRejectMissingAndOutOfRangePageNumbers(int page) {
        var draft = fresh(NativeRowForm.SELF_ASSESSMENT);
        var form = draft.form();
        var raw = draft.raw();
        Map<String, String> empty = Map.of();
        assertThrows(IllegalArgumentException.class,
                () -> new NativeRowSnapshot(form, 12, 0, 0, raw, empty, false, false, empty, page));
    }

    @Test
    void illegalEditsAreRejectedBeforeAnyStorageCall() {
        var row = fresh(NativeRowForm.SELF_ASSESSMENT);
        assertEquals("", row.raw().get("name"));
        var selfAssessmentFields = bindings(row.form());
        var invalidSex = Map.of("sex", "Y");
        assertThrows(IllegalArgumentException.class, () -> row.apply(selfAssessmentFields, invalidSex, "1"));
        var first = fresh(NativeRowForm.MENTAL_1);
        var fields = bindings(first.form());
        for (var invalid : List.of(Map.of("clientName", "override"), Map.of("shown", "true"), Map.of("unbound", "x"),
                Map.of("physicianName", "x".repeat(61)), Map.of("facts", "bad\0text"), Map.of("facts", "\ud800"))) {
            assertThrows(IllegalArgumentException.class, () -> first.apply(fields, invalid, "2"));
        }
    }

    @Test
    void admissionKeepsTheApprovedPlannerAndBothPhysicalFlags() {
        var row = fresh(NativeRowForm.ADF_V2);
        var fields = bindings(row.form());
        assertEquals("/decision/annualreview/annualreviewplanner?demographic_no=12&formId=0",
                row.opening().context().get("plannerUrl"));
        assertEquals("2024/02/29", row.opening().values().columns().get("sigDate"));
        assertEquals("Example, Ada", row.details().get("clientName"));
        assertEquals("1", row.apply(fields, Map.of("capTreatDecN", "on"), "1").get("capTreatDecN"));
        var conflictingChoices = Map.of("capTreatDecY", "on", "capTreatDecN", "on");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, conflictingChoices, "1"));
        var old = new HashMap<>(row.raw());
        old.put("ID", "8");
        old.put("capTreatDecN", "1");
        old.put("capTreatDecY", "1");
        var conflict = new NativeRowSnapshot(row.form(), 12, 8, 8, old, row.details());
        var kept = conflict.apply(fields, Map.of("sendFacility", "Test"), "1");
        assertEquals("1", kept.get("capTreatDecN"));
        assertEquals("1", kept.get("capTreatDecY"));
        var repaired = conflict.apply(fields, Map.of("capTreatDecN", "", "capTreatDecY", "on"), "1");
        assertEquals("0", repaired.get("capTreatDecN"));
        assertEquals("1", repaired.get("capTreatDecY"));
    }

    @Test
    void invoiceConfinesReadingAndPrintingToTheAuthor() {
        NativeRowAdapter.requireInvoiceAuthor("000123", 1, "123");
        NativeRowAdapter.requireInvoiceAuthor("123", 0, null);
        for (var provider : List.of("124", "", "ABC")) {
            assertThrows(SecurityException.class, () -> NativeRowAdapter.requireInvoiceAuthor(provider, 1, "123"));
        }
        assertThrows(SecurityException.class, () -> NativeRowAdapter.requireInvoiceAuthor("123", 1, null));
        assertThrows(SecurityException.class, () -> NativeRowAdapter.requireInvoiceAuthor(null, 0, null));
    }

    @Test
    void personalInvoiceUsesChartDatesAndPreservesAmountsExactly() throws Exception {
        var fresh = fresh(NativeRowForm.INVOICE);
        var form = fresh.form();
        var fields = bindings(form);
        var values = fresh.opening().values().columns();
        assertEquals("Ada Example", values.get("patientName"));
        assertEquals("2004/02/09", values.get("dateOfBirth"));
        assertEquals("2024/02/29", values.get("date_invoice"));
        assertEquals("2024/02/29", values.get("date_signature"));
        var cleared = fresh.apply(fields, Map.of("amountBilled", ""), "00123");
        assertEquals("", cleared.get("amountBilled"));
        var edits = Map.of("date_service", "2024/02/29", "amountBilled", "0001.50");
        var saved = fresh.apply(fields, edits, "00123");
        assertEquals("2024-02-29", saved.get("date_service"));
        assertEquals("0001.50", saved.get("amountBilled"));
        assertEquals("123", saved.get("provider_no"));
        for (var invalid : List.of("-1", "1.999", "1.", "10 USD", "1e3", "12345678.00")) {
            var invalidAmount = Map.of("amountBilled", invalid);
            assertThrows(IllegalArgumentException.class, () -> fresh.apply(fields, invalidAmount, "123"));
        }
        var invalidDate = Map.of("date_service", "2025/02/29");
        assertThrows(IllegalArgumentException.class, () -> fresh.apply(fields, invalidDate, "123"));
        var old = new HashMap<>(fresh.raw());
        old.put("ID", "3");
        old.put("provider_no", "123");
        old.put("amountBilled", "$1.00");
        var prior = new NativeRowSnapshot(form, 12, 3, 3, old, fresh.details());
        assertTrue(prior.opening().issues().containsKey("amountBilled"));
        assertEquals("$1.00", prior.apply(fields, Map.of("comments", "Paid"), "123").get("amountBilled"));
        assertTrue(NativeRowPdf.render(prior).length > 500);
    }

    @Test
    void invoicePrintCarriesEveryLineAndFullWidthHeaderOntoLabelledSheets() throws Exception {
        var first = fresh(NativeRowForm.INVOICE);
        var values = new HashMap<>(first.raw());
        values.put("patientName", "W".repeat(70) + " ENDPERSON");
        values.put("comments", "First line\n" + "A complete clinical note\n".repeat(125) + "ENDCOMMENT");
        var snapshot = new NativeRowSnapshot(first.form(), 12, 0, 0, values, first.details());
        try (var reader = new org.openpdf.text.pdf.PdfReader(NativeRowPdf.render(snapshot))) {
            assertTrue(reader.getNumberOfPages() >= 3);
            var extractor = new org.openpdf.text.pdf.parser.PdfTextExtractor(reader);
            assertTrue(extractor.getTextFromPage(1).contains("see attached continuation"));
            var body = new StringBuilder();
            for (int page = 2; page <= reader.getNumberOfPages(); page++) {
                var text = extractor.getTextFromPage(page);
                assertTrue(text.contains("Chart 12"));
                body.append(text);
            }
            assertTrue(body.toString().contains("ENDPERSON"));
            assertTrue(body.toString().contains("ENDCOMMENT"));
            assertEquals(125, body.toString().split("A complete clinical note", -1).length - 1);
        }
    }

    @Test
    void eachClinicalDateIsValidatedAndStoredInItsColumnType() {
        var row = fresh(NativeRowForm.IMMUN_ALLERGY);
        var fields = bindings(row.form());
        assertEquals("Example, Ada", row.details().get("clientName"));
        var dates = row.apply(fields, Map.of("dateAdmin", "2024/2/29", "expiDate", "9900/2/28"), "1");
        assertEquals("2024-02-29", dates.get("dateAdmin"));
        assertEquals("9900-02-28", dates.get("expiDate"));
        var invalidExpiry = Map.of("expiDate", "9901-01-01");
        assertThrows(IllegalArgumentException.class, () -> row.apply(fields, invalidExpiry, "1"));
        var peri = fresh(NativeRowForm.PERI_MENOPAUSAL);
        var expectedAge = io.github.carlos_emr.carlos.util.UtilDateUtilities.calcAgeAtDate(
                java.sql.Date.valueOf("2004-02-09"), java.sql.Date.valueOf(LEAP));
        assertEquals(expectedAge, peri.details().get("clientAge"));
        var periFields = bindings(peri.form());
        var invalidAge = Map.of("ageMenopause", "100");
        assertThrows(IllegalArgumentException.class, () -> peri.apply(periFields, invalidAge, "1"));
        var invalidDate = Map.of("date4", "3101-01-01");
        assertThrows(IllegalArgumentException.class, () -> peri.apply(periFields, invalidDate, "1"));
        var mmse = fresh(NativeRowForm.MMSE);
        assertEquals("2024/02/29", mmse.details().get("formDate"));
        assertEquals(expectedAge, mmse.details().get("clientAge"));
        var infant = new Demographic(13, "Sam", "Example");
        infant.setYearOfBirth("2023");
        infant.setMonthOfBirth("03");
        infant.setDateOfBirth("20");
        var actual = NativeRowPrefill.fresh(mmse.form(), infant, null, LEAP).get("age");
        assertEquals(io.github.carlos_emr.carlos.util.UtilDateUtilities.calcAgeAtDate(
                java.sql.Date.valueOf("2023-03-20"), java.sql.Date.valueOf(LEAP)), actual);
        assertTrue(actual.startsWith("11 "));
        var invalid = new Demographic(12, "Ada", "Example");
        invalid.setYearOfBirth("2019");
        invalid.setMonthOfBirth("02");
        invalid.setDateOfBirth("29");
        assertEquals("", NativeRowPrefill.fresh(mmse.form(), invalid, null, LEAP).get("age"));
    }

    @Test
    void bcChecklistStartsEmptyAndNormalizesOnlyTheSelectedCodeOnScreen() {
        var row = fresh(NativeRowForm.CHART_CHECKLIST);
        var fields = bindings(row.form());
        assertEquals("Test Practice", row.details().get("clinicName"));
        assertEquals("Ada", row.raw().get("c_givenName"));
        assertEquals("Example", row.raw().get("c_surname"));
        assertNull(row.raw().get("c_address"));
        assertEquals("29/02/2024", row.created());
        assertEquals(107, row.form().dates.size());
        assertEquals(107, fields.fields().stream().filter(f -> f.kind() == FormBindings.Kind.SELECT).count());
        for (var field : fields.fields()) {
            if (field.kind() == FormBindings.Kind.SELECT) assertEquals("", row.raw().get(field.key()));
        }
        var stored = new HashMap<>(row.raw());
        stored.put("ID", "9");
        stored.put("status3rd26", "hIgH");
        stored.put("statusCon1", null);
        stored.put("statusCon0", "coMPLETED");
        stored.put("status3rd30", "Delayed");
        stored.put("date3rd26", "2020-02-29");
        stored.put("c_address", "Preserve the original address");
        var loaded = new NativeRowSnapshot(row.form(), 12, 9, 9, stored, NativeRowPrefill.details(row.form(), stored));
        var display = loaded.opening();
        assertEquals("High", display.values().columns().get("status3rd26"));
        assertNull(display.values().columns().get("statusCon1"));
        assertFalse(display.issues().containsKey("statusCon1"));
        assertEquals("Completed", display.values().columns().get("statusCon0"));
        assertEquals("29/02/2020", display.values().columns().get("date3rd26"));
        assertTrue(display.issues().containsKey("status3rd30"));
        var changed = loaded.apply(fields, Map.of("dateCon0", "31/12/2025", "status3rd2a1", "Delayed"), "9");
        assertEquals("2025-12-31", changed.get("dateCon0"));
        assertEquals("hIgH", changed.get("status3rd26"));
        assertNull(changed.get("statusCon1"));
        assertEquals("coMPLETED", changed.get("statusCon0"));
        assertEquals("Delayed", changed.get("status3rd30"));
        assertEquals("Preserve the original address", changed.get("c_address"));
        var unknownStatus = Map.of("status3rd26", "Completed");
        assertThrows(IllegalArgumentException.class, () -> loaded.apply(fields, unknownStatus, "9"));
        var invalidRisk = Map.of("statusCon0", "High");
        assertThrows(IllegalArgumentException.class, () -> loaded.apply(fields, invalidRisk, "9"));
        var extraRow = Map.of("status3rd30", "Delayed");
        assertThrows(IllegalArgumentException.class, () -> loaded.apply(fields, extraRow, "9"));
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BIRTH", "BIRTH_2008"})
    void birthTimingDemographicsAndHistoricalClockValuesStayIndependent(NativeRowForm form) {
        var original = fresh(form);
        var fields = bindings(form);
        assertEquals("Ada", original.raw().get("c_givenName"));
        assertEquals("29/02/2024", original.opening().values().columns().get("pg1_formDate"));
        assertEquals("preview", original.opening().context().get("reportAction"));
        LocalDate beforeOpen = LocalDate.now();
        LocalDate today = LocalDate.parse((String) original.opening().context().get("today"));
        assertFalse(today.isBefore(beforeOpen) || today.isAfter(LocalDate.now()));
        assertEquals(NativeBirthWorkflow.PROVIDER + "&demographic_no=12", original.opening().context().get("providerLookupUrl"));
        assertFalse(original.opening().context().containsKey("demographicSync"));
        for (String clock : List.of("9:04", "23:59", "0000", "2359", "")) {
            assertEquals(clock, original.apply(fields, Map.of("birTimeHour1", clock), "42").get("birTimeHour1"));
        }
        for (String clock : List.of("24:00", "10:60", "-1:00", "23:05:30", "000", "155")) {
            var invalidClock = Map.of("birTimeHour5", clock);
            assertThrows(IllegalArgumentException.class, () ->
                    original.apply(fields, invalidClock, "42"));
        }
        var invalidAdmission = Map.of("admisDateTime", "29/02/2023 12:05");
        assertThrows(IllegalArgumentException.class,
                () -> original.apply(fields, invalidAdmission, "42"));
        var invalidDischarge = Map.of("dischargeDateTime", "29/02/2024 29:05");
        assertThrows(IllegalArgumentException.class,
                () -> original.apply(fields, invalidDischarge, "42"));
        var saved = original.apply(fields, Map.of("admisDateTime", "29/02/2024 09:05",
                "dischargeDateTime", "01/03/2024 1210", "c_newBornID", "123", "twinA", "on"), "42");
        var old = new HashMap<>(saved);
        old.put(form.primary, "1");
        old.put("birTimeHour4", "25:00");
        var current = new Demographic(12, "Current", "Different");
        var offered = NativeBirthWorkflow.offer(current, old);
        var history = new NativeRowSnapshot(form, 12, 1, 1, old, Map.of(), false, false, offered);
        assertTrue(history.opening().issues().containsKey("birTimeHour4"));
        assertEquals("Current", offered.get("c_givenName"));
        assertEquals(offered, history.opening().context().get("demographicSync"));
        var updated = history.apply(fields, Map.of("c_phyMid", "Provider"), "43");
        assertEquals("Ada", updated.get("c_givenName"));
        assertEquals("25:00", updated.get("birTimeHour4"));
        assertEquals("123", updated.get("c_newBornID"));
        assertEquals("1", updated.get("twinA"));
        assertEquals("Current", history.apply(fields, offered, "43").get("c_givenName"));
        current.setLastName("Changed");
        var changed = new NativeRowSnapshot(form, 12, 1, 1, old, Map.of(), false, false,
                NativeBirthWorkflow.offer(current, old));
        assertNotEquals(history.fingerprint(), changed.fingerprint());
    }
}
