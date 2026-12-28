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

/**
 * Immutable snapshot of staged prescription-direction calculation, provenance, validation, and
 * quantity-ownership state held on a {@link RxPrescriptionData.Prescription} card prior to saving.
 *
 * <p>All state transitions are package-private so mutations flow exclusively through cohesive domain
 * methods on {@link RxPrescriptionData.Prescription}; external callers read immutable queries and
 * record components.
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
 * @param catalogRoute               String immutable DrugRef/catalog route hint (e.g. {@code ophthalmic}, {@code otic})
 * @param directionsParsed           boolean whether the card's current directions have been parsed by the direction parser
 * @param parseUnreadable            boolean whether the last parse failed unexpectedly ({@code ParsedSig.UNREADABLE})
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
        String catalogRoute,
        boolean directionsParsed,
        boolean parseUnreadable) implements Serializable {

    @Serial
    private static final long serialVersionUID = 4L;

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
        TYPED,
        /** Carried dispense amount that differed from the original course count, e.g. one inhaler. */
        CARRIED_OVERRIDE;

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
     * Authoritative storage state for staged dispensing quantity and unit fields.
     *
     * <p>Separates an intentionally blanked quantity ({@link #BLANK}, which persists SQL {@code NULL}s
     * without claiming historical provenance) from unchanged historical/favorite stored fields
     * ({@link #PRESERVED_STORED}) and actively edited card fields ({@link #CURRENT}).
     *
     * @since 2026-12-25
     */
    public enum DispenseStorage {
        /** Use the card's current editable {@code quantity} and {@code unitName} fields. */
        CURRENT,
        /** Intentionally blanked quantity: displays empty and persists SQL {@code NULL}s. */
        BLANK,
        /** Unchanged historical or favorite stored quantity and dispense unit remain authoritative. */
        PRESERVED_STORED
    }

    /**
     * Exact rational minimum and maximum doses recorded by the directions parser.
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

        ExactDoseBounds withMin(ExactAmount newMin) {
            return new ExactDoseBounds(newMin, max);
        }

        ExactDoseBounds withMax(ExactAmount newMax) {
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

        QuantityFeedback withNoQuantityReason(NoQuantityReason reason, String unread) {
            return new QuantityFeedback(reason, unread, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, directionsCountedQuantity, previousCarriedQuantity);
        }

        QuantityFeedback withCalculationDetails(String unit, boolean atMost, String skipped) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, unit, atMost,
                    skipped, directionsCountedQuantity, previousCarriedQuantity);
        }

        QuantityFeedback withDirectionsCountedQuantity(String counted) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, counted, previousCarriedQuantity);
        }

        QuantityFeedback withPreviousCarriedQuantity(String carried) {
            return new QuantityFeedback(noQuantityReason, unreadDirections, calculatedQuantityUnit, quantityAtMost,
                    skippedDirections, directionsCountedQuantity, carried);
        }

        QuantityFeedback withoutQuantityCheckNotices() {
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
     * @param storedQuantity          String original stored quantity text (may be {@code null})
     * @param storedUnitName          String original stored dispense unit text (may be {@code null})
     * @param dispenseStorage         DispenseStorage whether to use current fields, SQL NULLs, or stored fields
     * @param carriedPackageUnit      String verified package unit carried from an issued Rx
     * @param unconfirmedDispenseUnit String unconfirmed imported dispense unit kept solely for reconciliation
     * @param storedDosage            String original stored dosage string (may be {@code null})
     * @param preserveStoredDosage    boolean whether {@code storedDosage} remains authoritative
     * @param favoriteCourse          boolean whether the card carries a recorded favorite course
     * @param authoredFavoriteEndDate Instant explicitly chosen end date for an unquantified favorite course
     * @since 2026-12-25
     */
    public record StoredProvenance(
            String storedQuantity,
            String storedUnitName,
            DispenseStorage dispenseStorage,
            String carriedPackageUnit,
            String unconfirmedDispenseUnit,
            String storedDosage,
            boolean preserveStoredDosage,
            boolean favoriteCourse,
            Instant authoredFavoriteEndDate) implements Serializable {

        @Serial
        private static final long serialVersionUID = 3L;

        /** Empty provenance for a freshly created card. */
        public static final StoredProvenance EMPTY = new StoredProvenance(
                null, null, DispenseStorage.CURRENT, null, null, null, false, false, null);

        /** Normalizes nullable storage mode to {@link DispenseStorage#CURRENT}. */
        public StoredProvenance {
            dispenseStorage = Objects.requireNonNullElse(dispenseStorage, DispenseStorage.CURRENT);
        }

        /**
         * Returns {@code true} when unchanged historical/favorite stored dispense fields remain authoritative.
         *
         * @return boolean {@code true} only for {@link DispenseStorage#PRESERVED_STORED}
         */
        public boolean isPreservedStored() {
            return dispenseStorage == DispenseStorage.PRESERVED_STORED;
        }

        /**
         * Returns {@code true} when the card's quantity was intentionally blanked to persist SQL {@code NULL}s.
         *
         * @return boolean {@code true} only for {@link DispenseStorage#BLANK}
         */
        public boolean isBlankDispense() {
            return dispenseStorage == DispenseStorage.BLANK;
        }

        StoredProvenance withBlankDispenseFields() {
            return new StoredProvenance(null, null, DispenseStorage.BLANK, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        StoredProvenance withStoredMedicationText(String quantityText, String dispenseUnit, String dosageText) {
            return new StoredProvenance(quantityText, dispenseUnit, DispenseStorage.PRESERVED_STORED, carriedPackageUnit,
                    unconfirmedDispenseUnit, dosageText, true, favoriteCourse, authoredFavoriteEndDate);
        }

        StoredProvenance withoutPreservedDispenseFields() {
            return dispenseStorage != DispenseStorage.CURRENT
                    ? new StoredProvenance(storedQuantity, storedUnitName, DispenseStorage.CURRENT, carriedPackageUnit,
                            unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate)
                    : this;
        }

        StoredProvenance withoutPreservedDosage() {
            return preserveStoredDosage
                    ? new StoredProvenance(storedQuantity, storedUnitName, dispenseStorage, carriedPackageUnit,
                            unconfirmedDispenseUnit, storedDosage, false, favoriteCourse, authoredFavoriteEndDate)
                    : this;
        }

        StoredProvenance withDispenseFieldsFrom(StoredProvenance source) {
            StoredProvenance resolved = Objects.requireNonNullElse(source, EMPTY);
            return new StoredProvenance(resolved.storedQuantity, resolved.storedUnitName,
                    resolved.dispenseStorage, resolved.carriedPackageUnit,
                    resolved.unconfirmedDispenseUnit, storedDosage, preserveStoredDosage,
                    favoriteCourse, authoredFavoriteEndDate);
        }

        StoredProvenance withCarriedPackageUnit(String packageUnit) {
            return new StoredProvenance(storedQuantity, storedUnitName, dispenseStorage, packageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        StoredProvenance withUnconfirmedDispenseUnit(String unit) {
            return new StoredProvenance(storedQuantity, storedUnitName, dispenseStorage, carriedPackageUnit,
                    unit, storedDosage, preserveStoredDosage, favoriteCourse, authoredFavoriteEndDate);
        }

        StoredProvenance withFavoriteCourse(boolean favorite) {
            return new StoredProvenance(storedQuantity, storedUnitName, dispenseStorage, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favorite, authoredFavoriteEndDate);
        }

        StoredProvenance withAuthoredFavoriteEndDate(Instant endDate) {
            return new StoredProvenance(storedQuantity, storedUnitName, dispenseStorage, carriedPackageUnit,
                    unconfirmedDispenseUnit, storedDosage, preserveStoredDosage, favoriteCourse, endDate);
        }
    }

    /** Initial staged state for a freshly constructed prescription card. */
    public static final StagedSig EMPTY = new StagedSig(
            QuantityOrigin.CARRIED, null, QuantityFeedback.EMPTY, List.of(),
            false, false, false, false,
            CardOrigin.NEW, false, DurationProvenance.NONE, ExactDoseBounds.NONE,
            StoredProvenance.EMPTY, List.of(), "", false, false);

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

    StagedSig withSuggestedQuantity() {
        return withQuantityOrigin(QuantityOrigin.SUGGESTED);
    }

    StagedSig withDefaultQuantity(String defaultQty) {
        return toBuilder()
                .quantityOrigin(QuantityOrigin.DEFAULT)
                .defaultQuantity(StringUtils.trimToNull(defaultQty))
                .build();
    }

    StagedSig withClearedQuantity() {
        return withQuantityOrigin(QuantityOrigin.CLEARED);
    }

    StagedSig withQuantitySetDirectly() {
        return quantityOrigin.isSuggested() ? withQuantityOrigin(QuantityOrigin.CARRIED) : this;
    }

    StagedSig withClaimedQuantity() {
        return toBuilder()
                .quantityOrigin(QuantityOrigin.TYPED)
                .quantityFeedback(quantityFeedback.withoutQuantityCheckNotices())
                .dosingFieldEdited(false)
                .build();
    }

    StagedSig withDispenseOwnershipFrom(StagedSig source) {
        StagedSig resolved = Objects.requireNonNullElse(source, EMPTY);
        return toBuilder()
                .quantityOrigin(resolved.quantityOrigin)
                .defaultQuantity(resolved.defaultQuantity)
                .storedProvenance(storedProvenance.withDispenseFieldsFrom(resolved.storedProvenance))
                .build();
    }

    StagedSig withNoQuantityReason(NoQuantityReason reason, String unread) {
        return toBuilder()
                .quantityFeedback(quantityFeedback.withNoQuantityReason(reason, unread))
                .build();
    }

    StagedSig withCalculationDetails(String unit, boolean atMost, String skipped) {
        return toBuilder()
                .quantityFeedback(quantityFeedback.withCalculationDetails(unit, atMost, skipped))
                .build();
    }

    StagedSig withClarifications(List<SigClarification> newClarifications) {
        return toBuilder().clarifications(newClarifications).build();
    }

    StagedSig withDirectionsCountedQuantity(String counted) {
        return toBuilder().quantityFeedback(quantityFeedback.withDirectionsCountedQuantity(counted)).build();
    }

    StagedSig withPreviousCarriedQuantity(String carried) {
        return toBuilder().quantityFeedback(quantityFeedback.withPreviousCarriedQuantity(carried)).build();
    }

    StagedSig withProductChange(boolean missingStrength) {
        return toBuilder()
                .knownStrengthRequired(missingStrength)
                .productChanged(true)
                .build();
    }

    StagedSig withProductChanged(boolean changed) {
        return toBuilder().productChanged(changed).build();
    }

    StagedSig withAcceptedParsedDirections() {
        return toBuilder()
                .quantityFeedback(quantityFeedback.withoutQuantityCheckNotices())
                .productChanged(false)
                .structuredDirectionsEdited(false)
                .dosingFieldEdited(false)
                .build();
    }

    StagedSig withStructuredDirectionsEdited() {
        return toBuilder().structuredDirectionsEdited(true).build();
    }

    StagedSig withDosingFieldEdited() {
        return toBuilder().dosingFieldEdited(true).build();
    }

    StagedSig withCardOrigin(CardOrigin origin) {
        return toBuilder().cardOrigin(origin).build();
    }

    StagedSig withCarriedDirections(boolean carried) {
        return toBuilder().carriedDirections(carried).build();
    }

    StagedSig withDurationProvenance(DurationProvenance provenance) {
        return toBuilder().durationProvenance(provenance).build();
    }

    StagedSig withExactDoseBounds(ExactDoseBounds bounds) {
        return toBuilder().exactDoseBounds(bounds).build();
    }

    StagedSig withStoredProvenance(StoredProvenance provenance) {
        return toBuilder().storedProvenance(provenance).build();
    }

    StagedSig withPolicyViolations(List<String> violations) {
        return toBuilder().policyViolations(violations).build();
    }

    StagedSig withCatalogRoute(String route) {
        return toBuilder().catalogRoute(route).build();
    }

    StagedSig withParseFeedback(NoQuantityReason reason, String unread, String calcUnit, boolean atMost,
                                String skipped, List<SigClarification> newClarifications,
                                List<String> violations, boolean unreadable) {
        QuantityFeedback feedback = new QuantityFeedback(reason, unread, calcUnit, atMost, skipped,
                quantityFeedback.directionsCountedQuantity(), quantityFeedback.previousCarriedQuantity());
        return toBuilder()
                .quantityFeedback(feedback)
                .clarifications(newClarifications)
                .policyViolations(violations)
                .directionsParsed(true)
                .parseUnreadable(unreadable)
                .build();
    }

    StagedSig withClearedLegacyFeedback() {
        return toBuilder()
                .quantityFeedback(QuantityFeedback.EMPTY)
                .clarifications(List.of())
                .policyViolations(List.of())
                .dosingFieldEdited(false)
                .directionsParsed(false)
                .parseUnreadable(false)
                .build();
    }

    StagedSig withAppliedCalculationFrom(StagedSig calculated) {
        StagedSig resolved = Objects.requireNonNullElse(calculated, EMPTY);
        return resolved.toBuilder()
                .knownStrengthRequired(this.knownStrengthRequired)
                .cardOrigin(this.cardOrigin)
                .carriedDirections(this.carriedDirections || resolved.carriedDirections)
                .catalogRoute(this.catalogRoute)
                .storedProvenance(this.storedProvenance.withDispenseFieldsFrom(resolved.storedProvenance))
                .build();
    }

    StagedSig withQuantityOriginAndDefault(QuantityOrigin origin, String defaultQty) {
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

    /**
     * Extracts canonical ophthalmic/otic catalog organ tokens ({@code "ophthalmic"}, {@code "otic"}, or
     * {@code "ophthalmic otic"}) from DrugRef or persisted route text using word boundaries so unrelated words
     * ending in {@code -otic} (such as {@code antibiotic} or {@code narcotic}) do not match.
     *
     * @param route String catalog or persisted route text, possibly {@code null}
     * @return String canonical organ route tokens, or empty string when neither token appears as a whole word
     * @since 2026-12-26
     */
    public static String extractOrganCatalogRoute(String route) {
        if (route == null || route.isBlank()) {
            return "";
        }
        boolean ophthalmic = containsAsciiWord(route, "ophthalmic")
                || containsAsciiWord(route, "ophth")
                || containsAsciiWord(route, "eye")
                || containsAsciiWord(route, "eyes");
        boolean otic = containsAsciiWord(route, "otic")
                || containsAsciiWord(route, "ear")
                || containsAsciiWord(route, "ears");
        if (ophthalmic && otic) {
            return "ophthalmic otic";
        }
        if (ophthalmic) {
            return "ophthalmic";
        }
        return otic ? "otic" : "";
    }

    private static boolean containsAsciiWord(String text, String lowercaseTarget) {
        int len = text.length();
        int targetLen = lowercaseTarget.length();
        int i = 0;
        while (i < len) {
            while (i < len && !Character.isLetterOrDigit(text.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < len && Character.isLetterOrDigit(text.charAt(i))) {
                i++;
            }
            if (i - start == targetLen && matchesAsciiWord(text, start, lowercaseTarget)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesAsciiWord(String text, int start, String lowercaseTarget) {
        for (int i = 0; i < lowercaseTarget.length(); i++) {
            char c = text.charAt(start + i);
            char lower = (c >= 'A' && c <= 'Z') ? (char) (c + ('a' - 'A')) : c;
            if (lower != lowercaseTarget.charAt(i)) {
                return false;
            }
        }
        return true;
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
        private boolean directionsParsed;
        private boolean parseUnreadable;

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
            this.directionsParsed = source.directionsParsed;
            this.parseUnreadable = source.parseUnreadable;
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
        private Builder directionsParsed(boolean value) { this.directionsParsed = value; return this; }
        private Builder parseUnreadable(boolean value) { this.parseUnreadable = value; return this; }

        private StagedSig build() {
            return new StagedSig(
                    quantityOrigin, defaultQuantity, quantityFeedback, clarifications,
                    knownStrengthRequired, productChanged, structuredDirectionsEdited, dosingFieldEdited,
                    cardOrigin, carriedDirections, durationProvenance, exactDoseBounds,
                    storedProvenance, policyViolations, catalogRoute, directionsParsed, parseUnreadable);
        }
    }
}
