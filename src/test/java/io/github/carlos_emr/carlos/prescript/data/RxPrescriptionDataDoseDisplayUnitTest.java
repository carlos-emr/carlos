/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The structured dose (take 1-2) is shown on the Rx record, the Rx page's staging card, the BC
 * health passport forms and the VT form. It was rounded to three decimal places on the way, so a
 * stored 0.0625 read "0.062"; the Rx page then posted that text back as the dose (#6185).
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Structured dose display")
class RxPrescriptionDataDoseDisplayUnitTest extends CarlosUnitTestBase {

    private static RxPrescriptionData.Prescription prescription(float takeMin, float takeMax) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData().newPrescription("999998", 817263);
        rx.setBrandName("FAKE BRAND");
        rx.setTakeMin(takeMin);
        rx.setTakeMax(takeMax);
        rx.setFrequencyCode("BID");
        return rx;
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, -1})
    void shouldKeepTheLastExactDose_whenANewFractionHasANonpositiveDenominator(int denominator) {
        var card = new RxPrescriptionData.Prescription(0, "999998", 1001);
        card.setTakeMax(BigDecimal.ONE, BigDecimal.valueOf(3));

        assertThatThrownBy(() -> card.setTakeMax(BigDecimal.ONE, BigDecimal.valueOf(denominator)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Dose denominator must be positive");

        assertThat(card.getTakeMaxNumerator()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(card.getTakeMaxDenominator()).isEqualByComparingTo(BigDecimal.valueOf(3));
        assertThat(card.getTakeMax()).isEqualTo(1f / 3f);
    }

    @ParameterizedTest(name = "take {0}-{1} -> {2}")
    @CsvSource({
        "1, 1, 1",
        "0.5, 0.5, 0.5",
        "0.0625, 0.0625, 0.0625",
        "500, 500, 500",
        "1.0E7, 1.0E7, 10000000",
        "1, 2, 1-2",
        "0.5, 1, 0.5-1",
        "0.0625, 0.125, 0.0625-0.125"
    })
    @DisplayName("should show the stored dose in full on a prescription")
    void shouldShowStoredDose_forPrescription(float takeMin, float takeMax, String expected) {
        RxPrescriptionData.Prescription rx = prescription(takeMin, takeMax);

        assertThat(rx.getDosageDisplay()).isEqualTo(expected);
        assertThat(rx.getFullFrequency()).isEqualTo(expected + " BID");
        assertThat(rx.getRxDisplay()).startsWith("FAKE BRAND " + expected + " BID");
    }

    @Test
    void shouldShowWrittenUnits_whenAnInsulinDoseCannotBeConvertedIntoVials() {
        var rx = prescription(0, 0);
        rx.setDrugForm("SOLUTION");
        rx.setDosage("100 UNIT/ML");
        rx.setSpecial("20 units subcutaneously daily");
        RxUtil.instrucParser(rx);
        rx.setQuantity("1");
        rx.setUnitName("vial");

        assertThat(rx.getRxDisplay()).contains("20 units subcutaneously daily", "1 vial Qty")
                .doesNotContain(" 0 OD");
        assertThat(rx.getDosageDisplay()).isEqualTo("See Rx");
        assertThat(rx.getFullFrequency()).isEqualTo("See Rx");

        Drug recorded = new Drug();
        recorded.setTakeMin(rx.getTakeMin());
        recorded.setTakeMax(rx.getTakeMax());
        assertThat(recorded.getDosageDisplay()).isEmpty();
        recorded.setCdsDoseText("20 units");
        assertThat(recorded.getDosageDisplay()).isEqualTo("20 units");
    }

    @Test
    void shouldShowTheWrittenTaper_whenOnlyTheOpeningDoseIsStored() {
        var rx = prescription(0, 0);
        rx.setDrugForm("TABLET");
        rx.setDosage("5 MG");
        String taper = "40 mg daily x 3d, 30 mg daily x 3d, 20 mg daily x 3d, 10 mg daily x 3d, stop";
        rx.setSpecial(taper);
        RxUtil.instrucParser(rx);

        assertThat(rx.getTakeMax()).isEqualTo(8);
        assertThat(rx.getDuration()).isEqualTo("12");
        assertThat(rx.getRxDisplay()).contains(taper, "60 Qty").doesNotContain("8 OD 12 Days");
        assertThat(rx.getDosageDisplay()).isEqualTo("See Rx");
        assertThat(rx.getFullFrequency()).isEqualTo("See Rx");

        rx.setRepeat(1);
        rx.setSpecial("FAKE BRAND\n" + taper + "\nQty:60 Repeats:1");
        assertThat(rx.getRxDisplay()).isEqualTo("FAKE BRAND " + taper + "  60 Qty  Repeats: 1");
    }

    @Test
    void shouldPreserveWrittenDivisions_whenTheFrequencyRepresentsADailyTotal() {
        var rx = prescription(3, 3);
        rx.setSpecial("Take 300 mg/day in 3 divided doses x 10 days");
        rx.setFrequencyCode("OD");
        rx.setDuration("10");
        rx.setDurationUnit("D");
        rx.setPrn(true);
        assertThat(rx.getRxDisplay()).contains("in 3 divided doses x 10 days PRN").doesNotContain("3 OD");
    }

    @ParameterizedTest
    @CsvSource({"0.5, Week", "1.0, Week", "1.5, Weeks", "2.5, Weeks"})
    void shouldDisplayFractionalDuration_whenTheCourseIsWrittenInWeeks(String duration, String unit) {
        var rx = prescription(1f, 1f);
        rx.setDuration(duration);
        rx.setDurationUnit("W");
        assertThat(rx.getRxDisplay()).startsWith("FAKE BRAND 1 BID " + duration + " " + unit);
    }

    @Test
    @DisplayName("should omit missing or zero frequency, duration, and quantity in getRxDisplay")
    void shouldOmitMissingOrZeroFields_inRxDisplay() {
        var rx = new RxPrescriptionData().newPrescription("999998", 817263);
        rx.setBrandName("FAKE CREAM");
        rx.setTakeMin(0f);
        rx.setTakeMax(0f);
        rx.setFrequencyCode(null);
        rx.setDuration("0");
        rx.setDurationUnit("D");
        rx.setQuantity("0");
        rx.setRepeat(0);

        String display = rx.getRxDisplay();
        assertThat(display)
                .startsWith("FAKE CREAM")
                .doesNotContain("null")
                .doesNotContain("0 Day")
                .doesNotContain("0 Qty")
                .contains("Repeats: 0");
        assertThat(rx.getFullFrequency()).doesNotContain("null");

        rx.setDuration("null");
        rx.setQuantity(null);
        assertThat(rx.getRxDisplay())
                .doesNotContain("null")
                .doesNotContain("Day")
                .doesNotContain("Qty")
                .contains("Repeats: 0");
    }

    @Test
    @DisplayName("should give the Rx page the text that reads back as the stored dose")
    void shouldGiveTextThatReadsBack_forMinimumAndMaximumFields() {
        RxPrescriptionData.Prescription rx = prescription(0.0625f, 0.3125f);

        // The staging card renders these two strings and posts them back on blur.
        assertThat(rx.getTakeMinString()).isEqualTo("0.0625");
        assertThat(rx.getTakeMaxString()).isEqualTo("0.3125");
        assertThat(Float.parseFloat(rx.getTakeMinString())).isEqualTo(rx.getTakeMin());
        assertThat(Float.parseFloat(rx.getTakeMaxString())).isEqualTo(rx.getTakeMax());
    }

    @ParameterizedTest(name = "take {0}-{1} -> {2}")
    @CsvSource({
        "1, 1, 1",
        "0.0625, 0.0625, 0.0625",
        "1.0E7, 1.0E7, 10000000",
        "1, 2, 1-2",
        "0.0625, 0.125, 0.0625-0.125"
    })
    @DisplayName("should show the stored dose in full on the Rx record")
    void shouldShowStoredDose_forDrugRecord(float takeMin, float takeMax, String expected) {
        Drug drug = new Drug();
        drug.setTakeMin(takeMin);
        drug.setTakeMax(takeMax);

        assertThat(drug.getDosageDisplay()).isEqualTo(expected);
    }
}
