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
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of staged prescription-direction calculation and quantity-ownership state held
 * on a {@link RxPrescriptionData.Prescription} card prior to saving.
 *
 * <p>Grouping quantity ownership, parser withholding/clarification feedback, and card-edit flags
 * into a single immutable value object makes conflicting ownership states (such as a quantity being
 * simultaneously CARLOS-suggested and prescriber-typed) unrepresentable and allows staged cards to
 * copy or publish calculation state atomically.
 *
 * @param quantityOrigin            QuantityOrigin who chose the current card quantity
 * @param defaultQuantity           String the prescriber's default quantity this card started with, or {@code null}
 * @param noQuantityReason          NoQuantityReason why directions yielded no suggested quantity, or {@code null}
 * @param unreadDirections          String unparsed direction words when {@code noQuantityReason} is unread text
 * @param calculatedQuantityUnit    String informational unit ({@code mL} or {@code g}) for a calculated measure
 * @param quantityAtMost            boolean whether the calculated quantity is a PRN upper bound
 * @param skippedDirections         String dosing or numeric words skipped while reading directions
 * @param clarifications            List of structured clarification codes raised while reading directions
 * @param directionsCountedQuantity String count derived from directions when a prescriber-owned quantity was kept
 * @param previousCarriedQuantity   String carried renewal quantity replaced when directions changed
 * @param knownStrengthRequired     boolean whether replacing a product removed a previously known strength
 * @param productChanged            boolean whether the product changed since the last directions edit
 * @param structuredDirectionsEdited boolean whether structured fields were edited directly on the card
 * @param dosingFieldEdited         boolean whether dose, frequency, duration, or PRN was edited beside directions
 * @since 2026-12-24
 */
public record StagedSig(
        QuantityOrigin quantityOrigin,
        String defaultQuantity,
        NoQuantityReason noQuantityReason,
        String unreadDirections,
        String calculatedQuantityUnit,
        boolean quantityAtMost,
        String skippedDirections,
        List<SigClarification> clarifications,
        String directionsCountedQuantity,
        String previousCarriedQuantity,
        boolean knownStrengthRequired,
        boolean productChanged,
        boolean structuredDirectionsEdited,
        boolean dosingFieldEdited) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Who chose the quantity currently displayed on the staged prescribing card.
     *
     * @since 2026-12-24
     */
    public enum QuantityOrigin {
        /** Carried from a historical prescription, favourite, or direct model assignment. */
        CARRIED,
        /** Calculated from directions by CARLOS. */
        SUGGESTED,
        /** Filled from the prescriber's configured default quantity. */
        DEFAULT,
        /** Intentionally left blank by CARLOS when directions could not be counted. */
        CLEARED,
        /** Typed or explicitly cleared by the prescriber on this card. */
        TYPED;

        /**
         * Returns {@code true} when CARLOS (rather than the prescriber or a carried record) owns
         * the current quantity state, so a subsequent directions edit may replace or clear it.
         *
         * @return boolean {@code true} for {@link #SUGGESTED}, {@link #DEFAULT}, or {@link #CLEARED}
         */
        public boolean isSuggested() {
            return this == SUGGESTED || this == DEFAULT || this == CLEARED;
        }

        /**
         * Returns {@code true} when the prescriber explicitly typed or cleared the quantity on this card.
         *
         * @return boolean {@code true} only for {@link #TYPED}
         */
        public boolean isTyped() {
            return this == TYPED;
        }
    }

    /** Initial staged state for a freshly constructed prescription card. */
    public static final StagedSig EMPTY = new StagedSig(
            QuantityOrigin.CARRIED, null, null, "", "", false, "", List.of(), "", "", false, false, false, false);

    /**
     * Normalizes nullable text and collection components to non-null immutable values.
     */
    public StagedSig {
        quantityOrigin = Objects.requireNonNullElse(quantityOrigin, QuantityOrigin.CARRIED);
        unreadDirections = StringUtils.defaultString(unreadDirections);
        calculatedQuantityUnit = StringUtils.defaultString(calculatedQuantityUnit);
        skippedDirections = StringUtils.defaultString(skippedDirections);
        clarifications = clarifications == null ? List.of() : List.copyOf(clarifications);
        directionsCountedQuantity = StringUtils.defaultString(directionsCountedQuantity);
        previousCarriedQuantity = StringUtils.defaultString(previousCarriedQuantity);
    }

    /**
     * Returns whether CARLOS chose the current quantity (calculated, default, or cleared).
     *
     * @return boolean {@code true} when CARLOS owns the current quantity
     */
    public boolean isQuantitySuggested() {
        return quantityOrigin.isSuggested();
    }

    /**
     * Returns whether the prescriber typed or explicitly cleared the quantity on this card.
     *
     * @return boolean {@code true} when the quantity was typed on this card
     */
    public boolean isQuantityTyped() {
        return quantityOrigin.isTyped();
    }

    /**
     * Marks the quantity as calculated by CARLOS.
     *
     * @return StagedSig updated state with {@link QuantityOrigin#SUGGESTED}
     */
    public StagedSig withSuggestedQuantity() {
        return withQuantityOrigin(QuantityOrigin.SUGGESTED);
    }

    /**
     * Records the prescriber's default quantity and marks it as CARLOS-filled.
     *
     * @param defaultQty String the default quantity setting
     * @return StagedSig updated state with {@link QuantityOrigin#DEFAULT} and trimmed default quantity
     */
    public StagedSig withDefaultQuantity(String defaultQty) {
        return new StagedSig(
                QuantityOrigin.DEFAULT,
                StringUtils.trimToNull(defaultQty),
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Marks the quantity as intentionally cleared by CARLOS so subsequent uncounted or no-length
     * directions can continue managing it.
     *
     * @return StagedSig updated state with {@link QuantityOrigin#CLEARED}
     */
    public StagedSig withClearedQuantity() {
        return withQuantityOrigin(QuantityOrigin.CLEARED);
    }

    /**
     * Records a direct {@code setQuantity} call, releasing CARLOS ownership without losing an
     * existing {@link QuantityOrigin#TYPED} mark.
     *
     * @return StagedSig updated state with {@link QuantityOrigin#CARRIED} if previously suggested
     */
    public StagedSig withQuantitySetDirectly() {
        return quantityOrigin.isSuggested() ? withQuantityOrigin(QuantityOrigin.CARRIED) : this;
    }

    /**
     * Marks the quantity as explicitly owned by the prescriber on this card and clears any prior
     * carried-quantity replacement notice.
     *
     * @return StagedSig updated state with {@link QuantityOrigin#TYPED}
     */
    public StagedSig withClaimedQuantity() {
        return new StagedSig(
                QuantityOrigin.TYPED,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                "",
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Copies only dispense-quantity ownership ({@code quantityOrigin} and {@code defaultQuantity})
     * from {@code source}, preserving this instance's parser feedback and edit flags.
     *
     * @param source StagedSig state supplying quantity ownership
     * @return StagedSig updated state
     */
    public StagedSig withDispenseOwnershipFrom(StagedSig source) {
        StagedSig resolved = Objects.requireNonNullElse(source, EMPTY);
        return new StagedSig(
                resolved.quantityOrigin,
                resolved.defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Updates the parser withholding reason and any associated unread direction fragment.
     *
     * @param reason NoQuantityReason withholding reason, or {@code null}
     * @param unread String unread text snippet, or {@code null}
     * @return StagedSig updated state
     */
    public StagedSig withNoQuantityReason(NoQuantityReason reason, String unread) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                reason,
                unread,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Updates informational calculation metadata (measured unit, PRN upper-bound flag, skipped text).
     *
     * @param unit    String informational measure unit ({@code mL} or {@code g}), or empty
     * @param atMost  boolean whether the quantity is an as-needed upper bound
     * @param skipped String skipped dosing/numeric words, or empty
     * @return StagedSig updated state
     */
    public StagedSig withCalculationDetails(String unit, boolean atMost, String skipped) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                unit,
                atMost,
                skipped,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Replaces the list of structured direction clarifications.
     *
     * @param newClarifications List of clarification codes, possibly {@code null}
     * @return StagedSig updated state
     */
    public StagedSig withClarifications(List<SigClarification> newClarifications) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                newClarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Records what the directions calculated to when a prescriber-owned quantity was kept instead.
     *
     * @param counted String calculated count, or empty
     * @return StagedSig updated state
     */
    public StagedSig withDirectionsCountedQuantity(String counted) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                counted,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Records the carried renewal quantity replaced when an edit recalculated it.
     *
     * @param carried String previous carried quantity, or empty
     * @return StagedSig updated state
     */
    public StagedSig withPreviousCarriedQuantity(String carried) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                carried,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Marks a product change on this card and records whether a previously known strength was lost.
     *
     * @param missingStrength boolean {@code true} when the product change removed a known strength
     * @return StagedSig updated state
     */
    public StagedSig withProductChange(boolean missingStrength) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                missingStrength,
                true,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Updates the {@code productChanged} flag (for example, clearing it after persistence).
     *
     * @param changed boolean new {@code productChanged} flag
     * @return StagedSig updated state
     */
    public StagedSig withProductChanged(boolean changed) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                changed,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Updates the {@code knownStrengthRequired} flag.
     *
     * @param required boolean whether a known strength is required
     * @return StagedSig updated state
     */
    public StagedSig withKnownStrengthRequired(boolean required) {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                required,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }

    /**
     * Clears older edit and notice flags when a fresh directions calculation is accepted, without
     * forgetting {@code knownStrengthRequired}.
     *
     * @return StagedSig updated state
     */
    public StagedSig withAcceptedParsedDirections() {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                "",
                "",
                knownStrengthRequired,
                false,
                false,
                false);
    }

    /**
     * Marks that structured fields were edited directly on the card.
     *
     * @return StagedSig updated state
     */
    public StagedSig withStructuredDirectionsEdited() {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                true,
                dosingFieldEdited);
    }

    /**
     * Marks that a dosing field (dose, frequency, duration, or PRN) was edited beside the directions.
     *
     * @return StagedSig updated state
     */
    public StagedSig withDosingFieldEdited() {
        return new StagedSig(
                quantityOrigin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                true);
    }

    private StagedSig withQuantityOrigin(QuantityOrigin origin) {
        return new StagedSig(
                origin,
                defaultQuantity,
                noQuantityReason,
                unreadDirections,
                calculatedQuantityUnit,
                quantityAtMost,
                skippedDirections,
                clarifications,
                directionsCountedQuantity,
                previousCarriedQuantity,
                knownStrengthRequired,
                productChanged,
                structuredDirectionsEdited,
                dosingFieldEdited);
    }
}
