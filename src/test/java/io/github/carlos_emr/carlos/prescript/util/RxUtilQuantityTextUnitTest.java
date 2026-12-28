/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.managers.PrescriptionWriteException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.StagedSigCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A quantity typed with a unit ("2.5 mL") is split into the amount and the unit before it is saved
 * and written into the instruction text as {@code Qty:<amount> <unit>}. The split took the first
 * run of digits as the amount and deleted those digits from the text to find the unit, so "2.5 mL"
 * was saved and printed as {@code Qty:2 .5 mL}: the wrong amount, followed by a decimal with no
 * leading zero, which is on ISMP Canada's <i>Do Not Use</i> list (#6185).
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RxUtil quantity text")
class RxUtilQuantityTextUnitTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1 tablet BID (dispense 14 tablets for 7 days) | 14.00 | ",
        "Take 1 tablet BID (dispense 14 tablets for 7 days) | 14 | tabs",
        "Take 1 tablet BID (dispense 14 tablets for 7 days) | 1 | box",
        "Take 1 capsule BID, dispense 14 caps for 7 days | 1 pack | ",
        "Take 1 capsule BID, dispense 14 caps for 7 days | 14.0 capsules | ",
        "Take 1 capsule BID, dispense 14 caps for 7 days | | ",
        "Take 1 tablet BID, dispense twice weekly for 7 days | 14 | ",
        "Take 1 tablet BID x 4 weeks, dispense 14 tablets weekly | 56 | ",
        "Take 1 tablet BID x 4 weeks, dispense 2 tablets for travel | 56 | "
    })
    void shouldAllowMatchingCountsPackagesAndPartialSupplies(String written, String amount, String unit) {
        PrescriptionDispensingFooter.requireConsistentDispensing(written, amount, unit, 0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1 tablet BID (dispense 7 tablets for 7 days) | 14 | ",
        "Take 1 tablet BID, DISPENSE 7 TABS FOR 7 DAYS | 14 | Tablets",
        "Take 1 capsule BID for 1 week. Dispense 7 capsules. | 14 | cap",
        "Take 1 capsule BID (dispense 7 caps for 7 days) | 14 caps | ",
        "Take 1 tablet BID (dispense 14 tablets for 7 days). Dispense 7 tablets. | 14 | "
    })
    void shouldRefuseConflictingWrittenUnitCountsBeforeIssue(String written, String amount, String unit) {
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(written, amount, unit, 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1,234,567.50 mL|1234567.5 mL|true", "1/2 mL|.5 mL|true", "1 \t2/3 tablets|5/3 tablets|true",
        "30 tablets|30 tablets|true", "1234 mL|1234 mL|true", "1. mL|1 mL|false",
        "1/ mL|1 mL|false", "1 2 tablets|1 tablets|false", "1,2 mL|12 mL|false",
        "1234,567 mL|1234567 mL|false", "one bottle|1 bottle|false"
    })
    void shouldMatchTheCompleteAmount_whenReadingADispensingFooter(String written, String recorded, boolean matches) {
        assertThat(RxUtil.matchesDispensingQuantity(written, recorded, false)).isEqualTo(matches);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Monday and Thursday x 13 weeks       | 1  | 2026-04-02",
        "Monday Wednesday Friday x 52 weeks   | 11 | 2026-12-31"
    })
    void shouldCompareAllFillsTogether_whenOneFillEndsPartwayThroughAWeek(
            String schedule, int repeats, String expectedEnd) {
        var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRxDate(java.sql.Date.valueOf("2026-01-01"));
        rx.setBrandName("Synthetic X");
        rx.setDrugForm("TABLET");
        StagedSigCalculator.applyStagedInstructions(rx, "Take 1 tablet " + schedule);
        StagedSigCalculator.applyQuantityEdit(rx, "13");
        rx.setRepeat(repeats);
        assertThat(RxUtil.coversAllFills(rx)).isTrue();
        rx.calcEndDate();
        assertThat(rx.getEndDate()).isEqualTo(java.sql.Date.valueOf(expectedEnd));
        rx.setQuantity("12");
        assertThat(RxUtil.coversAllFills(rx)).isFalse();
    }

    @Test
    void shouldCountRefillsOnce_whenWholeWeeksExactlyCoverANamedWeekdayCourse() {
        var rx = new RxPrescriptionData.Prescription(0, "999998", 1001);
        rx.setRxDate(java.sql.Date.valueOf("2026-11-02"));
        rx.setBrandName("Synthetic X");
        rx.setDrugForm("TABLET");
        rx.setSpecial("Take 1 tablet on Mondays for 12 weeks");
        rx.setTakeMin(1f);
        rx.setTakeMax(1f);
        rx.setFrequencyCode("Q1Week");
        rx.setQuantity("4");
        rx.setDuration("12");
        rx.setDurationUnit("W");
        rx.setDurationSpecifiedByUser(true);
        rx.setRepeat(2);

        assertThat(RxUtil.coversAllFills(rx)).isTrue();
        rx.calcEndDate();
        assertThat(rx.getEndDate()).isEqualTo(java.sql.Date.valueOf("2027-01-25"));
        rx.setQuantity("12");
        assertThat(RxUtil.coversAllFills(rx)).isFalse();
        rx.setFrequencyCode("OD");
        assertThat(RxUtil.coversAllFills(rx)).isFalse();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1e999 mL", "1e-999 mL"})
    void shouldRejectOutOfBoundsAmounts_whenReadingAHistoricalDispensingFooter(String text) {
        assertThat(RxUtil.matchesDispensingQuantity(text, "")).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Qty:", "Qty:   ", "Qty: Repeats:0", "Take as directed\nQty:\nRepeats:0"})
    void shouldRequireAValueForAnExplicitQuantityLabel_beforeIssue(String special) {
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(special, "1", "box", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        PrescriptionDispensingFooter.requireConsistentDispensing("Repeats:0", null, null, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u00a0", "\u202f"})
    void shouldCompareNonbreakingDispenseSpacing_withoutChangingAuthoredDirectionsOrUnits(String space) {
        String directions = "Take" + space + "with food";
        String recorded = "1" + space + "prefilled" + space + "syringe";
        String text = directions + "\nQty:" + recorded + " Repeats:0";
        assertThat(PrescriptionDispensingFooter.removeFrom(text, "1", "prefilled syringe", 0)).isEqualTo(directions);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(text, "2", "prefilled syringe")).isEqualTo(recorded);
        assertThat(PrescriptionDispensingFooter.removeFrom(text, "2", "prefilled syringe", 0)).isEqualTo(text);
        assertThat(RxUtil.splitLeadingQuantityAndUnit(recorded).unit()).isEqualTo("prefilled" + space + "syringe");
    }

    @Test
    void shouldKeepOnePackageSize_whenIssuingTheExactMeasuredContainerRecordedOnTheOrder() {
        String directions = "Take as directed\nQty:1 bottle (120 mL) Repeats:0";
        assertThat(PrescriptionDispensingFooter.writtenPackageUnit(directions, "1", "bottle (120 mL)", 0))
                .isEqualTo("bottle (120 mL)");
        assertThat(PrescriptionDispensingFooter.forIssue(directions, false, "1", "bottle (120 mL)", 0))
                .isEqualTo("Qty:1 bottle (120 mL) Repeats:0");
        assertThat(PrescriptionDispensingFooter.forIssue(directions, true, "1", "bottle", 0))
                .isEqualTo("Mitte:1 bottle (120 mL) Repeats:0");
    }

    @Test
    void shouldLeaveNoDirections_whenAllTheRecordedTextIsTheVerifiedDispensingFooter() {
        assertThat(RxUtil.stripDispensingTrailer("Qty:30 tabs Repeats:0", "30 tabs")).isEmpty();
        assertThat(RxUtil.stripDispensingTrailer("Qty:30 tabs\nRepeats:0", "30 tabs")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 | bottle | 0 | 1 bottle (120 mL)", "2 | bottles | 3 | 2 bottles (120 mL)",
        "1 | bottle | 2 | 1 bottle (120 mL)"
    })
    void shouldCarryOnlyTheVerifiedPackageSizeFromRestRenewal(String quantity, String unit, int repeats, String written) {
        Drug source = medicationWithDispensing("1", 2, "Use (as directed)\nQty:1 bottle (120 mL) Repeats:2");
        source.setUnitName("bottle");
        String directions = RxUtil.renewalDirections(source);
        assertThat(directions).isEqualTo("Use (as directed)");
        Drug edited = medicationWithDispensing(quantity, repeats, directions);
        edited.setUnitName(unit);
        assertThat(RxUtil.reconcileDispensingInstructions(source, edited, "bottle"))
                .isEqualTo(directions + "\nQty:" + written + " Repeats:" + repeats);
        assertThat(source.getSpecial()).endsWith("Qty:1 bottle (120 mL) Repeats:2");
        edited.setSpecial(source.getSpecial());
        assertThat(RxUtil.reconcileDispensingInstructions(source, edited, "bottle"))
                .isEqualTo(directions + "\nQty:" + written + " Repeats:" + repeats);
    }

    @Test
    void shouldKeepTheVerifiedPackageAsTheOnlyDispensingLine_whenTheRenewalHasNoPatientDirections() {
        Drug source = medicationWithDispensing("1", 0, "Qty:1 box (30 tablets) Repeats:0");
        source.setUnitName("box");
        String directions = RxUtil.renewalDirections(source);
        assertThat(directions).isEmpty();
        Drug renewal = medicationWithDispensing("1", 0, directions);
        renewal.setUnitName("box");
        assertThat(RxUtil.reconcileDispensingInstructions(source, renewal, "box")).isEqualTo(source.getSpecial());
        assertThat(renewal.getSpecial()).isNull();
    }

    @Test
    void shouldKeepASeparatePharmacyNoteOutOfEmptyRenewalDirections_whenOnlyTheDispensingLineRemains() {
        Drug source = medicationWithDispensing("2", 1, "Keep refrigerated\nQty:2 vials (5 mL) Repeats:1");
        source.setUnitName("vials");
        source.setSpecialInstruction("Keep refrigerated");
        assertThat(RxUtil.renewalDirections(source)).isEmpty();
        Drug renewal = medicationWithDispensing("2", 1, "");
        renewal.setUnitName("vials");
        assertThat(RxUtil.reconcileDispensingInstructions(source, renewal, "vials")).isEqualTo("Qty:2 vials (5 mL) Repeats:1");
        assertThat(source.getSpecialInstruction()).isEqualTo("Keep refrigerated");
    }

    @Test
    void shouldKeepClearedDirectionsAbsent_whenTheSourceAlsoContainsAuthoredInstructions() {
        Drug source = medicationWithDispensing("1", 0, "Take with food\nQty:1 box (30 tablets) Repeats:0");
        source.setUnitName("box");
        assertThat(RxUtil.renewalDirections(source)).isEqualTo("Take with food");
        Drug renewal = medicationWithDispensing("1", 0, null);
        renewal.setUnitName("box");
        assertThat(RxUtil.reconcileDispensingInstructions(source, renewal, "box")).isNull();
        renewal.setQuantity("2");
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(source, renewal, "box"))
                .isInstanceOf(PrescriptionWriteException.class);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "box (30 tablets) | boxes | 2 boxes (30 tablets)",
            "boxes (30 tablets) | box | 2 box (30 tablets)",
            "pouch (10 g) | pouches | 2 pouches (10 g)",
            "pouches (10 g) | pouch | 2 pouch (10 g)",
            "bottle (120 mL) | vials | 2 vials",
            "box (30 tablets) | tablets | 2 tablets",
            "bottle (120 mL) | bottle (250 mL) | 2 bottle (250 mL)"})
    void shouldCarryAPackageSizeOnlyForTheSameContainer_whenSavingAndIssuingAFavourite(
            String carriedUnit, String selectedUnit, String writtenQuantity) {
        String stored = PrescriptionDispensingFooter.favoriteDirections("", "2", selectedUnit, 0, false, carriedUnit);
        String footer = PrescriptionDispensingFooter.forIssue(stored, false, "2", selectedUnit, 0, carriedUnit);
        assertThat(footer).isEqualTo("Qty:" + writtenQuantity + " Repeats:0");
        String expectedStored = writtenQuantity.equals("2 " + selectedUnit) ? "" : footer;
        assertThat(stored).isEqualTo(expectedStored);
    }

    @Test
    void shouldKeepAuthoredTextBelowAStandaloneFooter_whenIssuingWithoutLeadingPatientDirections() {
        assertThat(PrescriptionDispensingFooter.directionsForIssue(null, "2", "vials", 0)).isEmpty();
        String written = "Qty:2 vials Repeats:0\nCall the pharmacy before delivery";
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "2", "vials", 0))
                .isEqualTo("Call the pharmacy before delivery");
    }

    @Test
    void shouldKeepAbsentAndEmptyInstructionsDistinct_whenRemovingADispensingFooter() {
        assertThat(RxUtil.stripDispensingTrailer(null, "10 tablets")).isNull();
        assertThat(RxUtil.stripDispensingTrailer("", null)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "ABSENT", value = {"ABSENT", "''", "'   '"})
    void shouldLeaveCoverageDurationUnknown_whenThereIsNoDispenseAmount(String amount) {
        assertThat(RxUtil.wholeDurationUnits(amount, 1f, "OD", "D")).isNull();
    }

    @Test
    void shouldLeaveDurationUncalculated_whenQuantityOrDoseIsAbsentNonfiniteOrInDifferentUnits() {
        for (double invalid : new double[] {Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -1d}) {
            assertThat(RxUtil.wholeDurationUnits(invalid, 1d, "OD", "D")).isNull();
            assertThat(RxUtil.wholeDurationUnits(12d, invalid, "OD", "D")).isNull();
            assertThat(RxUtil.wholeDurationUnits("12", (float) invalid, "OD", "D")).isNull();
        }
        var rx = new RxPrescriptionData.Prescription(0, null, 0);
        rx.setTakeMax(1f);
        rx.setFrequencyCode("OD");
        assertThat(RxUtil.wholeDurationUnits("instructions only", rx, "D")).isNull();
        assertThat(RxUtil.wholeDurationUnits("12 bottles", rx, "D")).isNull();
        assertThat(RxUtil.wholeDurationUnits("12", rx, null)).isNull();
        assertThat(RxUtil.wholeDurationUnits("12", 0f, "OD", "D")).isNull();
        assertThat(RxUtil.wholeDurationUnits("0", rx, "D")).isEqualTo("0");
    }

    @Test
    void shouldUseTheRecordedDosePrecision_whenTheDispensedAmountFallsJustShortOfAFullDay() {
        var rx = new RxPrescriptionData.Prescription(0, null, 0);
        rx.setFrequencyCode("OD");
        rx.setTakeMax(java.math.BigDecimal.ONE, java.math.BigDecimal.ONE);
        assertThat(RxUtil.wholeDurationUnits("0.9999999", rx, "D")).isEqualTo("0");
        assertThat(RxUtil.wholeDurationUnits("1", rx, "D")).isEqualTo("1");
        // Legacy rows that retain only a float use the existing six-decimal tolerance.
        assertThat(RxUtil.wholeDurationUnits("0.9999999", 1f, "OD", "D")).isEqualTo("1");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Example Take one tablet daily|Take one tablet daily", "Example Apply once daily|Apply once daily",
            "Example Rub in gently|Rub in gently", "Example helps with symptoms|Example helps with symptoms",
            "Mention Example when speaking to the pharmacy|Mention Example when speaking to the pharmacy",
            "Keep refrigerated|''"})
    void shouldKeepAuthoredDirectionsAndSeparateTheRecordedPharmacyNote_whenRenewingAnOlderOrder(
            String firstLine, String expectedDirections) {
        var source = new Drug();
        source.setBrandName("Example");
        source.setSpecialInstruction("Keep refrigerated");
        String original = firstLine.equals("Keep refrigerated") ? firstLine : firstLine + "\r\nKeep refrigerated";
        source.setSpecial(original);

        assertThat(RxUtil.renewalDirections(source)).isEqualTo(expectedDirections);
        assertThat(source.getSpecial()).isEqualTo(original);
        assertThat(source.getSpecialInstruction()).isEqualTo("Keep refrigerated");
    }

    @Test
    void shouldRetainTheWrittenUnicodeUnit_whenJoiningDispensingFields() {
        String decomposed = java.text.Normalizer.normalize("comprimé", java.text.Normalizer.Form.NFD);
        assertThat(RxUtil.recordedDispenseText(" 1 " + decomposed + " ", "comprimé")).isEqualTo(" 1 " + decomposed + " ");
        assertThat(PrescriptionDispensingFooter.quantityWithUnit("1 comprimé", decomposed)).isEqualTo("1 comprimé");
        assertThat(RxUtil.recordedDispenseText("1 megatablet", "tablet")).isEqualTo("1 megatablet tablet");
        assertThat(RxUtil.recordedDispenseText("1 COMPRIMÉ", decomposed)).isEqualTo("1 COMPRIMÉ");
        assertThat(RxUtil.recordedDispenseText("1 µg", "μg")).isEqualTo("1 µg");
        assertThat(PrescriptionDispensingFooter.quantityWithUnit("1 μL", "µL")).isEqualTo("1 μL");
        assertThat(RxUtil.recordedDispenseText("1 µg", "mg")).isEqualTo("1 µg mg");
        assertThat(PrescriptionDispensingFooter.quantityWithUnit("1 ıu", "iu")).isEqualTo("1 ıu iu");
        assertThat(RxUtil.recordedDispenseText("1 capſule", "capsule")).isEqualTo("1 capſule capsule");
        assertThat(RxUtil.matchesDispensingQuantity("2 μg", "2 µg")).isTrue();
        assertThat(RxUtil.matchesDispensingQuantity("2 ıu", "2 iu")).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "1/2 mL|0.5|mL", "30.0 Tablets|30|tablets", "1 bottle (100 mL)|1|bottle", "1,000 mL|1000|mL"
    })
    void shouldUseConsistentDispensingRules_whenReissuingAnEquivalentWrittenFooter(String authored, String amount, String unit) {
        String text = "Take daily\nQty:" + authored + " Repeats:1";
        PrescriptionDispensingFooter.requireConsistentDispensing(text, amount, unit, 1);
        assertThat(PrescriptionDispensingFooter.directionsForIssue(text, amount, unit, 1)).isEqualTo("Take daily");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"none", "Zero", "no refills", "no repeats"})
    void shouldReconcileWrittenZeroRefillsThroughTheIssueFormatter(String wording) {
        String written = "Take with food\nRepeats:" + wording;
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(written, "30", "tablet", 3))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(written, "30", "tablet", null))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "30", "tablet", 0))
                .isEqualTo("Take with food");
        assertThat(PrescriptionDispensingFooter.directionsForIssue(
                "Take with food\nQty:30 tablet Repeats:" + wording, "30", "tablet", 0))
                .isEqualTo("Take with food");
        String paired = "Take with food\nQty:30 tablet Repeats:" + wording + ". No Subs";
        assertThat(PrescriptionDispensingFooter.removeFrom(paired, "30", "tablet", 0, null, false))
                .isEqualTo("Take with food\nNo Subs");
        assertThat(PrescriptionDispensingFooter.removeFrom(paired, "30", "tablet", 0)).isEqualTo("Take with food");
        assertThat(PrescriptionDispensingFooter.removeFrom(paired, "30", "tablet", 3)).isEqualTo(paired);
        assertThat(PrescriptionDispensingFooter.removeFrom(paired, "30", "tablet", null)).isEqualTo(paired);
    }

    @Test
    void shouldKeepOnlyPatientDirections_whenTheRecordedRepeatsAloneProveTheFooter() {
        var row = new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug();
        String text = "Take with food\nKeep refrigerated\nRepeats:2 No Subs\nLU Code: 123";
        row.setSpecial(text);
        row.setRepeat("2");
        row.usePrescriptionDirections(null, "Keep refrigerated", null, false, null);
        assertThat(row.getHow()).isEqualTo("Take with food");
        assertThat(PrescriptionDispensingFooter.beforeFooter(text, null, null, "Keep refrigerated", 3)).isEqualTo(text);
        assertThat(PrescriptionDispensingFooter.directionsForIssue("Take once\nQty:2 trial packs", "2", "trial packs", null))
                .isEqualTo("Take once");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
            "30,NONE,Qty:30 tabs", "NONE,2,Repeats:2", "NONE,0,Repeats:0",
            "0,0,Qty:0 tabs Repeats:0", "NONE,NONE,''", "30,2,Qty:30 tabs Repeats:2"})
    void shouldIssueAndRenewWithOnlyTheRecordedDispensingFields(String amount, Integer repeats, String expected) {
        String footer = PrescriptionDispensingFooter.forIssue(false, amount, "tabs", repeats);
        assertThat(footer).isEqualTo(expected);
        String written = "Take as directed" + (footer.isEmpty() ? "" : "\n" + footer);
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, amount, "tabs", repeats))
                .isEqualTo("Take as directed");
        if (amount != null) assertThat(PrescriptionDispensingFooter.forIssue(true, amount, "tabs", repeats))
                .startsWith("Mitte:");
    }

    @ParameterizedTest
    @CsvSource({
            "QTE\u0301/MITTE:,30,Répétitions:,true",
            "RE\u0301PE\u0301TITIONS:,2,Qté/Mitte:,false",
            "İLOŚĆ/MITTE:,30,ponownie:,true",
            "Qté/Mitte:\u00a0,30,Répétitions:,true",
            "REPETIÇO\u0303ES:,2,Qtd/Mitte:,false",
            "CANT/MITTE:,30,Repite:,true"
    })
    void shouldRetainTheWrittenUnicodeLabel_whenAddingItsTranslatedCompanion(
            String written, String value, String companion, boolean amountFirst) {
        String text = "Take as directed\n" + written + value;
        var field = PrescriptionDispensingFooter.singleField(text);
        assertThat(field).isNotNull();
        String updated = field.replace(text, "30", null, 2);
        String footer = amountFirst ? written + "30 " + companion + "2" : companion + "30 " + written + "2";
        assertThat(updated).isEqualTo("Take as directed\n" + footer);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "Qty:30 tabs,30,NONE,Qty:45 tabs,45,NONE",
            "Qté/Mitte:30 tabs,30,NONE,Qté/Mitte:45 tabs,45,NONE",
            "Repeats:2,NONE,2,Repeats:0,NONE,0",
            "Répétitions:0,NONE,0,Répétitions:2,NONE,2"
    }, nullValues = "NONE")
    void shouldRenewAndEditASingleRecordedDispensingField_withoutLosingDirectionsOrLimitedUseCodes(
            String footer, String amount, Integer repeats, String updated, String nextAmount, Integer nextRepeats) {
        var source = new io.github.carlos_emr.carlos.commn.model.Drug();
        source.setQuantity(amount);
        source.setUnitName("tabs");
        source.setRepeat(repeats);
        source.setSpecial("Take as directed\n" + footer + " No Subs\nLU Code: 123");
        var replacement = new io.github.carlos_emr.carlos.commn.model.Drug();
        replacement.setQuantity(nextAmount);
        replacement.setUnitName("tabs");
        replacement.setRepeat(nextRepeats);
        replacement.setSpecial(source.getSpecial());

        assertThat(PrescriptionDispensingFooter.removeFrom(source.getSpecial(), amount, "tabs", repeats))
                .isEqualTo("Take as directed\nLU Code: 123");
        assertThat(PrescriptionDispensingFooter.directionsForIssue(source.getSpecial(), amount, "tabs", repeats))
                .isEqualTo("Take as directed\nNo Subs\nLU Code: 123");
        assertThat(RxUtil.reconcileDispensingInstructions(source, replacement, "tabs"))
                .isEqualTo("Take as directed\n" + updated + " No Subs\nLU Code: 123");
        replacement.setSpecial("Changed directions\n" + updated + " No Subs\nLU Code: 123");
        assertThat(RxUtil.reconcileDispensingInstructions(source, replacement, "tabs")).isEqualTo(replacement.getSpecial());
        RxUtil.validateWrittenDispensing(replacement);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRequireReconciliation_whenAnEditRemovesTheOnlyWrittenDispensingField(boolean quantityField) {
        String text = "Take with food\n" + (quantityField ? "Qty:7 mL" : "Repeats:2");
        Drug original = medicationWithDispensing(quantityField ? "7" : null, 2, text);
        if (quantityField) original.setRepeat(null);
        Drug replacement = medicationWithDispensing(null, 0, text);
        replacement.setRepeat(null);
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, replacement, "mL"))
                .isInstanceOf(PrescriptionWriteException.class);
        assertThat(original.getSpecial()).isEqualTo(text);
    }

    @Test
    void shouldKeepAnIndependentWrittenSupplyRestriction_whenAnEditChangesTheQuantity() {
        String text = "Take with food\nDispense once weekly\nQty:7 mL";
        Drug original = medicationWithDispensing("7", 0, text);
        Drug replacement = medicationWithDispensing("14", 0, text);
        original.setRepeat(null);
        replacement.setRepeat(null);
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, replacement, "mL"))
                .isInstanceOf(PrescriptionWriteException.class);
        assertThat(replacement.getSpecial()).isEqualTo(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty:7 mL Qty:8 mL Repeats:2", "Qty:7 mL Repeats:2 Repeats:1",
            "Qty:7 mL Repeats:pending", "Qty: Repeats:2", "Repeats:2"})
    void shouldRefuseConflictingOrIncompleteWrittenFields_whenValidatingANewProduct(String footer) {
        var replacement = medicationWithDispensing("7", 2, "Take with food\n" + footer);
        assertThatThrownBy(() -> RxUtil.validateWrittenDispensing(replacement))
                .isInstanceOf(PrescriptionWriteException.class);
    }

    @Test
    void shouldKeepConflictingHistoricalFooterText_whenOnlyOneFieldIsRecorded() {
        String source = "Take daily\nQty:70 mL No Subs\nLU Code: 123";
        assertThat(PrescriptionDispensingFooter.removeFrom(source, "30", "mL", null)).isEqualTo(source);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(source, "30", "mL")).isEqualTo("70 mL");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(source, "30", "mL", null))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        String prose = "Take daily\nQty:30 mL as needed";
        assertThat(PrescriptionDispensingFooter.removeFrom(prose, "30", "mL", null)).isEqualTo(prose);
    }

    @Test
    void shouldRetainLimitedUseCodesAndRemoveOnePharmacyCopyOnRenewal() {
        var source = new io.github.carlos_emr.carlos.commn.model.Drug();
        source.setQuantity("7");
        source.setUnitName("tablets");
        source.setRepeat(0);
        String pharmacy = "Keep refrigerated";
        source.setSpecialInstruction(pharmacy);
        String footer = "Qty:7 tablets Repeats:0";
        String codes = "LU Code: 123\nLU Code: 456";
        String directions = "Take daily\n" + pharmacy;
        for (String recorded : java.util.List.of(
                directions + "\n" + footer + "\n" + codes + "\n" + pharmacy + "\nReview on Friday",
                directions + "\n" + pharmacy + "\n" + codes + "\n" + footer + "\nReview on Friday")) {
            source.setSpecial(recorded.replace("\n", "\r\n"));
            assertThat(RxUtil.renewalDirections(source)).isEqualTo(directions + "\n" + codes + "\nReview on Friday");
        }
    }

    @Test
    void shouldKeepUnverifiedHistoryAndStripOnlyDocumentedSingleFieldsThroughTheRenewalAndBpmhEntryPoints() {
        var source = new io.github.carlos_emr.carlos.commn.model.Drug();
        source.setBrandName("Test product");
        source.setQuantity("30");
        source.setUnitName("tabs");
        source.setRepeat(null);
        source.setSpecialInstruction("Keep refrigerated");
        source.setNoSubs(true);
        source.setSpecial("Test product\r\nTake daily\r\nKeep refrigerated\r\nQté/Mitte:30 tabs No Subs LU Code: 123");
        assertThat(RxUtil.renewalDirections(source)).isEqualTo("Take daily\nLU Code: 123");
        assertThat(PrescriptionDispensingFooter.beforeFooter(source.getSpecial(), "30", "tabs", "Keep refrigerated"))
                .isEqualTo("Test product\nTake daily");
        assertThat(RxUtil.stripDispensingTrailer("Take daily\nQty:30 tabs", "30 tabs")).isEqualTo("Take daily");
        assertThat(RxUtil.stripDispensingTrailer("Take daily\nQty:30 tabs No Subs\nLU Code: 123", "30 tabs"))
                .isEqualTo("Take daily\nNo Subs\nLU Code: 123");
        for (String text : new String[] {"Take daily\nQty:70 tabs", "Take daily\nRepeats:0",
                "Take daily\nQty:30 tabs\nQty:30 tabs", "Take daily and record Qty:30 tabs"}) {
            assertThat(RxUtil.stripDispensingTrailer(text, "30 tabs")).isEqualTo(text);
        }
        String prose = "Take daily\nQty:30 tablets as needed";
        assertThat(PrescriptionDispensingFooter.removeFrom(prose, "30 tablets as needed", null, null)).isEqualTo(prose);
        source.setQuantity(null);
        source.setRepeat(0);
        source.setSpecial("Test product\nTake daily\nRepeats:0 No Subs\nCall in two weeks");
        assertThat(RxUtil.renewalDirections(source)).isEqualTo("Take daily\nCall in two weeks");
        for (Boolean flag : new Boolean[] {false, null}) {
            source.setNoSubs(flag);
            assertThat(RxUtil.renewalDirections(source)).isEqualTo("Take daily\nNo Subs\nCall in two weeks");
            source.setQuantity("30");
            source.setSpecial("Test product\nTake daily\nQty:30 tabs Repeats:0 No Subs\nCall in two weeks");
            assertThat(RxUtil.renewalDirections(source)).isEqualTo("Take daily\nNo Subs\nCall in two weeks");
            source.setQuantity(null);
            source.setSpecial("Test product\nTake daily\nRepeats:0 No Subs\nCall in two weeks");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Repeats:3.", "Qty:1 bottle Repeats:3.", "Qty:1 bottle\nRepeats:3."})
    void shouldCheckAnExplicitRefillCountFollowedByAPeriod(String instructions) {
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(instructions, "1", "bottle", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.conflictingRepeats(instructions, "0")).isEqualTo("3");
        PrescriptionDispensingFooter.requireConsistentDispensing(instructions, "1", "bottle", 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Repeats:3.", "Qty:1 bottle Repeats:3.", "Qty:1 bottle\nRepeats:3.",
            "répétitions: 3.", "Cant/Mitte:1 bottle\r\nRepite:3."})
    void shouldIssueAPunctuatedRefillCountOnce_andKeepTheDirectionsAndPharmacyNotes(String field) {
        String directions = "Take once each morning.";
        String note = "Call the pharmacy.";
        String written = directions + "\n" + field + "\n" + note;
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "1", "bottle", 3))
                .isEqualTo(directions + "\n" + note);
        assertThat(PrescriptionDispensingFooter.forIssue(written, false, "1", "bottle", 3, null))
                .isEqualTo("Qty:1 bottle Repeats:3");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(written, "1", "bottle", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Repeats:3.", "Qty:1 bottle Repeats:3."})
    void shouldKeepTheWrittenSubstitutionRestrictionAndLimitedUseCode_whenIssuingAPunctuatedCount(String field) {
        String written = "Apply daily.\n" + field + " No Subs. LU Code:123\nCall tomorrow.";
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "1", "bottle", 3))
                .isEqualTo("Apply daily.\nNo Subs. LU Code:123\nCall tomorrow.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"!", "。", "！"})
    void shouldCompareARefillCountWithSentenceEndingPunctuation(String punctuation) {
        for (String label : List.of("Repeats:", "Qty:1 bottle Repeats:", "Qty:1 bottle\nRepeats:")) {
            String written = "Use daily.\n" + label + "3" + punctuation;
            assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "1", "bottle", 3)).isEqualTo("Use daily.");
            assertThat(PrescriptionDispensingFooter.conflictingRepeats(written, "0")).isEqualTo("3");
            assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(written, "1", "bottle", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"3?", "3？", "3 or 4", "3.5", "1/2", "-1", ".5"})
    void shouldRequireReviewOfAnUnclearNumericRefill_andRetainTheOriginalHistoricalText(String writtenCount) {
        for (String label : List.of("Repeats:", "Qty:1 bottle Repeats:", "Qty:1 bottle\r\nRepeats:")) {
            String written = "Use daily.\n" + label + writtenCount + "\nCall the pharmacy.";
            assertThat(PrescriptionDispensingFooter.conflictingRepeats(written, "3")).isEqualTo(writtenCount);
            assertThat(PrescriptionDispensingFooter.requiresRefillReconciliation(written, null)).isTrue();
            assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(written, "1", "bottle", 3))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        }
        String note = "Discuss the previous Repeats:" + writtenCount;
        assertThat(PrescriptionDispensingFooter.directionsForIssue(note, "1", "bottle", 3)).isEqualTo(note);
    }

    @Test
    void shouldCheckTheRefillCountIndependentlyOfWrittenPackageWording() {
        String written = "Qty:2 bottles of 120 mL Repeats:3";
        for (String layout : new String[] {written, written.replace(" Repeats:", "\nRepeats:")}) {
            assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(layout, "1", "bottle", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(layout, "2", "bottles", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(layout, "1", "bottle", 3))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            PrescriptionDispensingFooter.requireConsistentDispensing(layout, "2", "bottles", 3);
            assertThat(PrescriptionDispensingFooter.conflictingQuantity(layout, "1", "bottle"))
                    .isEqualTo("2 bottles of 120 mL");
            assertThat(PrescriptionDispensingFooter.conflictingRepeats(layout, "0")).isEqualTo("3");
        }
        String freeText = "Qty:clinic starter pack Repeats:3";
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(freeText, "1", "pack", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        PrescriptionDispensingFooter.requireConsistentDispensing(freeText, "1", "pack", 3);
    }

    @Test
    void shouldCheckStandaloneDispensingFields_whenAnOrderIsIssued() {
        PrescriptionDispensingFooter.requireConsistentDispensing("Qty:30tabs Repeats:0", "30", "tablets", 0);
        PrescriptionDispensingFooter.requireConsistentDispensing("Qty:2.5ml Repeats:0", "2.5", "mL", 0);
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing("Qty:20tabs Repeats:0", "30", "tablets", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        PrescriptionDispensingFooter.requireConsistentDispensing("Take with food\nRepeats: 2", "10", "tablets", 2);
        PrescriptionDispensingFooter.requireConsistentDispensing("Take with food\nQty: 10.0 tablets", "10", "tablets", 0);
        PrescriptionDispensingFooter.requireConsistentDispensing("Tell the clinic if pain repeats: twice a day", null, null, null);
        PrescriptionDispensingFooter.requireConsistentDispensing("Take daily\nQty:one bottle", "1", "bottle", 0);
        PrescriptionDispensingFooter.requireConsistentDispensing("Qty:one bottle if needed for travel", "3", "bottles", 0);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity("Take daily\nQty:one bottle", "3", "bottles"))
                .isEqualTo("one bottle");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing("Take with food\nRepeats: 2", "10", "tablets", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing("Take with food\nQty: 20 tablets", "10", "tablets", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.conflictingRepeats("Take with food\nRepeats: 2", "0")).isEqualTo("2");
        assertThat(PrescriptionDispensingFooter.conflictingQuantity("Take with food\nQty: 20 tablets", "10", "tablets")).isEqualTo("20 tablets");
    }

    @Test
    void shouldRequireReconciliation_whenAChangedProductHasAWrittenQuantityButNoRecordedAmount() {
        var original = new io.github.carlos_emr.carlos.commn.model.Drug();
        original.setBrandName("First product");
        var replacement = new io.github.carlos_emr.carlos.commn.model.Drug();
        replacement.setBrandName("Changed product");
        replacement.setQuantity(null);
        replacement.setUnitName("mL");
        replacement.setRepeat(0);
        replacement.setSpecial("Take as directed\nQty: 10.0 mL Repeats: 0");
        assertThatThrownBy(() -> replacement.prepareForReplacement(original))
                .isInstanceOf(PrescriptionWriteException.class);
        replacement.setQuantity("10");
        replacement.prepareForReplacement(original);
        assertThat(replacement.getSpecial()).endsWith("Qty: 10.0 mL Repeats: 0");
    }

    @Test
    void shouldAcceptEquivalentDispensingUnitsAndRetainPatientWordingAcrossLanguages() {
        for (String directions : java.util.List.of("Instill 1 drop in each eye daily.", "Prendre un comprimé le soir",
                "Eine Tablette am Abend einnehmen.")) {
            for (String separator : java.util.List.of(" ", "\n")) {
                String order = directions + separator + "Qty:30 tablets Repeats:0";
                assertThat(PrescriptionDispensingFooter.directionsForIssue(order, "30", "tabs", 0)).isEqualTo(directions);
                assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(order, "3", "tabs", 0))
                        .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            }
        }
        assertThat(PrescriptionDispensingFooter.directionsForIssue("Instill 1 drop in each eye daily. Qty:5 mL Repeats:0",
                "5", "mL", 0)).isEqualTo("Instill 1 drop in each eye daily.");
        for (String written : java.util.List.of("7", "7 tablets")) {
            assertThat(PrescriptionDispensingFooter.directionsForIssue("As directed\nQty:" + written + " Repeats:0",
                    "7 tabs", null, 0)).isEqualTo("As directed");
        }
        assertThat(PrescriptionDispensingFooter.directionsForIssue("As directed\nQty:2 inhalers Repeats:0",
                "2", "inhaler", 0)).isEqualTo("As directed");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue("Take as directed\nQty:30 tablets Repeats:0",
                "30", "caps", 0)).isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @ParameterizedTest
    @CsvSource({"tab, tablets", "tabs, tablet", "cap, capsules", "caps, capsule", "patches, patch",
            "boxes, box", "suppositories, suppository", "ampoules, ampoule", "mois, mois"})
    void shouldIssueAnEquivalentCountUnit_withoutChangingTheDispensingAmount(String writtenUnit, String storedUnit) {
        String order = "Use as directed\nQty:2 " + writtenUnit + " Repeats:1";
        assertThat(PrescriptionDispensingFooter.directionsForIssue(order, "2", storedUnit, 1)).isEqualTo("Use as directed");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(order, "3", storedUnit, 1))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @Test
    void shouldCompareTheEntireMixedCount_whenTheWrittenFooterOmitsTheDispenseUnit() {
        for (String amount : java.util.List.of("7 1/2", "7.5", "15/2")) {
            String instructions = "Take as directed\nQty:" + amount + " Repeats:0";
            assertThat(PrescriptionDispensingFooter.directionsForIssue(instructions, "7 1/2 tablets", null, 0))
                    .isEqualTo("Take as directed");
        }
        for (String amount : java.util.List.of("7", "7 1/3", "8")) {
            String instructions = "Take as directed\nQty:" + amount + " Repeats:0";
            assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(instructions, "7 1/2", "tablets", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        }
    }

    @Test
    void shouldRefuseConflictingSpelledOutCountsAboveTen_withoutTreatingClinicalProseAsAPackage() {
        for (String quantity : java.util.List.of("eleven tablets", "twenty-one tablets", "one hundred tablets",
                "one thousand tablets", "one hundred zero tablets", "one hundred and tablets",
                "one two three tablets", "twenty ten tablets", "twenty zero tablets")) {
            String original = "Take daily\nQty:" + quantity;
            assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(original, "3", "tablets", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
            assertThat(PrescriptionDispensingFooter.conflictingQuantity(original, "3", "tablets")).isEqualTo(quantity);
        }
        var counts = java.util.Map.of("zero", 0, "eleven", 11, "nineteen", 19, "twenty", 20, "twenty-one", 21,
                "one hundred", 100, "one hundred and eleven", 111, "NINE HUNDRED ninety NINE", 999);
        counts.forEach((words, count) -> assertThat(PrescriptionDispensingFooter.conflictingQuantity(
                "Take daily\nQty:" + words + " tablets", count.toString(), "tabs")).isNull());
        assertThat(PrescriptionDispensingFooter.directionsForIssue("Take daily\nQty:eleven tablets after review",
                "3", "tablets", 0)).contains("Qty:eleven tablets after review");
    }

    @Test
    void shouldPreserveUnconfirmedCodeTextAndSeparateAMatchingPharmacyNoteWithNoEarlierDirections() {
        assertThat(PrescriptionDispensingFooter.removeLimitedUseCodes(null)).isNull();
        assertThat(PrescriptionDispensingFooter.removeLimitedUseCodes("")).isEmpty();
        assertThat(PrescriptionDispensingFooter.beforeFooter("LU Code:123\nQty:7 tablets Repeats:0\nCall next week",
                "7", "tablets", null, 0)).isEqualTo("Call next week");
        assertThat(PrescriptionDispensingFooter.beforeFooter("Take daily\nQty:7 tablets\nLU Code: 123 review",
                "7", "tablets", null, null)).isEqualTo("Take daily\nLU Code: 123 review");
        assertThat(PrescriptionDispensingFooter.beforeFooter("Keep refrigerated\nLU Code:123\nQty:7 tablets Repeats:0",
                "7", "tablets", "Keep refrigerated", 0)).isEmpty();
    }

    @Test
    void shouldKeepAuthoredText_whenRemovingVerifiedDispensingAndAdjacentPharmacyNotes() {
        assertThat(PrescriptionDispensingFooter.directionsForIssue("Take daily\nqty: 30 tablets repeats:0", "30", "tablets", 0))
                .isEqualTo("Take daily");
        String source = "Take daily\r\nQty:30 tablets Repeats:0\r\nPharmacy only\r\nTake with food";
        assertThat(PrescriptionDispensingFooter.beforeFooter(source, "30", "tablets", "Pharmacy only"))
                .isEqualTo("Take daily\nTake with food");
        assertThat(PrescriptionDispensingFooter.beforeFooter(source, "30", "tablets", "Different note"))
                .contains("Pharmacy only", "Take with food");
        var rx = new RxPrescriptionData.Prescription(0, "999998", 42);
        rx.setRepeat(0);
        rx.setSpecial("Take with food\nQty:1/2 bottle Repeats:2");
        assertThat(RxUtil.trimSpecial(rx)).isEqualTo(rx.getSpecial());
    }


    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Original directions only|Qty:7 mL Repeats:0",
            "Qty:7 mL Repeats:0|Qty:7 mL Repeats:2",
            "Qty:7 mL Repeats:0|Qty:14 mL Repeats:0",
            "Qty:7 mL Repeats:0|qty:7 mL repeats:2"
    })
    void shouldRefuseNewlyWrittenFields_whenTheyDisagreeWithProposedDispensing(String prior, String written) {
        Drug original = medicationWithDispensing("7", 0, prior);
        Drug edited = medicationWithDispensing("14", 2, "Take with food\n" + written);
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @Test
    void shouldKeepTheExplicitCorrection_whenUpdatingCopiedFieldsAndDirections() {
        Drug original = medicationWithDispensing("7", 0, "Take once daily\nQty:7 mL Repeats:0");
        Drug edited = medicationWithDispensing("14", 2, "Take with food\nQty:7 mL Repeats:0\nCall before delivery");
        assertThat(RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isEqualTo("Take with food\nQty:14 mL Repeats:2\nCall before delivery");

        original.setSpecial("Take once daily\nQty:7 mL");
        edited.setSpecial("Take with food\nQty:14.0 mL Repeats:02");
        assertThat(RxUtil.reconcileDispensingInstructions(original, edited, "mL")).isEqualTo(edited.getSpecial());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "MISSING", value = {
            "8,0,14,2", "7,1,14,2", "MISSING,0,14,2", "7,MISSING,14,2",
            "7,0,MISSING,2", "7,0,14,MISSING", "7,0,as directed,2"
    })
    void shouldRefuseACopiedDispensingLine_whenTheDirectionsChangeAndTheSavedFieldsCannotExplainIt(
            String oldAmount, Integer oldRepeats, String newAmount, Integer newRepeats) {
        String written = "Qty:7 mL Repeats:0";
        String originalText = "Take once a day\n" + written;
        String editedText = "Take with food\n" + written + "\nCall before delivery";
        Drug original = medicationWithDispensing(oldAmount, 0, originalText);
        Drug edited = medicationWithDispensing(newAmount, 0, editedText);
        original.setRepeat(oldRepeats);
        edited.setRepeat(newRepeats);

        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isInstanceOf(PrescriptionWriteException.class);
        assertThat(original.getSpecial()).isEqualTo(originalText);
        assertThat(edited.getSpecial()).isEqualTo(editedText);
    }

    @Test
    void shouldRefuseWrittenRepeats_whenTheStructuredCountIsMissing() {
        String written = "Take with food\nQty:7 mL Repeats:2";
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(written, "7", "mL", null))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        PrescriptionDispensingFooter.requireConsistentDispensing("Take with food", "7", "mL", null);
        PrescriptionDispensingFooter.requireConsistentDispensing("Qty:7 mL Repeats:", "7", "mL", null);
        assertThat(PrescriptionDispensingFooter.conflictingRepeats("Qty:7 mL Repeats:", "2")).isNull();
    }

    @Test
    void shouldCheckTheWrittenAmount_whenTheRepeatFieldIsBlank() {
        String written = "Qty:7 mL Repeats:";
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(written, "14", "mL", null))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(written, "14", "mL")).isEqualTo("7 mL");
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(written, "7.0", "mL")).isNull();
        assertThat(PrescriptionDispensingFooter.conflictingRepeats(written, "1")).isNull();
        PrescriptionDispensingFooter.requireConsistentDispensing(written, "7.0", "mL", null);
        PrescriptionDispensingFooter.requireConsistentDispensing(written, "7.0", "mL", 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"qty:7 mL repeats:2", "Qté/Mitte:7 mL\nRÉPÉTITIONS:2"})
    void shouldCompareBothWrittenFields_whenLabelCaseDiffers(String written) {
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(written, "14", "mL", 2))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(written, "14", "mL")).isEqualTo("7 mL");
        assertThat(PrescriptionDispensingFooter.conflictingRepeats(written, "1")).isEqualTo("2");
        PrescriptionDispensingFooter.requireConsistentDispensing(written, "7.0", "mL", 2);
    }

    @Test
    void shouldPreserveSubstitutionInstructions_whenDispensingLabelsAreLowercase() {
        String written = "Take with food\nqty:7 mL repeats:2 no subs";
        assertThat(PrescriptionDispensingFooter.directionsForIssue(written, "7", "mL", 2)).isEqualTo("Take with food\nno subs");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(written, "14", "mL", 2))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @Test
    void shouldPreserveEquivalentFractionText_whenBothProposedFieldsMatch() {
        Drug original = medicationWithDispensing("7", 0, "Take once daily");
        Drug edited = medicationWithDispensing(null, 1, "Take with food\nQty:1/2 mL Repeats:1");
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        edited.setQuantity("0.5");
        edited.setRepeat(null);
        assertThatThrownBy(() -> RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        edited.setRepeat(1);
        assertThat(RxUtil.reconcileDispensingInstructions(original, edited, "mL")).isEqualTo(edited.getSpecial());
    }

    @Test
    void shouldUpdateALowercaseFooter_whenOnlyStructuredFieldsChange() {
        String written = "Take with food\nqty:7 mL repeats:0";
        Drug original = medicationWithDispensing("7", 0, written);
        Drug edited = medicationWithDispensing("14", 2, written);
        assertThat(RxUtil.reconcileDispensingInstructions(original, edited, "mL"))
                .isEqualTo("Take with food\nqty:14 mL repeats:2");
    }

    private static Drug medicationWithDispensing(String quantity, int repeats, String instructions) {
        Drug drug = new Drug();
        drug.setQuantity(quantity);
        drug.setUnitName("mL");
        drug.setRepeat(repeats);
        drug.setSpecial(instructions);
        return drug;
    }

    @Test
    void shouldKeepFollowingNotes_whenCheckingHistoricalDispensingBeforeIssue() {
        String text = "Take as directed\nQty:2 bottles Repeats:0\nCall before delivery";
        assertThat(PrescriptionDispensingFooter.directionsForIssue(text, "2", "bottles", 0))
                .isEqualTo("Take as directed\nCall before delivery");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.directionsForIssue(text, "3", "bottles", 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @Test
    void shouldRetainHistoricalText_whenWrittenDispensingRequiresReview() {
        String text = "Take as directed\nQty:one bottle Repeats:0";
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(text, "3", "bottles")).isEqualTo("one bottle");
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(text, null, null)).isNull();
        for (String quantity : java.util.Arrays.asList("3", null)) {
            assertThatThrownBy(() ->
                    PrescriptionDispensingFooter.requireConsistentDispensing(text, quantity, "bottle", 0))
                    .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        }
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing("Qty: Repeats:2", null, null, 1))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(PrescriptionDispensingFooter.directionsForIssue(text, "1", "bottle", 0)).isEqualTo("Take as directed");
        assertThat(PrescriptionDispensingFooter.directionsForIssue(text, "one bottle", null, 0)).isEqualTo("Take as directed");
        assertThat(PrescriptionDispensingFooter.conflictingQuantity("Qty:take one bottle daily Repeats:0", "3", "bottles")).isNull();
    }

    @Test
    void shouldLeaveRenewalDirectionsEmpty_whenTheHistoricalLineOnlyNamesTheProductAndStrength() {
        var drug = new Drug();
        drug.setBrandName(" ");
        drug.setGenericName("Historical tablet");
        drug.setDosage("5 mg");
        drug.setSpecial("Historical tablet 5 mg");
        drug.setSpecialInstruction("Contact the pharmacy.");
        assertThat(RxUtil.renewalDirections(drug)).isEmpty();
        assertThat(drug.getSpecial()).isEqualTo("Historical tablet 5 mg");
        assertThat(drug.getSpecialInstruction()).isEqualTo("Contact the pharmacy.");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "NULL", "as directed", "1/0", "-0.5", "1e-120", "1E-120", "0", "-1"
    })
    void shouldLeaveDurationUnspecified_whenLegacyTimeBasedQuantityCannotBeUsed(String amount) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        if (amount != null) {
            rx.setQuantity(amount);
        }
        rx.setUnitName("days");
        rx.setDuration("30");
        rx.setDurationUnit("D");
        rx.setRepeat(1);

        assertThat(RxUtil.applyMitteDuration(rx)).isTrue();

        assertThat(rx.getDuration()).isNull();
        assertThat(rx.getDurationUnit()).isNull();
        assertThat(RxUtil.mitteEndDateDays(rx)).isZero();
        assertThat(rx.getQuantity()).isEqualTo(amount == null ? "" : amount);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "7, D, 30 days, Take as directed, 7",
        "1, W, 7 days, Take 1 tablet daily for 1 week, 1",
        "7, D, 7 days, Take 1 tablet daily for 7 days, 7",
        "7, D, 1 week, Take one daily, 14",
        "7, D, 7 days, NULL, 14",
        "7, D, 7 days, Take 1 tablet daily for 5 days, 7",
        "7, D, 7 tablets, Take as directed, 14",
        "0, D, 7 days, Take one daily, 14",
        "7, NULL, 7 days, Take one daily, 14"
    })
    void shouldDistinguishRecordedCourseFromDerivedSupply_whenRenewing(String duration, String unit, String supply,
            String directions, String expected) {
        var rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setDuration(duration);
        rx.setDurationUnit(unit);
        rx.setSpecial(directions);
        RxUtil.normalizeCarriedQuantity(rx, supply, null);

        RxUtil.applyQuantityText(rx, "14 days");

        assertThat(rx.getDuration()).isEqualTo(expected);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"  ", "Qty:7 days Repeats:0", "Qty/Mitte:7 days\r\nRepeats:0"})
    void shouldKeepRenewalDurationDerived_whenDirectionsContainNoAuthoredCourse(String directions) {
        var rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setDuration("7");
        rx.setDurationUnit("D");
        rx.setSpecial(directions);

        RxUtil.normalizeCarriedQuantity(rx, "7", "days");

        assertThat(rx.isDurationSpecifiedByUser()).isFalse();
        RxUtil.applyQuantityText(rx, "14 days");
        assertThat(rx.getDuration()).isEqualTo("14");
        assertThat(rx.getSpecial()).isEqualTo(directions);
    }

    @Test
    void shouldContinueUpdatingDerivedDuration_whenAnInvalidManualOverrideWasReplaced() {
        var rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setDuration("invalid");
        rx.setDurationUnit("W");
        rx.setDurationSpecifiedByUser(true);
        RxUtil.applyQuantityText(rx, "7 days");
        RxUtil.applyQuantityText(rx, "14 days");
        assertThat(rx.getDuration()).isEqualTo("14");
        assertThat(rx.isDurationSpecifiedByUser()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "NULL, bottle, ''", "2, NULL, 2", "2, bottles, 2 bottles", "2 bottles, bottles, 2 bottles",
        "20mL, mL, 20mL", "one large bottle, bottle, one large bottle", "mL, ml, mL", "2 kg, g, 2 kg g"
    })
    void shouldShowDispenseUnitOnce_whenFormattingEditorQuantity(String amount, String unit, String expected) {
        assertThat(PrescriptionDispensingFooter.quantityWithUnit(amount, unit)).isEqualTo(expected);
    }

    @Test
    void shouldPreserveNullDirections_whenReadingOrRemovingDispensingFields() {
        assertThat(PrescriptionDispensingFooter.removeFrom(null, "7", "mL")).isNull();
        assertThat(PrescriptionDispensingFooter.beforeFooter(null, "7", "mL")).isNull();
        assertThat(PrescriptionDispensingFooter.removeLimitedUseCodes(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty:1/2 tablet with food", "Discuss Qty:1 mL with meals Qty:as directed",
            "Take daily. Qty:as directed Qty:1 bottle with meals", "Qty:2 to 3 mL with food"})
    void shouldKeepAuthoredQuantityReferences_whenAnotherFooterIsVerified(String authored) {
        String original = authored + " Qty/Mitte:7 mL\r\nRepeats:0 No Subs\r\nLU Code: 123";
        assertThat(PrescriptionDispensingFooter.updateEchoed(original, "7", "mL", 0, "14", "mL", 1))
                .isEqualTo(authored + " Qty/Mitte:14 mL\r\nRepeats:1 No Subs\r\nLU Code: 123");
    }

    @Test
    void shouldReconcileClearedFields_whenRestClientLaterSetsThemAgain() {
        String original = "Take as directed\nQty:2 tablets Repeats:1 No Subs\nLU Code: 123";
        String cleared = PrescriptionDispensingFooter.updateEchoed(original, "2", "tablets", 1, null, null, null);
        assertThat(cleared).isEqualTo("Take as directed\nQty: Repeats: No Subs\nLU Code: 123");
        assertThat(PrescriptionDispensingFooter.updateEchoed(cleared, null, null, null, "3", "tablets", 2))
                .isEqualTo("Take as directed\nQty:3 tablets Repeats:2 No Subs\nLU Code: 123");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take 2 mL as directed", "Take daily. Qty:1 mL with food", "Repeats:1 alone", "Discuss Repeats:as directed",
            "Keep the next appointment\nRepeats:as directed", "Qty:1 mL"})
    void shouldPreserveAuthoredText_whenNoDispensingFieldsArePresent(String directions) {
        assertThat(PrescriptionDispensingFooter.updateEchoed(directions, "1", "mL", 1, "7", "mL", 2))
                .isEqualTo(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\nCall before refill", "\r\nLU Code: 123 for review", "\rCall before refill\r",
            " LU Code: 123\r\nCall before refill\r\n", "\n\nCall before refill\nLU Code: 123"})
    void shouldPreserveFollowingNotesExactly_whenReplacingRecordedFields(String note) {
        String original = "Take once daily\nQty:1 mL Repeats:1" + note;
        assertThat(PrescriptionDispensingFooter.updateEchoed(original, "1", "mL", 1, "7", "mL", 2))
                .isEqualTo("Take once daily\nQty:7 mL Repeats:2" + note);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty:2 tablets Repeats:0", "Qty:another unit Repeats:1",
            "Qty:1 mL Repeats:9\nCall before refill", "Qty:1 mL Repeats:1\nQty:1 mL Repeats:1",
            "Qty:1 mL Repeats:1 Qty:1 mL Repeats:1", "Qty:1 mL\r\nRepeats:as directed\r\nCall before refill"})
    void shouldRefuseAmbiguousOrConflictingFields_whenRestEditEchoesDirections(String directions) {
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> PrescriptionDispensingFooter.updateEchoed(directions, "1", "mL", 1, "7", "mL", 2))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t\u00a0"})
    void shouldLeaveSpacingIntact_whenUpdatingTheRecordedRepeatCount(String spacing) {
        String prefix = "Take daily\nQty:2 tabs Repeats:" + spacing;
        String suffix = " No Subs";
        assertThat(PrescriptionDispensingFooter.updateEchoed(prefix + "3" + suffix, "2", "tabs", 3, "2", "tabs", 4))
                .isEqualTo(prefix + "4" + suffix);
    }

    @Test
    void shouldOmitHistoricalMissingUnitMarker_whenDisplayingStoredQuantity() {
        assertThat(PrescriptionDispensingFooter.quantityWithUnit("2 to 3", "NULL")).isEqualTo("2 to 3");
    }

    @Test
    void shouldUpdateOnlyDispenseUnit_whenEchoedAmountAndRepeatsMatch() {
        assertThat(PrescriptionDispensingFooter.updateEchoed("Qty:2 bottles Repeats:1", "2", "bottles", 1, "2", "vials", 1))
                .isEqualTo("Qty:2 vials Repeats:1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty:7 tablets Repeats:", "\nRepeats:1"})
    void shouldKeepDirectionsContainingIncompleteDispensingFields(String text) {
        assertThat(PrescriptionDispensingFooter.removeFrom(text, "7", "tablets")).isEqualTo(text);
    }

    @Test
    void shouldRetainLimitedUseCodes_whenTheyAreTheOnlyTextAfterDispenseFields() {
        assertThat(PrescriptionDispensingFooter.removeFrom("Qty:1 Repeats:2\rLU Code: 123\rLU Code: 456", "1", null))
                .isEqualTo("LU Code: 123\nLU Code: 456");
    }

    @Test
    void shouldUseRecordedDose_whenNoDirectionsAreAvailable() {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setTakeMin(0.1f);
        rx.setTakeMax(0.1f);
        rx.setFrequencyCode("OD");
        rx.setQuantity("7.5");

        assertThat(RxUtil.wholeDurationUnits(rx, "D")).isEqualTo("75");
        rx.setSpecial(null);
        rx.setTakeMin(1);
        rx.setTakeMax(1);
        rx.setFrequencyCode(" Q3Month ");
        assertThat(RxUtil.wholeDurationUnits("3", rx, "M")).isEqualTo("9");
        rx.setTakeMax(java.math.BigDecimal.ONE, java.math.BigDecimal.ONE);
        assertThat(RxUtil.wholeDurationUnits("3", rx, "M")).isEqualTo("9");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"3, 2", "NaN, NULL"})
    void shouldUseCurrentUpperDose_whenWrittenRangeDiffers(float maximum, String duration) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setSpecial("Take 1-2 tabs po daily");
        rx.setTakeMin(1);
        rx.setTakeMax(maximum);
        rx.setFrequencyCode("OD");
        rx.setQuantity("8");

        assertThat(RxUtil.wholeDurationUnits(rx, "D")).isEqualTo(duration);
        assertThat(Float.compare(rx.getTakeMax(), maximum)).isZero();
    }

    @Test
    void shouldKeepEditedQuantityAndCourse_whenCheckingStagedTaperDirections() {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        String taper = "Take 2 tabs BID x 5 days then 1 tab BID x 5 days";
        rx.setSpecial(taper);
        RxUtil.instrucParser(rx);
        rx.setQuantity("28");

        RxUtil.wholeDurationUnits(rx, "D");

        assertThat(rx.getSpecial()).isEqualTo(taper);
        assertThat(rx.getQuantity()).isEqualTo("28");
        assertThat(rx.getDuration()).isEqualTo("10");
        assertThat(rx.isDurationSpecifiedByUser()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "bottle, 1/2 bottle", "NULL, 1/2", "mL, 2.5 mL", "NULL, 2.5", "bottle, 2.5"
    })
    void shouldPreserveAuthoredDirections_whenTrimmingGeneratedQtyFooter(String unit, String amount) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setUnitName(unit);
        rx.setRepeat(2);
        String directions = "Take as directed. Qty:1/2 tablet with food";
        rx.setSpecial(directions + "\nQty:" + amount + " Repeats:2");

        assertThat(RxUtil.trimSpecial(rx)).isEqualTo(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "\n", "\r\n"})
    void shouldRemoveGeneratedFractionalFooter_whenRepeatsFollowsOnSameOrSeparateLine(String separator) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setUnitName("bottle");
        rx.setRepeat(2);
        String directions = "Take as directed. Qty:1/2 tablet with food";
        rx.setSpecial(directions + "\nQty:1/2 bottle" + separator + "Repeats:2");

        assertThat(RxUtil.trimSpecial(rx)).isEqualTo(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt-BR", "pl"})
    void shouldRecognizeFooterWrittenByLegacyEditor_whenLocaleVaries(String languageTag) {
        ResourceBundle messages = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(languageTag));
        String quantity = messages.getString("WriteScript.msgQtyMitte");
        String repeats = messages.getString("WriteScript.msgRepeats");
        String directions = "Take one tablet daily";
        String saved = directions + "\r" + quantity + ":3 tablets\r" + repeats + ":2";

        assertThat(PrescriptionDispensingFooter.removeFrom(saved, "3", "tablets")).isEqualTo(directions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LU Code:123LU Code:456", "LU Code:\t123\u00a0LU Code:\u2009456",
            "LU Code:\u180E123", "LU Code:123\r\nLU Code:456"})
    void shouldKeepAllGeneratedLimitedUseCodesWithPharmacyCopy(String codes) {
        String directions = "Take daily";
        String saved = directions + "\r\nQty:3 tabs Repeats:2\r\n" + codes;
        assertThat(PrescriptionDispensingFooter.beforeFooter(saved, "3", "tabs")).isEqualTo(directions);
        assertThat(PrescriptionDispensingFooter.removeFrom(saved, "3", "tabs"))
                .isEqualTo(directions + "\n" + codes.replace("\r\n", "\n"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LU Code:", "LU Code:123 LU Code: ", "LU Code:123 daily",
            "LU Code:\u0661", "LU Code:123 LU Code:\n456"})
    void shouldKeepAuthoredDirectionsWhenALimitedUseCodeIsIncomplete(String suffix) {
        String saved = "Take daily\nQty:3 tabs Repeats:2\n" + suffix;
        assertThat(PrescriptionDispensingFooter.beforeFooter(saved, "3", "tabs")).isEqualTo(saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr", "pt-BR", "pl"})
    void shouldPreserveAuthoredText_whenGeneratedLabelsUseDecomposedAccents(String languageTag) {
        ResourceBundle messages = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(languageTag));
        String footer = messages.getString("WriteScript.msgQtyMitte") + ":3 tablets "
                + messages.getString("WriteScript.msgRepeats") + ":2";
        String directions = "Prendre apr\u00e8s le repas.";
        String saved = directions + "\n" + java.text.Normalizer.normalize(footer, java.text.Normalizer.Form.NFD);

        assertThat(PrescriptionDispensingFooter.removeFrom(saved, "3", "tablets")).isEqualTo(directions);
        assertThat(PrescriptionDispensingFooter.updateEchoed(saved, "3", "tablets", 2, "4", "tablets", 1))
                .isEqualTo(saved.replace("3 tablets", "4 tablets").replace(":2", ":1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Qty:1/2 tablet with food",
        "Qty:7 tablets. Take with food.\nRepeats:0",
        "Qty:7 tablets\nRepeats:as directed",
        "Qty:7 tablets\nRepeats:2 after review",
        "Repeats:2",
        "Dispense:7 tablets\nRepeats:2",
        "Qty:7 tablets\nRepeats:2\nTake with food"
    })
    void shouldPreserveAuthoredInstructions_whenTextIsNotACompleteTrailingFooter(String directions) {
        assertThat(PrescriptionDispensingFooter.removeFrom(directions, "7", "tablets")).isEqualTo(directions);
    }

    @Test
    void shouldRemoveOnlyLastQuantityLabel_whenFooterFollowsAuthoredTextOnSameLine() {
        String directions = "Take as directed. Qty:1/2 tablet with food";
        assertThat(PrescriptionDispensingFooter.removeFrom(directions + " Qty:2 Repeats:2", "2", null))
                .isEqualTo(directions);
    }

    @ParameterizedTest(name = "\"{0}\" -> amount {1}, unit {2}")
    @CsvSource({
        "2.5 mL, 2.5, mL",
        "0.5 mL, 0.5, mL",
        "0.0625 mL, 0.0625, mL",
        "2.25 mL, 2.25, mL",
        "1.1 mL, 1.1, mL",
        "22.5 g, 22.5, g",
        "3.5g, 3.5, g",
        "500 mL, 500, mL",
        "1 mL, 1, mL",
        "30 tabs, 30, tabs",
        "100g, 100, g"
    })
    @DisplayName("should keep the whole decimal amount and leave only the unit")
    void shouldKeepDecimalAmount_forQuantityTypedWithUnit(String typed, String amount, String unit) {
        assertAmountAndUnit(typed, amount, unit);
    }

    @ParameterizedTest(name = "\"{0}\" -> amount {1}, unit {2}")
    @CsvSource({
        ".5 mL, 0.5, mL",
        "2.50 mL, 2.5, mL",
        "30.0 mL, 30, mL",
        "1.0 bottle, 1, bottle"
    })
    @DisplayName("should write the amount with a leading zero and no trailing zero")
    void shouldWritePlainDecimalAmount_forDoNotUseFormsTypedWithUnit(String typed, String amount, String unit) {
        assertAmountAndUnit(typed, amount, unit);
    }

    private static void assertAmountAndUnit(String typed, String amount, String unit) {
        assertThat(RxUtil.getQuantityFromQuantityText(typed)).isEqualTo(amount);
        assertThat(RxUtil.getUnitNameFromQuantityText(typed)).isEqualTo(unit);
    }

    @Test
    @DisplayName("should remove only the amount from the unit, not the same digits later in the text")
    void shouldRemoveOnlyTheAmount_whenUnitRepeatsItsDigits() {
        // Deleting every "1" turned this unit into "bottle (20 mL)".
        assertThat(RxUtil.getQuantityFromQuantityText("1 bottle (120 mL)")).isEqualTo("1");
        assertThat(RxUtil.getUnitNameFromQuantityText("1 bottle (120 mL)")).isEqualTo("bottle (120 mL)");
    }

    @Test
    @DisplayName("should keep text before the amount as part of the unit")
    void shouldKeepLeadingText_whenAmountFollowsWords() {
        assertThat(RxUtil.getQuantityFromQuantityText("tube of 15 g")).isEqualTo("15");
        assertThat(RxUtil.getUnitNameFromQuantityText("tube of 15 g"))
                .startsWith("tube of").endsWith("g").doesNotContain("15");
    }

    @Test
    @DisplayName("should report no unit for a bare amount")
    void shouldReturnNullUnit_forAmountWithoutUnit() {
        assertThat(RxUtil.getQuantityFromQuantityText("100")).isEqualTo("100");
        assertThat(RxUtil.getUnitNameFromQuantityText("100")).isNull();
        assertThat(RxUtil.getQuantityFromQuantityText("2.5")).isEqualTo("2.5");
        assertThat(RxUtil.getUnitNameFromQuantityText("2.5")).isNull();
    }

    @Test
    @DisplayName("should report neither amount nor unit for text without a number, or no text")
    void shouldReturnNull_forTextWithoutNumber() {
        assertThat(RxUtil.getQuantityFromQuantityText("one bottle")).isNull();
        assertThat(RxUtil.getUnitNameFromQuantityText("one bottle")).isNull();
        assertThat(RxUtil.getQuantityFromQuantityText(null)).isNull();
        assertThat(RxUtil.getUnitNameFromQuantityText(null)).isNull();
        assertThat(RxUtil.getQuantityFromQuantityText("")).isNull();
        assertThat(RxUtil.getUnitNameFromQuantityText("")).isNull();
    }

    @Test
    @DisplayName("should not read a sentence's full stop as a decimal point")
    void shouldNotTakeTrailingFullStop_asPartOfAmount() {
        assertThat(RxUtil.getQuantityFromQuantityText("30. tabs")).isEqualTo("30");
        assertThat(RxUtil.getUnitNameFromQuantityText("30. tabs")).isEqualTo(". tabs");
    }

    @ParameterizedTest(name = "\"{0}\" -> amount {1}, unit {2}")
    @CsvSource(nullValues = "NULL", value = {
        "1/2 bottle, 1/2, bottle",
        "3/4 tube, 3/4, tube",
        "1/2, 1/2, NULL",
        "1.5/2 mL, 1.5, /2 mL",
        "1/ bottle, 1, / bottle",
        "1/2/3, 1, /2/3",
        "1/2.5 bottle, 1, /2.5 bottle"
    })
    @DisplayName("should keep simple fractional amounts intact without treating malformed ratios as fractions")
    void shouldKeepSimpleFractionAmountIntact_whenSplittingQuantityText(String typed, String amount, String unit) {
        assertAmountAndUnit(typed, amount, unit);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"inhalers", "cartridges", "blister packs", "prefilled syringes", "gélules", "boîtes",
            "inhaler (120 actuations)", "bottles (30 comprimés)"})
    void shouldPreserveTheDispenseUnit_whenIssuingReadingAndRenewing(String unit) {
        String instructions = "Take as directed\nQty:2 " + unit + " Repeats:3\nLU Code: 332";
        assertThat(RxUtil.isDispenseUnit(unit)).isTrue();
        PrescriptionDispensingFooter.requireConsistentDispensing(instructions, "2", unit, 3);
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(instructions, "2", unit)).isNull();
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(instructions, "2", null)).isEqualTo("2 " + unit);
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(instructions, "2", null, 3))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
    }

    @Test
    void shouldKeepTheKelvinSignDistinct_fromTheKilogramDispenseUnit() {
        assertThat(PrescriptionDispensingFooter.dispenseUnitKey("Kg"))
                .isNotEqualTo(PrescriptionDispensingFooter.dispenseUnitKey("kg"));
        assertThat(RxUtil.isDispenseUnit("Kg")).isFalse();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"gélules", "boîtes", "boîtes (30 comprimés)"})
    void shouldReconcileCanonicalFrenchUnitsAndPreserveTheWrittenEvidence_whenAccentEncodingsDiffer(String storedUnit) {
        String writtenUnit = java.text.Normalizer.normalize(storedUnit, java.text.Normalizer.Form.NFD);
        String written = "2 " + writtenUnit;
        String instructions = "Prendre selon les directives\nQty:" + written + " Repeats:3";

        assertThat(RxUtil.isDispenseUnit(writtenUnit)).isTrue();
        assertThat(RxUtil.matchesDispensingQuantity(written, "2 " + storedUnit)).isTrue();
        PrescriptionDispensingFooter.requireConsistentDispensing(instructions, "2", storedUnit, 3);
        assertThat(PrescriptionDispensingFooter.removeFrom(instructions, "2", storedUnit, 3)).isEqualTo("Prendre selon les directives");
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(instructions, "3", storedUnit)).isEqualTo(written);
        var staged = new RxPrescriptionData.Prescription(0, null, 0);
        RxUtil.normalizeCarriedQuantity(staged, written, storedUnit);
        assertThat(staged.getQuantity()).isEqualTo("2");
        assertThat(staged.getUnitName()).isEqualTo(storedUnit);
        RxUtil.normalizeCarriedQuantity(staged, written, null);
        assertThat(staged.getUnitName()).isEqualTo(writtenUnit);
    }

    @Test
    void shouldPreserveThePharmacyLine_whenCompoundWrittenAmountsConflict() {
        String range = "Take as directed\nQty:30-60 tablets Repeats:0";
        assertThat(PrescriptionDispensingFooter.conflictingQuantity(range, "90", "tablets")).isEqualTo("30-60 tablets");
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(range, "90", "tablets", 5))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        Drug drug = new Drug();
        drug.setBrandName("Example");
        drug.setDosage("  5 mg");
        drug.setQuantity("2");
        drug.setUnitName("inhalers");
        drug.setRepeat(3);
        drug.setSpecialInstruction("Keep cool");
        drug.setSpecial("Example   5 mg\nTake as directed\nKeep cool\nQty:2 inhalers Repeats:3\nKeep cool");
        assertThat(RxUtil.renewalDirections(drug)).isEqualTo("Take as directed\nKeep cool");
    }

    @ParameterizedTest
    @CsvSource({"5,mL,5,mL","2.5,bottles,2.5,bottles","2.5,mL,2.5 mL,"})
    void shouldKeepTheAmountAndUnitTogether_whenEitherDisplayFieldChanges(
            String amount, String unit, String expectedAmount, String expectedUnit) {
        var staged = new RxPrescriptionData.Prescription(0, null, 0);
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(staged, "recordStoredMedicationText", "2.5 mL", null, null);
        RxUtil.normalizeCarriedQuantity(staged, "2.5 mL", null);
        staged.setQuantity(amount);
        staged.setUnitName(unit);
        assertThat(staged.getRecordedQuantity()).isEqualTo(expectedAmount);
        assertThat(staged.getRecordedUnitName()).isEqualTo(expectedUnit);
    }

    /**
     * Owner decision D3: directions longer than the bound are saved as written with nothing parsed,
     * so a dispense count written in them is not read and cannot block the save. At or under the
     * bound the same count still disagrees with the entered quantity.
     */
    @Test
    void shouldLeaveTheDispenseCountUnread_whenDirectionsExceedTheBound() {
        String under = "Take 1 tablet BID. Dispense 7 tablets.";
        String over = under + " Counsel.".repeat(1_000);

        assertThat(RxUtil.conflictingDispenseCount(under, "14", null)).isTrue();
        assertThatThrownBy(() -> PrescriptionDispensingFooter.requireConsistentDispensing(under, "14", null, 0))
                .isInstanceOf(PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(RxUtil.conflictingDispenseCount(over, "14", null)).isFalse();
        PrescriptionDispensingFooter.requireConsistentDispensing(over, "14", null, 0);
    }

    @Test
    void shouldFailClosedInCoversAllFills_forContainersMittePrnAndUnderCoveredCourses() {
        // Container unit ("inhaler"), Mitte ("days"), and PRN must not trigger multi-fill end-date truncation.
        RxPrescriptionData.Prescription inhaler = new RxPrescriptionData.Prescription(0, "999998", 1001);
        inhaler.setQuantity("1");
        inhaler.setUnitName("inhaler");
        inhaler.setRepeat(2);
        inhaler.setTakeMin(1f);
        inhaler.setTakeMax(1f);
        inhaler.setFrequencyCode("OD");
        inhaler.setDuration("3");
        inhaler.setDurationUnit("M");
        assertThat(RxUtil.coversAllFills(inhaler)).isFalse();

        RxPrescriptionData.Prescription mitte = new RxPrescriptionData.Prescription(0, "999998", 1001);
        mitte.setQuantity("30");
        mitte.setUnitName("days");
        mitte.setRepeat(2);
        mitte.setTakeMin(1f);
        mitte.setTakeMax(1f);
        mitte.setFrequencyCode("OD");
        mitte.setDuration("90");
        mitte.setDurationUnit("D");
        assertThat(RxUtil.coversAllFills(mitte)).isFalse();

        RxPrescriptionData.Prescription prn = new RxPrescriptionData.Prescription(0, "999998", 1001);
        prn.setQuantity("30");
        prn.setRepeat(2);
        prn.setPrn(true);
        prn.setTakeMin(1f);
        prn.setTakeMax(1f);
        prn.setFrequencyCode("OD");
        prn.setDuration("90");
        prn.setDurationUnit("D");
        assertThat(RxUtil.coversAllFills(prn)).isFalse();

        // Bare container count "1" with 1 repeat on a 30-day daily course covers only 2/30 (< 80%): must fail closed.
        RxPrescriptionData.Prescription bareContainer = new RxPrescriptionData.Prescription(0, "999998", 1001);
        bareContainer.setQuantity("1");
        bareContainer.setRepeat(1);
        bareContainer.setTakeMin(1f);
        bareContainer.setTakeMax(1f);
        bareContainer.setFrequencyCode("OD");
        bareContainer.setDuration("30");
        bareContainer.setDurationUnit("D");
        assertThat(RxUtil.coversAllFills(bareContainer)).isFalse();

        // Over-covered fills (50 * 3 = 150 > 90 days) mean duration is per-fill, not covering all fills.
        RxPrescriptionData.Prescription perFill = new RxPrescriptionData.Prescription(0, "999998", 1001);
        perFill.setQuantity("50");
        perFill.setRepeat(2);
        perFill.setTakeMin(1f);
        perFill.setTakeMax(1f);
        perFill.setFrequencyCode("OD");
        perFill.setDuration("3");
        perFill.setDurationUnit("M");
        assertThat(RxUtil.coversAllFills(perFill)).isFalse();

        // Exact 30 * 3 = 90 on 90 days and 28 * 3 = 84 on 3 months (90 days, >= 80%) both cover all fills.
        RxPrescriptionData.Prescription exact90 = new RxPrescriptionData.Prescription(0, "999998", 1001);
        exact90.setQuantity("30");
        exact90.setRepeat(2);
        exact90.setTakeMin(1f);
        exact90.setTakeMax(1f);
        exact90.setFrequencyCode("OD");
        exact90.setDuration("90");
        exact90.setDurationUnit("D");
        assertThat(RxUtil.coversAllFills(exact90)).isTrue();

        RxPrescriptionData.Prescription pack28 = new RxPrescriptionData.Prescription(0, "999998", 1001);
        pack28.setQuantity("28");
        pack28.setRepeat(2);
        pack28.setTakeMin(1f);
        pack28.setTakeMax(1f);
        pack28.setFrequencyCode("OD");
        pack28.setDuration("3");
        pack28.setDurationUnit("M");
        assertThat(RxUtil.coversAllFills(pack28)).isTrue();
    }

}
