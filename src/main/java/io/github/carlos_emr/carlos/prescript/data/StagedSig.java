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

import io.github.carlos_emr.carlos.prescript.sig.ExactAmount;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import org.apache.commons.lang3.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of staged prescription-direction calculation, provenance, validation, and
 * quantity-ownership state held on a {@link RxPrescriptionData.Prescription} card prior to saving.
 *
 * <p>Consolidating card origin, quantity ownership, duration provenance, exact parsed dose bounds,
 * stored historical/favorite provenance, catalog route metadata, parser feedback, policy violations,
 * and card-edit flags into a single immutable value object eliminates conflicting split-state
 * transitions and lets staged cards copy or publish calculation state atomically.
 *
 * @param quantityOrigin             QuantityOrigin who chose the current card quantity
 * @param defaultQuantity            String the prescriber's default quantity this card started with, or {@code null}
 * @param quantityFeedback           QuantityFeedback parser withholding, unit, skipped-text, and comparison feedback
 * @param clarifications             List of structured clarification codes raised while reading directions
 * @param knownStrengthRequired      boolean whether replacing a product removed a previously known strength
 * @param productChanged             boolean whether the product changed since the last directions edit
 * @param structuredDirectionsEdited boolean whether structured fields were edited directly on the card
 * @param dosingFieldEdited          boolean whether dose, frequency, duration, or PRN was edited beside directions
 * @param cardOrigin                 CardOrigin whether this card is new, renewed from an issued Rx, or from a favorite
 * @param carriedDirections          boolean whether structured directions should be preserved across redraws
 * @param durationProvenance         DurationProvenance how the current duration field was established
 * @param exactDoseBounds            ExactDoseBounds exact parsed minimum/maximum rational doses
 * @param storedProvenance           StoredProvenance historical/favorite dispense, dosage, and course provenance
 * @param policyViolations           List of policy/clarification violation strings from the last parse
 * @param catalogRoute               String immutable DrugRef/catalog route hint (e.g. {@code OPHTHALMIC}, {@code OTIC})
 * @since 2026-12-24
 */
public record StagedSig(
        QuantityOrigin quantityOrigin,
        String defaultQuantity,
        QuantityFeedback quantityFeedback,
        List<SigClarification> clarifications,
        boolean knownStrengthRequired,
        boolean productChanged,
        boolean structuredDirectionsEdited,
        boolean dosingFieldEdited,
        CardOrigin cardOrigin,
        boolean carriedDirections,
        DurationProvenance durationProvenance,
        ExactDoseBounds exactDoseBounds,
        StoredProvenance storedProvenance,
        List<String> policyViolations,
        String catalogRoute) implements Serializable {

    @Serial
    private static final long serialVersionUID = 3L;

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

    /**
     * Provenance of the staged card itself so unchanged renewals of already-issued prescriptions
     * are never conflated with newly staged favorite templates or freshly authored prescriptions.
     *
     * @since 2026-12-25
     */
    public enum CardOrigin {
        /** Newly authored prescription card. */
        NEW,
        /** Renewed (ReRx) or loaded directly from an issued chart prescription. */
        RENEWAL_FROM_ISSUED,
        /** Staged from a saved favorite template (not yet issued for this patient). */
        FAVORITE_TEMPLATE
    }

    /**
     * How the card's current duration value was established.
     *
     * @since 2026-12-25
     */
    public enum DurationProvenance {
        /** No user-specified, Mitte, or quantity-estimated duration provenance. */
        NONE,
        /** Explicitly specified by the prescriber or parsed from directions text. */
        USER_SPECIFIED,
        /** Derived from a time-based Mitte dispensing unit (e.g. {@code 30 days}). */
        MITTE,
        /** Estimated from a bare dispense count and schedule. */
        ESTIMATED_FROM_QUANTITY;

        /**
         * Returns {@code true} when the duration is pinned (explicitly specified or Mitte-derived).
         *
         * @return boolean {@code true} for {@link #USER_SPECIFIED} or {@link #MITTE}
         */
        public boolean isSpecifiedByUser() {
            return this == USER_SPECIFIED || this == MITTE;
        }

        /**
         * Returns {@code true} when the duration was derived from a Mitte time unit.
         *
         * @return boolean {@code true} only for {@link #MITTE}
         */
        public boolean isFromMitte() {
            return this == MITTE;
        }

        /**
         * Returns {@code true} when the duration was estimated from a dispense quantity.
         *
         * @return boolean {@code true} only for {@link #ESTIMATED_FROM_QUANTITY}
         */
        public boolean isEstimatedFromQuantity() {
            return this == ESTIMATED_FROM_QUANTITY;
        }
    }

    /**
     * Exact rational minimum and maximum doses recorded by the directions parser.
     *
     * <p>A manual float edit through {@code setTakeMin(float)} or {@code setTakeMax(float)} clears
     * only the corresponding bound, allowing conflict checks to distinguish parsed bounds from
     * manually entered bounds without reparsing string ratios.
     *
     * @param min ExactAmount exact parsed lower dose, or {@code null} when unparsed/manually entered
     * @param max ExactAmount exact parsed upper dose, or {@code null} when unparsed/manually entered
     * @since 2026-12-25
     */
    public record ExactDoseBounds(ExactAmount min, ExactAmount max) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;

        /** No exact parsed dose bounds recorded. */
        public static final ExactDoseBounds NONE = new ExactDoseBounds(null, null);

        /**
         * Returns {@code true} when at least one bound originated from exact direction parsing.
         *
         * @return boolean {@code true} if {@code min} or {@code max} is present
         */
        public boolean hasAnyParsed() {
            return min != null || max != null;
        }

        /**
         * Returns {@code true} when the minimum dose bound is parsed.
         *
         * @return boolean {@code true} if {@code min != null}
         */
        public boolean hasParsedMin() {
            return min != null;
        }

        /**
         * Returns {@code true} when the maximum dose bound is parsed.
         *
         * @return boolean {@code true} if {@code max != null}
         */
        public boolean hasParsedMax() {
            return max != null;
        }

        /**
         * Formats the exact minimum ratio as {@code numerator/denominator}, or {@code null} when absent.
         *
         * @return String ratio text or {@code null}
         */
        public String minText() {
            return min == null ? null : min.numerator() + "/" + min.denominator();
        }

        /**
         * Formats the exact maximum ratio as {@code numerator/denominator}, or {@code null} when absent.
         *
         * @return String ratio text or {@code null}
         */
        public String maxText() {
            return max == null ? null : max.numerator() + "/" + max.denominator();
        }

        /**
         * Replaces only the minimum dose bound.
         *
         * @param newMin ExactAmount new minimum bound, or {@code null} to clear
         * @return ExactDoseBounds updated bounds
         */
        public ExactDoseBounds withMin(ExactAmount newMin) {
            return new ExactDoseBounds(newMin, max);
        }

        /**
         * Replaces only the maximum dose bound.
         *
         * @param newMax ExactAmount new maximum bound, or {@code null} to clear
         * @return ExactDoseBounds updated bounds
         */
        public ExactDoseBounds withMax(ExactAmount newMax) {
            return new ExactDoseBounds(min, newMax);
        }
    }

    /**
     * Calculation feedback, withholding diagnostics, and quantity-comparison notices produced while
     * reading directions or reconciling a prescriber-owned or carried quantity.
     *
     * @param noQuantityReason          NoQuantityReason why directions yielded no suggested quantity, or {@code null}
     * @param unreadDirections          String unparsed direction words when {@code noQuantityReason} is unread text
     * @param calculatedQuantityUnit    String informational unit ({@code mL} or {@code g}) for a calculated measure
     * @param quantityAtMost            boolean whether the calculated quantity is a PRN upper bound
     * @param skippedDirections         String dosing or numeric words skipped while reading directions
     * @param directionsCountedQuantity String count derived from directions when a prescriber-owned quantity was kept
     * @param previousCarriedQuantity   String carried renewal quantity replaced when directions changed
     * @since 2026-12-25
     */
    public record QuantityFeedback(
            NoQuantityReason noQuantityReason,
            String unreadDirections,
            String calculatedQuantityUnit,
            boolean quantityAtMost,
            String skippedDirections,
            String directionsCountedQuantity,
            String previousCarriedQuantity) implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /** Empty calculation feedback for a freshly constructed or clean card. */
        public static final QuantityFeedback EMPTY = new QuantityFeedback(null, "", "", false, "", "", "");

        /** Normalizes nullable feedback text components to non-null strings. */
        public QuantityFeedback {
            unreadDirections = StringUtils.defaultString(unreadDirections);
            calculatedQuantityUnit = StringUtils.defaultString(calculatedQuantityUnit);
            skippedDirections = StringUtils.defaultString(skippedDirections);
            directionsCountedQuantity = StringUtils.defaultString(directionsCountedQuantity);
            previousCarriedQuantity = StringUtils.defaultString(previousCarriedQuantity);
        }

        /**
         * Updates the parser withholding reason and any associated unread direction fragment.
         *
         * @param reason NoQuantityReason withholding reason, or {@code null}
         * @param unread String unread text snippet, or {@code null}
         * @return QuantityFeedback updated feedback
         */
        public QuantityFeedback withNoQuantityReason(NoQuantityReason reason, String unread) {
            return new QuantityFeedback(reason, unread, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, directionsCountedQuantity, previousCarriedQuantity);
        }

        /**
         * Updates informational calculation metadata (measured unit, PRN upper-bound flag, skipped text).
         *
         * @param unit    String informational measure unit ({@code mL} or {@code g}), or empty
         * @param atMost  boolean whether the quantity is an as-needed upper bound
         * @param skipped String skipped dosing/numeric words, or empty
         * @return QuantityFeedback updated feedback
         */
        public QuantityFeedback withCalculationDetails(String unit, boolean atMost, String skipped) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, unit, atMost,
                    skipped, directionsCountedQuantity, previousCarriedQuantity);
        }

        /**
         * Records what the directions calculated to when a prescriber-owned quantity was kept instead.
         *
         * @param counted String calculated count, or empty
         * @return QuantityFeedback updated feedback
         */
        public QuantityFeedback withDirectionsCountedQuantity(String counted) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, counted, previousCarriedQuantity);
        }

        /**
         * Records the carried renewal quantity replaced when an edit recalculated it.
         *
         * @param carried String previous carried quantity, or empty
         * @return QuantityFeedback updated feedback
         */
        public QuantityFeedback withPreviousCarriedQuantity(String carried) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, directionsCountedQuantity, carried);
        }

        /**
         * Clears stale quantity-comparison notices ({@code directionsCountedQuantity} and
         * {@code previousCarriedQuantity}).
         *
         * @return QuantityFeedback updated feedback
         */
        public QuantityFeedback withoutQuantityCheckNotices() {
            if (directionsCountedQuantity.isEmpty() && previousCarriedQuantity.isEmpty()) {
                return this;
            }
            return new QuantityFeedback(noQuantityReason, unreadDirections, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, "", "");
        }
    }

    /**
     * Historical and favorite source provenance kept on a staged card so unchanged fields round-trip
     * faithfully without mutating recorded SQL NULLs or package wordings.
     *
     * @param storedQuantity               String original stored quantity text (may be {@code null})
     * @param storedUnitName               String original stored dispense unit text (may be {@code null})
     * @param preserveStoredDispenseFields boolean whether {@code storedQuantity}/{@code storedUnitName} remain authoritative
     * @param carriedPackageUnit           String verified package unit carried from an issued Rx
     * @param unconfirmedDispenseUnit      String unconfirmed imported dispense unit kept solely for reconciliation
     * @param storedDosage                 String original stored dosage string (may be {@code null})
     * @param preserveStoredDosage         boolean whether {@code storedDosage} remains authoritative
     * @param favoriteCourse               boolean whether the card carries a recorded favorite course
     * @param authoredFavoriteEndDate      Instant explicitly chosen end date for an unquantified favorite course
     * @since 2026-12-25
     */
    public record StoredProvenance(
            String storedQuantity,
            String storedUnitName,
            boolean preserveStoredDispenseFields,
            String carriedPackageUnit,
            String unconfirmedDispenseUnit,
            String storedDosage,
            boolean preserveStoredDosage,
            boolean favoriteCourse,
            Instant authoredFavoriteEndDate) implements Serializable {

        @Serial
        private static final long serialVersionUID = 2L;

        /** Empty provenance for a freshly created card. */
        public static final StoredProvenance EMPTY = new StoredProvenance(
                null, null, false, null, null, null, false, false, null);

        /**
         * Records unchanged stored quantity and dispense unit text, marking them authoritative.
         *
         * @param quantityText String stored quantity text (may be {@code null})
         * @param dispenseUnit String stored dispense unit (may be {@code null})
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withStoredQuantity(String quantityText, String dispenseUnit) {
            return new StoredProvenance(quantityText, dispenseUnit, true, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        /**
         * Records unchanged stored quantity, dispense unit, and dosage text together.
         *
         * @param quantityText String stored quantity text (may be {@code null})
         * @param dispenseUnit String stored dispense unit (may be {@code null})
         * @param dosageText   String stored dosage text (may be {@code null})
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withStoredMedicationText(String quantityText, String dispenseUnit, String dosageText) {
            return new StoredProvenance(quantityText, dispenseUnit, true, carriedPackageUnit,
                    unconfirmedDispenseUnit, dosageText, true, favoriteCourse, authoredFavoriteEndDate);
        }

        /**
         * Releases preservation of stored dispense fields when the prescriber edits quantity or unitName.
         *
         * @return StoredProvenance updated provenance with {@code preserveStoredDispenseFields=false}
         */
        public StoredProvenance withoutPreservedDispenseFields() {
            return preserveStoredDispenseFields
                    ? new StoredProvenance(storedQuantity, storedUnitName, false, carriedPackageUnit,
                            unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate)
                    : this;
        }

        /**
         * Releases preservation of stored dosage when dosage is mutated.
         *
         * @return StoredProvenance updated provenance with {@code preserveStoredDosage=false}
         */
        public StoredProvenance withoutPreservedDosage() {
            return preserveStoredDosage
                    ? new StoredProvenance(storedQuantity, storedUnitName, preserveStoredDispenseFields, carriedPackageUnit,
                            unconfirmedDispenseUnit, storedDosage, false, favoriteCourse, authoredFavoriteEndDate)
                    : this;
        }

        /**
         * Copies only the dispense-related stored fields from {@code source}.
         *
         * @param source StoredProvenance provenance providing dispense metadata
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withDispenseFieldsFrom(StoredProvenance source) {
            StoredProvenance resolved = Objects.requireNonNullElse(source, EMPTY);
            return new StoredProvenance(resolved.storedQuantity, resolved.storedUnitName,
                    resolved.preserveStoredDispenseFields, resolved.carriedPackageUnit,
                    resolved.unconfirmedDispenseUnit, storedDosage, preserveStoredDosage,
                    favoriteCourse, authoredFavoriteEndDate);
        }

        /**
         * Updates the verified carried package unit.
         *
         * @param packageUnit String carried package unit, or {@code null}
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withCarriedPackageUnit(String packageUnit) {
            return new StoredProvenance(storedQuantity, storedUnitName, preserveStoredDispenseFields, packageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        /**
         * Updates the unconfirmed imported dispense unit.
         *
         * @param unit String unconfirmed dispense unit, or {@code null}
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withUnconfirmedDispenseUnit(String unit) {
            return new StoredProvenance(storedQuantity, storedUnitName, preserveStoredDispenseFields, carriedPackageUnit,
                    unit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        /**
         * Updates whether this card carries a recorded favorite course.
         *
         * @param favorite boolean whether a favorite course is recorded
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withFavoriteCourse(boolean favorite) {
            return new StoredProvenance(storedQuantity, storedUnitName, preserveStoredDispenseFields, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favorite, authoredFavoriteEndDate);
        }

        /**
         * Updates the explicitly authored favorite end date.
         *
         * @param endDate Instant authored favorite end date, or {@code null}
         * @return StoredProvenance updated provenance
         */
        public StoredProvenance withAuthoredFavoriteEndDate(Instant endDate) {
            return new StoredProvenance(storedQuantity, storedUnitName, preserveStoredDispenseFields, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, endDate);
        }
    }

    /**
     * Optimistic draft-version and calculation-window state for concurrent card edits.
     *
     * @param draftRevision          String unique UUID for the current draft version
     * @param calculationSequence    int monotonic clinical/calculation edit counter
     * @param calculationWindow      String browser window id owning the current calculation burst, or {@code null}
     * @param calculationWindowStart int sequence at which {@code calculationWindow} began
     * @since 2026-12-25
     */
    public record DraftVersion(
            String draftRevision,
            int calculationSequence,
            String calculationWindow,
            int calculationWindowStart) implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Creates a fresh draft version with a new random UUID and sequence zero.
         *
         * @return DraftVersion fresh draft version
         */
        public static DraftVersion fresh() {
            return new DraftVersion(UUID.randomUUID().toString(), 0, null, 0);
        }

        /**
         * Consumes the current draft revision, resetting sequence and active calculation window.
         *
         * @return DraftVersion next draft version
         */
        public DraftVersion advanceRevision() {
            return new DraftVersion(UUID.randomUUID().toString(), 0, null, calculationWindowStart);
        }

        /**
         * Advances the calculation sequence by one and closes any active window burst.
         *
         * @return DraftVersion incremented draft version
         */
        public DraftVersion advanceSequence() {
            return new DraftVersion(draftRevision, calculationSequence + 1, null, calculationWindowStart);
        }

        /**
         * Records a specific calculation sequence and closes any active window burst.
         *
         * @param sequence int recorded sequence
         * @return DraftVersion updated draft version
         */
        public DraftVersion withSequence(int sequence) {
            return new DraftVersion(draftRevision, sequence, null, calculationWindowStart);
        }

        /**
         * Returns whether a calculation acknowledged at {@code acknowledged} by {@code window} may proceed.
         *
         * @param acknowledged int last sequence observed by the caller
         * @param window       String requesting browser window id, or {@code null}
         * @return boolean {@code true} when the calculation is still current
         */
        public boolean canCalculateFrom(int acknowledged, String window) {
            return acknowledged == calculationSequence
                    || (window != null && window.equals(calculationWindow)
                            && acknowledged >= calculationWindowStart && acknowledged < calculationSequence);
        }

        /**
         * Records a published window calculation.
         *
         * @param sequence     int new sequence
         * @param acknowledged int sequence observed by the requesting window
         * @param window       String requesting browser window id, or {@code null}
         * @return DraftVersion updated draft version
         */
        public DraftVersion withWindowCalculation(int sequence, int acknowledged, String window) {
            int windowStart = window != null && window.equals(calculationWindow) ? calculationWindowStart : acknowledged;
            return new DraftVersion(draftRevision, sequence, window, windowStart);
        }
    }

    /** Initial staged state for a freshly constructed prescription card. */
    public static final StagedSig EMPTY = new StagedSig(
            QuantityOrigin.CARRIED, null, QuantityFeedback.EMPTY, List.of(),
            false, false, false, false,
            CardOrigin.NEW, false, DurationProvenance.NONE, ExactDoseBounds.NONE,
            StoredProvenance.EMPTY, List.of(), "");

    /**
     * Normalizes nullable text, enum, value-object, and collection components to non-null immutable values.
     */
    public StagedSig {
        quantityOrigin = Objects.requireNonNullElse(quantityOrigin, QuantityOrigin.CARRIED);
        quantityFeedback = Objects.requireNonNullElse(quantityFeedback, QuantityFeedback.EMPTY);
        clarifications = clarifications == null ? List.of() : List.copyOf(clarifications);
        cardOrigin = Objects.requireNonNullElse(cardOrigin, CardOrigin.NEW);
        durationProvenance = Objects.requireNonNullElse(durationProvenance, DurationProvenance.NONE);
        exactDoseBounds = Objects.requireNonNullElse(exactDoseBounds, ExactDoseBounds.NONE);
        storedProvenance = Objects.requireNonNullElse(storedProvenance, StoredProvenance.EMPTY);
        policyViolations = policyViolations == null ? List.of() : List.copyOf(policyViolations);
        catalogRoute = StringUtils.defaultString(catalogRoute);
    }

    /**
     * Returns why directions yielded no suggested quantity, or {@code null} when none applies.
     *
     * @return NoQuantityReason withholding reason, or {@code null}
     */
    public NoQuantityReason noQuantityReason() {
        return quantityFeedback.noQuantityReason();
    }

    /**
     * Returns unparsed direction words when {@link #noQuantityReason()} is unread text.
     *
     * @return String unread direction fragment, never {@code null}
     */
    public String unreadDirections() {
        return quantityFeedback.unreadDirections();
    }

    /**
     * Returns the informational measure unit ({@code mL} or {@code g}) for a calculated quantity.
     *
     * @return String calculated measure unit, never {@code null}
     */
    public String calculatedQuantityUnit() {
        return quantityFeedback.calculatedQuantityUnit();
    }

    /**
     * Returns whether the calculated quantity is an as-needed upper bound.
     *
     * @return boolean {@code true} when calculated as an upper bound
     */
    public boolean quantityAtMost() {
        return quantityFeedback.quantityAtMost();
    }

    /**
     * Returns dosing or numeric words skipped while reading directions.
     *
     * @return String skipped direction fragment, never {@code null}
     */
    public String skippedDirections() {
        return quantityFeedback.skippedDirections();
    }

    /**
     * Returns the count derived from directions when a prescriber-owned quantity was kept.
     *
     * @return String directions-counted quantity, never {@code null}
     */
    public String directionsCountedQuantity() {
        return quantityFeedback.directionsCountedQuantity();
    }

    /**
     * Returns the carried renewal quantity replaced when directions changed.
     *
     * @return String previous carried quantity, never {@code null}
     */
    public String previousCarriedQuantity() {
        return quantityFeedback.previousCarriedQuantity();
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
     * Returns {@code true} only when this card originated from an already-issued chart prescription
     * (never a newly staged favorite template or a newly authored card), has not had any calculation
     * or clinical edit, and has not changed product. Used by the S19 {@code asIssued} renewal rule.
     *
     * @param calculationSequence int the card's current calculation sequence
     * @return boolean {@code true} when exempt from save blockers as an unchanged issued renewal
     */
    public boolean isUnchangedIssuedRenewal(int calculationSequence) {
        return cardOrigin == CardOrigin.RENEWAL_FROM_ISSUED && calculationSequence == 0 && !productChanged;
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
        return toBuilder()
                .quantityOrigin(QuantityOrigin.DEFAULT)
                .defaultQuantity(StringUtils.trimToNull(defaultQty))
                .build();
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
     * Marks the quantity as explicitly owned by the prescriber on this card and clears stale
     * quantity-check notices (carried replacement, directions count, and dosing-field edit flag).
     *
     * @return StagedSig updated state with {@link QuantityOrigin#TYPED}
     */
    public StagedSig withClaimedQuantity() {
        return toBuilder()
                .quantityOrigin(QuantityOrigin.TYPED)
                .quantityFeedback(quantityFeedback.withoutQuantityCheckNotices())
                .dosingFieldEdited(false)
                .build();
    }

    /**
     * Copies dispense-quantity ownership ({@code quantityOrigin}, {@code defaultQuantity}) and
     * dispense-related stored provenance from {@code source}, preserving this instance's parser
     * feedback and edit flags.
     *
     * @param source StagedSig state supplying quantity ownership and dispense provenance
     * @return StagedSig updated state
     */
    public StagedSig withDispenseOwnershipFrom(StagedSig source) {
        StagedSig resolved = Objects.requireNonNullElse(source, EMPTY);
        return toBuilder()
                .quantityOrigin(resolved.quantityOrigin)
                .defaultQuantity(resolved.defaultQuantity)
                .storedProvenance(storedProvenance.withDispenseFieldsFrom(resolved.storedProvenance))
                .build();
    }

    /**
     * Updates the parser withholding reason and any associated unread direction fragment.
     *
     * @param reason NoQuantityReason withholding reason, or {@code null}
     * @param unread String unread text snippet, or {@code null}
     * @return StagedSig updated state
     */
    public StagedSig withNoQuantityReason(NoQuantityReason reason, String unread) {
        return toBuilder()
                .quantityFeedback(quantityFeedback.withNoQuantityReason(reason, unread))
                .build();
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
        return toBuilder()
                .quantityFeedback(quantityFeedback.withCalculationDetails(unit, atMost, skipped))
                .build();
    }

    /**
     * Replaces the list of structured direction clarifications.
     *
     * @param newClarifications List of clarification codes, possibly {@code null}
     * @return StagedSig updated state
     */
    public StagedSig withClarifications(List<SigClarification> newClarifications) {
        return toBuilder().clarifications(newClarifications).build();
    }

    /**
     * Records what the directions calculated to when a prescriber-owned quantity was kept instead.
     *
     * @param counted String calculated count, or empty
     * @return StagedSig updated state
     */
    public StagedSig withDirectionsCountedQuantity(String counted) {
        return toBuilder().quantityFeedback(quantityFeedback.withDirectionsCountedQuantity(counted)).build();
    }

    /**
     * Records the carried renewal quantity replaced when an edit recalculated it.
     *
     * @param carried String previous carried quantity, or empty
     * @return StagedSig updated state
     */
    public StagedSig withPreviousCarriedQuantity(String carried) {
        return toBuilder().quantityFeedback(quantityFeedback.withPreviousCarriedQuantity(carried)).build();
    }

    /**
     * Marks a product change on this card and records whether a previously known strength was lost.
     *
     * @param missingStrength boolean {@code true} when the product change removed a known strength
     * @return StagedSig updated state
     */
    public StagedSig withProductChange(boolean missingStrength) {
        return toBuilder()
                .knownStrengthRequired(missingStrength)
                .productChanged(true)
                .build();
    }

    /**
     * Updates the {@code productChanged} flag (for example, clearing it after persistence).
     *
     * @param changed boolean new {@code productChanged} flag
     * @return StagedSig updated state
     */
    public StagedSig withProductChanged(boolean changed) {
        return toBuilder().productChanged(changed).build();
    }

    /**
     * Updates the {@code knownStrengthRequired} flag.
     *
     * @param required boolean whether a known strength is required
     * @return StagedSig updated state
     */
    public StagedSig withKnownStrengthRequired(boolean required) {
        return toBuilder().knownStrengthRequired(required).build();
    }

    /**
     * Clears older edit and notice flags when a fresh directions calculation is accepted, without
     * forgetting {@code knownStrengthRequired}.
     *
     * @return StagedSig updated state
     */
    public StagedSig withAcceptedParsedDirections() {
        return toBuilder()
                .quantityFeedback(quantityFeedback.withoutQuantityCheckNotices())
                .productChanged(false)
                .structuredDirectionsEdited(false)
                .dosingFieldEdited(false)
                .build();
    }

    /**
     * Marks that structured fields were edited directly on the card and retains structured directions.
     *
     * @return StagedSig updated state
     */
    public StagedSig withStructuredDirectionsEdited() {
        return toBuilder().structuredDirectionsEdited(true).build();
    }

    /**
     * Marks that a dosing field (dose, frequency, duration, or PRN) was edited beside the directions.
     *
     * @return StagedSig updated state
     */
    public StagedSig withDosingFieldEdited() {
        return toBuilder().dosingFieldEdited(true).build();
    }

    /**
     * Updates the card origin ({@link CardOrigin#NEW}, {@link CardOrigin#RENEWAL_FROM_ISSUED}, or
     * {@link CardOrigin#FAVORITE_TEMPLATE}).
     *
     * @param origin CardOrigin card provenance
     * @return StagedSig updated state
     */
    public StagedSig withCardOrigin(CardOrigin origin) {
        return toBuilder().cardOrigin(origin).build();
    }

    /**
     * Updates whether structured directions should be preserved across redraws.
     *
     * @param carried boolean whether directions are carried/retained
     * @return StagedSig updated state
     */
    public StagedSig withCarriedDirections(boolean carried) {
        return toBuilder().carriedDirections(carried).build();
    }

    /**
     * Updates how the duration field was established.
     *
     * @param provenance DurationProvenance new duration provenance
     * @return StagedSig updated state
     */
    public StagedSig withDurationProvenance(DurationProvenance provenance) {
        return toBuilder().durationProvenance(provenance).build();
    }

    /**
     * Updates the exact parsed dose bounds.
     *
     * @param bounds ExactDoseBounds new dose bounds
     * @return StagedSig updated state
     */
    public StagedSig withExactDoseBounds(ExactDoseBounds bounds) {
        return toBuilder().exactDoseBounds(bounds).build();
    }

    /**
     * Updates the stored historical/favorite provenance.
     *
     * @param provenance StoredProvenance new stored provenance
     * @return StagedSig updated state
     */
    public StagedSig withStoredProvenance(StoredProvenance provenance) {
        return toBuilder().storedProvenance(provenance).build();
    }

    /**
     * Updates the policy violation list.
     *
     * @param violations List of policy violation messages, possibly {@code null}
     * @return StagedSig updated state
     */
    public StagedSig withPolicyViolations(List<String> violations) {
        return toBuilder().policyViolations(violations).build();
    }

    /**
     * Updates the immutable DrugRef/catalog route hint (separate from mutable parsed SIG route).
     *
     * @param route String catalog route text, or empty/null to clear
     * @return StagedSig updated state
     */
    public StagedSig withCatalogRoute(String route) {
        return toBuilder().catalogRoute(route).build();
    }

    /**
     * Publishes calculation outputs from {@code calculated} onto this card's staged state while
     * preserving card-level identity invariants ({@code knownStrengthRequired}, {@code cardOrigin},
     * {@code carriedDirections}, {@code catalogRoute}, and non-dispense stored provenance).
     *
     * @param calculated StagedSig calculated snapshot to merge
     * @return StagedSig updated staged state
     */
    public StagedSig withAppliedCalculationFrom(StagedSig calculated) {
        StagedSig resolved = Objects.requireNonNullElse(calculated, EMPTY);
        return resolved.toBuilder()
                .knownStrengthRequired(this.knownStrengthRequired)
                .cardOrigin(this.cardOrigin)
                .carriedDirections(this.carriedDirections || resolved.carriedDirections)
                .catalogRoute(this.catalogRoute)
                .storedProvenance(this.storedProvenance.withDispenseFieldsFrom(resolved.storedProvenance))
                .build();
    }

    /**
     * Restores a previously captured quantity origin and default quantity without disturbing other state.
     *
     * @param origin     QuantityOrigin quantity ownership to restore
     * @param defaultQty String default quantity to preserve
     * @return StagedSig updated staged state
     */
    public StagedSig withQuantityOriginAndDefault(QuantityOrigin origin, String defaultQty) {
        return toBuilder()
                .quantityOrigin(origin)
                .defaultQuantity(defaultQty)
                .build();
    }

    private StagedSig withQuantityOrigin(QuantityOrigin origin) {
        return toBuilder().quantityOrigin(origin).build();
    }

    private Builder toBuilder() {
        return new Builder(this);
    }

    private static final class Builder {
        private QuantityOrigin quantityOrigin;
        private String defaultQuantity;
        private QuantityFeedback quantityFeedback;
        private List<SigClarification> clarifications;
        private boolean knownStrengthRequired;
        private boolean productChanged;
        private boolean structuredDirectionsEdited;
        private boolean dosingFieldEdited;
        private CardOrigin cardOrigin;
        private boolean carriedDirections;
        private DurationProvenance durationProvenance;
        private ExactDoseBounds exactDoseBounds;
        private StoredProvenance storedProvenance;
        private List<String> policyViolations;
        private String catalogRoute;

        private Builder(StagedSig source) {
            this.quantityOrigin = source.quantityOrigin;
            this.defaultQuantity = source.defaultQuantity;
            this.quantityFeedback = source.quantityFeedback;
            this.clarifications = source.clarifications;
            this.knownStrengthRequired = source.knownStrengthRequired;
            this.productChanged = source.productChanged;
            this.structuredDirectionsEdited = source.structuredDirectionsEdited;
            this.dosingFieldEdited = source.dosingFieldEdited;
            this.cardOrigin = source.cardOrigin;
            this.carriedDirections = source.carriedDirections;
            this.durationProvenance = source.durationProvenance;
            this.exactDoseBounds = source.exactDoseBounds;
            this.storedProvenance = source.storedProvenance;
            this.policyViolations = source.policyViolations;
            this.catalogRoute = source.catalogRoute;
        }

        private Builder quantityOrigin(QuantityOrigin value) { this.quantityOrigin = value; return this; }
        private Builder defaultQuantity(String value) { this.defaultQuantity = value; return this; }
        private Builder quantityFeedback(QuantityFeedback value) { this.quantityFeedback = value; return this; }
        private Builder clarifications(List<SigClarification> value) { this.clarifications = value; return this; }
        private Builder knownStrengthRequired(boolean value) { this.knownStrengthRequired = value; return this; }
        private Builder productChanged(boolean value) { this.productChanged = value; return this; }
        private Builder structuredDirectionsEdited(boolean value) { this.structuredDirectionsEdited = value; return this; }
        private Builder dosingFieldEdited(boolean value) { this.dosingFieldEdited = value; return this; }
        private Builder cardOrigin(CardOrigin value) { this.cardOrigin = value; return this; }
        private Builder carriedDirections(boolean value) { this.carriedDirections = value; return this; }
        private Builder durationProvenance(DurationProvenance value) { this.durationProvenance = value; return this; }
        private Builder exactDoseBounds(ExactDoseBounds value) { this.exactDoseBounds = value; return this; }
        private Builder storedProvenance(StoredProvenance value) { this.storedProvenance = value; return this; }
        private Builder policyViolations(List<String> value) { this.policyViolations = value; return this; }
        private Builder catalogRoute(String value) { this.catalogRoute = value; return this; }

        private StagedSig build() {
            return new StagedSig(
                    quantityOrigin, defaultQuantity, quantityFeedback, clarifications,
                    knownStrengthRequired, productChanged, structuredDirectionsEdited, dosingFieldEdited,
                    cardOrigin, carriedDirections, durationProvenance, exactDoseBounds,
                    storedProvenance, policyViolations, catalogRoute);
        }
    }
}
