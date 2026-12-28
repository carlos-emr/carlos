/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a prescribing card does with its quantity when its directions give none: a number CARLOS filled in goes
 * away with a reason, a number the prescriber gave stays (#7327).
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("StagedSigCalculator")
class StagedSigCalculatorNoticeUnitTest {

    private static final String COUNTED = "Take 1 tablet BID x 7 days";
    private static final String NO_LENGTH = "Take 1 tablet BID";
    private static final String UNREADABLE = "Use as discussed";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private Prescription card;

    @BeforeEach
    void drawANewCardWithTheDefaultQuantity() {
        card = new Prescription(0, "999998", 1001);
        card.setSpecial("");
        card.suggestDefaultQuantity("30");
    }

    /** Reads new directions the way the card does. */
    private void read(String directions) {
        Prescription before = card.copyForCalculation();
        card.setSpecial(directions);
        RxUtil.instrucParser(card);
        StagedSigCalculator.settle(before, card);
    }

    private String notice() {
        return StagedSigNoticeFormatter.notice(card, request);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet BID x 7 days | 14 | ''",
            "Take 1 tablet BID          | 30 | Default quantity: no length of treatment.",
            "''                         | 30 | ''",
            "Use as discussed           | '' | Quantity not calculated: no clear dose.",
            "Take 1 tablet for 7 days   | '' | Quantity not calculated: no clear frequency.",
            "Take 1 tablet BID x 7 days. Do not take more than 1 tablet per day. | '' | Quantity not calculated: doses exceed the written maximum."})
    void shouldReplaceTheDefaultQuantity_whenDirectionsAreWritten(String directions, String quantity, String notice) {
        read(directions);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEqualTo(notice);
    }

    @Test
    void shouldWithdrawThePreviousCountAndBlockSave_whenDirectionsContradictAWarning() {
        card.setDrugForm("TABLET");
        read("Take 6 tablets once weekly x 4 weeks. NOT DAILY.");
        assertThat(card.getDispenseQuantityText()).isEqualTo("24");
        String conflict = "Take 6 tablets once daily x 4 weeks. NOT DAILY.";
        read(conflict);
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(conflict, card, request)).isNotBlank();

        RxUtil.applyQuantityText(card, "24");
        card.claimQuantity();
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(conflict, card, request)).isNotBlank();
    }

    @Test
    void shouldLeaveQuantityBlank_whenDirectionsAreDeletedOnACalculatedCard() {
        read(COUNTED);
        assertThat(card.getDispenseQuantityText()).isEqualTo("14");

        read("");

        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(notice()).isEmpty();

        // Deleting non-blank directions that had fallen back to the default also leaves quantity blank.
        read(NO_LENGTH);
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        read("");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldKeepTypedQuantityWithNotice_whenDirectionsCalculateAnotherCount() {
        RxUtil.applyQuantityText(card, "45");
        card.claimQuantity();

        read(COUNTED);

        assertThat(card.getDispenseQuantityText()).isEqualTo("45");
        assertThat(notice()).isEqualTo("Check the quantity: the directions come to 14.");
    }

    @Test
    void shouldKeepContradictingCarriedQuantity_andRecalculateOrEmptyMatchingRenewal() {
        // Carried inhaler: 1 does not match 120 -> stays with notice (Decision 11 / S11).
        Prescription inhaler = new Prescription(0, "999998", 1001);
        inhaler.setDrugForm("METERED DOSE AEROSOL");
        inhaler.setSpecial("Inhale 2 puffs BID x 30 days");
        inhaler.setQuantity("1");
        Prescription beforeInhaler = inhaler.copyForCalculation();
        inhaler.setSpecial("Inhale 2 puffs TID x 30 days");
        RxUtil.instrucParser(inhaler);
        StagedSigCalculator.settle(beforeInhaler, inhaler);
        assertThat(inhaler.getDispenseQuantityText()).isEqualTo("1");
        assertThat(StagedSigNoticeFormatter.notice(inhaler, request))
                .isEqualTo("Check the quantity: the directions come to 180.");

        // Carried renewal matching its own directions: recalculates with "was 14", empties when no count (Decision 11).
        Prescription renewal = new Prescription(0, "999998", 1001);
        renewal.setSpecial(COUNTED);
        renewal.setQuantity("14");
        Prescription beforeRenewal = renewal.copyForCalculation();
        renewal.setSpecial("Take 1 tablet BID x 10 days");
        RxUtil.instrucParser(renewal);
        StagedSigCalculator.settle(beforeRenewal, renewal);
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("20");
        assertThat(StagedSigNoticeFormatter.notice(renewal, request)).isEqualTo("Quantity updated (was 14).");

        Prescription renewalNoCount = new Prescription(0, "999998", 1001);
        renewalNoCount.setSpecial(COUNTED);
        renewalNoCount.setQuantity("14");
        Prescription beforeEmpty = renewalNoCount.copyForCalculation();
        renewalNoCount.setSpecial(UNREADABLE);
        RxUtil.instrucParser(renewalNoCount);
        StagedSigCalculator.settle(beforeEmpty, renewalNoCount);
        assertThat(renewalNoCount.getDispenseQuantityText()).isEmpty();
        assertThat(StagedSigNoticeFormatter.notice(renewalNoCount, request))
                .isEqualTo("Quantity not calculated: no clear dose.");
    }

    @Test
    void shouldWarn_whenCountedPrnOrWeighedDrugHasNoLength() {
        read("1 tab tid prn #45");
        assertThat(card.getDispenseQuantityText()).isEqualTo("45");
        assertThat(notice()).isEqualTo("No length of treatment: end date will be today.");

        Prescription cream = new Prescription(0, "999998", 1001);
        cream.setDrugForm("CREAM");
        cream.setSpecial("");
        cream.suggestDefaultQuantity("30");
        Prescription beforeCream = cream.copyForCalculation();
        cream.setSpecial("Apply bid, 60 g");
        RxUtil.instrucParser(cream);
        StagedSigCalculator.settle(beforeCream, cream);
        assertThat(cream.getDispenseQuantityText()).isEqualTo("60");
        assertThat(StagedSigNoticeFormatter.notice(cream, request))
                .isEqualTo("No length of treatment: end date will be today.");
    }

    @Test
    void shouldShowAReviewNoticeForAnEnteredAmount_whenTheProductWasChanged() {
        read(COUNTED);
        card.claimQuantity();
        card.recordProductChange(false);
        assertThat(notice()).contains("Check the dose and quantity");
        card.acceptParsedDirections();
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldGiveTheSameAnswer_forAnyOrderOfEdits() {
        read(COUNTED);
        read(UNREADABLE);
        assertThat(card.getDispenseQuantityText()).isEmpty();

        read(NO_LENGTH);
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");

        read(UNREADABLE);
        read(COUNTED);
        assertThat(card.getDispenseQuantityText()).isEqualTo("14");
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldStoreNoQuantity_whenTheFieldIsLeftBlank() {
        read(UNREADABLE);

        assertThat(card.getRecordedQuantity()).isNull();
        assertThat(card.getRecordedUnitName()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Use as discussed           | 45 | Check the quantity, not calculated: no clear dose.",
            "Take 1 tablet BID          | 45 | ''",
            "''                         | 45 | ''",
            "Take 1 tablet BID x 7 days | 14 | ''"})
    void shouldKeepATypedQuantity_whenDirectionsGiveNone(String directions, String quantity, String notice) {
        RxUtil.applyQuantityText(card, "45");

        read(directions);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEqualTo(notice);
    }

    @Test
    void shouldKeepTheDefaultNumber_whenThePrescriberTypedItAgain() {
        card.claimQuantity();

        read(UNREADABLE);

        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(notice()).startsWith("Check the quantity");
    }

    @ParameterizedTest
    @ValueSource(strings = {"30 g", "1 month", "2 bottles"})
    void shouldLeaveAQuantityWithAUnitAlone_whenDirectionsGiveNone(String quantity) {
        card.suggestDefaultQuantity(quantity);
        RxUtil.applyQuantityText(card, quantity);
        card.suggestQuantity(card.getQuantity());

        read(UNREADABLE);

        assertThat(card.getDispenseQuantityText()).isEqualTo(quantity);
        assertThat(notice()).isEmpty();
    }

    @Test
    void shouldNotRestoreAQuantity_whenTheCardStartedWithARecordedOne() {
        card = new Prescription(0, "999998", 1001);
        card.setQuantity("60");
        read(COUNTED);

        read(NO_LENGTH);

        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(notice()).isEqualTo("Quantity not calculated: no length of treatment.");
    }

    @Test
    void shouldLeaveTheFieldBlank_whenThePrescriberHasNoDefaultQuantity() {
        card.suggestDefaultQuantity("");

        read(NO_LENGTH);

        assertThat(card.getDispenseQuantityText()).isEmpty();
    }

    @Test
    void shouldSayNothing_forACustomNote() {
        card.setCustomNote(true);

        read(UNREADABLE);

        assertThat(notice()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(NoQuantityReason.class)
    void shouldFitEveryReasonOnOneLine_inEveryLanguage(NoQuantityReason reason) {
        card.leaveQuantityBlank();
        card.setNoQuantityReason(reason, "");

        for (String language : new String[] {"en", "es", "fr", "pl", "pt-BR"}) {
            request.removeHeader("Accept-Language");
            request.addHeader("Accept-Language", language);
            assertThat(notice()).as("%s in %s", reason, language)
                    .doesNotContain("{0}", "WriteScript.").endsWith(".").hasSizeBetween(20, 90);
        }
    }

    @Test
    void shouldSuggestExactDecimalVolumeWithoutSettingUnitName_andShowAtMostNotice() {
        card.setDrugForm("SUSPENSION");
        card.setDosage("160.0mg/5.0ml");
        read("7.5 mL q4-6h prn, max 5 doses/day x 3 days");

        assertThat(card.getQuantity()).isEqualTo("112.5");
        assertThat(card.getUnitName()).isNull();
        assertThat(notice()).isEqualTo("At most 112.5 mL (as needed).");
    }

    @Test
    void shouldShowSkippedDosingWordsNotice_whenMeaningfulRemarkWasSetAside() {
        read("Take 1 tab BID x 7 days. Check BP twice weekly");

        assertThat(card.getQuantity()).isEqualTo("14");
        assertThat(notice()).isEqualTo("Not counted: \u201cCheck BP twice weekly\u201d.");
    }

    @Test
    void shouldLocalizeEveryClarificationAndPolicyMessage_inEveryLanguage() {
        for (String language : new String[] {"en", "es", "fr", "pl", "pt-BR"}) {
            request.removeHeader("Accept-Language");
            request.addHeader("Accept-Language", language);
            for (io.github.carlos_emr.carlos.prescript.sig.SigClarification clarification
                    : io.github.carlos_emr.carlos.prescript.sig.SigClarification.values()) {
                assertThat(RxUtil.clarificationMessage(clarification, request))
                        .as("%s in %s", clarification, language)
                        .isNotBlank()
                        .doesNotContain("WriteScript.");
            }
            java.util.List<String> violations = new java.util.ArrayList<>();
            io.github.carlos_emr.carlos.prescript.util.RxInstructionPolicy
                    .applyStJoesPolicy("Take 10 U daily", violations, request);
            assertThat(violations).as("stjoes in %s", language).hasSize(1);
            assertThat(violations.get(0)).doesNotContain("{0}", "{1}", "WriteScript.").contains("U");
        }
        request.removeHeader("Accept-Language");
        request.addHeader("Accept-Language", "fr");
        assertThat(RxUtil.clarificationMessage(io.github.carlos_emr.carlos.prescript.sig.SigClarification.OD, request))
                .contains("\u0153il droit");
    }

    @Test
    void shouldShowPreviousQuantityNotice_whenRenewalWithoutDurationGainsDuration() {
        Prescription renewal = new Prescription(0, "999998", 1001);
        renewal.setBrandName("METFORMIN 500MG TAB");
        renewal.setDrugForm("TABLET");
        renewal.setSpecial("METFORMIN 500MG TAB\nTake 1 tablet daily\nQty:30 Repeats:0");
        renewal.setQuantity("30");
        renewal.markIssuedRenewal();
        card = renewal;

        read("Take 1 tablet daily x 14 days");

        assertThat(card.getDispenseQuantityText()).isEqualTo("14");
        assertThat(notice()).isEqualTo("Quantity updated (was 30).");
    }
}
