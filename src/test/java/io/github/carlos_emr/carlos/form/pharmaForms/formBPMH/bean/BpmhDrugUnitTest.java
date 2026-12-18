/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Unit tests for {@link BpmhDrug}.
 *
 * <p>Tests the computed property composition logic for the BPMH
 * (Best Possible Medication History) drug bean, including "what",
 * "how", and "why" field generation from underlying drug properties.</p>
 *
 * @since 2026-03-07
 */
@Tag("unit")
@DisplayName("BpmhDrug")
class BpmhDrugUnitTest {

    private BpmhDrug drug;

    @BeforeEach
    void setUp() {
        drug = new BpmhDrug();
    }

    @Test
    void shouldPreserveTheReviewFlag_whenReopeningLocalJsonHistory() {
        drug.setDispenseUnitUnconfirmed(true);
        String saved = JsonUtil.pojoCollectionToJson(List.of(drug));
        BpmhDrug reopened = (BpmhDrug) JsonUtil.jsonToPojoList(saved, BpmhDrug.class).getFirst();
        assertThat(reopened.isDispenseUnitUnconfirmed()).isTrue();
        assertThat(reopened.getHowForPrint()).contains("Verify the dispensing unit");
    }

    @Nested
    @DisplayName("getWhy")
    class GetWhy {

        @Test
        @DisplayName("should return set value")
        void shouldReturnSetValue() {
            drug.setWhy("Infection");
            assertThat(drug.getWhy()).isEqualTo("Infection");
        }

        @Test
        @DisplayName("should return empty string when null")
        void shouldReturnEmpty_whenNull() {
            assertThat(drug.getWhy()).isEmpty();
        }
    }

    @Nested
    @DisplayName("getWhat - drug description composition")
    class GetWhat {

        @Test
        @DisplayName("should compose description from dosage, unit, generic name, and form")
        void shouldCompose_fromDosageUnitNameForm() {
            drug.setDosage("500");
            drug.setUnit("mg");
            drug.setGenericName("Amoxicillin");
            drug.setDrugForm("CAP");

            String what = drug.getWhat();
            assertThat(what).contains("500");
            assertThat(what).contains("mg");
            assertThat(what).contains("Amoxicillin");
            assertThat(what).contains("CAP");
        }

        @Test
        @DisplayName("should handle duplicate dosage in generic name")
        void shouldHandleDuplicateDosage_inGenericName() {
            drug.setDosage("500");
            drug.setUnit("mg");
            drug.setGenericName("Amoxicillin 500mg");
            drug.setDrugForm("CAP");

            String what = drug.getWhat();
            assertThat(what).contains("Amoxicillin");
        }

        @Test
        @DisplayName("should handle dosage with unit already included")
        void shouldHandleDosage_withUnitIncluded() {
            drug.setDosage("500mg");
            drug.setUnit("mg");
            drug.setGenericName("Amoxicillin");
            drug.setDrugForm("TAB");

            String what = drug.getWhat();
            assertThat(what).isNotEmpty();
        }

        @Test
        @DisplayName("should use custom name when generic name is empty")
        void shouldUseCustomName_whenGenericNameEmpty() {
            drug.setGenericName("");
            drug.setCustomName("My Custom Drug");
            drug.setDosage("100");
            drug.setUnit("mg");

            String what = drug.getWhat();
            assertThat(what).contains("My Custom Drug");
        }

        @Test
        @DisplayName("should combine dosage with name without dose")
        void shouldCombineDosage_withNameWithoutDose() {
            drug.setDosage("250");
            drug.setUnit("mg");
            drug.setGenericName("Cephalexin");
            drug.setDrugForm("CAP");

            String what = drug.getWhat();
            assertThat(what).contains("250");
            assertThat(what).contains("Cephalexin");
        }
    }

    @Nested
    @DisplayName("getHow - instruction composition")
    class GetHow {

        @Test
        @DisplayName("should extract instruction from multi-line special field")
        void shouldExtractInstruction_fromMultiLineSpecial() {
            drug.setSpecial("Take 1 tablet by mouth twice daily\nwith food");

            String how = drug.getHow();
            assertThat(how).isEqualTo("Take 1 tablet by mouth twice daily\nwith food");
        }

        @Test
        @DisplayName("should compose instruction from method, take, and frequency")
        void shouldComposeInstruction_fromMethodTakeFreq() {
            drug.setMethod("Take");
            drug.setCustomName("Synthetic");
            drug.setUnit("mL");
            drug.setTakeMin("1");
            drug.setTakeMax("2");
            drug.setFreqCode("BID");
            drug.setRoute("PO");
            drug.setDuration("28");
            drug.setDurUnit("D");

            String how = drug.getHow();
            assertThat(how).isEqualTo("Take 1 to 2 mL BID PO");
        }
    }

    @Test
    void shouldRequireARecordedUnit_whenOnlyAProductStrengthIsAvailable() {
        drug.setCustomName("Recorded product");
        drug.setDosage("10 mg");
        drug.setTakeMin("1");
        drug.setUnit("mg");
        drug.setDrugForm("tablet");
        assertThat(drug.getHow()).isEmpty();

        drug.setHow(null);
        drug.setUnit("tablet");
        drug.setTakeMax("0");
        assertThat(drug.getHow()).isEmpty();
        drug.setHow("Historical recorded instruction");
        assertThat(drug.getHow()).isEqualTo("Historical recorded instruction");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("authoredPrescriptionEnvelopes")
    void shouldKeepAuthoredDirections_whenTextResemblesAPrescriptionEnvelope(String special, String expected) {
        drug.setGenericName("Synthetic");
        drug.setSpecial(special);
        assertThat(drug.getHow()).isEqualTo(expected);
    }

    private static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> authoredPrescriptionEnvelopes() {
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("Synthetic substitute on Monday\nQty: verify with patient", "Synthetic substitute on Monday\nQty: verify with patient"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty: confirm remaining tablets before resuming Repeats: reassess at next visit", "Qty: confirm remaining tablets before resuming Repeats: reassess at next visit"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 tablets then taper to 15 Repeats:0", "Qty:30 tablets then taper to 15 Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 Repeats:2.5", "Qty:30 Repeats:2.5"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 Repeats:", "Qty:30 Repeats:"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 Repeats:1a", "Qty:30 Repeats:1a"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30mg Repeats:1", "Qty:30mg Repeats:1"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 (120 mL) Repeats:0", "Qty:30 (120 mL) Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 mL) Repeats:0", "Qty:30 mL) Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 bottle (120 mL Repeats:0", "Qty:30 bottle (120 mL Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 mL, call clinic Repeats:0", "Qty:30 mL, call clinic Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:abc Repeats:1", "Qty:abc Repeats:1"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:30 tablets (then stop) Repeats:0", "Qty:30 tablets (then stop) Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nTake 1.5 mL\nQty:1.5 bottle (2.5 mL) Repeats:0", "Take 1.5 mL"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:1. bottle Repeats:0", "Qty:1. bottle Repeats:0"),
                org.junit.jupiter.params.provider.Arguments.of("Synthetic\nQty:1.a bottle Repeats:0", "Qty:1.a bottle Repeats:0"));
    }

    @Test
    void shouldAppendPrnToStructuredFallbackDirections_withoutChangingAuthoredDirectionsOrScheduledDoses() {
        drug.setMethod("Take");
        drug.setTakeMin("1");
        drug.setTakeMax("1");
        drug.setFreqCode("BID");
        drug.setRoute("PO");

        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB BID PO as needed (PRN)");

        drug.usePrescriptionDirections(null, null, "TAB", false);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB BID PO");

        drug.setFreqCode("");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB PO as needed (PRN)");

        drug.setFreqCode("PRN");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB PRN PO");

        drug.setFreqCode("Q4H, PRN!");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB Q4H, PRN! PO");

        drug.setFreqCode("BID!");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 TAB BID! PO as needed (PRN)");

        drug.setSpecial("Take 1 tablet for breakthrough pain");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet for breakthrough pain");
    }

    @Test
    void shouldRetainWrittenStrengthAndRenderRecordedDirectionsForAHeadingWithoutChartStrength() {
        drug.setCustomName("Synthetic ibuprofen");
        drug.setDosage(null);
        drug.setUnit("TAB");
        drug.setMethod("Take");
        drug.setTakeMin("1");
        drug.setTakeMax("2");
        drug.setFreqCode("Q6H");
        drug.setRoute("PO");
        drug.setSpecial("Synthetic ibuprofen 200 mg");
        drug.useChartProduct(null, null);

        drug.usePrescriptionDirections(null, null, "TAB", true);

        assertThat(drug.getWhat()).contains("Synthetic ibuprofen", "200 mg");
        assertThat(drug.getHow()).isEqualTo("Take 1 to 2 TAB Q6H PO as needed (PRN)");

        drug.setSpecial("Synthetic ibuprofen 200 mg with food");
        drug.usePrescriptionDirections(null, null, "TAB", true);
        assertThat(drug.getHow()).isEqualTo("Synthetic ibuprofen 200 mg with food");
    }

    @Test
    void shouldPreserveDispensingDirections_whenTrailerContainsUnrecognizedWords() {
        for (String text : java.util.List.of("dispense weekly", "hold", "then stop", "tablets daily", "tablets (1 daily)")) {
            String directions = "Take one tablet daily\nQty:7 " + text + " Repeats:0";
            drug.setHow(null);
            drug.setSpecial(directions);
            drug.setQuantity("7");
            drug.usePrescriptionDirections(null, null, null, false, text);
            assertThat(drug.getHow()).isEqualTo(directions);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "1 1/2 bottles | 1.50 | bottles | true",
            "1.50 bottles | 1 1/2 | bottles | true",
            "1 bottle | 1/2 | bottle | false",
            "1.5 boxes | 1.50 | bottles | false",
            "2 bottles | 3 bottles | | false",
            "30 tablets | 30 | tablets | true",
            "1/0 bottle | | | false",
            "1/0 bottle | 1/0 bottle | | false",
            "1,250 tablets | 2500/2 | tablets | true",
            "1.0E2 tablets | | | true",
            "1e999999999999999999999 tablets | | | false",
            "1 3/2 bottles | 2.5 | bottles | false"
    })
    void shouldKeepDispensingConflictsVisibleInMedicationHistory(String written, String quantity,
            String unit, boolean generated) {
        String directions = "Take as directed";
        String special = directions + "\nQty:" + written + " Repeats:0";
        drug.setQuantity(quantity);
        drug.setSpecial(special);
        drug.usePrescriptionDirections(null, null, null, false, unit);
        assertThat(drug.getHow()).isEqualTo(generated ? directions : special);
    }

    @Test
    void shouldShowTheWrittenAndChartAmountsWhenTheHistoricalRepeatFieldIsEmpty() {
        String directions = "Take with food\nQty:7 mL Repeats:";
        drug.setSpecial(directions);
        drug.setQuantity("14");
        drug.setRepeat("2");
        drug.usePrescriptionDirections(null, null, null, false, "mL");

        assertThat(drug.getSpecial()).isEqualTo(directions);
        assertThat(drug.getHow()).isEqualTo(directions);
        assertThat(drug.getConflictingWrittenQuantity()).isEqualTo("7 mL");
        assertThat(drug.getConflictingChartQuantity()).isEqualTo("14 mL");
        assertThat(drug.getConflictingWrittenRepeats()).isNull();
        assertThat(drug.getHowForPrint()).contains("Verify dispensing quantity. Written: 7 mL. Chart: 14 mL.");
    }

    @Test
    void shouldStripOnlyRecognizedMitteAndDispenseUnits_whenRecordedUnitIsMissing() {
        for (String unit : java.util.List.of("day", "weeks", "months", "sachets", "spray", "suppositories")) {
            drug.setSpecial("Take as directed\nMitte:30 " + unit + " Repeats:0");
            drug.usePrescriptionDirections(null, null, null, false, null);
            assertThat(drug.getHow()).isEqualTo("Take as directed");
        }
    }

    @Test
    void shouldDisplayProductIdentityAndOrderedStrengths_whenOnlyBrandAndComponentsAreAvailable() {
        drug.setUnit("mL");
        drug.useChartProduct("Amlodipine", "[{\"name\":\"First\",\"strength\":\"2.50\",\"unit\":\"mg\"},"
                + "{\"name\":\"Second\",\"strength\":\"5\",\"unit\":\"mg\"}]");
        assertThat(drug.getWhat()).isEqualTo("Amlodipine mL (First 2.50 mg + Second 5 mg)");
        drug.useChartProduct("Amlodipine", "{");
        assertThat(drug.getWhat()).contains("Amlodipine mL", "unavailable");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "Amoxicillin 500mg, 500, mg, Amoxicillin 500mg CAP",
            "2 mg example, 2, mg, 2 mg example CAP",
            "Morphine 10 mg/5 mL solution, 10, mg, Morphine 10 mg/5 mL solution CAP",
            "Example 1/\u00a02mg, 2, mg, Example 1/\u00a02mg 2 mg CAP",
            "Example 1⁄\u202f2mg, 2, mg, Example 1⁄\u202f2mg 2 mg CAP",
            "Example 5 mIU, 5, MIU, Example 5 mIU 5 MIU CAP",
            "Example 1/2mg, 2.0, mg, Example 1/2mg 2.0 mg CAP",
            "Example 1/2mg, 1, '', Example 1/2mg 1 CAP",
            "Example 1/2mg and 2mg, 2, mg, Example 1/2mg and 2mg CAP",
            "Example 5 MIU, 5, mIU, Example 5 MIU 5 mIU CAP",
            "Example 5 mIU, 5, miu, Example 5 mIU CAP",
            "Example 5 mIU and 5 MIU, 5, MIU, Example 5 mIU and 5 MIU CAP",
            "Amlodipine 2.5 mg, 2, mg, Amlodipine 2.5 mg 2 mg CAP",
            "Omega 3, 3, g, Omega 3 3 g CAP", "Tylenol #3, 3, mg, Tylenol #3 3 mg CAP",
            "Penicillin G, 1 1/2, g, Penicillin G 1 1/2 g CAP", "Penicillin G, 1-2, g, Penicillin G 1-2 g CAP",
            "Omega 3, '3 ', g, Omega 3 3 g CAP", "Tylenol #3, 3, '', Tylenol #3 3 CAP",
            "Penicillin G, 1/2, g, Penicillin G 1/2 g CAP", "5-ASA, 5, g, 5-ASA 5 g CAP", "Omega-3, 3, g, Omega-3 3 g CAP",
            "Product 500mgfoo, 500, mg, Product 500mgfoo 500 mg CAP",
            "Product 500mgfoo 500mg, 500, mg, Product 500mgfoo 500mg CAP",
            "Synthetic .5mg, .5, mg, Synthetic .5mg CAP", "Synthetic 1.5mg, .5, mg, Synthetic 1.5mg .5 mg CAP",
            "Product .5, .5, '', Product .5 CAP", "Product 500mg, 500, '', Product 500mg CAP",
            "Product 500mgfoo, 500, '', Product 500mgfoo 500 CAP",
            "Product 500mgfoo, 500 mg, '', Product 500mgfoo 500 mg CAP",
            "Product 500 mgfoo, 500 mg, mg, Product 500 mgfoo 500 mg CAP"})
    void shouldDistinguishWholeStrengthsFromProductNameNumbers(String name, String dose, String unit, String expected) {
        var row = new BpmhDrug();
        row.setDosage(dose);
        row.setUnit(unit);
        row.setDrugForm("CAP");
        row.useChartProduct(name, null);
        assertThat(row.getWhat()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"-1,true", "-2,false", "invalid,false"})
    void shouldDistinguishTheMissingLegacyUpperBoundFromADamagedBound_whenShowingRecordedDoseFacts(
            String upper, boolean minimumOnly) {
        var row = new BpmhDrug();
        row.setTakeMin("1");
        row.setTakeMax(upper);
        row.usePrescriptionDirections(null, null, "tablet", false);
        assertThat(row.getHow()).isEmpty();
        assertThat(row.getRecordedMinimumOnly()).isEqualTo(minimumOnly ? "1 tablet" : null);
        assertThat(row.getRecordedMaximumOnly()).isNull();
    }

    @Test
    void shouldShowIngredientOrStrengthOnlyProductsWithoutDuplicatingTheirDisplayName() {
        String component = "[{\"name\":\"Example\",\"strength\":\"250\",\"unit\":\"mg per 5 mL\"}]";
        BpmhDrug chart = new BpmhDrug();
        chart.useChartProduct(null, component);
        assertThat(chart.getWhat()).isEqualTo("Example 250 mg per 5 mL");
        chart.useChartProduct("Example 250 mg per 5 mL", component);
        assertThat(chart.getWhat()).isEqualTo("Example 250 mg per 5 mL");
        chart.setDosage("100 mcg/2 metered doses");
        chart.useChartProduct(null, "[]");
        assertThat(chart.getWhat()).isEqualTo("100 mcg/2 metered doses");
    }

    @Test
    void shouldExcludeMitteAndPharmacyText_whenReadingAdministrationDirections() {
        drug.setGenericName("Synthetic");
        drug.setSpecial("Synthetic\nSupply blister pack\nMitte:7 days Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEmpty();

        drug.setSpecial("Synthetic\nTake one daily\nThen one every other day\nMitte:2 weeks Repeats:1");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Take one daily\nThen one every other day");

        drug.setSpecial("Mitte: confirm with the pharmacy");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Mitte: confirm with the pharmacy");

        drug.setSpecial("Mitte: confirm with the pharmacy Repeats: confirm with prescriber");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Mitte: confirm with the pharmacy Repeats: confirm with prescriber");

        drug.setSpecial("Mitte: confirm with the pharmacy Repeats:0");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Mitte: confirm with the pharmacy Repeats:0");

        drug.setSpecial("Mitte:7 days Repeats: confirm with prescriber");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Mitte:7 days Repeats: confirm with prescriber");

        drug.setSpecial("Mitte:7 days only if confirmed Repeats:0");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Mitte:7 days only if confirmed Repeats:0");

        drug.setSpecial("Use only as directed Repeats:0");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Use only as directed Repeats:0");
    }

    @Test
    void shouldMarkMissingChartDirections_whenPrintingAPersistedRowOrNamedChartEntry() {
        drug.setHow("");
        assertThat(drug.getHowForPrint()).isEmpty();
        drug.setWhat("Chart medication");
        assertThat(drug.getHowForPrint()).isEqualTo("Unavailable");
        drug.setWhat(null);
        drug.setId("27");
        assertThat(drug.getHowForPrint()).isEqualTo("Unavailable");
        drug.setReportedMedication("Patient-reported medication");
        assertThat(drug.getHowForPrint()).isEmpty();
    }

    @Test
    void shouldPrintAQuantityConflictOnlyWhenBothValuesAreAvailable_afterAHistoryReview() {
        drug.setHow("As directed");
        drug.setConflictingWrittenQuantity("10 mL");
        assertThat(drug.getHowForPrint()).isEqualTo("As directed");
        drug.setConflictingChartQuantity("20 mL");
        assertThat(drug.getHowForPrint()).isEqualTo("As directed\nVerify dispensing quantity. Written: 10 mL. Chart: 20 mL.");
        drug.setConflictingWrittenQuantity(null);
        assertThat(drug.getHowForPrint()).isEqualTo("As directed");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"1,NaN", "Infinity,2", "-2,1", "1,-2"})
    void shouldLeaveMalformedBoundsUnconfirmed_withoutTurningThemIntoAPrintedDose(String minimum, String maximum) {
        drug.setId("27");
        drug.setTakeMin(minimum);
        drug.setTakeMax(maximum);
        drug.usePrescriptionDirections(null, null, "mg");
        assertThat(drug.getRecordedMinimumOnly()).isNull();
        assertThat(drug.getRecordedMaximumOnly()).isNull();
        assertThat(drug.getHowForPrint()).isEqualTo("Unavailable");
    }

    @Test
    void shouldLeaveDirectionsMissing_whenOnlyDispensingInstructionsWereRecorded() {
        drug.setSpecial("Qty:30 Repeats:1");
        assertThat(drug.getHow()).isEmpty();

        drug.setHow(null);
        drug.setSpecial("Qty:1 pre-filled/mL (120 mL) Repeats:0");
        drug.usePrescriptionDirections(null, null, null, false, "pre-filled/mL (120 mL)");
        assertThat(drug.getHow()).isEmpty();

        drug.setGenericName("Synthetic");
        drug.setDosage("10 units");
        drug.setSpecial("Synthetic 10 units\r\nSupply blister pack\r\n  ");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEmpty();
        drug.setDosage("10");
        drug.setUnit("units");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEmpty();
        drug.setSpecial("Synthetic 10 units\nTake with food  \nSupply blister pack\n");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEqualTo("Take with food  ");
        drug.setSpecial("Synthetic 10 units\nTake with food  \n");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEqualTo("Take with food  \n");
        assertThat(drug).hasToString("BpmhDrug[protected]");
    }

    @Test
    void shouldPreserveUnrecognizedText_whenFooterLineContainsPatientDirections() {
        drug.setSpecial("Take one tablet daily\nQty:7 tablets. Take with food.\nRepeats:0");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Take one tablet daily\nQty:7 tablets. Take with food.\nRepeats:0");

        drug.setSpecial("Take one tablet daily\nQty:7 tablets. Take with food. Repeats:0");
        drug.usePrescriptionDirections(null, null, null);
        assertThat(drug.getHow()).isEqualTo("Take one tablet daily\nQty:7 tablets. Take with food. Repeats:0");

        for (String malformedFooter : java.util.List.of(
                "Take daily\nQty:30. tabs Repeats:0",
                "Take daily\nQty:1 bottle. Take with food. Repeats:0",
                "Take daily\nQty:1 bottle (120 mL Repeats:0",
                "Take daily\nQty:1 bottle (large) Repeats:0",
                "Take daily\nQty:1 bottle (120) Repeats:0",
                "Take daily\nQty:1 bottle (120 mL.) Repeats:0")) {
            drug.setSpecial(malformedFooter);
            drug.usePrescriptionDirections(null, null, null);
            assertThat(drug.getHow()).isEqualTo(malformedFooter);
        }
    }

    @Test
    void shouldExcludeLimitedUseAndPharmacyDetails_whenShowingNewAndRenewedDirections() {
        String directions = "Discuss LU Code: 321";
        String pharmacy = "Préparer une plaquette";
        for (String text : java.util.List.of(
                directions + "\n" + pharmacy + "\nQté/Mitte:7 comprimés\nRépétitions:0 No Subs\nLU Code: 123",
                directions + "\nLU Code: 123\n" + pharmacy + "\nQty:7 comprimés Repeats:0")) {
            drug.setSpecial(text);
            drug.usePrescriptionDirections(null, pharmacy, null, "7", "comprimés");
            assertThat(drug.getHow()).isEqualTo(directions);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Qty:7 tablets Repeats:0", "Qty:7 tablets\r\nRepeats:0", "Qty:7 tablets"})
    void shouldKeepThePatientDirections_whenLimitedUseCodesPrecedeThePharmacyNote(String footer) {
        String pharmacy = "Keep refrigerated\nSupply a cold pack";
        String directions = "Take one daily\nDiscuss LU Code: 321";
        drug.setQuantity("7");
        drug.setRepeat(footer.contains("Repeats:") ? "0" : null);
        drug.setSpecial(directions + "\n" + footer + "\nLU Code: 123\nLU Code: 456\n" + pharmacy);
        drug.usePrescriptionDirections(null, pharmacy, null, false, "tablets");
        assertThat(drug.getHow()).isEqualTo(directions);

        // The same words were also written for the patient before the dispensing fields.
        drug.setSpecial(directions + "\n" + pharmacy + "\n" + footer + "\nLU Code: 123\n"
                + pharmacy + "\nReview on Friday");
        drug.usePrescriptionDirections(null, pharmacy, null, false, "tablets");
        assertThat(drug.getHow()).isEqualTo(directions + "\n" + pharmacy + "\nReview on Friday");

        drug.setSpecial(directions + "\n" + pharmacy + "\nLU Code: 123\n" + footer + "\nReview on Friday");
        drug.usePrescriptionDirections(null, pharmacy, null, false, "tablets");
        assertThat(drug.getHow()).isEqualTo(directions + "\nReview on Friday");
    }

    @Test
    void shouldPreserveUnconfirmedLimitedUseTextAndNonadjacentNotes() {
        String after = "LU Code: 123 expired\nKeep refrigerated";
        drug.setSpecial("Take daily\nQty:7 tablets Repeats:0\n" + after);
        drug.usePrescriptionDirections(null, "Keep refrigerated", null, "7", "tablets");
        assertThat(drug.getHow()).isEqualTo(drug.getSpecial());
        drug.setSpecial("Take daily\nQty:7 tablets Repeats:0\nKeep refrigerated until opened\nKeep refrigerated");
        drug.usePrescriptionDirections(null, "Keep refrigerated", null, "7", "tablets");
        assertThat(drug.getHow()).isEqualTo("Take daily\nKeep refrigerated until opened\nKeep refrigerated");
    }

    @Test
    void shouldPreserveClinicalWordsAndParentheticalDosing_whenFooterUnitIsNotRecognized() {
        for (String clinicalFooter : java.util.List.of(
                "Take 1 tablet daily\nQty: 7 hold Repeats: 0",
                "Take 1 tablet daily\nQty: 7 hold (120 mL) Repeats: 0",
                "Take 1 tablet daily\nQty: 7 tablets (1 daily) Repeats: 0",
                "Take 1 tablet daily\nQty: 1 bottle (1 daily) Repeats: 0",
                "Take 1 tablet daily\nQty: 7 tablets (2 tabs) Repeats: 0")) {
            drug.setSpecial(clinicalFooter);
            drug.usePrescriptionDirections(null, null, "tablet", "7", "tablets");
            assertThat(drug.getHow()).isEqualTo(clinicalFooter);
        }

        drug.setSpecial("Take 1 tablet daily\nQty: 7 tablets Repeats: 0");
        drug.usePrescriptionDirections(null, null, "tablet", "7", "tablets");
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet daily");

        drug.setSpecial("Take 1 tablet daily\nQty: 7 tablets Repeats: 0");
        drug.usePrescriptionDirections(null, null, "tablet", null, null);
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet daily");

        drug.setSpecial("Take 1 tablet daily\nQty: 1 bottle (120 mL) Repeats: 0");
        drug.usePrescriptionDirections(null, null, "tablet", "7", "tablets");
        assertThat(drug.getHow()).isEqualTo(drug.getSpecial());
        assertThat(drug.getConflictingWrittenQuantity()).isEqualTo("1 bottle (120 mL)");
        assertThat(drug.getConflictingChartQuantity()).isEqualTo("7 tablets");

        drug.setSpecial("Take 1 tablet daily\nQty: 1 box (30 tablets) Repeats: 0");
        drug.usePrescriptionDirections(null, null, "tablet", null, null);
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet daily");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Qty:7 tablets Repeats:0", "Qty:7 tablets\nRepeats:0"})
    void shouldRetainThePatientCopy_whenThePharmacyNoteRepeatsTheLastDirection(String footer) {
        var drug = new BpmhDrug();
        drug.setGenericName("Test medication");
        drug.setQuantity("7");
        drug.setRepeat("0");
        drug.setSpecial("Test medication\r\nTake one daily\r\nDo not crush\r\nDo not crush\r\n" + footer);
        drug.usePrescriptionDirections("Test medication", "Do not crush", null, false, "tablets");
        assertThat(drug.getHow()).isEqualTo("Take one daily\nDo not crush");
    }

    @Test
    void shouldPrintStructuredDirections_whenOnlyTheSeparatelyRecordedDispensingInstructionIsDuplicated() {
        drug.setTakeMin("1");
        drug.setTakeMax("1");
        drug.setFreqCode("daily");
        drug.setMethod("Take");
        String pharmacy = "Dispense in blister packs";
        drug.setSpecial(pharmacy);
        drug.setSpecial_instruction(pharmacy);
        drug.usePrescriptionDirections(null, drug.getSpecial_instruction(), "tablet");
        assertThat(drug.getHowForPrint()).isEqualTo("Take 1 tablet daily");
        assertThat(drug.getSpecial_instruction()).isEqualTo(pharmacy);

        String shared = "Take with food";
        drug.setSpecial(shared);
        drug.setSpecial_instruction(shared);
        drug.usePrescriptionDirections(null, drug.getSpecial_instruction(), "tablet");
        assertThat(drug.getHowForPrint()).isEqualTo(shared);

        drug.setSpecial(pharmacy);
        drug.setSpecial_instruction(null);
        drug.usePrescriptionDirections(null, drug.getSpecial_instruction(), "tablet");
        assertThat(drug.getHowForPrint()).isEqualTo(pharmacy);
    }

    @Test
    void shouldPrintAConflictingStrengthHeading_andStripOnlyAMatchingStrength() {
        drug.setDosage("5.0");
        drug.setUnit("mg");
        for (String strength : java.util.List.of("50 mg", "5 mL")) {
            String directions = "Synthetic " + strength + "\nTake once daily";
            drug.setSpecial(directions);
            drug.usePrescriptionDirections("Synthetic", null, null);
            assertThat(drug.getHowForPrint()).isEqualTo(directions);
        }

        drug.setSpecial("Synthetic 5mg\nTake once daily");
        drug.usePrescriptionDirections("Synthetic", null, null);
        assertThat(drug.getHowForPrint()).isEqualTo("Take once daily");
    }

    @Test
    void shouldStripContainerUnitsAndPharmacyNotes_whenHeadingsOrFootersArePresent() {
        drug.setSpecial("AMOXICILLIN\nTake 5 mL TID\nDispense oral syringe\nQty:1 bottle (120 mL) Repeats:0");
        drug.usePrescriptionDirections("AMOXICILLIN", "Dispense oral syringe", null);
        assertThat(drug.getHow()).isEqualTo("Take 5 mL TID");

        drug.setSpecial("AMOXICILLIN\nTake 5 mL TID\nDispense oral syringe\nMitte:1 bottle (120 mL) Repeats:0");
        drug.usePrescriptionDirections("AMOXICILLIN", "Dispense oral syringe", null);
        assertThat(drug.getHow()).isEqualTo("Take 5 mL TID");

        drug.setDosage("250mg");
        drug.setUnit("mg");
        drug.setSpecial("AMOXICILLIN 250 MG\nTake 1 capsule PO TID\nDispense in blister pack\nQty:21 Repeats:0");
        drug.usePrescriptionDirections("AMOXICILLIN", "Dispense in blister pack", null);
        assertThat(drug.getHow()).isEqualTo("Take 1 capsule PO TID");

        drug.setDosage("1000iu");
        drug.setUnit("IU");
        drug.setSpecial("VITAMIN D 1000 IU\nTake 1 tablet daily\nFax renewal to clinic\nQty:90 Repeats:3");
        drug.usePrescriptionDirections("VITAMIN D", "Fax renewal to clinic", null);
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet daily");

        drug.setDosage("");
        drug.setUnit("");
        drug.setSpecial("Synthetic 5 drops daily");
        drug.usePrescriptionDirections("Synthetic", null, null);
        assertThat(drug.getHow()).isEqualTo("Synthetic 5 drops daily");

        drug.setSpecial("Take 1 tablet daily\nDispense in blister pack\nQty:30 Repeats:0");
        drug.usePrescriptionDirections(null, "Dispense in blister pack", null);
        assertThat(drug.getHow()).isEqualTo("Take 1 tablet daily");

        drug.setSpecial("Take with food");
        drug.usePrescriptionDirections(null, "Take with food", null);
        assertThat(drug.getHow()).isEqualTo("Take with food");

        BpmhDrug direct = new BpmhDrug();
        direct.setGenericName("atorvastatin 20mg tablet");
        direct.setSpecial("LIPITOR\nTake 1 tablet daily\nDo not crush\nQty:30 Repeats:0");
        direct.setSpecial_instruction("Do not crush");
        assertThat(direct.getHow()).isEqualTo("LIPITOR\nTake 1 tablet daily");

        drug.setSpecial("APO-METOPROLOL 50MG\nTake 1 Tabs PO BID for 30Days\nQty/Mitte:60 \nRepeats:2 No Subs\n");
        drug.usePrescriptionDirections("APO-METOPROLOL 50MG", null, "Tabs");
        assertThat(drug.getHow()).isEqualTo("Take 1 Tabs PO BID for 30Days");

        drug.setSpecial("APO-METOPROLOL 50MG\nPrendre 1 comprime par jour\nQt\u00E9/Mitte:30 \nRepeats:1\n");
        drug.usePrescriptionDirections("APO-METOPROLOL 50MG", null, "Tabs");
        assertThat(drug.getHow()).isEqualTo("Prendre 1 comprime par jour");

        drug.setSpecial("Take once daily\nSupply blister pack\nQty:2 prefilled syringes Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null, "2", "prefilled syringes");
        assertThat(drug.getHow()).isEqualTo("Take once daily");

        drug.setSpecial("Take once daily\nSupply blister pack\nQty:2mL Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null, "2", "mL");
        assertThat(drug.getHow()).isEqualTo("Take once daily");

        drug.setSpecial("Take once daily\nSupply blister pack\nQty:one bottle Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null, "one bottle", null);
        assertThat(drug.getHow()).isEqualTo("Take once daily");

        drug.setSpecial("Take once daily\nSupply blister pack\nQty:1/2 bottle Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null, null, null);
        assertThat(drug.getHow()).isEqualTo("Take once daily");

        drug.setSpecial("Take once daily\nQty:1/2 Repeats:0");
        drug.usePrescriptionDirections(null, null, null, null, null);
        assertThat(drug.getHow()).isEqualTo("Take once daily");

        for (String malformedFractionFooter : java.util.List.of(
                "Take daily\nQty:1/ Repeats:0",
                "Take daily\nQty:1/ bottle Repeats:0",
                "Take daily\nQty:1/a bottle Repeats:0",
                "Take daily\nQty:1.5/2 bottle Repeats:0",
                "Take daily\nQty:1/2/3 Repeats:0",
                "Take daily\nQty:1/2.5 bottle Repeats:0",
                "Take daily\nQty:one bottle Repeats:0")) {
            drug.setSpecial(malformedFractionFooter);
            drug.usePrescriptionDirections(null, null, null, null, null);
            assertThat(drug.getHow()).isEqualTo(malformedFractionFooter);
        }
    }

    @Test
    void shouldStripMitteAndTwoLineWriteScriptDispensingTrailers_whileKeepingUnrecognizedProse() {
        drug.setGenericName("Synthetic");
        drug.setSpecial("Synthetic\nTake 1 tab OD\nMitte:30 tabs Repeats:0");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab OD");

        drug.setHow(null);
        drug.setSpecial("Synthetic\nTake 1 tab OD\nQty/Mitte:30 Tabs\nRepeats:0");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab OD");

        drug.setHow(null);
        drug.setSpecial("Synthetic\nTake 1 tab OD\nQt\u00e9/Mitte:1 bottle (120 mL)\nR\u00e9p\u00e9titions:2 No Subs");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab OD");

        drug.setHow(null);
        drug.setSpecial("Qty/Mitte:30 Tabs\nRepeats:1 No Subs");
        assertThat(drug.getHow()).isEmpty();

        drug.setHow(null);
        drug.setSpecial("Synthetic\nSupply blister pack\nMitte:30 tabs Repeats:0");
        drug.usePrescriptionDirections(null, "Supply blister pack", null);
        assertThat(drug.getHow()).isEmpty();

        // Two-line trailer with unrecognized prose or missing Qty line stays intact.
        drug.setHow(null);
        drug.setSpecial("Take 1 tab daily\nQty/Mitte:7 dispense weekly\nRepeats:0");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab daily\nQty/Mitte:7 dispense weekly\nRepeats:0");

        drug.setHow(null);
        drug.setSpecial("Take 1 tab daily\nRepeats:0");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab daily\nRepeats:0");

        drug.setHow(null);
        drug.setSpecial("Take 1 tab daily\nQty/Mitte:30 Tabs\nRepeats:reassess");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab daily\nQty/Mitte:30 Tabs\nRepeats:reassess");

        // Single-line trailing No Subs with valid integer repeat count is stripped; missing integer is not.
        drug.setHow(null);
        drug.setSpecial("Synthetic\nTake 1 tab OD\nQty:30 tabs Repeats:1 No Subs");
        assertThat(drug.getHow()).isEqualTo("Take 1 tab OD");

        drug.setHow(null);
        drug.setSpecial("Synthetic\nQty:30 tabs Repeats: No Subs");
        assertThat(drug.getHow()).isEqualTo("Qty:30 tabs Repeats: No Subs");

        // Edge cases for decimal, package qualifier, and mismatched recorded dispense unit.
        drug.setHow(null);
        drug.setSpecial("Synthetic\nQty:1. Repeats:0");
        assertThat(drug.getHow()).isEqualTo("Qty:1. Repeats:0");

        drug.setHow(null);
        drug.setSpecial("Synthetic\nQty:1.x Repeats:0");
        assertThat(drug.getHow()).isEqualTo("Qty:1.x Repeats:0");

        drug.setHow(null);
        drug.setSpecial("Synthetic\nQty:1.25 tabs Repeats:0");
        drug.usePrescriptionDirections(null, null, null, false, "vials");
        assertThat(drug.getHow()).isEmpty();

        drug.setHow(null);
        drug.setSpecial("Synthetic\nQty:2 boxes (10) Repeats:0");
        assertThat(drug.getHow()).isEqualTo("Qty:2 boxes (10) Repeats:0");

        // Structured fallback edge cases: takeMax blank/zero, percent recorded dose, and PRN text flag.
        BpmhDrug edge = new BpmhDrug();
        edge.setMethod("Take");
        edge.setTakeMin("1");
        edge.setTakeMax("");
        edge.setFreqCode("OD");
        edge.usePrescriptionDirections(null, null, "TAB", false);
        assertThat(edge.getHow()).isEmpty();
        assertThat(edge.getRecordedMinimumOnly()).isEqualTo("1 TAB");

        edge.setTakeMax("0");
        edge.usePrescriptionDirections(null, null, "TAB", false);
        assertThat(edge.getHow()).isEmpty();
        assertThat(edge.getRecordedMinimumOnly()).isEqualTo("1 TAB");

        edge.setPrn("PRN");
        edge.useRecordedDoseText("1%", "g");
        assertThat(edge.getHow()).isEqualTo("Take 1% OD as needed (PRN)");

        edge.setPrn("false");
        edge.useRecordedDoseText("2", "");
        assertThat(edge.getHow()).isEqualTo("Take 2 OD");
    }

    @Nested
    @DisplayName("instruction property")
    class InstructionProperty {

        @Test
        @DisplayName("should get and set instruction")
        void shouldGetAndSetInstruction() {
            drug.setInstruction("Take with food");
            assertThat(drug.getInstruction()).isEqualTo("Take with food");
        }
    }

    @Nested
    @DisplayName("basic properties")
    class BasicProperties {

        @Test
        @DisplayName("should get and set all basic properties")
        void shouldGetAndSetBasicProperties() {
            drug.setGenericName("Amoxicillin");
            drug.setDosage("500");
            drug.setUnit("mg");
            drug.setFreqCode("BID");
            drug.setRoute("PO");
            drug.setDrugForm("CAP");
            drug.setDuration("14");
            drug.setDurUnit("D");
            drug.setQuantity("28");
            drug.setRepeat("3");
            drug.setAtc("J01CA04");

            assertThat(drug.getGenericName()).isEqualTo("Amoxicillin");
            assertThat(drug.getDosage()).isEqualTo("500");
            assertThat(drug.getUnit()).isEqualTo("mg");
            assertThat(drug.getFreqCode()).isEqualTo("BID");
            assertThat(drug.getRoute()).isEqualTo("PO");
            assertThat(drug.getDrugForm()).isEqualTo("CAP");
            assertThat(drug.getDuration()).isEqualTo("14");
            assertThat(drug.getDurUnit()).isEqualTo("D");
            assertThat(drug.getQuantity()).isEqualTo("28");
            assertThat(drug.getRepeat()).isEqualTo("3");
            assertThat(drug.getAtc()).isEqualTo("J01CA04");
        }

        @Test
        @DisplayName("should prefer reportedMedication in getWhat and avoid duplicating symbolic percent unit in useRecordedDoseText")
        void shouldPreferReportedMedication_whenComposingWhatAndRecordedDose() {
            drug.setReportedMedication("OTC Ibuprofen 200 mg");
            drug.setMethod("Take");
            drug.setFreqCode("TID");
            drug.setRoute("PO");
            drug.setPrn("true");
            drug.useRecordedDoseText("1-2", "tabs");

            assertThat(drug.getWhat()).isEqualTo("OTC Ibuprofen 200 mg");
            assertThat(drug.getHow()).isEqualTo("Take 1-2 tabs TID PO as needed (PRN)");

            drug.setMethod("Apply");
            drug.setFreqCode("BID");
            drug.setRoute("TOP");
            drug.useRecordedDoseText("5%", "%", false);
            assertThat(drug.getHow()).isEqualTo("Apply 5% BID TOP");

            drug.useRecordedDoseText("5", "%", false);
            assertThat(drug.getHow()).isEqualTo("Apply 5 % BID TOP");
        }

        @Test
        @DisplayName("should preserve review state when BpmhForm2Bean is serialized")
        void shouldPreserveReviewState_whenFormBeanIsSerialized() throws Exception {
            drug.setReportedMedication("OTC Ibuprofen 200 mg");
            drug.setPatientReportedUse("Takes 1 tablet at night");
            drug.setReviewedVersion("ver-42");
            drug.setReviewChanged(true);

            BpmhForm2Bean bean = new BpmhForm2Bean();
            bean.setFormId("0");
            bean.setDemographicNo("1001");
            bean.setReviewToken("tok-1");
            bean.setDrugs(java.util.List.of(drug));
            bean.setRemovedReviewRows(java.util.List.of(drug));

            var bytes = new java.io.ByteArrayOutputStream();
            try (var out = new java.io.ObjectOutputStream(bytes)) {
                out.writeObject(bean);
            }
            BpmhForm2Bean roundTripped;
            try (var in = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
                roundTripped = (BpmhForm2Bean) in.readObject();
            }

            assertThat(roundTripped.getReviewToken()).isEqualTo("tok-1");
            assertThat(roundTripped.getDrugs()).hasSize(1);
            BpmhDrug restored = roundTripped.getDrugs().get(0);
            assertThat(restored.getReportedMedication()).isEqualTo("OTC Ibuprofen 200 mg");
            assertThat(restored.getWhat()).isEqualTo("OTC Ibuprofen 200 mg");
            assertThat(restored.getPatientReportedUse()).isEqualTo("Takes 1 tablet at night");
            assertThat(restored.getReviewedVersion()).isEqualTo("ver-42");
            assertThat(restored.isReviewChanged()).isTrue();
            assertThat(roundTripped.getRemovedReviewRows()).hasSize(1);
            assertThat(roundTripped.toString()).isEqualTo("BpmhForm2Bean[protected]");

            BpmhDrug decimalEdge = new BpmhDrug();
            decimalEdge.setGenericName("Synthetic");
            decimalEdge.setSpecial("Synthetic\nTake 1.5 mL\nQty:2 bottle (2.5) Repeats:0");
            assertThat(decimalEdge.getHow()).isEqualTo("Take 1.5 mL\nQty:2 bottle (2.5) Repeats:0");
            decimalEdge.setHow(null);
            decimalEdge.setSpecial("Synthetic\nTake 1.5 mL\nQty:2 bottle (2.5mL) Repeats:0");
            assertThat(decimalEdge.getHow()).isEqualTo("Take 1.5 mL");
        }

        @Test
        @DisplayName("should strip generated fractional quantity footer and duplicate pharmacy note when recorded quantity matches")
        void shouldStripRecordedNonDecimalQuantityFooter_withDuplicatePharmacyNote() {
            // Single-line footer with separate recorded quantity ("1/2") and dispense unit ("bottle").
            BpmhDrug fractional = new BpmhDrug();
            fractional.setGenericName("Synthetic");
            fractional.setQuantity("1/2");
            fractional.setSpecial("Synthetic\nTake as directed\nSupply blister pack\nQty:1/2 bottle Repeats:0");
            fractional.usePrescriptionDirections("Synthetic", "Supply blister pack", null, false, "bottle");
            assertThat(fractional.getHow()).isEqualTo("Take as directed");

            // Two-line footer with separate recorded quantity and custom dispense unit.
            BpmhDrug twoLine = new BpmhDrug();
            twoLine.setGenericName("Synthetic");
            twoLine.setQuantity("1/2");
            twoLine.setSpecial("Synthetic\nTake as directed\nSupply blister pack\nQty:1/2 sachet\nRepeats:0");
            twoLine.usePrescriptionDirections("Synthetic", "Supply blister pack", null, false, "sachet");
            assertThat(twoLine.getHow()).isEqualTo("Take as directed");

            // Combined quantity column ("1/2 bottle") with null dispenseUnit.
            BpmhDrug combinedQuantity = new BpmhDrug();
            combinedQuantity.setGenericName("Synthetic");
            combinedQuantity.setQuantity("1/2 bottle");
            combinedQuantity.setSpecial("Synthetic\nTake as directed\nSupply blister pack\nQty:1/2 bottle Repeats:0");
            combinedQuantity.usePrescriptionDirections("Synthetic", "Supply blister pack", null, false, null);
            assertThat(combinedQuantity.getHow()).isEqualTo("Take as directed");

            // Non-whitespace boundary after recorded quantity ("1" must not match "1/2 bottle").
            BpmhDrug prefixMismatch = new BpmhDrug();
            prefixMismatch.setGenericName("Synthetic");
            prefixMismatch.setQuantity("1");
            prefixMismatch.setSpecial("Synthetic\nTake as directed\nQty:1/2 bottle Repeats:0");
            prefixMismatch.usePrescriptionDirections("Synthetic", null, null, false, "bottle");
            assertThat(prefixMismatch.getHow()).isEqualTo("Take as directed\nQty:1/2 bottle Repeats:0");

            // Recorded quantity followed by unrecognized prose must stay intact.
            BpmhDrug proseGuard = new BpmhDrug();
            proseGuard.setGenericName("Synthetic");
            proseGuard.setQuantity("1/2");
            proseGuard.setSpecial("Synthetic\nTake as directed\nQty:1/2 bottle then stop Repeats:0");
            proseGuard.usePrescriptionDirections("Synthetic", null, null, false, "bottle");
            assertThat(proseGuard.getHow()).isEqualTo("Take as directed\nQty:1/2 bottle then stop Repeats:0");

            // Non-matching recorded quantity falls back without stripping fractional text.
            BpmhDrug mismatchedQuantity = new BpmhDrug();
            mismatchedQuantity.setGenericName("Synthetic");
            mismatchedQuantity.setQuantity("30");
            mismatchedQuantity.setSpecial("Synthetic\nTake as directed\nQty:1/2 bottle Repeats:0");
            mismatchedQuantity.usePrescriptionDirections("Synthetic", null, null, false, "bottle");
            assertThat(mismatchedQuantity.getHow()).isEqualTo("Take as directed\nQty:1/2 bottle Repeats:0");

            // Unstructured recorded quantity containing clinical prose must NOT be stripped as a validated trailer.
            for (String unstructured : java.util.List.of(
                    "1-2 tablets (then stop)",
                    "1/2 bottle (then stop)",
                    "1/ bottle",
                    "verify with patient",
                    "1/2a bottle")) {
                BpmhDrug unsafe = new BpmhDrug();
                unsafe.setGenericName("Synthetic");
                unsafe.setQuantity(unstructured);
                unsafe.setSpecial("Synthetic\nQty:" + unstructured + " Repeats:0");
                unsafe.usePrescriptionDirections("Synthetic", null, null, false, null);
                assertThat(unsafe.getHow()).as(unstructured).isEqualTo("Qty:" + unstructured + " Repeats:0");
            }
        }

        @Test
        @DisplayName("should strip pharmacy instruction separated from dispensing footer by a blank line while preserving internal line breaks")
        void shouldStripPharmacyInstructionBeforeBlankLineFooter_whilePreservingInternalLineBreaks() {
            // Blank line between pharmacy instruction and dispensing footer falls back to structured dosing.
            BpmhDrug fallback = new BpmhDrug();
            fallback.setGenericName("Synthetic");
            fallback.setMethod("Take");
            fallback.setTakeMin("1");
            fallback.setTakeMax("1");
            fallback.setFreqCode("OD");
            fallback.setRoute("PO");
            fallback.setSpecial("Synthetic\nSupply blister pack\n\nQty:30 tablets Repeats:0");
            fallback.usePrescriptionDirections("Synthetic", "Supply blister pack", "TAB", false);
            assertThat(fallback.getHow()).isEqualTo("Take 1 TAB OD PO");

            // Multi-line authored directions keep internal line breaks when a blank line precedes the footer.
            BpmhDrug multiLine = new BpmhDrug();
            multiLine.setGenericName("Synthetic");
            multiLine.setSpecial("Synthetic\nTake 1 tablet daily\nWith food\nSupply blister pack\n\nQty:30 tablets Repeats:0");
            multiLine.usePrescriptionDirections("Synthetic", "Supply blister pack\n", "TAB", false);
            assertThat(multiLine.getHow()).isEqualTo("Take 1 tablet daily\nWith food");
        }
    }
}
