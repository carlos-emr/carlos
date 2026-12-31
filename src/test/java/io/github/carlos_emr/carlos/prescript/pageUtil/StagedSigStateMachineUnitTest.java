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
import io.github.carlos_emr.carlos.prescript.sig.ExactAmount;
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
    void shouldKeepTheWrittenSteps_whenReopeningTheLegacyPreview() {
        for (String text : new String[]{"1 tab each morning days 1-3. Also 1 at night days 2-4",
                "1 tablet daily x 2 days then 2 on day 3. Max 2 tablets per phase",
                "1 comprimé matin midi et soir le premier jour puis 1 comprimé matin et soir le deuxième jour "
                        + "puis à partir du troisième jour 1 comprimé par jour pour un total de 10 jours"}) {
            Prescription card = newTabletCard("TEST", "10 mg", null);
            editDirections(card, text);
            String quantity = card.getDispenseQuantityText();
            var stored = io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(card);
            assertThat(LegacySigPreviewService.legacyEditorView(card, stored, request).canRedrawFromFields()).isFalse();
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
    void shouldResolveContextAwareUnitsAndRedrawEligibility_inLegacyEditorView() {
        // Context-aware fail-closed checks: insulin 100 UNIT/ML, pediatric drops mg/mL, reconstituted powder.
        Prescription insulin = new Prescription(0, "999998", 1001);
        insulin.setBrandName("HUMALOG");
        insulin.setDrugForm("SOLUTION");
        insulin.setDosage("100 UNIT/ML");
        insulin.setUnit("UNIT/ML");
        assertThat(LegacySigPreviewService.legacyEditorView(insulin, null, request).administrationUnit()).isEmpty();

        Prescription pedDrops = new Prescription(0, "999998", 1001);
        pedDrops.setBrandName("TYLENOL INFANT");
        pedDrops.setDrugForm("DROPS");
        pedDrops.setDosage("80 mg/mL");
        pedDrops.setUnit("MG/ML");
        assertThat(LegacySigPreviewService.legacyEditorView(pedDrops, null, request).administrationUnit()).isEmpty();

        Prescription reconstWithVol = new Prescription(0, "999998", 1001);
        reconstWithVol.setDrugForm("POWDER FOR ORAL SUSPENSION");
        reconstWithVol.setDosage("250 mg/5 mL");
        assertThat(LegacySigPreviewService.legacyEditorView(reconstWithVol, null, request).administrationUnit())
                .isEqualTo("mL");

        Prescription reconstNoVol = new Prescription(0, "999998", 1001);
        reconstNoVol.setDrugForm("POWDER FOR ORAL SUSPENSION");
        reconstNoVol.setDosage("500 mg");
        assertThat(LegacySigPreviewService.legacyEditorView(reconstNoVol, null, request).administrationUnit()).isEmpty();

        Prescription dpdOphth = new Prescription(0, "999998", 1001);
        dpdOphth.setBrandName("TIMOPTIC");
        dpdOphth.setDrugForm("SOLUTION");
        dpdOphth.setAtcCode("S01ED01");
        assertThat(LegacySigPreviewService.legacyEditorView(dpdOphth, null, request).administrationUnit())
                .isEqualTo("Drops");

        // Synonym & Unicode unit compatibility.
        assertThat(LegacySigPreviewService.comparableDispensingUnit("Squirts"))
                .isEqualTo(LegacySigPreviewService.comparableDispensingUnit("Sprays"));
        assertThat(LegacySigPreviewService.comparableDispensingUnit("gm"))
                .isEqualTo(LegacySigPreviewService.comparableDispensingUnit("g"));
        assertThat(LegacySigPreviewService.comparableDispensingUnit("Supp"))
                .isEqualTo(LegacySigPreviewService.comparableDispensingUnit("suppository"));
        assertThat(LegacySigPreviewService.comparableDispensingUnit("Inhalations"))
                .isEqualTo(LegacySigPreviewService.comparableDispensingUnit("puffs"));

        Prescription simple = newTabletCard("METFORMIN", "500 mg", null);
        simple.setSpecial("Take 1 tab PO BID x 10 days");
        var simpleView = LegacySigPreviewService.legacyEditorView(
                simple, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(simple), request);
        assertThat(simpleView.administrationUnit()).isEqualTo("Tabs");
        assertThat(simpleView.canRedrawFromFields()).isTrue();

        Prescription taper = newTabletCard("PREDNISONE", "5 mg", null);
        taper.setSpecial("Take 2 tabs TID x 3 days then 1 tab BID x 7 days");
        var taperView = LegacySigPreviewService.legacyEditorView(
                taper, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(taper), request);
        assertThat(taperView.canRedrawFromFields()).isFalse();

        Prescription namedDays = newTabletCard("METFORMIN", "500 mg", null);
        namedDays.setSpecial("Take 1 tab on Mon and Tue for 10 days starting Monday");
        var namedView = LegacySigPreviewService.legacyEditorView(
                namedDays, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(namedDays), request);
        assertThat(namedView.canRedrawFromFields()).isFalse();
    }

    @Test
    void shouldWithholdTabletSubstitution_whenReopeningAnExplicitMilligramDose() {
        Prescription card = newTabletCard("TEST DRUG", "5 mg", null);
        card.setUnit("mg");
        card.setSpecial("TEST DRUG\nTake 5 mg PO OD for 7 Days\nQty:7 Repeats:0");
        card.setQuantity("7");
        card.setRepeat(0);
        card.setTakeMin(5f);
        card.setTakeMax(5f);
        card.clearStaleFeedbackForStructuredUpdate();
        card.markStructuredDirectionsEdited();
        var parsed = RxUtil.readStoredDirections(card);
        assertThat(parsed.minDose().wholeValue()).isEqualTo(1);
        assertThat(parsed.suggestionSites()).isEqualTo(1);
        assertThat(LegacySigPreviewService.legacyEditorView(card, parsed, request).administrationUnit()).isEmpty();
        assertThat(LegacySigPreviewService.legacyEditorView(card, null, request).administrationUnit()).isEmpty();

        var preview = LegacySigPreviewService.initialLegacyPreview(card,
                new LegacySigPreviewService.InitialPreviewInput("5", "5", "OD", "1", "1", "7", "D", "mg", "", "7"),
                request);
        assertThat(preview.available()).isFalse();
        assertThat(preview.administrationUnit()).isEmpty();
        var confirmed = LegacySigPreviewService.previewLegacyQuantity(card,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "tabs", "7", 1, false, false, true),
                request);
        assertThat(confirmed.suggestedMaxText()).isEqualTo("7");

        card.setTakeMin(1f);
        assertThat(LegacySigPreviewService.legacyEditorView(card, parsed, request).administrationUnit()).isEmpty();
        card.setTakeMax(1f);
        assertThat(LegacySigPreviewService.legacyEditorView(card, parsed, request).administrationUnit()).isEqualTo("Tabs");
        card.setTakeMin(0f);
        assertThat(LegacySigPreviewService.legacyEditorView(card, parsed, request).administrationUnit()).isEmpty();
    }

    @Test
    void shouldWithholdBareCountsForExplicitStrengthDoses_whenDispensingUnitIsMissing() {
        Prescription tablet = newTabletCard("TEST DRUG", "5 mg", null);
        for (String unit : List.of("mg", "µg", "gm", "Units")) {
            var preview = LegacySigPreviewService.previewLegacyQuantity(tablet,
                    new LegacySigPreviewService.LegacyQuantityRequest(
                            "5", "5", false, false, "OD", "1", "1", "7", "D", unit, "", "", 1, false, true, true),
                    request);
            assertThat(preview.available()).as(unit).isFalse();
        }

        Prescription cream = new Prescription(0, "999998", 1001);
        cream.setDrugForm("CREAM");
        var measured = LegacySigPreviewService.previewLegacyQuantity(cream,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "0.5", "0.5", false, false, "OD", "1", "1", "7", "D", "gm", "", "", 1, false, true, true),
                request);
        assertThat(measured.quantityUnit()).isEqualTo("g");
        assertThat(measured.suggestedMaxText()).isEqualTo("3.5");
    }

    @Test
    void shouldUseExactDoseBounds_whenConfirmingFractionalTabletCountsForRedraw() {
        Prescription card = newTabletCard("TEST DRUG", "3 mg", null);
        card.setUnit("mg");
        card.setSpecial("Take 1/3 tab PO OD x 90 days");
        StagedSigCalculator.applyStagedInstructions(card, card.getSpecial());
        var parsed = RxUtil.readStoredDirections(card);
        assertThat(parsed.minDose().sameValue(ExactAmount.fraction(1, 3))).isTrue();
        assertThat(LegacySigPreviewService.legacyEditorView(card, parsed, request).administrationUnit()).isEqualTo("Tabs");
    }

    @Test
    void shouldCalculateExactCeilDispenseQuantities_forHourlyAndPeriodicCourses() {
        // Exact decimal, hourly, and periodic course math unified onto prescript.sig.
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "3", "1.5", "Q8H", "D", 1)).isEqualTo(10L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "6", "1.25", "Q4-6H", "D", 1)).isEqualTo(16L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "4", "1.25", "Q4-6H", "D", 1)).isEqualTo(10L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "6", "1.25", " Q4-6H ", " D ", 1)).isEqualTo(16L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "8", "1.05", "Q3-4H", "D", 1)).isEqualTo(18L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, "24", "0.1", "Q1-2H", "D", 1)).isEqualTo(6L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("0.25", null, "3", "1.5", "Q8H", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("0.2", null, "3", "10", "TID", "D", 1)).isEqualTo(6L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("0.20000000001", null, "3", "10", "TID", "D", 1)).isEqualTo(7L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity(".5", null, null, "28", "Q1Week", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("10", null, "1", "0.1", "OD", "W", 1)).isEqualTo(7L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("10", null, "1", "0.1", "OD", "M", 1)).isEqualTo(30L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1/2", null, "3", "10", "TID", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "1", "Q2Week", "W", 2)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, null, "14", "Q2Week", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, null, "15", "Q2Week", "D", 1)).isEqualTo(4L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, null, "30", "Q1Week", "D", 1)).isEqualTo(10L);
        // Calendar-month Q1Month parity with SigParser: 31 D stays 1 month (3), 32 D crosses into 2nd month (6).
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("3", null, null, "31", "Q1Month", "D", 1)).isEqualTo(3L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("3", null, null, "32", "Q1Month", "D", 1)).isEqualTo(6L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1.5", "3/2", null, "8", "Q1Week", "D", 1)).isEqualTo(3L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("2", null, null, "8", "twice weekly", "D", 1)).isEqualTo(6L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "4", "twice weekly", "W", 1)).isEqualTo(8L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "4", "unknown", "W", 1)).isNull();
    }

    @Test
    void shouldCalculateExactCeilDispenseQuantities_forAlternateDayAndCustomRates() {
        // Phase 2.2 parity for schedules that previously drifted through floating-point fallback.
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "3", "QOD", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "3", "Q48H", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "3", "Q72H", "D", 1)).isEqualTo(1L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "4", "Q72H", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "7", "5 times weekly", "D", 1)).isEqualTo(5L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "8", "5 times weekly", "D", 1)).isEqualTo(6L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "22", "every 11 days", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "23", "every 11 days", "D", 1)).isEqualTo(3L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "30", "twice monthly", "D", 1)).isEqualTo(2L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "2", "Q13H", "D", 1)).isEqualTo(4L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, null, "3", "BID every 2 days", "D", 1)).isEqualTo(4L);
        // Raw rational dailyRateOverride from clinic ctl_frequency rows (e.g. custom clinic code with "1/7").
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "1/7", "28", "CUSTOM_WK", "D", 1)).isEqualTo(4L);

        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "1", "7", "OD", "D", 0)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "1", "7", "OD", "Y", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("9007199254740992", null, "1", "1", "OD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "1", "1", "7", "OD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "1/0", "1", "7", "OD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "1e2/1e1", "1", "1", "OD", "D", 1)).isEqualTo(10L);
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "1e40/1", "1", "1", "OD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "", "7", "", "D", 1)).isNull();
    }

    @Test
    void shouldPreviewExactFractionsBilateralDropsAndStrengthUnits_forStagedCards() {
        // Q24H stored as OD preserves Basis.HOURS when previewing fractional days.
        Prescription q24hCard = newTabletCard("CEPHALEXIN", "500 mg", null);
        q24hCard.setSpecial("Take 1 tab q24h x 3 days");
        StagedSigCalculator.applyStagedInstructions(q24hCard, q24hCard.getSpecial());
        var q24hPreview = LegacySigPreviewService.previewLegacyQuantity(q24hCard,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "1.5", "D", "Tabs", "", "", 1, false),
                request);
        assertThat(q24hPreview.available()).isTrue();
        assertThat(q24hPreview.suggestedMax()).isEqualTo(2L);

        // Unicode microgram strength unit ("µg") paired with "tablets" dispensing unit stays compatible.
        Prescription mcgCard = newTabletCard("LEVOTHYROXINE", "50 mcg", null);
        mcgCard.setUnit("\u00B5g");
        var mcgPreview = LegacySigPreviewService.previewLegacyQuantity(mcgCard,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "30", "D", "\u00B5g", "tablets", "", 1, false),
                request);
        assertThat(mcgPreview.available()).isTrue();
        assertThat(mcgPreview.suggestedMax()).isEqualTo(30L);

        // Exact staged 1/3 ratio yields 30 over 90 days; edited decimal 0.33333334 yields 31.
        Prescription thirdTab = newTabletCard("WARFARIN", "3 mg", null);
        thirdTab.setSpecial("Take 1/3 tab PO OD x 90 days");
        StagedSigCalculator.applyStagedInstructions(thirdTab, thirdTab.getSpecial());
        String recordedThird = thirdTab.getTakeMinString();
        var exactPreview = LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        recordedThird, recordedThird, true, true, "OD", "1", "1", "90", "D", "Tabs", "", "", 1, false),
                request);
        assertThat(exactPreview.available()).isTrue();
        assertThat(exactPreview.suggestedMin()).isEqualTo(30L);
        assertThat(exactPreview.suggestedMax()).isEqualTo(30L);

        var editedDecimalPreview = LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        recordedThird, recordedThird, false, false, "OD", "1", "1", "90", "D", "Tabs", "", "", 1, false),
                request);
        assertThat(editedDecimalPreview.available()).isTrue();
        assertThat(editedDecimalPreview.suggestedMax()).isEqualTo(31L);

        // Bilateral drops count both eyes; incompatible bottle unitName and taper sites=0 are withheld.
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        drops.setSpecial("Instill 1 drop in each eye twice weekly x 4 weeks");
        var eyePreview = LegacySigPreviewService.previewLegacyQuantity(drops,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "drop", "", 2, false),
                request);
        assertThat(eyePreview.available()).isTrue();
        assertThat(eyePreview.suggestedMin()).isEqualTo(16L);
        assertThat(eyePreview.suggestedMax()).isEqualTo(16L);

        var bottleMismatch = LegacySigPreviewService.previewLegacyQuantity(drops,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "bottle", "", 2, false),
                request);
        assertThat(bottleMismatch.available()).isFalse();

        var historicalQtyUnit = LegacySigPreviewService.previewLegacyQuantity(drops,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "", "1 bottle", 2, false),
                request);
        assertThat(historicalQtyUnit.available()).isFalse();

        // Client cannot override a taper's stored sites=0 up to sites=2.
        Prescription taper = newTabletCard("PREDNISONE", "5 mg", null);
        taper.setSpecial("Take 2 tabs TID x 3 days then 1 tab BID x 7 days");
        var taperPreview = LegacySigPreviewService.previewLegacyQuantity(taper,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "2", "2", false, false, "TID", "3", "3", "10", "D", "Tabs", "", "", 2, false),
                request);
        assertThat(taperPreview.available()).isFalse();
        assertThat(taperPreview.canRedrawFromFields()).isFalse();

        // DrugRef strength unit ("MG") paired with matching tablet dispensing unit ("tablets") remains compatible.
        var strengthCompatible = LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "2", false, false, "BID", "2", "2", "7", "D", "MG", "tablets", "", 1, false),
                request);
        assertThat(strengthCompatible.available()).isTrue();
        assertThat(strengthCompatible.suggestedMin()).isEqualTo(14L);
        assertThat(strengthCompatible.suggestedMax()).isEqualTo(28L);
    }

    @Test
    void shouldNormalizeNullStagedSigComponents_andRejectInvalidPreviewInputs() {
        Prescription thirdTab = newTabletCard("WARFARIN", "3 mg", null);
        thirdTab.setSpecial("Take 1/3 tab PO OD x 90 days");
        StagedSigCalculator.applyStagedInstructions(thirdTab, thirdTab.getSpecial());

        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab, null, request).available()).isFalse();

        StagedSig.QuantityFeedback normalizedFeedback = new StagedSig.QuantityFeedback(
                null, null, null, false, null, null, null);
        assertThat(normalizedFeedback.unreadDirections()).isEmpty();
        assertThat(normalizedFeedback.skippedDirections()).isEmpty();
        assertThat(normalizedFeedback.directionsCountedQuantity()).isEmpty();

        assertThat(LegacySigPreviewService.legacyEditorView(null, null, request).administrationUnit()).isEmpty();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(null,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", null, false),
                request).suggestedMax()).isEqualTo(7L);
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "", "tablets", "", null, false),
                request).available()).isFalse();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 2, false),
                request).available()).isFalse();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "2", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, false),
                request).available()).isFalse();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BOGUS_FREQ", "", "", "7", "D", "Tabs", "", "", 1, false),
                request).available()).isFalse();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, true),
                request).available()).isFalse();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", true, true, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, false),
                request).suggestedMax()).isEqualTo(7L);
        assertThat(LegacySigPreviewService.previewLegacyQuantity(thirdTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "", "", "7", "D", "Tabs", "", "", 1, false),
                request).suggestedMax()).isEqualTo(7L);

        Prescription atMostAndSkipped = newTabletCard("HYDROMORPHONE", "1 mg", null);
        atMostAndSkipped.suggestQuantity("20");
        atMostAndSkipped.setCalculationDetails("", true, "check BP twice weekly");
        assertThat(StagedSigNoticeFormatter.notice(atMostAndSkipped, request)).contains("20").contains("check BP");
    }

    @Test
    void shouldComputeLivePreviewNotices_forMissingLengthAndUnavailableStates() {
        // Card with missing length starts with NO_LENGTH notice on initial server render.
        Prescription missingLength = newTabletCard("METFORMIN", "500 mg", null);
        missingLength.leaveQuantityBlank();
        editDirections(missingLength, "Take 1 tab PO BID");
        var initial = LegacySigPreviewService.initialLegacyPreview(
                missingLength,
                new LegacySigPreviewService.InitialPreviewInput(
                        missingLength.getTakeMinString(),
                        missingLength.getTakeMaxString(),
                        missingLength.getFrequencyCode(),
                        "2", "2",
                        missingLength.getDuration(),
                        missingLength.getDurationUnit(),
                        "tab",
                        missingLength.getUnitName(),
                        java.util.Objects.toString(missingLength.getRecordedQuantity(), "")),
                request);
        assertThat(initial.available()).isFalse();
        assertThat(initial.quantityNotice()).contains("no length of treatment");

        // Adding a valid duration clears the stale NO_LENGTH notice when quantity is blank or autoQty=true.
        var fixedBlank = LegacySigPreviewService.previewLegacyQuantity(missingLength,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "", 1, false, false),
                request);
        assertThat(fixedBlank.available()).isTrue();
        assertThat(fixedBlank.suggestedMax()).isEqualTo(20L);
        assertThat(fixedBlank.quantityNotice()).isEmpty();

        // Manual mismatch emits directionsComeTo when autoQty=false, and clears when autoQty=true or quantity matches.
        var manualMismatch = LegacySigPreviewService.previewLegacyQuantity(missingLength,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "15", 1, false, false),
                request);
        assertThat(manualMismatch.available()).isTrue();
        assertThat(manualMismatch.quantityNotice()).contains("20");

        var autoSynced = LegacySigPreviewService.previewLegacyQuantity(missingLength,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "15", 1, false, true),
                request);
        assertThat(autoSynced.quantityNotice()).isEmpty();

        var manualMatch = LegacySigPreviewService.previewLegacyQuantity(missingLength,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "20", 1, false, false),
                request);
        assertThat(manualMatch.quantityNotice()).isEmpty();

        // Unavailable edited states map cleanly to existing localized noQuantity.* messages (blank and kept).
        Prescription valid = newTabletCard("METFORMIN", "500 mg", null);
        valid.setSpecial("Take 1 tab PO BID x 10 days");
        StagedSigCalculator.applyStagedInstructions(valid, valid.getSpecial());

        var clearedDuration = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "", "D", "Tabs", "", "20", 1, false, false),
                request);
        assertThat(clearedDuration.available()).isFalse();
        assertThat(clearedDuration.quantityNotice()).isEmpty();

        var clearedDurationAutoQty = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "", "D", "Tabs", "", "20", 1, false, true),
                request);
        assertThat(clearedDurationAutoQty.available()).isFalse();
        assertThat(clearedDurationAutoQty.quantityNotice()).contains("Check the quantity").contains("no length of treatment");

        var clearedDurationBlank = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "", "D", "Tabs", "", "", 1, false, false),
                request);
        assertThat(clearedDurationBlank.available()).isFalse();
        assertThat(clearedDurationBlank.quantityNotice()).contains("Quantity not calculated").contains("no length of treatment");

        var unknownFreq = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BOGUS_FREQ", "", "", "10", "D", "Tabs", "", "", 1, false, false),
                request);
        assertThat(unknownFreq.available()).isFalse();
        assertThat(unknownFreq.quantityNotice()).contains("Quantity not calculated").contains("no clear frequency");

        var badDose = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "2", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "", 1, false, false),
                request);
        assertThat(badDose.quantityNotice()).contains("no clear dose");

        var daysOff = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "", 1, true, false),
                request);
        assertThat(daysOff.quantityNotice()).contains("days without a dose cannot be counted");

        var overflow = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "9007199254740992", "9007199254740992", false, false, "OD", "1", "1", "1", "D",
                        "Tabs", "", "", 1, false, false),
                request);
        assertThat(overflow.quantityNotice()).contains("unusually large");

        var incompatiblePackage = LegacySigPreviewService.previewLegacyQuantity(valid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "bottle", "1", 1, false, false),
                request);
        assertThat(incompatiblePackage.available()).isFalse();
        assertThat(incompatiblePackage.quantityNotice()).isEmpty();
    }

    @Test
    void shouldSeedInitialPreviewAndHonorCustomNotesAndCatalogRoutes_inLegacyEditor() {
        // French locale reuses existing translated keys cleanly.
        Prescription missingLength = newTabletCard("METFORMIN", "500 mg", null);
        missingLength.leaveQuantityBlank();
        editDirections(missingLength, "Take 1 tab PO BID");
        org.springframework.mock.web.MockHttpServletRequest frRequest =
                new org.springframework.mock.web.MockHttpServletRequest();
        frRequest.addPreferredLocale(java.util.Locale.FRENCH);
        var frMismatch = LegacySigPreviewService.previewLegacyQuantity(missingLength,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D", "Tabs", "", "15", 1, false, false),
                frRequest);
        assertThat(frMismatch.quantityNotice()).contains("20").doesNotContain("WriteScript.");

        // Initial seed on exact staged fraction card computes exact range without mutating card.
        Prescription third = newTabletCard("WARFARIN", "1 mg", null);
        third.setSpecial("Take 1/3 tab PO OD x 90 days");
        StagedSigCalculator.applyStagedInstructions(third, third.getSpecial());
        var seededThird = LegacySigPreviewService.initialLegacyPreview(
                third,
                new LegacySigPreviewService.InitialPreviewInput(
                        third.getTakeMinString(), third.getTakeMaxString(), "OD", "1", "1",
                        "90", "D", "tab", "", third.getQuantity()),
                request);
        assertThat(seededThird.available()).isTrue();
        assertThat(seededThird.suggestedMin()).isEqualTo(30L);
        assertThat(seededThird.suggestedMax()).isEqualTo(30L);

        // Cover all legacyDoseUnitLabel mappings and malformed dailyRateOverride parsing.
        for (String[] pair : new String[][] {
                {"sqrt", "sprays"}, {"micg", "tablets"}, {"drop", "drops"},
                {"patc", "patch"}, {"puff", "puffs"}, {"units", "units"}, {"mL", "ml"}
        }) {
            var seeded = LegacySigPreviewService.initialLegacyPreview(
                    third,
                    new LegacySigPreviewService.InitialPreviewInput(
                            "1", "1", "OD", "1", "1", "7", "D", pair[0], pair[1], "7"),
                    request);
            assertThat(seeded.available()).isTrue();
        }
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "1/2/3", "7", "CUSTOM_BAD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", null, "1/0", "7", "CUSTOM_BAD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "1".repeat(40) + "/1", "1", "7", "OD", "D", 1)).isNull();
        assertThat(LegacySigPreviewService.ceilDispenseQuantity("1", "abc/1", "1", "7", "OD", "D", 1)).isNull();

        // Custom note preview never emits calculated quantity notices (available or unavailable).
        Prescription note = newTabletCard("NOTE", "", null);
        note.setCustomNote(true);
        note.setRoute("null");
        StagedSigCalculator.applyStagedInstructions(note, "");
        assertThat(note.getRoute()).isEmpty();
        StagedSigCalculator.applyQuantityEdit(note, "null");
        assertThat(note.getDispenseQuantityText()).isEmpty();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(note,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "5", 1, false, false),
                request).quantityNotice()).isEmpty();
        assertThat(LegacySigPreviewService.previewLegacyQuantity(note,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "", "D", "Tabs", "", "5", 1, false, false),
                request).quantityNotice()).isEmpty();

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
    void shouldRejectInvertedDailyRatesImplausibleDurationAndUserSelectedStrengthUnits_inLegacyPreview() {
        Prescription metformin = newTabletCard("METFORMIN", "500 mg", null);
        metformin.setSpecial("Take 1 tab PO BID x 10 days");
        StagedSigCalculator.applyStagedInstructions(metformin, metformin.getSpecial());

        // Null InitialPreviewInput fails closed through previewLegacyQuantity without NPE.
        assertThat(LegacySigPreviewService.initialLegacyPreview(metformin, null, Locale.ENGLISH).available()).isFalse();

        // Inverted dailyMin > dailyMax must fail closed rather than returning suggestedMin > suggestedMax.
        var invertedRates = LegacySigPreviewService.previewLegacyQuantity(metformin,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "3", "1", "10", "D", "Tabs", "", "", 1, false, false, false),
                request);
        assertThat(invertedRates.available()).isFalse();

        // Excessive duration propagates IMPLAUSIBLE ("unusually large") rather than misreporting NO_FREQUENCY.
        var excessiveDays = LegacySigPreviewService.previewLegacyQuantity(metformin,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "50000", "D", "Tabs", "", "", 1, false, false, false),
                request);
        assertThat(excessiveDays.available()).isFalse();
        assertThat(excessiveDays.quantityNotice()).contains("unusually large");

        // Explicitly user-selected strength unit ("MG") against dispensing unit "tablets" fails closed (M1),
        // whereas catalog-seeded (non-user-selected) "MG" resolves through the server administration unit ("Tabs").
        var userSelectedStrength = LegacySigPreviewService.previewLegacyQuantity(metformin,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "30", "D", "MG", "tablets", "", 1, false, false, true),
                request);
        assertThat(userSelectedStrength.available()).isFalse();

        var seededStrength = LegacySigPreviewService.previewLegacyQuantity(metformin,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "30", "D", "MG", "tablets", "", 1, false, false, false),
                request);
        assertThat(seededStrength.available()).isTrue();
        assertThat(seededStrength.suggestedMax()).isEqualTo(30L);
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
        var preview = LegacySigPreviewService.initialLegacyPreview(card,
                new LegacySigPreviewService.InitialPreviewInput(card.getTakeMinString(), card.getTakeMaxString(),
                        card.getFrequencyCode(), "", "", card.getDuration(), card.getDurationUnit(),
                        card.getUnit(), card.getUnitName(), card.getRecordedQuantity()), request);
        assertThat(preview.available()).isTrue();
        assertThat(preview.quantityUnit()).isEqualTo("mL");
        assertThat(preview.suggestedMaxText()).isEqualTo("3.5");
        assertThat(preview.quantityNotice()).isEmpty();
    }

    @Test
    void shouldSupportMeasuredDecimalsAndUnifiedDoseUnits_inLegacyQuantityPreview() {
        // Decision 7: exact 6-decimal formatting for mL and g, non-terminating ceiling, and exact BigDecimal match.
        Prescription suspension = new Prescription(0, "999998", 1001);
        suspension.setBrandName("AMOXICILLIN SUSP");
        suspension.setDrugForm("SUSPENSION");
        suspension.setDosage("250.0mg/5.0ml");

        var measuredDecimal = LegacySigPreviewService.previewLegacyQuantity(suspension,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "7.5", "7.5", false, false, "TID", "3", "3", "7", "D",
                        "mL", "", "157.5", 1, false, false, false),
                request);
        assertThat(measuredDecimal.available()).isTrue();
        assertThat(measuredDecimal.quantityUnit()).isEqualTo("mL");
        assertThat(measuredDecimal.suggestedMinText()).isEqualTo("157.5");
        assertThat(measuredDecimal.suggestedMaxText()).isEqualTo("157.5");
        assertThat(measuredDecimal.suggestedMaxAmount()).isEqualByComparingTo("157.5");
        assertThat(measuredDecimal.quantityNotice()).isEmpty();

        var measuredMismatch = LegacySigPreviewService.previewLegacyQuantity(suspension,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "0.0625", "0.0625", false, false, "OD", "1", "1", "1", "D",
                        "mL", "", "1", 1, false, false, false),
                request);
        assertThat(measuredMismatch.available()).isTrue();
        assertThat(measuredMismatch.suggestedMaxText()).isEqualTo("0.0625");
        assertThat(measuredMismatch.quantityNotice()).contains("0.0625");

        // Non-terminating rational (1/3 mL) rounds up cleanly to integer ceiling "1".
        Prescription exactThirdLiquid = new Prescription(0, "999998", 1001);
        exactThirdLiquid.setDrugForm("SOLUTION");
        exactThirdLiquid.setSpecial("Take 1/3 mL PO OD x 1 day");
        StagedSigCalculator.applyStagedInstructions(exactThirdLiquid, exactThirdLiquid.getSpecial());
        var nonTerminating = LegacySigPreviewService.previewLegacyQuantity(exactThirdLiquid,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        exactThirdLiquid.getTakeMinString(), exactThirdLiquid.getTakeMaxString(),
                        true, true, "OD", "1", "1", "1", "D", "mL", "", "", 1, false, false, false),
                request);
        assertThat(nonTerminating.available()).isTrue();
        assertThat(nonTerminating.suggestedMaxText()).isEqualTo("1");
        assertThat(nonTerminating.quantityUnit()).isEqualTo("mL");

        // Gram unit returns quantityUnit="g" and exact decimal.
        var measuredGrams = LegacySigPreviewService.previewLegacyQuantity(null,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "2.5", "2.5", false, false, "BID", "2", "2", "3", "D",
                        "g", "", "", 1, false, false, true),
                request);
        assertThat(measuredGrams.available()).isTrue();
        assertThat(measuredGrams.quantityUnit()).isEqualTo("g");
        assertThat(measuredGrams.suggestedMaxText()).isEqualTo("15");

        // Backward-compatible 6-arg LegacyQuantityPreview constructor populates text & BigDecimal fields.
        var compat = new LegacySigPreviewService.LegacyQuantityPreview(true, 10L, 20L, "Tabs", true, "");
        assertThat(compat.suggestedMinText()).isEqualTo("10");
        assertThat(compat.suggestedMaxText()).isEqualTo("20");
        assertThat(compat.suggestedMaxAmount()).isEqualByComparingTo("20");
        assertThat(compat.quantityUnit()).isEmpty();

        // Unified resolveEffectiveDoseUnit:
        // 1. Concentration maps to adminUnit (and fails closed when adminUnit is blank).
        var concWithAdmin = LegacySigPreviewService.previewLegacyQuantity(suspension,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "5", "5", false, false, "BID", "2", "2", "7", "D",
                        "mg/mL", "mL", "", 1, false, false, false),
                request);
        assertThat(concWithAdmin.available()).isTrue();
        assertThat(concWithAdmin.quantityUnit()).isEqualTo("mL");

        Prescription customNoForm = new Prescription(0, "999998", 1001);
        customNoForm.setCustomName("Compounded Mix");
        var concNoAdmin = LegacySigPreviewService.previewLegacyQuantity(customNoForm,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "5", "5", false, false, "BID", "2", "2", "7", "D",
                        "%", "", "", 1, false, false, false),
                request);
        assertThat(concNoAdmin.available()).isFalse();

        // 2. Simple strength unit maps to adminUnit ONLY when !doseUnitUserSelected & matching catalog strength unit.
        Prescription tablet = newTabletCard("METFORMIN", "500 mg", null);
        tablet.setUnit("mg");
        var catalogSeededStrength = LegacySigPreviewService.previewLegacyQuantity(tablet,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D",
                        "mg", "tabs", "", 1, false, false, false),
                request);
        assertThat(catalogSeededStrength.available()).isTrue();
        assertThat(catalogSeededStrength.suggestedMaxText()).isEqualTo("20");

        var userSelectedStrength = LegacySigPreviewService.previewLegacyQuantity(tablet,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "10", "D",
                        "mg", "tabs", "", 1, false, false, true),
                request);
        assertThat(userSelectedStrength.available()).isFalse();

        // Warfarin 5 mg with Units does NOT match catalog strength unit when unitName is blank.
        Prescription warfarin = newTabletCard("WARFARIN", "5 mg", null);
        var mismatchedStrengthNoSupply = LegacySigPreviewService.previewLegacyQuantity(warfarin,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "30", "D",
                        "Units", "", "", 1, false, false, false),
                request);
        assertThat(mismatchedStrengthNoSupply.available()).isTrue();
        assertThat(mismatchedStrengthNoSupply.quantityUnit()).isEmpty();

        // Catalog unit fallback when dosage is empty (e.g. unit="micg").
        Prescription unitOnlyTab = new Prescription(0, "999998", 1001);
        unitOnlyTab.setDrugForm("TABLET");
        unitOnlyTab.setUnit("micg");
        var fallbackUnitMatch = LegacySigPreviewService.previewLegacyQuantity(unitOnlyTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "10", "D",
                        "\u00B5g", "tabs", "", 1, false, false, false),
                request);
        assertThat(fallbackUnitMatch.available()).isTrue();
        assertThat(fallbackUnitMatch.suggestedMaxText()).isEqualTo("10");

        // matchesStagedFields respects doseUnitUserSelected and legacyDoseUnitLabel(rx.getUnit()).
        Prescription stagedTab = newTabletCard("METFORMIN", "500 mg", null);
        stagedTab.setUnit("tab");
        stagedTab.setSpecial("Take 1 tab BID x 10 days");
        StagedSigCalculator.applyStagedInstructions(stagedTab, stagedTab.getSpecial());
        stagedTab.setNoQuantityReason(io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason.NO_LENGTH, "");
        var unchangedNotice = LegacySigPreviewService.previewLegacyQuantity(stagedTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        stagedTab.getTakeMinString(), stagedTab.getTakeMaxString(), false, false,
                        stagedTab.getFrequencyCode(), "2", "2", stagedTab.getDuration(), stagedTab.getDurationUnit(),
                        "Tabs", "", stagedTab.getQuantity(), 1, false, false, false),
                request);
        assertThat(unchangedNotice.quantityNotice()).isEqualTo(StagedSigNoticeFormatter.notice(stagedTab, request));

        var userSelectedChangedNotice = LegacySigPreviewService.previewLegacyQuantity(stagedTab,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        stagedTab.getTakeMinString(), stagedTab.getTakeMaxString(), false, false,
                        stagedTab.getFrequencyCode(), "2", "2", stagedTab.getDuration(), stagedTab.getDurationUnit(),
                        "Tabs", "", stagedTab.getQuantity(), 1, false, false, true),
                request);
        assertThat(userSelectedChangedNotice.quantityNotice()).isEmpty();

        // Additional LegacySigPreviewService edge lines: measured overflow, unchanged unavailable,
        // null prescription strength matching, concentration dosage token, and blank/concentration catalog unit.
        var measuredOverflow = LegacySigPreviewService.previewLegacyQuantity(suspension,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "9007199254740992", "9007199254740992", false, false, "OD", "1", "1", "1", "D",
                        "mL", "", "", 1, false, false, false),
                request);
        assertThat(measuredOverflow.available()).isFalse();
        assertThat(measuredOverflow.quantityNotice()).contains("unusually large");

        Prescription unchangedMissingLen = newTabletCard("METFORMIN", "500 mg", null);
        unchangedMissingLen.setUnit("tab");
        unchangedMissingLen.setSpecial("Take 1 tab BID");
        StagedSigCalculator.applyStagedInstructions(unchangedMissingLen, unchangedMissingLen.getSpecial());
        var unchangedUnavailable = LegacySigPreviewService.previewLegacyQuantity(unchangedMissingLen,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        unchangedMissingLen.getTakeMinString(), unchangedMissingLen.getTakeMaxString(), false, false,
                        unchangedMissingLen.getFrequencyCode(), "2", "2", "", unchangedMissingLen.getDurationUnit(),
                        "Tabs", "", unchangedMissingLen.getQuantity(), 1, false, false, false),
                request);
        assertThat(unchangedUnavailable.available()).isFalse();
        assertThat(unchangedUnavailable.quantityNotice()).isEqualTo(StagedSigNoticeFormatter.notice(unchangedMissingLen, request));

        var nullRxStrength = LegacySigPreviewService.previewLegacyQuantity(null,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "10", "D", "mg", "", "", 1, false, false, false),
                request);
        assertThat(nullRxStrength.available()).isTrue();

        Prescription insulinConc = new Prescription(0, "999998", 1001);
        insulinConc.setDrugForm("SOLUTION");
        insulinConc.setDosage("100 units/mL");
        var insulinUnitPreview = LegacySigPreviewService.previewLegacyQuantity(insulinConc,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "10", "10", false, false, "OD", "1", "1", "10", "D", "Units", "", "", 1, false, false, false),
                request);
        assertThat(insulinUnitPreview.available()).isTrue();

        Prescription blankCatalogUnit = new Prescription(0, "999998", 1001);
        blankCatalogUnit.setDrugForm("TABLET");
        blankCatalogUnit.setUnit("mg/mL");
        var concCatalogUnitPreview = LegacySigPreviewService.previewLegacyQuantity(blankCatalogUnit,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "10", "D", "mg", "", "", 1, false, false, false),
                request);
        assertThat(concCatalogUnitPreview.available()).isTrue();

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
    void shouldResolveAttachedDrugRefStrengthsAndRejectSpacedConcentrations_inLegacyPreview() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.ENGLISH);

        // DrugRef gram tablet ("1.0g", no space): catalog-seeded "g" maps to "Tabs" -> whole ceiling count (4, not 3.5 g).
        Prescription gramTablet = newTabletCard("METFORMIN 1G", "1.0g", null);
        gramTablet.setUnit("g");
        var gramTabletPreview = LegacySigPreviewService.previewLegacyQuantity(gramTablet,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "0.5", "0.5", false, false, "OD", "1", "1", "7", "D",
                        "g", "", "", 1, false, false, false),
                request);
        assertThat(gramTabletPreview.available()).isTrue();
        assertThat(gramTabletPreview.quantityUnit()).isEmpty();
        assertThat(gramTabletPreview.suggestedMaxText()).isEqualTo("4");

        // DrugRef 500.0mg tablet: mismatched unitName="mg" must withhold, whereas unitName="tabs" previews cleanly.
        Prescription mgTablet = newTabletCard("AMOXICILLIN 500MG", "500.0mg", null);
        mgTablet.setUnit("mg");
        var mismatchedSupply = LegacySigPreviewService.previewLegacyQuantity(mgTablet,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "7", "D",
                        "mg", "mg", "", 1, false, false, false),
                request);
        assertThat(mismatchedSupply.available()).isFalse();

        var matchingTabSupply = LegacySigPreviewService.previewLegacyQuantity(mgTablet,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "1", "1", false, false, "BID", "2", "2", "7", "D",
                        "mg", "tabs", "", 1, false, false, false),
                request);
        assertThat(matchingTabSupply.available()).isTrue();
        assertThat(matchingTabSupply.quantityUnit()).isEmpty();
        assertThat(matchingTabSupply.suggestedMaxText()).isEqualTo("14");

        // Spaced liquid concentration ("250 mg / 5 mL") must NOT match as a simple catalog strength unit.
        Prescription spacedSusp = new Prescription(0, "999998", 1001);
        spacedSusp.setDrugForm("ORAL SUSPENSION");
        spacedSusp.setDosage("250 mg / 5 mL");
        spacedSusp.setUnit("mg");
        var spacedConc = LegacySigPreviewService.previewLegacyQuantity(spacedSusp,
                new LegacySigPreviewService.LegacyQuantityRequest(
                        "5", "5", false, false, "BID", "2", "2", "7", "D",
                        "mg", "", "", 1, false, false, false),
                request);
        assertThat(spacedConc.available()).isTrue();
        assertThat(spacedConc.quantityUnit()).isEmpty();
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
