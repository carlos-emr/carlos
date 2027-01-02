/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.data.StagedSig.QuantityOrigin;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * State-machine invariant tests for {@link StagedSig} and {@link StagedSigCalculator} against the
 * real {@code SigParser} across all card start states and edit sequences (#7327).
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("StagedSig and StagedSigCalculator state machine")
class StagedSigStateMachineUnitTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private static Prescription newTabletCard(String brand, String strength, String defaultQty) {
        Prescription rx = new Prescription(0, "999998", 1001);
        rx.setBrandName(brand);
        rx.setDrugForm("TABLET");
        rx.setDosage(strength);
        rx.setSpecial("");
        if (defaultQty != null) {
            rx.suggestDefaultQuantity(defaultQty);
        }
        return rx;
    }

    private static Prescription editDirections(Prescription card, String directions) {
        Prescription copy = card.copyForCalculation();
        StagedSigCalculator.applyDirectionsEdit(card, copy, directions, false);
        card.applyCalculation(copy, card.getCalculationSequence() + 1);
        return card;
    }

    private static Prescription editQuantity(Prescription card, String quantity) {
        Prescription copy = card.copyForCalculation();
        StagedSigCalculator.applyQuantityEdit(copy, quantity);
        card.applyCalculation(copy, card.getCalculationSequence() + 1);
        return card;
    }

    @Test
    void shouldUseElapsedDays_whenAQuantityCompletesAnOverlappingSchedule() {
        Prescription card = newTabletCard("TEST", "10 mg", null);
        editDirections(card, "1 tab each morning days 1-3. Also 1 at night days 2-4 then 1 tab daily");
        editQuantity(card, "10");
        assertThat(card.getDuration()).isEqualTo("8");
        assertThat(card.getDurationUnit()).isEqualTo("D");
    }

    @Test
    void shouldClearAConflictingCatalogueSuggestion_andKeepAManualQuantityOnReselection() {
        Prescription card = newTabletCard("Lasix", "40 mg", null);
        card.setGenericName("Furosemide");
        String dose = " 1 tablet daily x 7 days";
        editDirections(card, "Furosemide" + dose);
        assertThat(card.getDispenseQuantityText()).isEqualTo("7");
        editDirections(card, "Norvasc" + dose);
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getTakeMax()).isZero();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).contains("Norvasc");
        editQuantity(card, "9");
        Prescription changed = StagedSigCalculator.applyProductChange(card, "Norvasc");
        assertThat(changed.getDispenseQuantityText()).isEqualTo("9");
        assertThat(changed.getSpecial()).contains("Norvasc");
        assertThat(changed.getTakeMax()).isEqualTo(1);
    }

    @Test
    void shouldClearAStaleSupplyAndPreserveManualUnits_whenTheProductEvidenceChanges() {
        Prescription card = newTabletCard("Coversyl", "5 mg", null);
        String dose = " 5 milligrammes 1 comprimé le matin pendant 3 mois";
        editDirections(card, "Coversyl" + dose);
        assertThat(card.getDispenseQuantityText()).isEqualTo("90");
        editDirections(card, "Corvasal Coversyl" + dose);
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getTakeMax()).isZero();
        assertThat(card.getFrequencyCode()).isEmpty();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).contains("Corvasal Coversyl");
        editQuantity(card, "90");
        Prescription selected = StagedSigCalculator.applyProductChange(card, "Corvasal 5 mg");
        assertThat(selected.getDispenseQuantityText()).isEqualTo("90");
        assertThat(selected.getTakeMin()).isZero();

        Prescription liquid = newTabletCard("Risperdal", "1 mg/ml", null);
        liquid.setDrugForm("ORAL SOLUTION");
        String label = "flacon de 60 ml 1 ml par jour pendant 3 semaines";
        editDirections(liquid, label);
        assertThat(liquid.getDispenseQuantityText()).isEqualTo("21");
        editQuantity(liquid, "1 bottle");
        editDirections(liquid, label.replace("3 semaines", "4 semaines"));
        assertThat(liquid.getDispenseQuantityText()).isEqualTo("1 bottle");
        assertThat(liquid.getTakeMax()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheSaveDecisionIndependent_whenAManualAmountReplacesAScopedCalculation() {
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        String directions = "1 drop per eye BID x 1 day. Maximum 2 gouttes par œil par jour";
        editDirections(drops, directions);
        assertThat(drops.getDispenseQuantityText()).isEqualTo("4");
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(directions, drops, request)).isNull();
        String total = directions.replace("par œil ", "");
        editDirections(drops, total);
        assertThat(drops.getDispenseQuantityText()).isEmpty();
        editQuantity(drops, "6");
        assertThat(drops.getDispenseQuantityText()).isEqualTo("6");
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(total, drops, Locale.FRENCH))
                .contains("nombre total de gouttes");
        String disputed = "Maximum 2 gouttes par œil\tpar jour";
        String shared = "2 drops split between both eyes BID x 1 day. " + disputed;
        editDirections(drops, shared);
        assertThat(drops.getSpecial()).isEqualTo(shared);
        assertThat(drops.getDispenseQuantityText()).isEqualTo("6");
        assertThat(StagedSigNoticeFormatter.notice(drops, Locale.FRENCH)).contains("« " + disputed + " »");
        assertThat(StagedSigNoticeFormatter.notice(drops, Locale.ENGLISH)).contains("“" + disputed + "”");
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(shared, drops, request)).isNull();
    }

    @Test
    void shouldKeepTheWrittenSteps_whenParsingMultiStepDirections() {
        for (String text : new String[]{"1 tab each morning days 1-3. Also 1 at night days 2-4",
                "1 tablet daily x 2 days then 2 on day 3. Max 2 tablets per phase",
                "1 comprimé matin midi et soir le premier jour puis 1 comprimé matin et soir le deuxième jour "
                        + "puis à partir du troisième jour 1 comprimé par jour pour un total de 10 jours"}) {
            Prescription card = newTabletCard("TEST", "10 mg", null);
            editDirections(card, text);
            String quantity = card.getDispenseQuantityText();
            assertThat(card.getSpecial()).isEqualTo(text);
            assertThat(card.getDispenseQuantityText()).isEqualTo(quantity).isNotBlank();
        }
    }

    @Test
    void shouldKeepASeparateInitialFill_whenTheRenewalTextChanges() {
        Prescription card = newTabletCard("Montelukast", "4 mg", null);
        card.setDrugForm("SACHET");
        editDirections(card, "1 sachet le soir 1 mois à renouveler 1 fois");
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        editDirections(card, "1 sachet le soir 1 mois à renouveler 3 fois");
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(card.getDurationUnit()).isEqualTo("M");
        assertThat(card.getDuration()).isEqualTo("1");
        assertThat(card.getRepeat()).isZero();
    }

    @Test
    void shouldKeepTheTimeBasedMitte_whenRenewingWithADailyRange() {
        Prescription renewal = newTabletCard("PERCOCET", "5 mg/325 mg", null);
        renewal.setSpecial("Percocet 1 tab po 6 times per day - may release today");
        renewal.setQuantity("7");
        renewal.setUnitName("days");
        renewal.markIssuedRenewal();
        editDirections(renewal, "Percocet 1-2 tab po q4 times per day mitte 7 days");

        assertThat(renewal.getFrequencyCode()).isEqualTo("QID");
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("7 days");
        assertThat(renewal.getDuration()).isEqualTo("7");
        assertThat(renewal.getTakeMin()).isEqualTo(1);
        assertThat(renewal.getTakeMax()).isEqualTo(2);
    }

    @Test
    void shouldReplaceTheCarriedCountButRespectAManualCount_whenMitteHasAReleaseInterval() {
        String written = "Percocet 1 tab po 4 times per day, mitte 30 days q28 days";
        Prescription renewal = newTabletCard("PERCOCET", "5 mg/325 mg", null);
        renewal.setSpecial("Percocet 1-2 tab po q6times per day prn");
        renewal.setQuantity("240");
        renewal.markIssuedRenewal();
        editDirections(renewal, written);

        assertThat(renewal.getSpecial()).isEqualTo(written);
        assertThat(renewal.getFrequencyCode()).isEqualTo("QID");
        assertThat(renewal.getPrn()).isFalse();
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("120");
        assertThat(renewal.getDuration()).isEqualTo("30");
        assertThat(renewal.isDurationEstimatedFromQuantity()).isFalse();
        assertThat(StagedSigNoticeFormatter.notice(renewal, request)).isEqualTo("Quantity updated (was 240).");

        editQuantity(renewal, "150");
        editDirections(renewal, written + ".");
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("150");
        assertThat(renewal.getDuration()).isEqualTo("30");
        assertThat(StagedSigNoticeFormatter.notice(renewal, request)).contains("120");
    }

    @Test
    void shouldEnforceNewCardQuantityOwnershipInvariants_acrossDirectionsAndQuantityEdits() {
        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);

        // Countable directions replace the default with a suggested quantity and clear any notice.
        editDirections(card, "Take 1 tab PO BID x 10 days");
        assertThat(card.getDispenseQuantityText()).isEqualTo("20");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isEmpty();

        // Directions lacking only a length fall back to the default quantity with a default notice.
        editDirections(card, "Take 1 tab PO BID");
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(card.getDuration()).isEqualTo("15");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(StagedSigNoticeFormatter.notice(card, request)).contains("Default quantity");

        // Uncountable directions clear a CARLOS-owned quantity without restoring the default.
        editDirections(card, "Use as discussed");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        assertThat(StagedSigNoticeFormatter.notice(card, request)).contains("Quantity not calculated");

        // Deleting directions leaves quantity blank and notice empty (never restores default 30).
        editDirections(card, "");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isEmpty();

        // Typing a quantity claims ownership; subsequent countable directions preserve it with a notice.
        editQuantity(card, "45");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        editDirections(card, "Take 1 tab PO BID x 10 days");
        assertThat(card.getDispenseQuantityText()).isEqualTo("45");
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isEqualTo("Check the quantity: the directions come to 20.");

        // Explicitly clearing a quantity keeps it blank and typed even after later no-length directions.
        editQuantity(card, "");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        editDirections(card, "Take 1 tab PO BID");
        assertThat(card.getDispenseQuantityText()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"'',", "0,0"})
    void shouldPreserveExplicitZeroOrClear_whenNewDirectionsProvideACount(String entered, String recorded) {
        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        editQuantity(card, entered);
        editQuantity(card, entered); // A second submission echoes the prescriber's choice.

        editDirections(card, "Take 1 tab PO BID x 10 days");

        assertThat(card.isQuantityTyped()).isTrue();
        assertThat(card.getDispenseQuantityText()).isEqualTo(entered);
        assertThat(card.getRecordedQuantity()).isEqualTo(recorded);
        assertThat(card.getDirectionsCountedQuantity()).isEqualTo("20");
    }

    @Test
    void shouldResumeSuggestions_whenPageOnlyAcknowledgesAnAutomaticallyClearedQuantity() {
        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        editDirections(card, "Use as discussed");
        editQuantity(card, "");

        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        editDirections(card, "Take 1 tab PO BID x 10 days");

        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(card.getDispenseQuantityText()).isEqualTo("20");
    }

    @ParameterizedTest
    @CsvSource({
            "Inhale 2 puffs TID",
            "Inhale 1 puff daily x 1 day",
            "Inhale 2 puffs BID x 7 days"
    })
    void shouldKeepCarriedInhalerCount_whenEditingDirectionsInStages(String interim) {
        Prescription renewal = new Prescription(0, "999998", 1001);
        renewal.setBrandName("SALBUTAMOL");
        renewal.setDrugForm("METERED DOSE AEROSOL");
        renewal.setSpecial("SALBUTAMOL\nInhale 2 puffs BID x 30 days\nQty:1 Repeats:2");
        renewal.setQuantity("1");
        renewal.setRepeat(2);
        renewal.markIssuedRenewal();

        editDirections(renewal, interim);
        editDirections(renewal, "Inhale 2 puffs TID x 14 days");

        assertThat(renewal.getDispenseQuantityText()).isEqualTo("1");
        assertThat(renewal.getDirectionsCountedQuantity()).isEqualTo("84");
        assertThat(renewal.isQuantityTyped()).isFalse();
        editQuantity(renewal, "2");
        editDirections(renewal, "Inhale 2 puffs TID x 7 days");
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("2");
        assertThat(renewal.isQuantityTyped()).isTrue();
    }

    @Test
    void shouldDistinguishMatchingAndContradictingRenewals_andLeaveCustomNotesUntouched() {
        // Matching renewal: carried 14 matches BID x 7d -> recalculates on edit, empties on uncountable.
        Prescription renewal = newTabletCard("METFORMIN", "500 mg", null);
        renewal.setSpecial("Take 1 tab PO BID x 7 days");
        renewal.setQuantity("14");
        assertThat(renewal.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);

        editDirections(renewal, "Take 1 tab PO BID x 14 days");
        assertThat(renewal.getDispenseQuantityText()).isEqualTo("28");
        assertThat(StagedSigNoticeFormatter.notice(renewal, request)).isEqualTo("Quantity updated (was 14).");

        // Contradicting renewal (inhaler carried as 1): stays 1 with a directions-come-to notice.
        Prescription inhaler = new Prescription(0, "999998", 1001);
        inhaler.setBrandName("SALBUTAMOL");
        inhaler.setDrugForm("METERED DOSE AEROSOL");
        inhaler.setSpecial("Inhale 2 puffs BID x 30 days");
        inhaler.setQuantity("1");
        editDirections(inhaler, "Inhale 2 puffs TID x 30 days");
        assertThat(inhaler.getDispenseQuantityText()).isEqualTo("1");
        assertThat(StagedSigNoticeFormatter.notice(inhaler, request))
                .isEqualTo("Check the quantity: the directions come to 180.");

        // Custom note: settlement and notice are always no-ops.
        Prescription note = new Prescription(0, "999998", 1001);
        note.setCustomNote(true);
        editDirections(note, "Custom clinical memo");
        assertThat(StagedSigNoticeFormatter.notice(note, request)).isEmpty();
    }

    @Test
    void shouldRequireStrengthAndProtectOverrides_acrossProductChanges() {
        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        editDirections(card, "Take 1000 mg PO BID x 7 days");
        assertThat(card.getDispenseQuantityText()).isEqualTo("28");

        // Renaming to a custom product without strength loses known strength -> withholds quantity.
        Prescription renamed = StagedSigCalculator.applyProductChange(card, "Custom Metformin");
        assertThat(renamed.isKnownStrengthRequired()).isTrue();
        assertThat(renamed.hasChangedProduct()).isTrue();
        assertThat(renamed.getDispenseQuantityText()).isEmpty();
        assertThat(renamed.getNoQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH_UNKNOWN);

        // Renaming to a custom product with explicit strength recalculates cleanly.
        Prescription withStrength = StagedSigCalculator.applyProductChange(renamed, "Custom Metformin 1000 mg");
        assertThat(withStrength.getDispenseQuantityText()).isEqualTo("14");

        // A prescriber-typed quantity is never overwritten by a product rename, and gets a review notice.
        editQuantity(card, "60");
        Prescription renamedTyped = StagedSigCalculator.applyProductChange(card, "Custom Metformin 1000 mg");
        assertThat(renamedTyped.getDispenseQuantityText()).isEqualTo("60");
        assertThat(StagedSigNoticeFormatter.notice(renamedTyped, request)).contains("Product changed");
    }

    @Test
    void shouldQualifyVariableSupply_withoutClaimingAsNeededUse() {
        Prescription card = newTabletCard("TABLET", "100 mg", "30");
        editDirections(card, "1 tablet daily x 4 weeks. If dizzy, skip weekends.");
        assertThat(card.getPrn()).isFalse();
        assertThat(card.getDispenseQuantityText()).isEqualTo("28");
        assertThat(StagedSigNoticeFormatter.notice(card, Locale.ENGLISH))
                .contains("At most 28").doesNotContain("as needed");
        assertThat(StagedSigNoticeFormatter.notice(card, Locale.FRENCH))
                .contains("Au plus 28").doesNotContain("au besoin");
    }

    @Test
    void shouldKeepManualQuantityAndSourceText_whenAnUnresolvedChangeReplacesADividedDose() {
        Prescription card = newTabletCard("TABLET", "100 mg", "30");
        editDirections(card, "300 mg/day in 3 divided doses x 10 days");
        assertThat(card.getTakeMax()).isZero();
        assertThat(card.getFrequencyCode()).isEmpty();
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        editQuantity(card, "24");
        String written = "Prendre 1 comprimé par jour pendant 4 semaines. Arrêter aujourd’hui.";
        editDirections(card, written);
        assertThat(card.getSpecial()).isEqualTo(written);
        assertThat(card.getDispenseQuantityText()).isEqualTo("24");
        assertThat(StagedSigNoticeFormatter.notice(card, Locale.FRENCH)).contains("Arrêter aujourd’hui");
    }

    @Test
    void shouldShowAtMostNotice_forStrengthCappedPrnDirections() {
        Prescription card = newTabletCard("TYLENOL", "500 mg", "30");
        editDirections(card, "Take 500 mg-1 g PO q4-6h prn, max 3 g/day x 10 days");

        assertThat(card.getDispenseQuantityText()).isEqualTo("60");
        assertThat(card.isQuantityAtMost()).isTrue();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).contains("60");
    }

    @Test
    void shouldReportSaveBlockers_forAmbiguousEyeDirectionsOnDirectSavePaths() {
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        drops.setSpecial("1 drop OD x 30 days");

        String blocker = StagedSigNoticeFormatter.saveBlockerMessage(drops.getSpecial(), drops, request);
        assertThat(blocker).isNotBlank();

        String clear = StagedSigNoticeFormatter.saveBlockerMessage("1 drop left eye daily x 30 days", drops, request);
        assertThat(clear).isNull();
    }

    @Test
    void shouldLocalizeInitialPolicyNotice_andExemptUnchangedCarriedRenewalsAndCustomNotes() {
        MockHttpServletRequest french = new MockHttpServletRequest();
        french.addHeader("Accept-Language", "fr");

        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        drops.setSpecial("1 drop OD x 30 days");
        StagedSigCalculator.applyStagedInstructions(drops, drops.getSpecial());

        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(drops, french))
                .anySatisfy(msg -> assertThat(msg).contains("\u0153il droit"));
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(drops, french)).contains("\u0153il droit");
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(drops, (jakarta.servlet.ServletRequest) null)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(drops, (java.util.Locale) null)).isNotEmpty();

        // Favorites and plain retained structured directions are NOT exempt from S19 policy notices.
        drops.retainStructuredDirections();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(drops, french)).contains("\u0153il droit");

        // S19: an unchanged renewal from an issued prescription (calculationSequence == 0) is exempt until edited.
        drops.markIssuedRenewal();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(drops, french)).isEmpty();
        drops.advanceCalculationSequence();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(drops, french)).contains("\u0153il droit");

        Prescription note = new Prescription(0, "999998", 1001);
        note.setCustomNote(true);
        note.setSpecial("1 drop OD x 30 days");
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(note, french)).isEmpty();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(note, french)).isEmpty();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(null, french)).isEmpty();
    }

    @Test
    void shouldMapCommonDrugFormsToAdministrationUnits_forLegacyRedraw() {
        assertThat(StagedSigCalculator.administrationUnit("TABLET")).isEqualTo("Tabs");
        assertThat(StagedSigCalculator.administrationUnit("CAPLET")).isEqualTo("Tabs");
        assertThat(StagedSigCalculator.administrationUnit("CAPSULE")).isEqualTo("Caps");
        assertThat(StagedSigCalculator.administrationUnit("SOFTGEL")).isEqualTo("Caps");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC SOLUTION")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("OTIC DROPS")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC SUSPENSION")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC EMULSION")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC SOLUTION, GEL FORMING")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("ORAL SUSPENSION")).isEqualTo("mL");
        assertThat(StagedSigCalculator.administrationUnit("SOLUTION")).isEqualTo("mL");
        assertThat(StagedSigCalculator.administrationUnit("TRANSDERMAL PATCH")).isEqualTo("Patch");
        assertThat(StagedSigCalculator.administrationUnit("METERED DOSE AEROSOL")).isEqualTo("Puffs");
        assertThat(StagedSigCalculator.administrationUnit("POWDER (METERED DOSE)")).isEqualTo("Puffs");
        assertThat(StagedSigCalculator.administrationUnit("INHALATION SOLUTION")).isEqualTo("Puffs");
        assertThat(StagedSigCalculator.administrationUnit("AEROSOL, SOLUTION")).isEqualTo("Puffs");
        assertThat(StagedSigCalculator.administrationUnit("NASAL SPRAY")).isEqualTo("Sprays");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC SPRAY")).isEqualTo("Sprays");
        assertThat(StagedSigCalculator.administrationUnit("NASAL SPRAY, SUSPENSION")).isEqualTo("Sprays");
        assertThat(StagedSigCalculator.administrationUnit("SUPPOSITORY")).isEqualTo("Supp");
        assertThat(StagedSigCalculator.administrationUnit("CREAM")).isEqualTo("gm");
    }

    @Test
    void shouldFailClosedOnAmbiguousAndExcludedDrugForms_forLegacyRedraw() {
        assertThat(StagedSigCalculator.administrationUnit("CUSTOM COMPOUND")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit(null)).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC GEL")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC OINTMENT")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("OTIC OINTMENT")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC INSERT")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC STRIP")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("SOLUTION FOR INJECTION")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("POWDER FOR INJECTION")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("POWDER")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("CREAM (VAGINAL)")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("TOPICAL SPRAY")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("TOPICAL AEROSOL")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("LOTION")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("CAPSULE FOR INHALATION")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("ANTIBIOTIC TABLET")).isEqualTo("Tabs");
        assertThat(StagedSigCalculator.administrationUnit("PROBIOTIC CAPSULE")).isEqualTo("Caps");
        assertThat(StagedSigCalculator.administrationUnit("NARCOTIC")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit("ANTIPSYCHOTIC")).isEmpty();
    }

    @Test
    void shouldNormalizeNullStagedSigComponents_andFormatAtMostNotice() {
        StagedSig.QuantityFeedback normalizedFeedback = new StagedSig.QuantityFeedback(
                null, null, null, false, null, null, null);
        assertThat(normalizedFeedback.unreadDirections()).isEmpty();
        assertThat(normalizedFeedback.skippedDirections()).isEmpty();
        assertThat(normalizedFeedback.directionsCountedQuantity()).isEmpty();

        Prescription atMostAndSkipped = newTabletCard("HYDROMORPHONE", "1 mg", null);
        atMostAndSkipped.suggestQuantity("20");
        atMostAndSkipped.setCalculationDetails("", true, "check BP twice weekly");
        assertThat(StagedSigNoticeFormatter.notice(atMostAndSkipped, request)).contains("20").contains("check BP");
    }

    @Test
    void shouldHonorCustomNotesAndCatalogRoutes() {
        // Custom note settlement keeps route and quantity empty.
        Prescription note = newTabletCard("NOTE", "", null);
        note.setCustomNote(true);
        note.setRoute("null");
        StagedSigCalculator.applyStagedInstructions(note, "");
        assertThat(note.getRoute()).isEmpty();
        StagedSigCalculator.applyQuantityEdit(note, "null");
        assertThat(note.getDispenseQuantityText()).isEmpty();

        // Clearing route when updated directions omit route + RxUtil null/routeHint helper coverage.
        Prescription withRoute = newTabletCard("METFORMIN", "500 mg", null);
        withRoute.setRoute("PO");
        StagedSigCalculator.applyStagedInstructions(withRoute, "Take 1 tab daily x 7 days");
        assertThat(withRoute.getRoute()).isEmpty();

        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit((Prescription) null)).isEmpty();
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.hasKnownProductStrength(null)).isFalse();
        Prescription oticAndEye = new Prescription(0, "999998", 1001);
        oticAndEye.setDrugForm("SOLUTION");
        oticAndEye.recordCatalogRouteIfOrgan("OPHTHALMIC OTIC");
        oticAndEye.setAtcCode("S03CA04");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(oticAndEye)).isEqualTo("Drops");
        Prescription oticOnly = new Prescription(0, "999998", 1001);
        oticOnly.setDrugForm("SOLUTION");
        oticOnly.recordCatalogRouteIfOrgan("OTIC");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(oticOnly)).isEqualTo("Drops");
    }

    @Test
    void shouldPreserveCatalogRouteAcrossStaging_andClearCatalogRouteOnProductChange() {
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOPTIC");
        drops.setDrugForm("SOLUTION");
        drops.setRoute("OPHTHALMIC");
        drops.recordCatalogRouteIfOrgan("OPHTHALMIC/OTIC");

        assertThat(drops.getCatalogRoute()).isEqualTo("ophthalmic otic");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(drops)).isEqualTo("Drops");

        // Staging parsed directions updates the parsed route without wiping the DrugRef catalog route hint.
        StagedSigCalculator.applyStagedInstructions(drops, "1 drop left eye daily x 30 days");
        assertThat(drops.getCatalogRoute()).isEqualTo("ophthalmic otic");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(drops)).isEqualTo("Drops");

        // Changing to a custom product clears the previous product's catalog route so "Drops" never leaks.
        Prescription renamed = StagedSigCalculator.applyProductChange(drops, "Custom Ibuprofen");
        assertThat(renamed.getCatalogRoute()).isEmpty();
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(renamed)).isEmpty();
    }

    @Test
    void shouldNotLatchCatalogRouteFromSetRoute_orMatchWordsEndingInOtic() {
        Prescription edited = new Prescription(0, "999998", 1001);
        edited.setDrugForm("SOLUTION");
        edited.setRoute("OPHTHALMIC");
        edited.setRoute("PO");

        assertThat(edited.getCatalogRoute()).isEmpty();
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(edited)).isEqualTo("mL");

        Prescription antibiotic = new Prescription(0, "999998", 1001);
        antibiotic.setDrugForm("SOLUTION");
        antibiotic.recordCatalogRouteIfOrgan("ANTIBIOTIC NARCOTIC");
        assertThat(antibiotic.getCatalogRoute()).isEmpty();
        antibiotic.setCatalogRoute("ANTIBIOTIC NARCOTIC");
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.administrationUnit(antibiotic)).isEqualTo("mL");

        assertThat(RxPrescriptionData.extractOrganCatalogRoute("OPHTHALMIC")).isEqualTo("ophthalmic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("OTIC")).isEqualTo("otic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("OPHTHALMIC/OTIC")).isEqualTo("ophthalmic otic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("ANTIBIOTIC")).isEmpty();
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("NARCOTIC")).isEmpty();
    }

    @Test
    void shouldEnforcePolicyChecksOnFavorites_andExemptOnlyUnchangedIssuedRenewals() {
        Prescription favorite = new Prescription(0, "999998", 1001);
        favorite.setBrandName("TIMOLOL");
        favorite.setDrugForm("OPHTHALMIC SOLUTION");
        favorite.setSpecial("1 drop OD x 30 days");
        favorite.markFavoriteTemplate();
        StagedSigCalculator.applyStagedInstructions(favorite, favorite.getSpecial());

        assertThat(favorite.hasCarriedDirections()).isTrue();
        assertThat(favorite.getCalculationSequence()).isZero();
        assertThat(favorite.isUnchangedIssuedRenewal()).isFalse();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(favorite, request)).isNotBlank();
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(favorite.getSpecial(), favorite, request)).isNotBlank();

        // An issued renewal at seq == 0 is exempt, but renaming the product revokes the exemption immediately.
        Prescription renewal = new Prescription(0, "999998", 1001);
        renewal.setBrandName("TIMOLOL");
        renewal.setDrugForm("OPHTHALMIC SOLUTION");
        renewal.setSpecial("1 drop OD x 30 days");
        renewal.markIssuedRenewal();
        StagedSigCalculator.applyStagedInstructions(renewal, renewal.getSpecial());
        assertThat(renewal.isUnchangedIssuedRenewal()).isTrue();
        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(renewal, request)).isEmpty();

        Prescription renamedRenewal = StagedSigCalculator.applyProductChange(renewal, "Custom Timolol");
        assertThat(renamedRenewal.isUnchangedIssuedRenewal()).isFalse();
    }

    @Test
    void shouldSurfaceEyeClarificationOnUnparsedCarriedFavorite_acrossEnglishFrenchAndNullLocale() {
        RxPrescriptionData.Favorite savedFavorite = new RxPrescriptionData.Favorite(
                1, "999998", "Timolol Eye Fav", "TIMOLOL", "", "",
                1f, 1f, "OD", "30", "D", "1", 0, false, false,
                "TIMOLOL 0.5%\n1 drop OD x 30 days\nQty:1",
                "timolol", "S01ED01", "", "", "bottle", "Instill", "OPHTHALMIC", "OPHTHALMIC SOLUTION",
                false, "0.5%");
        Prescription stagedFavorite = new RxPrescriptionData().newPrescription("999998", 1001, savedFavorite);
        stagedFavorite.setSpecial(io.github.carlos_emr.carlos.prescript.util.RxUtil.trimSpecial(stagedFavorite));

        assertThat(stagedFavorite.getCardOrigin()).isEqualTo(StagedSig.CardOrigin.FAVORITE_TEMPLATE);
        assertThat(stagedFavorite.hasCarriedDirections()).isTrue();
        assertThat(stagedFavorite.getCalculationSequence()).isZero();
        assertThat(stagedFavorite.getClarifications()).isEmpty();
        assertThat(stagedFavorite.getCatalogRoute()).isEqualTo("ophthalmic");

        assertThat(StagedSigNoticeFormatter.initialPolicyNotice(stagedFavorite, request)).isNotBlank();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, Locale.ENGLISH)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, Locale.FRENCH)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, (Locale) null)).isNotEmpty();
        assertThat(StagedSigNoticeFormatter.saveBlockerMessage(stagedFavorite.getSpecial(), stagedFavorite, request))
                .isNotBlank();

        // A quantity-only edit advancing sequence without parsing directions still triggers live clarification checks.
        stagedFavorite.advanceCalculationSequence();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, (Locale) null)).isNotEmpty();

        // Once directions are parsed cleanly (setting directionsParsed=true), live fallback is not triggered.
        StagedSigCalculator.applyStagedInstructions(stagedFavorite, "1 drop left eye daily x 30 days");
        assertThat(stagedFavorite.isDirectionsParsed()).isTrue();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, (Locale) null)).isEmpty();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(stagedFavorite, Locale.ENGLISH)).isEmpty();

        Prescription blankFavorite = new RxPrescriptionData().newPrescription("999998", 1001, savedFavorite);
        blankFavorite.setSpecial("   ");
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(blankFavorite, (Locale) null)).isEmpty();
    }

    @Test
    void shouldClearStuckDosingFieldEditedOnClaimQuantity_andPreserveDefaultQuantityOrigin() {
        Prescription card = newTabletCard("METFORMIN", "500 mg", null);
        card.setSpecial("Take 1 tab PO BID x 15 days");
        StagedSigCalculator.applyStagedInstructions(card, card.getSpecial());
        card.setQuantity("20");
        card.markDosingFieldEdited();
        assertThat(card.getStagedSig().dosingFieldEdited()).isTrue();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isNotBlank();

        // Typing/claiming a quantity resolves the dosingFieldEdited reminder cleanly.
        StagedSigCalculator.applyQuantityEdit(card, "25");
        assertThat(card.getStagedSig().dosingFieldEdited()).isFalse();
        assertThat(card.getDirectionsCountedQuantity()).isEmpty();
        assertThat(StagedSigNoticeFormatter.notice(card, request)).isEmpty();

        // RxUtil.findDuration must not silently downgrade QuantityOrigin.DEFAULT to SUGGESTED.
        Prescription withDefault = newTabletCard("METFORMIN", "500 mg", null);
        withDefault.suggestDefaultQuantity("30");
        withDefault.setTakeMin(1f);
        withDefault.setTakeMax(1f);
        withDefault.setFrequencyCode("OD");
        withDefault.setDuration("");
        io.github.carlos_emr.carlos.prescript.util.RxUtil.findDuration(withDefault);
        assertThat(withDefault.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);
    }

    @Test
    void shouldPreserveTypedAndCarriedOwnership_andPreventSilentOverwritesAcrossCardOrigins() {
        // Equal-quantity settlement preserves TYPED ownership rather than downgrading to SUGGESTED.
        Prescription typed = newTabletCard("METFORMIN", "500 mg", "30");
        editQuantity(typed, "20");
        assertThat(typed.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        editDirections(typed, "Take 1 tab PO BID x 10 days");
        assertThat(typed.getQuantity()).isEqualTo("20");
        assertThat(typed.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        assertThat(StagedSigNoticeFormatter.notice(typed, request)).isEmpty();

        // Favorite with uncountable directions and carried quantity 30 is never silently overwritten.
        Prescription favorite = newTabletCard("METFORMIN", "500 mg", null);
        favorite.setSpecial("Use as directed");
        favorite.setQuantity("30");
        favorite.markFavoriteTemplate();
        editDirections(favorite, "Take 1 tab PO daily x 14 days");
        assertThat(favorite.getQuantity()).isEqualTo("30");
        assertThat(favorite.getDirectionsCountedQuantity()).isEqualTo("14");

        // Renewal with blank prior directions and carried quantity 30 is never silently overwritten.
        Prescription blankRenewal = newTabletCard("METFORMIN", "500 mg", null);
        blankRenewal.setSpecial("");
        blankRenewal.setQuantity("30");
        blankRenewal.markIssuedRenewal();
        editDirections(blankRenewal, "Take 1 tab PO daily x 14 days");
        assertThat(blankRenewal.getQuantity()).isEqualTo("30");
        assertThat(blankRenewal.getDirectionsCountedQuantity()).isEqualTo("14");

        // Renewed inhaler carrying header + Qty:1 footer keeps Qty:1 (trimSpecial strips footer before comparing).
        Prescription renewedInhaler = new Prescription(0, "999998", 1001);
        renewedInhaler.setBrandName("SALBUTAMOL");
        renewedInhaler.setDrugForm("METERED DOSE AEROSOL");
        renewedInhaler.setSpecial("SALBUTAMOL\nInhale 2 puffs BID x 30 days\nQty:1 Repeats:2");
        renewedInhaler.setQuantity("1");
        renewedInhaler.setRepeat(2);
        renewedInhaler.markIssuedRenewal();
        editDirections(renewedInhaler, "Inhale 2 puffs TID x 30 days");
        assertThat(renewedInhaler.getDispenseQuantityText()).isEqualTo("1");
        assertThat(StagedSigNoticeFormatter.notice(renewedInhaler, request))
                .isEqualTo("Check the quantity: the directions come to 180.");

        // Unit-bearing default quantity ("30 mL") stays QuantityOrigin.DEFAULT with full default text preserved.
        Prescription liquid = new Prescription(0, "999998", 1001);
        liquid.setBrandName("AMOXICILLIN");
        liquid.setDrugForm("ORAL SUSPENSION");
        liquid.setDosage("250 mg/5 mL");
        io.github.carlos_emr.carlos.prescript.util.RxUtil.applyDefaultQuantity(liquid, "30 mL");
        assertThat(liquid.getQuantity()).isEqualTo("30");
        assertThat(liquid.getUnitName()).isEqualTo("mL");
        assertThat(liquid.getDefaultQuantity()).isEqualTo("30 mL");
        assertThat(liquid.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);

        // Submitting unchanged default quantity keeps QuantityOrigin.DEFAULT.
        Prescription defaultCard = newTabletCard("METFORMIN", "500 mg", "30");
        StagedSigCalculator.applyQuantityEdit(defaultCard, "30");
        assertThat(defaultCard.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);

        // Blanked card keeps BLANK storage without turning into Qty:0 on empty submit.
        Prescription blankCard = newTabletCard("METFORMIN", "500 mg", null);
        blankCard.leaveQuantityBlank();
        StagedSigCalculator.applyQuantityEdit(blankCard, "");
        assertThat(blankCard.isQuantityBlank()).isTrue();
        assertThat(blankCard.getDispenseQuantityText()).isEmpty();
    }

    @Test
    void shouldLocalizeUnreadableDirectionsAcrossAllFiveLocales_andFailClosedOnUnreadableState() {
        for (Locale locale : new Locale[] {
                Locale.ENGLISH, Locale.FRENCH, Locale.forLanguageTag("es"),
                Locale.forLanguageTag("pl"), Locale.forLanguageTag("pt-BR")}) {
            String msg = io.github.carlos_emr.carlos.prescript.util.RxUtil.unreadableDirectionsMessage(locale);
            assertThat(msg).as("locale %s", locale).isNotBlank().doesNotContain("WriteScript.");
        }
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.unreadableDirectionsMessage(null))
                .contains("Directions could not be checked automatically");

        Prescription unreadableCard = newTabletCard("METFORMIN", "500 mg", null);
        unreadableCard.setSpecial("Take 1 tab daily");
        unreadableCard.recordParseFeedback(
                NoQuantityReason.UNCLEAR, "", "", false, "", List.of(),
                List.of(io.github.carlos_emr.carlos.prescript.util.RxUtil.unreadableDirectionsMessage(Locale.ENGLISH)),
                true);
        assertThat(unreadableCard.isDirectionsUnreadable()).isTrue();
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(unreadableCard, Locale.FRENCH))
                .anySatisfy(msg -> assertThat(msg).contains("directives"));
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(unreadableCard, (Locale) null))
                .anySatisfy(msg -> assertThat(msg).contains("Directions could not be checked automatically"));
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.eyeDirectionClarification("Take 1 tab", null))
                .isNull();
    }

    @Test
    void shouldExtractExpandedCatalogRoutesAndStageMonographFormAndRoute_withoutNullErrors() {
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("OPHTH")).isEqualTo("ophthalmic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("Ophth. Drops")).isEqualTo("ophthalmic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("RIGHT EYE")).isEqualTo("ophthalmic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("BOTH EYES")).isEqualTo("ophthalmic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("EAR")).isEqualTo("otic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("EARS")).isEqualTo("otic");
        assertThat(RxPrescriptionData.extractOrganCatalogRoute("CLEAR YEAR NEAR")).isEmpty();

        // Reload fallback recovers ophthalmic organ route from persisted drugForm when route was wiped.
        Prescription reloaded = new Prescription(0, "999998", 1001);
        reloaded.recordCatalogRouteFromPersisted("", "OPHTHALMIC SOLUTION");
        assertThat(reloaded.getCatalogRoute()).isEqualTo("ophthalmic");

        // Shared monograph helper populates form/route/catalogRoute safely even when route or components are null.
        io.github.carlos_emr.carlos.prescript.data.RxDrugData drugData =
                new io.github.carlos_emr.carlos.prescript.data.RxDrugData();
        io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph eyeMono =
                drugData.new DrugMonograph();
        eyeMono.drugForm = "OPHTHALMIC SOLUTION, DROPS";
        eyeMono.route = new java.util.Vector<>(List.of("OPHTHALMIC"));
        Prescription staged = new Prescription(0, "999998", 1001);
        StagedSigCalculator.applyMonographFormAndRoute(staged, eyeMono);
        assertThat(staged.getDrugForm()).isEqualTo("OPHTHALMIC SOLUTION");
        assertThat(staged.getRoute()).isEqualTo("OPHTHALMIC");
        assertThat(staged.getCatalogRoute()).isEqualTo("ophthalmic");

        io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph nullRouteMono =
                drugData.new DrugMonograph();
        nullRouteMono.drugForm = "EYE DROPS";
        nullRouteMono.route = null;
        Prescription stagedNullRoute = new Prescription(0, "999998", 1001);
        StagedSigCalculator.applyMonographFormAndRoute(stagedNullRoute, nullRouteMono);
        assertThat(stagedNullRoute.getDrugForm()).isEqualTo("EYE DROPS");
        assertThat(stagedNullRoute.getCatalogRoute()).isEqualTo("ophthalmic");

        // RxUtil.isRxUniqueInStash handles multiple unnamed custom drugs/notes without NPE or false collision.
        RxSessionBean bean = new RxSessionBean();
        Prescription unnamed1 = new Prescription(0, "999998", 1001);
        unnamed1.setRandomId(101L);
        unnamed1.setCustomName(null);
        Prescription unnamed2 = new Prescription(0, "999998", 1001);
        unnamed2.setRandomId(102L);
        unnamed2.setCustomName("");
        Prescription named1 = new Prescription(0, "999998", 1001);
        named1.setRandomId(103L);
        named1.setCustomName("Compounded Cream");
        Prescription named2 = new Prescription(0, "999998", 1001);
        named2.setRandomId(104L);
        named2.setCustomName("Compounded Cream");
        bean.getStashList().add(unnamed1);
        bean.getStashList().add(named1);
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.isRxUniqueInStash(bean, unnamed2)).isTrue();
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.isRxUniqueInStash(bean, named2)).isFalse();
    }

    @Test
    void shouldUseCalculatedQuantityInFindDuration_whenTypedSuggestedQuantityWasReplaced() {
        Prescription rx = new Prescription(0, "999998", 1001);
        rx.setBrandName("TIMOLOL");
        rx.setDrugForm("OPHTHALMIC SOLUTION");
        rx.setCatalogRoute("ophthalmic");
        io.github.carlos_emr.carlos.prescript.util.RxUtil.applyDefaultQuantity(rx, "30");
        rx.setSpecial("Instill 1 drop right eye daily, mitte 14 drops");
        String derived = io.github.carlos_emr.carlos.prescript.util.RxUtil.findDuration(rx);
        assertThat(rx.getQuantity()).isEqualTo("14");
        assertThat(derived).isEqualTo("14");
    }

    @Test
    void shouldRecordPreviousCarriedQuantity_whenRenewalWithoutDurationGainsDuration() {
        Prescription renewal = newTabletCard("METFORMIN", "500 mg", "30");
        renewal.setSpecial("METFORMIN\nTake 1 tablet daily\nQty:30 Repeats:0");
        renewal.setQuantity("30");
        renewal.markIssuedRenewal();
        Prescription updated = newTabletCard("METFORMIN", "500 mg", "30");

        StagedSigCalculator.applyDirectionsEdit(renewal, updated, "Take 1 tablet daily x 14 days", false);

        assertThat(updated.getQuantity()).isEqualTo("14");
        assertThat(updated.getPreviousCarriedQuantity()).isEqualTo("30");

        // Brand-new cards with no prior SIG still replace without recording a carried-renewal notice.
        Prescription brandNew = newTabletCard("METFORMIN", "500 mg", "30");
        brandNew.setQuantity("45");
        Prescription brandNewUpdated = newTabletCard("METFORMIN", "500 mg", "30");
        StagedSigCalculator.applyDirectionsEdit(brandNew, brandNewUpdated, "Take 1 tablet daily x 14 days", false);

        assertThat(brandNewUpdated.getQuantity()).isEqualTo("14");
        assertThat(brandNewUpdated.getPreviousCarriedQuantity()).isEmpty();
    }

    @Test
    void shouldKeepTheMeasuredVolume_whenTheCustomCardHasNoStructuredUnit() {
        Prescription current = new Prescription(0, "999998", 1001);
        current.setCustomName("Compound Liquid");
        Prescription card = current.copyForCalculation();
        StagedSigCalculator.applyDirectionsEdit(current, card, "Take 0.5 mL daily for 7 days", false);
        assertThat(card.getQuantity()).isEqualTo("3.5");
    }

    @Test
    void shouldHandleStagedSigCalculatorRouteAndMonographEdgeCases() {
        // Additional StagedSigCalculator edge lines: null-literal route clearing, null monograph guards, multi-route/non-string
        // monograph route vectors, and heading-only carried directions.
        Prescription literalNullRoute = newTabletCard("METFORMIN", "500 mg", null);
        literalNullRoute.setRoute("null");
        StagedSigCalculator.applyStagedInstructions(literalNullRoute, "");
        assertThat(literalNullRoute.getRoute()).isEmpty();

        io.github.carlos_emr.carlos.prescript.data.RxDrugData drugData =
                new io.github.carlos_emr.carlos.prescript.data.RxDrugData();
        io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph multiRouteMono =
                drugData.new DrugMonograph();
        multiRouteMono.drugForm = "OPHTHALMIC SOLUTION";
        multiRouteMono.route = new java.util.Vector<>(List.of("OPHTHALMIC", "OTIC"));
        StagedSigCalculator.applyMonographFormAndRoute(null, multiRouteMono);
        StagedSigCalculator.applyMonographFormAndRoute(literalNullRoute, null);
        Prescription multiRouteCard = new Prescription(0, "999998", 1001);
        StagedSigCalculator.applyMonographFormAndRoute(multiRouteCard, multiRouteMono);
        assertThat(multiRouteCard.getCatalogRoute()).isEqualTo("ophthalmic otic");

        io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph nonStringRouteMono =
                drugData.new DrugMonograph();
        nonStringRouteMono.drugForm = "EYE DROPS";
        nonStringRouteMono.route = new java.util.Vector<>(List.of(42));
        Prescription nonStringRouteCard = new Prescription(0, "999998", 1001);
        StagedSigCalculator.applyMonographFormAndRoute(nonStringRouteCard, nonStringRouteMono);
        assertThat(nonStringRouteCard.getCatalogRoute()).isEqualTo("ophthalmic");

        Prescription headingOnlyCarried = newTabletCard("METFORMIN", "500 mg", null);
        headingOnlyCarried.setSpecial("METFORMIN\nQty:30 Repeats:0");
        headingOnlyCarried.setQuantity("30");
        headingOnlyCarried.markIssuedRenewal();
        Prescription headingOnlyTarget = newTabletCard("METFORMIN", "500 mg", null);
        StagedSigCalculator.applyDirectionsEdit(headingOnlyCarried, headingOnlyTarget, "Take 1 tab BID x 10 days", false);
        assertThat(headingOnlyTarget.getQuantity()).isEqualTo("30");
    }

    @Test
    void shouldPreserveDefaultQuantityOnInitialBlankMount_andClearWhenNonBlankDirectionsAreDeleted() {
        // Initial card mount parses empty directions before the clinician types anything: keep default 30.
        Prescription newCard = newTabletCard("EZETIMIBE 10MG TABLET", "10 mg", "30");
        editDirections(newCard, "");
        assertThat(newCard.getDispenseQuantityText()).isEqualTo("30");
        assertThat(newCard.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);
        assertThat(StagedSigNoticeFormatter.notice(newCard, request)).isEmpty();

        // Following initial updateQty("30") keeps QuantityOrigin.DEFAULT so later edits still recalculate.
        editQuantity(newCard, "30");
        assertThat(newCard.getDispenseQuantityText()).isEqualTo("30");
        assertThat(newCard.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);

        // Once directions are entered and then deleted back to blank, clear the default quantity.
        editDirections(newCard, "Take 1 tablet daily");
        assertThat(newCard.getDispenseQuantityText()).isEqualTo("30");
        assertThat(newCard.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);
        editDirections(newCard, "");
        assertThat(newCard.getDispenseQuantityText()).isEmpty();
        assertThat(newCard.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        assertThat(StagedSigNoticeFormatter.notice(newCard, request)).isEmpty();

        // Entering uncountable directions on a fresh default card still clears the default quantity.
        Prescription uncountable = newTabletCard("EZETIMIBE 10MG TABLET", "10 mg", "30");
        editDirections(uncountable, "");
        editDirections(uncountable, "Use as discussed");
        assertThat(uncountable.getDispenseQuantityText()).isEmpty();
        assertThat(uncountable.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
    }
}
