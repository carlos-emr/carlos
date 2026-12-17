/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("Prescription utility diagnostic privacy")
class RxUtilPrivacyUnitTest extends CarlosUnitTestBase {
    private static final String CLINICAL_TEXT = "Take one tablet BID for private-fixture-condition";

    @Test
    void shouldKeepAnUnverifiedHeadingDuringRestRenewal_whenItsStrengthDiffersFromTheStoredProduct() {
        var drug = new io.github.carlos_emr.carlos.commn.model.Drug();
        drug.setBrandName("Synthetic medicine");
        drug.setDosage("250 mg");
        String written = "Synthetic medicine 500 mg\nTake as directed by the specialist";
        drug.setSpecial(written);
        assertThat(io.github.carlos_emr.carlos.prescription.util.RxUtil.trimSpecial(drug)).isEqualTo(written);
    }

    @Test
    @DisplayName("should preserve trimmed instructions without logging them when debug is enabled")
    void shouldPreserveInstructionsPrivately_whenTrimmingPrescription() {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setQuantity("12");
        rx.setRepeat(2);
        rx.setSpecial(CLINICAL_TEXT + " Qty: 12 Repeats: 2");
        try (LogCapture logs = LogCapture.forLogger(RxUtil.class)) {
            LogManager.getLogger(RxUtil.class).debug("privacy capture control");
            assertThat(RxUtil.trimSpecial(rx)).isEqualTo(CLINICAL_TEXT);
            rx.setQuantity("14");
            assertThat(RxUtil.trimSpecial(rx)).isEqualTo(rx.getSpecial());
            assertThat(logs.messages()).containsExactly("privacy capture control");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"7 dispense weekly", "1 inhaler", "1-2 bottles"})
    void shouldRemoveOnlyTheRenewedPrescriptionFooterMatchingBothStoredFields(String quantity) {
        var rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setQuantity(quantity);
        rx.setRepeat(2);
        String authored = "Use as directed\nPharmacy: Qty:" + quantity + " Repeats:2";
        for (String separator : new String[] {" ", "\n"}) {
            rx.setSpecial(authored + "\nQty:" + quantity + separator + "Repeats:2");
            assertThat(RxUtil.trimSpecial(rx)).isEqualTo(authored);
            rx.setSpecial(authored + "\nQty:" + quantity + separator + "Repeats:1");
            assertThat(RxUtil.trimSpecial(rx)).isEqualTo(rx.getSpecial());
        }
    }

    @Test
    void shouldReadFractionalBpmhFootersWithOrWithoutRecordedSpelling() {
        String directions = "Take as directed";
        for (String recorded : new String[] {null, ""}) {
            assertThat(RxUtil.stripDispensingTrailer(directions + "\nQty:1/2 bottle Repeats:0", recorded)).isEqualTo(directions);
        }
        assertThat(RxUtil.stripDispensingTrailer(directions + "\nQty:7 dispense weekly Repeats:0", "7"))
                .endsWith("Qty:7 dispense weekly Repeats:0");
        for (String stored : new String[] {"0.5", "1/2", "1 bottle", "0.5 box", "unknown"}) {
            assertThat(RxUtil.stripDispensingTrailer(directions + "\nQty:1/2 bottle Repeats:0", stored))
                    .endsWith("Qty:1/2 bottle Repeats:0");
        }
        assertThat(RxUtil.stripDispensingTrailer(directions + "\nQty:1/2 bottle Repeats:0", "0.50 bottle")).isEqualTo(directions);
        assertThat(RxUtil.findNDays(" D ")).isEqualTo(1d);
        assertThat(RxUtil.findNPerDay(" BID ")).isEqualTo(2d);
        assertThat(RxUtil.findNDays(null)).isZero();
        assertThat(RxUtil.findNPerDay(null)).isZero();
    }

    @Test
    void shouldPreserveAuthoredDispensingNotes_whenRenewalFooterOrNamesAppearInProse() {
        var rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setBrandName("Example");
        rx.setQuantity("1/2");
        rx.setUnitName("bottle");
        rx.setRepeat(2);
        String directions = "Do not take Example until reviewed.\nPharmacy: Qty:1/2 bottle Repeats:2";
        rx.setSpecial("Example\n" + directions + "\nQty:1/2 bottle Repeats:2");
        assertThat(RxUtil.trimSpecial(rx)).isEqualTo(directions);
        for (String footer : new String[]{"Qty:1/2 bottle Repeats:3", "Qty:1/2 tablet Repeats:2",
                "Qty:1/2 bottle; dispense weekly Repeats:2"}) {
            rx.setSpecial(directions + "\n" + footer);
            assertThat(RxUtil.trimSpecial(rx)).isEqualTo(directions + "\n" + footer);
        }
    }

    @Test
    @DisplayName("should preserve parsed dosing without logging instructions when debug is enabled")
    void shouldParseInstructionsPrivately_whenParsingPrescription() {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setSpecial("Take one tablet BID");
        try (LogCapture logs = LogCapture.forLogger(RxUtil.class)) {
            LogManager.getLogger(RxUtil.class).debug("privacy capture control");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEqualToIgnoringCase("BID");
            assertThat(logs.messages()).containsExactly("privacy capture control");
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    @DisplayName("should keep staged drugs private when legacy diagnostic APIs are called")
    void shouldKeepStagedDrugsPrivate_whenLegacyDiagnosticsAreCalled() {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "000000", 0);
        rx.setSpecial(CLINICAL_TEXT);
        assertThat(new RxPrescriptionData()).hasToString("RxPrescriptionData[protected]");
        RxSessionBean bean = mock(RxSessionBean.class);
        when(bean.getStashSize()).thenReturn(1);
        when(bean.getStashItem(0)).thenReturn(rx);
        try (LogCapture logs = LogCapture.forLogger(RxUtil.class)) {
            LogManager.getLogger(RxUtil.class).debug("privacy capture control");
            RxUtil.p(CLINICAL_TEXT);
            RxUtil.p("instruction", CLINICAL_TEXT);
            RxUtil.printStashContent(bean);
            assertThat(logs.messages()).containsExactly("privacy capture control");
            assertThat(bean.getStashItem(0).getSpecial()).isEqualTo(CLINICAL_TEXT);
        }
    }

    @Test
    @DisplayName("should strip legacy dispensing tokens linearly and keep previous instructions private")
    void shouldStripLegacyDispensingTokensLinearly_whenLoadingPreviousInstructions() {
        var drugDao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, "999998", 123);
        rx.setBrandName("Synthetic Drug");
        rx.setRegionalIdentifier("01234567");
        String longDigits = "0".repeat(25_000);
        when(drugDao.findByParameter("regional_identifier", "01234567", 123, "999998")).thenReturn(
                java.util.List.of(
                        new Object[]{"Synthetic Drug\nTake 1 tab BID Qty:30 tabs Repeats:2 Mitte:30d", "with food"},
                        new Object[]{"Synthetic Drug\nTake 1 tab BID Qty:" + longDigits + "! Repeats:0", ""}));

        var results = org.junit.jupiter.api.Assertions.assertTimeout(
                java.time.Duration.ofMillis(1000),
                () -> RxUtil.getPreviousInstructions(rx, 123, "999998"));

        // Both rows must come back stripped: the ordinary one alone would satisfy a contains()
        // check even if the long quantity kept its "Qty:" field.
        assertThat(results).extracting(m -> m.get("instruction"))
                .containsExactlyInAnyOrder("Take 1 tab BID", "Take 1 tab BID !");
    }

    @Test
    @DisplayName("should log only exception class when stash uniqueness check fails")
    void shouldLogOnlyExceptionClass_whenStashUniquenessCheckThrows() {
        RxSessionBean bean = mock(RxSessionBean.class);
        when(bean.getStashSize()).thenReturn(1);
        when(bean.getStashItem(0)).thenThrow(new IllegalStateException("private-stash-detail"));
        RxPrescriptionData.Prescription customRx = new RxPrescriptionData.Prescription(1, "999998", 123);
        customRx.setCustomName("Synthetic Custom");
        RxPrescriptionData.Prescription brandRx = new RxPrescriptionData.Prescription(2, "999998", 123);
        brandRx.setBrandName("Synthetic Brand");

        try (LogCapture logs = LogCapture.forLogger(RxUtil.class)) {
            assertThat(RxUtil.isRxUniqueInStash(bean, customRx)).isTrue();
            // One diagnostic per call: an empty or shorter list must not pass as "nothing leaked".
            assertThat(logs.messages()).hasSize(1);
            assertThat(RxUtil.isRxUniqueInStash(bean, brandRx)).isTrue();
            assertThat(logs.messages()).hasSize(2);
            assertThat(logs.messages())
                    .allSatisfy(msg -> assertThat(msg).contains("IllegalStateException").doesNotContain("private-stash-detail"));
        }
    }
}
