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
}
