/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertRefused;
import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertUnanswered;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Medication and allergy operations")
class MedicationOperationsTest {
    private final OperationFixture fixture = new OperationFixture();
    private final PrescriptionManager prescriptions = mock(PrescriptionManager.class);
    private final ChartDetailLoader details = mock(ChartDetailLoader.class);
    private final AllergyManager allergies = mock(AllergyManager.class);
    private final MedicationReader medications = new MedicationReader(prescriptions, mock(DrugDao.class), details,
            mock(io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class),
            mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService.class));
    private final AllergyReader allergyReader = new AllergyReader(allergies, details);
    private final FormOperation list = new MedicationListOperation(fixture.security, medications);
    private final FormOperation allergyList = new AllergyListOperation(fixture.security, allergyReader);
    private final FormOperation writtenRepeats = new WrittenRepeatsOperation(fixture.security);
    private final FormOperation review = new MedicationReviewOperation(fixture.security, medications, allergyReader);

    private static Drug drug(int id, Integer position, String brand, String special) {
        var drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(OperationFixture.PATIENT);
        drug.setProviderNo("101");
        drug.setBrandName(brand);
        drug.setSpecial(special);
        if (position != null) drug.setPosition(position);
        drug.setRxDate(Row.stored(LocalDate.of(2026, 1, id)));
        drug.setCreateDate(Row.stored(LocalDate.of(2026, 1, 31 - id)));
        drug.setEndDate(Row.stored(LocalDate.now().plusDays(30)));
        return drug;
    }

    private void chart(Drug... drugs) {
        when(prescriptions.getActiveMedications(any(), anyInt())).thenReturn(List.of(drugs));
    }

    private List<Map<String, Object>> read(Map<String, Object> input) throws Exception {
        var result = list.execute(fixture.reading(), input);
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows();
    }

    private static List<Object> column(List<Map<String, Object>> rows, String name) {
        return rows.stream().map(row -> row.get(name)).toList();
    }

    @Test
    void shouldOrderMedications_asRequested() throws Exception {
        chart(drug(1, 2, "FAKE-one", ""), drug(2, 1, "FAKE-two", ""), drug(3, 1, "FAKE-three", ""));

        assertThat(column(read(Map.of("scope", "current")), "id")).containsExactly("2", "3", "1");
        assertThat(column(read(Map.of("scope", "current", "order", "positionDescending")), "id")).containsExactly("1", "3", "2");
        assertThat(column(read(Map.of("scope", "current", "order", "newest")), "id")).containsExactly("1", "2", "3");
        assertUnanswered(() -> read(Map.of("scope", " ")), "scope");
    }

    @Test
    void shouldDescribeMedication_withoutInventingValues() throws Exception {
        var drug = drug(1, 1, null, "FAKE-statin 10 mg\nTake 1 tablet daily\r\nQty:30");
        drug.setCustomName("FAKE-statin");
        drug.setTakeMin(1);
        drug.setTakeMax(2);
        drug.setFreqCode("OD");
        drug.setPrn(true);
        drug.setLongTerm(true);
        drug.setAtc("C10AA00");
        drug.setEndDate(Row.stored(LocalDate.of(2026, 2, 1)));
        chart(drug);

        assertThat(read(Map.of("scope", "current"))).containsExactly(Map.ofEntries(Map.entry("id", "1"), Map.entry("name", "FAKE-statin"),
                Map.entry("instructions", "FAKE-statin 10 mg\nTake 1 tablet daily\r\nQty:30"),
                Map.entry("summary", "FAKE-statin 10 mg Take 1 tablet daily Qty:30"), Map.entry("dose", "1-2"), Map.entry("schedule", "1-2 OD PRN"),
                Map.entry("frequency", "OD"), Map.entry("startDate", LocalDate.of(2026, 1, 1)), Map.entry("startText", "2026-01-01"),
                Map.entry("endDate", LocalDate.of(2026, 2, 1)), Map.entry("longTerm", true), Map.entry("prn", true), Map.entry("inEffect", false),
                Map.entry("repeats", "0"), Map.entry("noSubs", false), Map.entry("imported", false),
                Map.entry("atc", "C10AA00"), Map.entry("provider", "101")));
        assertThat(column(read(Map.of("scope", "current", "capitals", true)), "summary")).containsExactly("Fake-statin 10 Mg Take 1 Tablet Daily Qty:30");
        assertThat(read(Map.of("scope", "current", "inEffect", true))).isEmpty();
    }

    @Test
    void shouldGiveTheOrder_asItIsStored() throws Exception {
        var ordered = drug(1, 1, "FAKE-one", "");
        ordered.setDuration("10");
        ordered.setDurUnit("D");
        ordered.setQuantity("2.5");
        ordered.setRepeat(3);
        ordered.setNoSubs(true);
        var imported = drug(2, 2, "FAKE-two", "");
        imported.setCdsCurrentness("CURRENT");
        imported.setRepeat(null);
        imported.setNoSubs((Boolean) null);
        chart(ordered, imported);

        var rows = read(Map.of("scope", "current"));

        assertThat(rows.getFirst()).containsAllEntriesOf(Map.of("duration", "10", "durationUnit", "D", "quantity", "2.5", "repeats", "3", "noSubs", true, "imported", false));
        assertThat(rows.getLast()).containsEntry("imported", true).doesNotContainKeys("duration", "durationUnit", "quantity", "repeats", "noSubs");
    }

    private List<Map<String, Object>> compared(List<String> prescriptions, List<String> repeats) throws Exception {
        var result = writtenRepeats.execute(fixture.reading(), Map.of("prescriptions", prescriptions, "repeats", repeats));
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows();
    }

    /** A saved list of medications, with entries that the patient reported and that have no text or number. */
    @Test
    void shouldNameWrittenRepeats_thatDifferFromTheSavedNumber() throws Exception {
        var same = "FAKE-one\nTake 1 tablet daily\nQty:30 Repeats:2";
        var other = "FAKE-two\nTake 1 tablet daily\nQty:30 Repeats:2\n";
        var none = "FAKE-three\nQTY:30 REPEATS:none";
        var french = "FAKE-four\nQt\u00e9/Mitte:30 R\u00e9p\u00e9titions:4";

        assertThat(compared(Arrays.asList(same, other, none, null, french, other, other), Arrays.asList("2", "3", "1", "5", "0", null, "as needed"))).containsExactly(
                Map.of("prescription", other, "repeats", "3", "written", "2"), Map.of("prescription", none, "repeats", "1", "written", "none"),
                Map.of("prescription", french, "repeats", "0", "written", "4"));
        assertThat(compared(List.of(), List.of())).isEmpty();
    }

    /** A referral letter that asks a pharmacy about one prescription. Only the right to its own form is needed. */
    @Test
    void shouldCompareOnePrescription_ofALetter() throws Exception {
        fixture.deny("_rx", "r");
        assertThat(compared(List.of("Qty:10 Repeats:0"), List.of("1"))).extracting(row -> row.get("written")).containsExactly("0");
        fixture.deny("_form", "r");
        assertThat(writtenRepeats.execute(fixture.reading(), Map.of("prescriptions", List.of(), "repeats", List.of())).state()).isEqualTo(OperationResult.State.DENIED);
    }

    /** A number beside the wrong prescription would be a false statement. */
    @Test
    void shouldCompareNothing_whenTheListsDoNotBelongTogether() throws Exception {
        assertThat(writtenRepeats.execute(fixture.reading(), Map.of("prescriptions", List.of("Qty:10 Repeats:0"), "repeats", List.of("1", "2"))).state()).isEqualTo(OperationResult.State.FAILED);
    }

    /** Read as "take none", a missing dose would be dangerous. */
    @Test
    void shouldLeaveOutDose_whenNoneIsStored() throws Exception {
        var without = drug(1, 1, "FAKE-one", "");
        without.setFreqCode("BID");
        var none = drug(2, 2, "FAKE-two", "");
        none.setFreqCode("BID");
        none.setTakeMin(0);
        none.setTakeMax(0);
        var half = drug(3, 3, "FAKE-three", "");
        half.setTakeMin(1);
        // The database gives NULL for a dose that nobody stored.
        for (var field : List.of("takeMin", "takeMax")) ReflectionTestUtils.setField(without, field, null);
        ReflectionTestUtils.setField(half, "takeMax", null);
        chart(without, none, half);

        var rows = read(Map.of("scope", "current"));

        assertThat(column(rows, "dose")).containsExactly(null, "0", null);
        assertThat(column(rows, "schedule")).containsExactly("BID", "0 BID", null);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"false, none, none, true", "true, FAKE-reason, none, false", "true, doseChange, none, false", "true, none, CURRENT, false",
            "false, none, CURRENT, true", "false, none, HISTORICAL, false", "false, none, UNKNOWN, none"})
    void shouldNotCallMedicationCurrent_whenItWasStoppedOrNobodyKnows(boolean stopped, String reason, String imported, Boolean inEffect) throws Exception {
        var drug = drug(1, 1, "FAKE-one", "");
        drug.setArchived(stopped);
        drug.setArchivedReason(reason);
        drug.setCdsCurrentness(imported);
        when(prescriptions.getUniqueDrugsByPatient(any(), anyInt())).thenReturn(List.of(drug));

        assertThat(column(read(Map.of("scope", "all")), "inEffect")).containsExactly(inEffect);
        assertThat(read(Map.of("scope", "all", "inEffect", true))).hasSize(Boolean.TRUE.equals(inEffect) ? 1 : 0);
    }

    @Test
    void shouldLeaveOutLongTerm_whenNobodyHasSaid() throws Exception {
        var said = drug(2, 2, "FAKE-two", "");
        said.setLongTerm(false);
        var open = drug(1, 1, "FAKE-one", "");
        open.setLongTerm(null);
        chart(open, said);
        assertThat(column(read(Map.of("scope", "current")), "longTerm")).containsExactly(null, false);
    }

    @ParameterizedTest
    @MethodSource
    void shouldJoinLines_withOneSpace(String text, String expected) {
        assertThat(Row.oneLine(text, false)).isEqualTo(expected);
    }

    static Stream<Arguments> shouldJoinLines_withOneSpace() {
        var gap = " ".repeat(200_000);
        return Stream.of(Arguments.of("a\n\n \r\n\tb", "a b"), Arguments.of("\n a  b \u2028c\n", "a  b c"), Arguments.of(" \n ", null), Arguments.of("", null), Arguments.of(null, null),
                Arguments.of("a" + gap + "b", "a" + gap + "b"), Arguments.of("a" + gap + "\nb", "a b"));
    }

    /** The compiler refuses such a package as well. */
    @Test
    void shouldRefuseList_withoutItsScope() throws Exception {
        var blank = new HashMap<String, Object>(Map.of("scope", " "));
        for (var input : List.of(Map.<String, Object>of(), blank)) {
            assertThatThrownBy(() -> list.execute(fixture.reading(), input)).isInstanceOf(OperationFailure.class);
        }
        assertThat(list.execute(fixture.reading(), Map.of("scope", "gone")).state()).isEqualTo(OperationResult.State.FAILED);
        verifyNoInteractions(prescriptions);
    }

    @Test
    void shouldShowKnownPartOfStartDate_whenDayIsUnknown() throws Exception {
        var imported = drug(1, 1, "FAKE-one", "");
        imported.setCdsCurrentness("CURRENT");
        var other = drug(2, 2, "null", "");
        other.setRxDate(null);
        chart(imported, other);
        when(details.partialDates(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, List.of(1))).thenReturn(Map.of(1, PartialDate.YEARMONTH));

        var rows = read(Map.of("scope", "current"));

        assertThat(column(rows, "startText")).containsExactly("2026-01", null);
        assertThat(column(rows, "startDate")).containsOnlyNulls();
        assertThat(column(rows, "name")).containsExactly("FAKE-one", null);
    }

    @Test
    void shouldReadTheListOfTheScope_only() throws Exception {
        when(prescriptions.getLongTermDrugs(any(), anyInt())).thenReturn(List.of(drug(4, 1, "FAKE-long", "")));
        when(prescriptions.getUniqueDrugsByPatient(any(), anyInt())).thenReturn(List.of(drug(5, 1, "FAKE-ever", "")));

        assertThat(column(read(Map.of("scope", "longTerm")), "name")).containsExactly("FAKE-long");
        assertThat(column(read(Map.of("scope", "all")), "name")).containsExactly("FAKE-ever");
        verify(prescriptions, never()).getActiveMedications(any(), anyInt());
        assertThat(list.execute(fixture.reading(), Map.of("scope", "everything")).state()).isEqualTo(OperationResult.State.FAILED);
    }

    @Test
    void shouldGiveNoMedication_whenReadIsRefusedOrWrong() throws Exception {
        when(prescriptions.getActiveMedications(any(), anyInt())).thenReturn(null);
        assertThat(list.execute(fixture.reading(), Map.of("scope", "current")).state()).isEqualTo(OperationResult.State.DENIED);

        var foreign = drug(1, 1, "FAKE-one", "");
        foreign.setDemographicId(1);
        chart(foreign);
        assertThat(list.execute(fixture.reading(), Map.of("scope", "current")).state()).isEqualTo(OperationResult.State.FAILED);

        fixture.deny("_rx", "r");
        assertThat(list.execute(fixture.reading(), Map.of("scope", "current"))).isEqualTo(new OperationResult(OperationResult.State.DENIED, List.of(), null));
        fixture.deny("_allergy", "r");
        assertThat(allergyList.execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);
        verifyNoInteractions(allergies);
    }

    private static Allergy allergy(int id, String description, String reaction, String severity) {
        var allergy = new Allergy();
        allergy.setId(id);
        allergy.setDescription(description);
        allergy.setReaction(reaction);
        allergy.setSeverityOfReaction(severity);
        allergy.setTypeCode(13);
        allergy.setStartDate(Row.stored(LocalDate.of(2010, 1, 1)));
        allergy.setEntryDate(Row.stored(LocalDate.of(2026, 1, 2)));
        return allergy;
    }

    @Test
    void shouldDescribeAllergies_byName() throws Exception {
        when(allergies.getActiveAllergies(any(), anyInt())).thenReturn(List.of(allergy(2, "FAKE PENICILLIN", "rash\nand fever", "3"), allergy(1, "fake latex", null, null)));
        when(details.partialDates(PartialDate.ALLERGIES, PartialDate.ALLERGIES_STARTDATE, List.of(2, 1))).thenReturn(Map.of(2, PartialDate.YEARONLY));

        var rows = allergyList.execute(fixture.reading(), Map.of("capitals", true)).rows();

        assertThat(column(rows, "summary")).containsExactly("Fake Latex", "Fake Penicillin Reaction: rash and fever");
        assertThat(column(rows, "severity")).containsExactly(null, "Severe");
        assertThat(column(rows, "type")).containsExactly("Brand Name", "Brand Name");
        assertThat(column(rows, "startText")).containsExactly("2010-01-01", "2010");
        assertThat(column(rows, "startDate")).containsExactly(LocalDate.of(2010, 1, 1), null);
        assertThat(column(rows, "listVersion")).doesNotContainNull();
    }

    @Test
    void shouldGiveStoredCodes_ofAllergiesThatHaveNoName() throws Exception {
        var odd = allergy(1, "FAKE dust", null, "9");
        odd.setTypeCode(99);
        when(allergies.getActiveAllergies(any(), anyInt())).thenReturn(List.of(odd));
        assertThat(allergyList.execute(fixture.reading(), Map.of()).rows().getFirst()).doesNotContainKey("type")
                .containsAllEntriesOf(Map.of("typeCode", "99", "severity", "Unknown", "severityCode", "9"));
    }

    /** What a review form keeps: the rows of the chart and one that the patient reported. */
    private Map<String, Object> reviewed(List<Map<String, Object>> rows) {
        var input = new HashMap<String, Object>();
        for (var column : Map.of("versions", "version", "products", "product", "directions", "directions", "reasons", "reason").entrySet()) {
            var values = new ArrayList<String>();
            rows.forEach(row -> values.add((String) row.get(column.getValue())));
            values.add(column.getKey().equals("versions") ? null : "FAKE vitamin");
            input.put(column.getKey(), values);
        }
        if (!rows.isEmpty()) input.put("listVersion", rows.getFirst().get("listVersion"));
        return input;
    }

    private Drug structured(int id, String freq) {
        var drug = drug(id, id, "FAKE-drug" + id, "");
        drug.setGenericName("FAKE-generic" + id);
        drug.setTakeMin(1);
        drug.setTakeMax(1);
        drug.setUnit("tab");
        drug.setDrugForm("tab");
        drug.setFreqCode(freq);
        return drug;
    }

    @Test
    void shouldAcceptReview_whenChartIsUnchanged() throws Exception {
        chart(structured(1, "OD"), structured(2, "BID"));
        when(details.medicationReasons(anyCollection())).thenReturn(Map.of(1, "FAKE high blood pressure"));

        var rows = read(Map.of("scope", "current", "review", true));
        assertThat(column(rows, "directions")).containsExactly("1 tab OD", "1 tab BID");
        assertThat(column(rows, "reason")).containsExactly("FAKE high blood pressure", null);
        assertThat(column(rows, "product")).allSatisfy(product -> assertThat(product).asString().startsWith("FAKE-generic"));

        var result = fixture.write(review, reviewed(rows));
        assertThat(result.rows()).containsExactly(Map.of("id", rows.getFirst().get("listVersion"), "medications", BigDecimal.TWO));
    }

    @ParameterizedTest
    @CsvSource({"dose", "added", "stopped", "reason", "rowMissing", "rowTwice", "text", "staleVersion"})
    void shouldRefuseReview_whenAnythingDiffersFromTheChart(String change) throws Exception {
        chart(structured(1, "OD"), structured(2, "BID"));
        var input = reviewed(read(Map.of("scope", "current", "review", true)));
        @SuppressWarnings("unchecked") var versions = (List<String>) input.get("versions");
        switch (change) {
            case "dose" -> chart(structured(1, "OD"), structured(2, "TID"));
            case "added" -> chart(structured(1, "OD"), structured(2, "BID"), structured(3, "OD"));
            case "stopped" -> chart(structured(1, "OD"));
            case "reason" -> when(details.medicationReasons(anyCollection())).thenReturn(Map.of(2, "FAKE pain"));
            case "rowMissing" -> versions.set(0, null);
            case "rowTwice" -> versions.set(2, versions.get(0));
            case "text" -> input.put("directions", Arrays.asList("1 tab OD", "2 tab BID", null));
            case "staleVersion" -> input.put("listVersion", "0".repeat(64));
            default -> throw new IllegalStateException(change);
        }

        assertRefused(() -> fixture.write(review, input), "reviewMedications");
    }

    /** The page read the chart again: what is unchanged kept its older rows, so no row has the version of the new list. */
    @ParameterizedTest
    @CsvSource({"true, false", "true, true", "false, false"})
    void shouldProveReviewByItsRows_withoutVersionOfTheList(boolean isComplete, boolean isListStale) throws Exception {
        chart(structured(1, "OD"), structured(2, "BID"));
        var input = reviewed(read(Map.of("scope", "current", "review", true)));
        input.remove("listVersion");
        if (!isComplete) chart(structured(1, "OD"), structured(2, "BID"), structured(3, "OD"));
        if (isListStale) input.put("listVersion", "0".repeat(64));

        if (isComplete && !isListStale) {
            assertThat(fixture.write(review, input).rows().getFirst()).containsEntry("medications", BigDecimal.TWO);
        } else {
            assertRefused(() -> fixture.write(review, input), "reviewMedications");
        }
    }

    @Test
    void shouldReviewEmptyList_withoutVersion() throws Exception {
        chart();
        assertThat(fixture.write(review, Map.of()).rows()).containsExactly(Map.of("id", "none", "medications", BigDecimal.ZERO));

        chart(structured(1, "OD"));
        for (var nothing : List.of(Map.<String, Object>of(), Map.<String, Object>of("versions", List.of(), "products", List.of()))) {
            assertRefused(() -> fixture.write(review, nothing), "reviewMedications");
        }
    }

    @Test
    void shouldIncludeAllergies_whenTheyArePartOfTheReview() throws Exception {
        chart();
        when(allergies.getActiveAllergies(any(), anyInt())).thenReturn(List.of(allergy(1, "FAKE PENICILLIN", null, null)));
        var version = allergyList.execute(fixture.reading(), Map.of()).rows().getFirst().get("listVersion");

        assertThat(fixture.write(review, Map.of("withAllergies", true, "allergyVersion", version)).state()).isEqualTo(OperationResult.State.OK);
        assertRefused(() -> fixture.write(review, Map.of("withAllergies", true)), "reviewAllergies");
        when(allergies.getActiveAllergies(any(), anyInt())).thenReturn(List.of(allergy(1, "FAKE PENICILLIN", "hives", null)));
        assertRefused(() -> fixture.write(review, Map.of("withAllergies", true, "allergyVersion", version)), "reviewAllergies");
        assertThat(fixture.write(review, Map.of()).state()).isEqualTo(OperationResult.State.OK);
    }

    @Test
    void shouldTellListsApart_byLengthOfValues() {
        assertThat(Digest.of("a", "bc")).isNotEqualTo(Digest.of("ab", "c"));
        assertThat(Digest.of("a", null)).isNotEqualTo(Digest.of("a", "-")).isNotEqualTo(Digest.of("a"));
        assertThat(Digest.of("abc")).hasSize(64).isEqualTo(Digest.of("abc"));
    }

    @Test
    void shouldOmitDose_whenBoundsAreNegativeSentinelNonFiniteOrOneSidedZero() throws Exception {
        var negBoth = drug(1, 1, "FAKE-neg-both", "");
        negBoth.setFreqCode("BID");
        negBoth.setTakeMin(-1f);
        negBoth.setTakeMax(-1f);

        var negMin = drug(2, 2, "FAKE-neg-min", "");
        negMin.setFreqCode("OD");
        negMin.setTakeMin(-1f);
        negMin.setTakeMax(2f);

        var oneSidedZeroLow = drug(3, 3, "FAKE-zero-low", "");
        oneSidedZeroLow.setFreqCode("BID");
        oneSidedZeroLow.setTakeMin(0f);
        oneSidedZeroLow.setTakeMax(2f);

        var oneSidedZeroHigh = drug(4, 4, "FAKE-zero-high", "");
        oneSidedZeroHigh.setFreqCode("BID");
        oneSidedZeroHigh.setTakeMin(2f);
        oneSidedZeroHigh.setTakeMax(0f);

        var nanBound = drug(5, 5, "FAKE-nan", "");
        nanBound.setFreqCode("TID");
        nanBound.setTakeMin(Float.NaN);
        nanBound.setTakeMax(1f);

        var infBound = drug(6, 6, "FAKE-inf", "");
        infBound.setFreqCode("QID");
        infBound.setTakeMin(1f);
        infBound.setTakeMax(Float.POSITIVE_INFINITY);

        var zeroBoth = drug(7, 7, "FAKE-zero-both", "");
        zeroBoth.setFreqCode("BID");
        zeroBoth.setTakeMin(0f);
        zeroBoth.setTakeMax(0f);

        chart(negBoth, negMin, oneSidedZeroLow, oneSidedZeroHigh, nanBound, infBound, zeroBoth);

        var rows = read(Map.of("scope", "current"));

        assertThat(column(rows, "dose")).containsExactly(null, null, null, null, null, null, "0");
        assertThat(column(rows, "schedule")).containsExactly("BID", "OD", "BID", "BID", "TID", "QID", "0 BID");
    }

    @Test
    void shouldIgnoreBlankCdsDoseText_whenComputingDoseAndSchedule() throws Exception {
        var blankWithRange = drug(1, 1, "FAKE-blank-range", "");
        blankWithRange.setFreqCode("BID");
        blankWithRange.setTakeMin(1f);
        blankWithRange.setTakeMax(2f);
        blankWithRange.setCdsDoseText("   ");

        var blankWithZero = drug(2, 2, "FAKE-blank-zero", "");
        blankWithZero.setFreqCode("BID");
        blankWithZero.setTakeMin(0f);
        blankWithZero.setTakeMax(0f);
        blankWithZero.setCdsDoseText("  ");

        var textWithZero = drug(3, 3, "FAKE-text-zero", "");
        textWithZero.setFreqCode("BID");
        textWithZero.setTakeMin(0f);
        textWithZero.setTakeMax(0f);
        textWithZero.setCdsDoseText("10 mg");

        chart(blankWithRange, blankWithZero, textWithZero);

        var rows = read(Map.of("scope", "current"));

        assertThat(column(rows, "dose")).containsExactly("1-2", "0", "10 mg");
        assertThat(column(rows, "schedule")).containsExactly("1-2 BID", "0 BID", "BID");
    }

    @Test
    void shouldRequireDemographicRead_forMedicationListAndReview() throws Exception {
        chart();
        fixture.deny("_demographic", "r");

        assertThat(list.execute(fixture.reading(), Map.of("scope", "current")).state()).isEqualTo(OperationResult.State.DENIED);
        assertThatThrownBy(() -> fixture.write(review, Map.of()))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(prescriptions);
    }

    @Test
    void shouldRequireAllergyRead_whenReviewIncludesAllergies() throws Exception {
        chart();
        when(allergies.getActiveAllergies(any(), anyInt())).thenReturn(List.of());
        fixture.deny("_allergy", "r");

        assertThat(review.privileges("_form", Map.of())).doesNotContain(new FormOperation.Privilege("_allergy", "r"));
        assertThat(review.privileges("_form", Map.of("withAllergies", true))).contains(new FormOperation.Privilege("_allergy", "r"));
        assertThat(fixture.write(review, Map.of()).state()).isEqualTo(OperationResult.State.OK);
        assertThatThrownBy(() -> fixture.write(review, Map.of("withAllergies", true)))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_allergy)");
        verifyNoInteractions(allergies);
    }
}
