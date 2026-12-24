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

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.data.StagedSig.QuantityOrigin;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;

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
    void shouldKeepQuantityOriginExclusive_andCopyStagedSigAtomically() {
        StagedSig initial = StagedSig.EMPTY;
        assertThat(initial.quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);
        assertThat(initial.isQuantitySuggested()).isFalse();
        assertThat(initial.isQuantityTyped()).isFalse();

        StagedSig defaulted = initial.withDefaultQuantity(" 30 ");
        assertThat(defaulted.quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);
        assertThat(defaulted.defaultQuantity()).isEqualTo("30");
        assertThat(defaulted.isQuantitySuggested()).isTrue();
        assertThat(defaulted.isQuantityTyped()).isFalse();

        StagedSig claimed = defaulted.withPreviousCarriedQuantity("14").withClaimedQuantity();
        assertThat(claimed.quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        assertThat(claimed.isQuantitySuggested()).isFalse();
        assertThat(claimed.isQuantityTyped()).isTrue();
        assertThat(claimed.previousCarriedQuantity()).isEmpty();

        StagedSig withClarification = claimed.withClarifications(List.of(SigClarification.OD));
        assertThat(withClarification.clarifications()).containsExactly(SigClarification.OD);
        assertThat(claimed.clarifications()).isEmpty();

        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        card.recordProductChange(true);
        Prescription clone = card.copyForCalculation();
        assertThat(clone.getStagedSig()).isEqualTo(card.getStagedSig());
        assertThat(clone.isKnownStrengthRequired()).isTrue();
    }

    @Test
    void shouldEnforceNewCardQuantityOwnershipInvariants_acrossDirectionsAndQuantityEdits() {
        Prescription card = newTabletCard("METFORMIN", "500 mg", "30");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.DEFAULT);

        // Countable directions replace the default with a suggested quantity and clear any notice.
        editDirections(card, "Take 1 tab PO BID x 10 days");
        assertThat(card.getDispenseQuantityText()).isEqualTo("20");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(StagedSigCalculator.notice(card, request)).isEmpty();

        // Directions lacking only a length fall back to the default quantity with a default notice.
        editDirections(card, "Take 1 tab PO BID");
        assertThat(card.getDispenseQuantityText()).isEqualTo("30");
        assertThat(card.getDuration()).isEqualTo("15");
        assertThat(card.getDurationUnit()).isEqualTo("D");
        assertThat(StagedSigCalculator.notice(card, request)).contains("Default quantity");

        // Uncountable directions clear a CARLOS-owned quantity without restoring the default.
        editDirections(card, "Use as discussed");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        assertThat(StagedSigCalculator.notice(card, request)).contains("Quantity not calculated");

        // Deleting directions leaves quantity blank and notice empty (never restores default 30).
        editDirections(card, "");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(StagedSigCalculator.notice(card, request)).isEmpty();

        // Typing a quantity claims ownership; subsequent countable directions preserve it with a notice.
        editQuantity(card, "45");
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        editDirections(card, "Take 1 tab PO BID x 10 days");
        assertThat(card.getDispenseQuantityText()).isEqualTo("45");
        assertThat(StagedSigCalculator.notice(card, request)).isEqualTo("Check the quantity: the directions come to 20.");

        // Explicitly clearing a quantity keeps it blank and typed even after later no-length directions.
        editQuantity(card, "");
        assertThat(card.getDispenseQuantityText()).isEmpty();
        assertThat(card.getStagedSig().quantityOrigin()).isEqualTo(QuantityOrigin.TYPED);
        editDirections(card, "Take 1 tab PO BID");
        assertThat(card.getDispenseQuantityText()).isEmpty();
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
        assertThat(StagedSigCalculator.notice(renewal, request)).isEqualTo("Quantity updated (was 14).");

        // Contradicting renewal (inhaler carried as 1): stays 1 with a directions-come-to notice.
        Prescription inhaler = new Prescription(0, "999998", 1001);
        inhaler.setBrandName("SALBUTAMOL");
        inhaler.setDrugForm("METERED DOSE AEROSOL");
        inhaler.setSpecial("Inhale 2 puffs BID x 30 days");
        inhaler.setQuantity("1");
        editDirections(inhaler, "Inhale 2 puffs TID x 30 days");
        assertThat(inhaler.getDispenseQuantityText()).isEqualTo("1");
        assertThat(StagedSigCalculator.notice(inhaler, request))
                .isEqualTo("Check the quantity: the directions come to 180.");

        // Custom note: settlement and notice are always no-ops.
        Prescription note = new Prescription(0, "999998", 1001);
        note.setCustomNote(true);
        editDirections(note, "Custom clinical memo");
        assertThat(StagedSigCalculator.notice(note, request)).isEmpty();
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
        assertThat(StagedSigCalculator.notice(renamedTyped, request)).contains("Product changed");
    }

    @Test
    void shouldShowAtMostNotice_forStrengthCappedPrnDirections() {
        Prescription card = newTabletCard("TYLENOL", "500 mg", "30");
        editDirections(card, "Take 500 mg-1 g PO q4-6h prn, max 3 g/day x 10 days");

        assertThat(card.getDispenseQuantityText()).isEqualTo("60");
        assertThat(card.isQuantityAtMost()).isTrue();
        assertThat(StagedSigCalculator.notice(card, request)).contains("60");
    }

    @Test
    void shouldReportSaveBlockers_forAmbiguousEyeDirectionsOnDirectSavePaths() {
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        drops.setSpecial("1 drop OD x 30 days");

        String blocker = StagedSigCalculator.saveBlockerMessage(drops.getSpecial(), drops, request);
        assertThat(blocker).isNotBlank();

        String clear = StagedSigCalculator.saveBlockerMessage("1 drop left eye daily x 30 days", drops, request);
        assertThat(clear).isNull();
    }

    @Test
    void shouldPreserveAllStateTransitions_throughStagedSigBuilder() {
        StagedSig base = StagedSig.EMPTY
                .withDefaultQuantity(" 30 ")
                .withSuggestedQuantity()
                .withNoQuantityReason(NoQuantityReason.UNREAD_TEXT, "xyzzy")
                .withCalculationDetails("mL", true, "extra")
                .withClarifications(List.of(SigClarification.OD))
                .withDirectionsCountedQuantity("14")
                .withPreviousCarriedQuantity("28")
                .withProductChange(true)
                .withStructuredDirectionsEdited()
                .withDosingFieldEdited();

        assertThat(base.quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(base.defaultQuantity()).isEqualTo("30");
        assertThat(base.noQuantityReason()).isEqualTo(NoQuantityReason.UNREAD_TEXT);
        assertThat(base.unreadDirections()).isEqualTo("xyzzy");
        assertThat(base.calculatedQuantityUnit()).isEqualTo("mL");
        assertThat(base.quantityAtMost()).isTrue();
        assertThat(base.skippedDirections()).isEqualTo("extra");
        assertThat(base.clarifications()).containsExactly(SigClarification.OD);
        assertThat(base.directionsCountedQuantity()).isEqualTo("14");
        assertThat(base.previousCarriedQuantity()).isEqualTo("28");
        assertThat(base.knownStrengthRequired()).isTrue();
        assertThat(base.productChanged()).isTrue();
        assertThat(base.structuredDirectionsEdited()).isTrue();
        assertThat(base.dosingFieldEdited()).isTrue();

        StagedSig cleared = base.withClearedQuantity();
        assertThat(cleared.quantityOrigin()).isEqualTo(QuantityOrigin.CLEARED);
        assertThat(cleared.withQuantitySetDirectly().quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);
        assertThat(cleared.withClaimedQuantity().withQuantitySetDirectly().quantityOrigin())
                .isEqualTo(QuantityOrigin.TYPED);

        StagedSig copiedOwnership = StagedSig.EMPTY.withDispenseOwnershipFrom(base);
        assertThat(copiedOwnership.quantityOrigin()).isEqualTo(QuantityOrigin.SUGGESTED);
        assertThat(copiedOwnership.defaultQuantity()).isEqualTo("30");
        assertThat(copiedOwnership.unreadDirections()).isEmpty();
        assertThat(base.withDispenseOwnershipFrom(null).quantityOrigin()).isEqualTo(QuantityOrigin.CARRIED);

        StagedSig accepted = base.withAcceptedParsedDirections();
        assertThat(accepted.directionsCountedQuantity()).isEmpty();
        assertThat(accepted.previousCarriedQuantity()).isEmpty();
        assertThat(accepted.productChanged()).isFalse();
        assertThat(accepted.structuredDirectionsEdited()).isFalse();
        assertThat(accepted.dosingFieldEdited()).isFalse();
        assertThat(accepted.knownStrengthRequired()).isTrue();
        assertThat(accepted.withKnownStrengthRequired(false).knownStrengthRequired()).isFalse();
        assertThat(accepted.withProductChanged(true).productChanged()).isTrue();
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

        assertThat(StagedSigCalculator.localizedPolicyViolations(drops, french))
                .anySatisfy(msg -> assertThat(msg).contains("\u0153il droit"));
        assertThat(StagedSigCalculator.initialPolicyNotice(drops, french)).contains("\u0153il droit");
        assertThat(StagedSigCalculator.localizedPolicyViolations(drops, null)).isNotEmpty();

        // S19: an unchanged carried renewal (calculationSequence == 0) is exempt until edited.
        drops.retainStructuredDirections();
        assertThat(StagedSigCalculator.initialPolicyNotice(drops, french)).isEmpty();
        drops.advanceCalculationSequence();
        assertThat(StagedSigCalculator.initialPolicyNotice(drops, french)).contains("\u0153il droit");

        Prescription note = new Prescription(0, "999998", 1001);
        note.setCustomNote(true);
        note.setSpecial("1 drop OD x 30 days");
        assertThat(StagedSigCalculator.localizedPolicyViolations(note, french)).isEmpty();
        assertThat(StagedSigCalculator.initialPolicyNotice(note, french)).isEmpty();
        assertThat(StagedSigCalculator.initialPolicyNotice(null, french)).isEmpty();
    }

    @Test
    void shouldMapDrugFormsAndRedrawEligibility_inLegacyEditorView() {
        assertThat(StagedSigCalculator.administrationUnit("TABLET")).isEqualTo("Tabs");
        assertThat(StagedSigCalculator.administrationUnit("CAPLET")).isEqualTo("Tabs");
        assertThat(StagedSigCalculator.administrationUnit("CAPSULE")).isEqualTo("Caps");
        assertThat(StagedSigCalculator.administrationUnit("OPHTHALMIC SOLUTION")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("OTIC DROPS")).isEqualTo("Drops");
        assertThat(StagedSigCalculator.administrationUnit("ORAL SUSPENSION")).isEqualTo("mL");
        assertThat(StagedSigCalculator.administrationUnit("SOLUTION")).isEqualTo("mL");
        assertThat(StagedSigCalculator.administrationUnit("TRANSDERMAL PATCH")).isEqualTo("Patch");
        assertThat(StagedSigCalculator.administrationUnit("METERED DOSE AEROSOL")).isEqualTo("Puffs");
        assertThat(StagedSigCalculator.administrationUnit("NASAL SPRAY")).isEqualTo("Squirts");
        assertThat(StagedSigCalculator.administrationUnit("SUPPOSITORY")).isEqualTo("Supp");
        assertThat(StagedSigCalculator.administrationUnit("CREAM")).isEqualTo("gm");
        assertThat(StagedSigCalculator.administrationUnit("CUSTOM COMPOUND")).isEmpty();
        assertThat(StagedSigCalculator.administrationUnit(null)).isEmpty();

        Prescription simple = newTabletCard("METFORMIN", "500 mg", null);
        simple.setSpecial("Take 1 tab PO BID x 10 days");
        var simpleView = StagedSigCalculator.legacyEditorView(
                simple, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(simple), request);
        assertThat(simpleView.administrationUnit()).isEqualTo("Tabs");
        assertThat(simpleView.canRedrawFromFields()).isTrue();

        Prescription taper = newTabletCard("PREDNISONE", "5 mg", null);
        taper.setSpecial("Take 2 tabs TID x 3 days then 1 tab BID x 7 days");
        var taperView = StagedSigCalculator.legacyEditorView(
                taper, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(taper), request);
        assertThat(taperView.canRedrawFromFields()).isFalse();

        Prescription namedDays = newTabletCard("METFORMIN", "500 mg", null);
        namedDays.setSpecial("Take 1 tab on Mon and Tue for 10 days starting Monday");
        var namedView = StagedSigCalculator.legacyEditorView(
                namedDays, io.github.carlos_emr.carlos.prescript.util.RxUtil.readStoredDirections(namedDays), request);
        assertThat(namedView.canRedrawFromFields()).isFalse();
    }

    @Test
    void shouldCalculateExactLegacyQuantityPreviews_andRejectUnsafeOrIncompatibleInputs() {
        // Exact decimal, hourly, and periodic course math migrated from WriteScript.jsp.
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, "3", "1.5", "Q8H", "D", 1)).isEqualTo(10L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, "6", "1.25", "Q4-6H", "D", 1)).isEqualTo(16L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, "6", "1.25", " Q4-6H ", " D ", 1)).isEqualTo(16L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, "8", "1.05", "Q3-4H", "D", 1)).isEqualTo(18L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, "24", "0.1", "Q1-2H", "D", 1)).isEqualTo(6L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("0.25", null, "3", "1.5", "Q8H", "D", 1)).isEqualTo(2L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("0.2", null, "3", "10", "TID", "D", 1)).isEqualTo(6L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("0.20000000001", null, "3", "10", "TID", "D", 1)).isEqualTo(7L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity(".5", null, null, "28", "Q1Week", "D", 1)).isEqualTo(2L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("10", null, "1", "0.1", "OD", "W", 1)).isEqualTo(7L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("10", null, "1", "0.1", "OD", "M", 1)).isEqualTo(30L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1/2", null, "3", "10", "TID", "D", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, null, "1", "Q2Week", "W", 2)).isEqualTo(2L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, null, "14", "Q2Week", "D", 1)).isEqualTo(2L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, null, "15", "Q2Week", "D", 1)).isEqualTo(4L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, null, "30", "Q1Week", "D", 1)).isEqualTo(10L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("3", null, null, "31", "Q1Month", "D", 1)).isEqualTo(6L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1.5", "3/2", null, "8", "Q1Week", "D", 1)).isEqualTo(3L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("2", null, null, "8", "twice weekly", "D", 1)).isEqualTo(6L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, null, "4", "twice weekly", "W", 1)).isEqualTo(8L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, null, "4", "unknown", "W", 1)).isNull();

        // Exact staged 1/3 ratio yields 30 over 90 days; edited decimal 0.33333334 yields 31.
        Prescription thirdTab = newTabletCard("WARFARIN", "3 mg", null);
        thirdTab.setSpecial("Take 1/3 tab PO OD x 90 days");
        StagedSigCalculator.applyStagedInstructions(thirdTab, thirdTab.getSpecial());
        String recordedThird = thirdTab.getTakeMinString();
        var exactPreview = StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        recordedThird, recordedThird, true, true, "OD", "1", "1", "90", "D", "Tabs", "", "", 1, false),
                request);
        assertThat(exactPreview.available()).isTrue();
        assertThat(exactPreview.suggestedMin()).isEqualTo(30L);
        assertThat(exactPreview.suggestedMax()).isEqualTo(30L);

        var editedDecimalPreview = StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        recordedThird, recordedThird, false, false, "OD", "1", "1", "90", "D", "Tabs", "", "", 1, false),
                request);
        assertThat(editedDecimalPreview.available()).isTrue();
        assertThat(editedDecimalPreview.suggestedMax()).isEqualTo(31L);

        // Bilateral drops count both eyes; incompatible bottle unitName and taper sites=0 are withheld.
        Prescription drops = new Prescription(0, "999998", 1001);
        drops.setBrandName("TIMOLOL");
        drops.setDrugForm("OPHTHALMIC SOLUTION");
        drops.setSpecial("Instill 1 drop in each eye twice weekly x 4 weeks");
        var eyePreview = StagedSigCalculator.previewLegacyQuantity(drops,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "drop", "", 2, false),
                request);
        assertThat(eyePreview.available()).isTrue();
        assertThat(eyePreview.suggestedMin()).isEqualTo(16L);
        assertThat(eyePreview.suggestedMax()).isEqualTo(16L);

        var bottleMismatch = StagedSigCalculator.previewLegacyQuantity(drops,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "bottle", "", 2, false),
                request);
        assertThat(bottleMismatch.available()).isFalse();

        var historicalQtyUnit = StagedSigCalculator.previewLegacyQuantity(drops,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "twice weekly", "", "", "4", "W", "Drops", "", "1 bottle", 2, false),
                request);
        assertThat(historicalQtyUnit.available()).isFalse();

        // Client cannot override a taper's stored sites=0 up to sites=2.
        Prescription taper = newTabletCard("PREDNISONE", "5 mg", null);
        taper.setSpecial("Take 2 tabs TID x 3 days then 1 tab BID x 7 days");
        var taperPreview = StagedSigCalculator.previewLegacyQuantity(taper,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "2", "2", false, false, "TID", "3", "3", "10", "D", "Tabs", "", "", 2, false),
                request);
        assertThat(taperPreview.available()).isFalse();
        assertThat(taperPreview.canRedrawFromFields()).isFalse();

        // DrugRef strength unit ("MG") paired with matching tablet dispensing unit ("tablets") remains compatible.
        var strengthCompatible = StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "2", false, false, "BID", "2", "2", "7", "D", "MG", "tablets", "", 1, false),
                request);
        assertThat(strengthCompatible.available()).isTrue();
        assertThat(strengthCompatible.suggestedMin()).isEqualTo(14L);
        assertThat(strengthCompatible.suggestedMax()).isEqualTo(28L);

        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab, null, request).available()).isFalse();

        // Edge-case coverage: null card, null/mismatched sites, invalid/overflow/scientific decimals,
        // malformed exact ratios, unknown/blank frequencies, empty strength units, and combined notices.
        StagedSig normalized = new StagedSig(null, null, null, null, null, false, null, null, null, null,
                false, false, false, false);
        assertThat(normalized.clarifications()).isEmpty();
        assertThat(normalized.quantityOrigin()).isEqualTo(StagedSig.QuantityOrigin.CARRIED);

        assertThat(StagedSigCalculator.legacyEditorView(null, null, request).administrationUnit()).isEmpty();
        assertThat(StagedSigCalculator.previewLegacyQuantity(null,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", null, false),
                request).suggestedMax()).isEqualTo(7L);
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "", "tablets", "", null, false),
                request).available()).isFalse();
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 2, false),
                request).available()).isFalse();
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "2", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, false),
                request).available()).isFalse();
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "BOGUS_FREQ", "", "", "7", "D", "Tabs", "", "", 1, false),
                request).available()).isFalse();
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, true),
                request).available()).isFalse();
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", true, true, "OD", "1", "1", "7", "D", "Tabs", "", "", 1, false),
                request).suggestedMax()).isEqualTo(7L);
        assertThat(StagedSigCalculator.previewLegacyQuantity(thirdTab,
                new StagedSigCalculator.LegacyQuantityRequest(
                        "1", "1", false, false, "OD", "", "", "7", "D", "Tabs", "", "", 1, false),
                request).suggestedMax()).isEqualTo(7L);

        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, "1", "7", "OD", "D", 0)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, "1", "7", "OD", "Y", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("9007199254740992", null, "1", "1", "OD", "D", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", "1", "1", "7", "OD", "D", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", "1/0", "1", "7", "OD", "D", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", "1e2/1e1", "1", "1", "OD", "D", 1)).isEqualTo(10L);
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", "1e40/1", "1", "1", "OD", "D", 1)).isNull();
        assertThat(StagedSigCalculator.ceilDispenseQuantity("1", null, "", "7", "", "D", 1)).isNull();

        Prescription atMostAndSkipped = newTabletCard("HYDROMORPHONE", "1 mg", null);
        atMostAndSkipped.setQuantity("20");
        atMostAndSkipped.setStagedSig(StagedSig.EMPTY.withSuggestedQuantity()
                .withCalculationDetails("", true, "check BP twice weekly"));
        assertThat(StagedSigCalculator.notice(atMostAndSkipped, request)).contains("20").contains("check BP");
    }
}
