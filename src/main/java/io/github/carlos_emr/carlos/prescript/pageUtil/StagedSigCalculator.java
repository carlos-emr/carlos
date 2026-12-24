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
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import io.github.carlos_emr.carlos.prescript.util.RxInstructionPolicy;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.ServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain coordinator for staged prescribing-card calculation, quantity settlement, duration
 * derivation, product-change re-evaluation, card notices, and save-time policy blockers.
 *
 * <p>Extracting these transitions out of {@link RxWriteScript2Action} keeps the Struts action focused
 * on HTTP transport, session locking, and persistence while ensuring every edit and save entry point
 * enforces the same card invariants.
 *
 * @since 2026-12-24
 */
public final class StagedSigCalculator {

    /** Maximum length of an unread-text snippet shown inline in a card quantity notice. */
    private static final int LONGEST_UNREAD_TEXT = 40;

    private StagedSigCalculator() {
    }

    /**
     * Parses updated directions onto {@code calculated}, settles quantity ownership against
     * {@code before}, and derives duration when appropriate.
     *
     * @param before       Prescription the card state prior to the edit
     * @param calculated   Prescription working copy that receives the parsed fields and settled quantity
     * @param instructions String new directions text to parse
     * @param productEdit  boolean {@code true} when triggered by a product rename rather than a directions edit
     */
    public static void applyDirectionsEdit(Prescription before, Prescription calculated,
                                           String instructions, boolean productEdit) {
        applyStagedInstructions(calculated, instructions);
        finishDirectionsEdit(before, calculated, productEdit);
    }

    /**
     * Completes a directions edit after {@link #applyStagedInstructions(Prescription, String)} has
     * populated {@code calculated}, settling quantity ownership and deriving duration when needed.
     *
     * @param before      Prescription the card state prior to the edit
     * @param calculated  Prescription working copy that has already been parsed
     * @param productEdit boolean {@code true} when triggered by a product rename rather than a directions edit
     */
    public static void finishDirectionsEdit(Prescription before, Prescription calculated, boolean productEdit) {
        if (!productEdit) {
            calculated.acceptParsedDirections();
        }
        if (productEdit && !before.isQuantitySuggested()) {
            // A product-only edit does not authorize replacing an entered or recorded dispensing amount.
            calculated.copyDispenseFieldsFrom(before);
        } else {
            settle(before, calculated);
        }
        if (productEdit && before.hasStructuredOverrides()) {
            calculated.retainStructuredOverridesFrom(before);
            if (before.isQuantitySuggested()) {
                calculated.leaveQuantityBlank();
            }
        } else if (!calculated.isCustomNote() && !calculated.isDurationSpecifiedByUser()) {
            deriveDurationFromQuantity(calculated);
        }
    }

    /**
     * Sets directions text on {@code rx}, parses it via {@link RxUtil#instrucParser(Prescription)},
     * and normalizes literal {@code "null"} route strings to empty text.
     *
     * @param rx           Prescription card copy to parse into
     * @param instructions String directions text
     */
    public static void applyStagedInstructions(Prescription rx, String instructions) {
        rx.setSpecial(instructions);
        RxUtil.instrucParser(rx);
        if (Strings.CI.equals("null", rx.getRoute())) {
            rx.setRoute("");
        }
    }

    /**
     * Applies a prescriber quantity submission onto {@code rx}, updates quantity ownership, and
     * re-derives duration when the prescriber has not explicitly pinned a course length.
     *
     * @param rx                Prescription card copy to update
     * @param submittedQuantity String submitted quantity field text
     */
    public static void applyQuantityEdit(Prescription rx, String submittedQuantity) {
        String normalizedQuantity = Strings.CI.equals("null", submittedQuantity) ? "" : submittedQuantity;
        if (rx.isDurationFromMitte()) {
            rx.setDurationSpecifiedByUser(false);
        }
        String displayedQuantity = rx.getDispenseQuantityText();
        boolean carriedDispensing = rx.hasRecordedDispenseFields();
        boolean normalizeNewCount = !carriedDispensing && StringUtils.isBlank(rx.getUnitName())
                && RxUtil.isBareQuantity(normalizedQuantity);
        boolean suggested = rx.isQuantitySuggested() && displayedQuantity.equals(normalizedQuantity);
        if (normalizedQuantity.isBlank() && !(carriedDispensing && displayedQuantity.isEmpty())) {
            // An emptied field is the prescriber's choice of no quantity: nothing is printed and nothing comes back.
            rx.leaveQuantityBlank();
            rx.claimQuantity();
        } else if (normalizeNewCount || (!carriedDispensing && displayedQuantity.isEmpty())
                || !displayedQuantity.equals(normalizedQuantity)) {
            RxUtil.applyQuantityText(rx, normalizedQuantity);
            if (suggested) {
                rx.suggestQuantity(rx.getQuantity());
            } else {
                rx.claimQuantity();
            }
        }
        if (!rx.isDurationSpecifiedByUser()) {
            deriveDurationKeepingRecordedCourse(rx, carriedDispensing);
        }
    }

    /**
     * Derives duration from the card's quantity and directions while preserving an existing carried
     * or bare-count course when the new dispensing unit cannot establish a duration.
     *
     * @param rx                Prescription card copy to update
     * @param carriedDispensing boolean whether the card started with recorded dispensing fields
     */
    public static void deriveDurationKeepingRecordedCourse(Prescription rx, boolean carriedDispensing) {
        String originalDuration = rx.getDuration();
        String originalUnit = rx.getDurationUnit();
        boolean wasEstimated = rx.isDurationEstimatedFromQuantity();
        deriveDurationFromQuantity(rx);
        // A container or volume cannot establish a course from a tablet count. Keep a course
        // carried from the chart across subsequent edits, including an edit that changes its dispensing unit.
        boolean bareCount = !RxUtil.hasUnitName(rx.getUnitName()) && RxUtil.isBareQuantity(rx.getQuantity());
        if (!wasEstimated && (carriedDispensing || bareCount) && !rx.isMitte() && rx.getDuration() == null
                && StringUtils.isNotBlank(originalDuration)
                && !"0".equals(originalDuration.trim())) {
            rx.setDuration(originalDuration);
            rx.setDurationUnit(originalUnit);
            if (carriedDispensing) {
                rx.setDurationSpecifiedByUser(true);
            }
        }
    }

    /**
     * Derives duration from a written Mitte duration or, for non-PRN countable dispensing units,
     * from the staged quantity covered by the parsed regimen.
     *
     * @param rx Prescription card copy to update
     */
    public static void deriveDurationFromQuantity(Prescription rx) {
        if (RxUtil.applyMitteDuration(rx)) {
            if (rx.getDuration() != null) {
                rx.setDurationSpecifiedByUser(true);
                rx.setDurationFromMitte(true);
            }
            return;
        }
        boolean counts = !RxUtil.hasUnitName(rx.getUnitName()) && !rx.getDispenseQuantityText().isEmpty();
        var length = rx.getPrn() || !counts ? null : RxUtil.lengthCoveredBy(rx);
        rx.applyEstimatedDuration(length == null ? null : length.amount());
        rx.setDurationUnit(length == null ? null : length.unit());
    }

    /**
     * Creates a detached copy of {@code current} with its selected drug replaced by a custom product
     * name, re-evaluates its dependent directions/quantity fields, clears product-specific details,
     * and advances its calculation sequence.
     *
     * @param current Prescription existing staged card
     * @param name    String new custom product name, or {@code null} when cleared
     * @return Prescription detached recalculated card copy
     */
    public static Prescription applyProductChange(Prescription current, String name) {
        Prescription changed = current.copyForCalculation();
        changed.setCustomName(name);
        clearSelectedProduct(changed);
        if (!current.isCustomNote()) {
            recordProductChange(current, changed);
            applyDirectionsEdit(current, changed, productDirections(current), true);
            changed.retainStructuredDirections();
        }
        changed.clearProductSpecificDetails();
        changed.advanceCalculationSequence();
        return changed;
    }

    /**
     * Marks a product change on {@code changed} and flags whether replacing {@code current} removed
     * a previously known product strength.
     *
     * @param current Prescription prior card
     * @param changed Prescription replacement card
     */
    public static void recordProductChange(Prescription current, Prescription changed) {
        changed.recordProductChange((current.isKnownStrengthRequired() || RxUtil.hasKnownProductStrength(current))
                && !RxUtil.hasKnownProductStrength(changed));
    }

    /**
     * Returns raw directions text verbatim, stripping a generated prescription header when it starts
     * with the card's prescribing name.
     *
     * @param card Prescription card whose directions are extracted
     * @return String directions text without leading product heading
     */
    public static String productDirections(Prescription card) {
        String written = Objects.toString(card.getSpecial(), "");
        String name = card.getPrescribingName();
        return !name.isBlank() && written.stripLeading().startsWith(name) ? RxUtil.trimSpecial(card) : written;
    }

    /**
     * Clears catalog-selected product identity fields on {@code rx} when converting to a custom name.
     *
     * @param rx Prescription card copy to clear
     */
    public static void clearSelectedProduct(Prescription rx) {
        rx.setBrandName(null);
        rx.setGenericName(null);
        rx.setDrugPrescribed(null);
        rx.setDrugForm("");
        rx.setDrugFormList(null);
        rx.setDosage("");
        rx.setUnit("");
        rx.setGCN_SEQNO("0");
        rx.setRegionalIdentifier("");
        rx.setAtcCode("");
    }

    /**
     * Settles the quantity of a card whose directions were just parsed, preserving prescriber-owned
     * or contradicting carried quantities while recalculating or blanking CARLOS-owned quantities.
     *
     * @param before     Prescription the card before the parse
     * @param calculated Prescription the parsed copy whose dispensing fields and notice state are updated
     */
    public static void settle(Prescription before, Prescription calculated) {
        if (calculated.isCustomNote()) {
            return;
        }
        String carriedCount = carriedCalculatedQuantity(before);
        boolean carriedHasValue = !before.isQuantitySuggested() && !"0".equals(before.getQuantity())
                && !before.getDispenseQuantityText().isEmpty();
        if (calculated.isQuantitySuggested()) {
            boolean contradictsPrior = carriedCount != null && !carriedCount.equals(before.getQuantity());
            boolean own = carriedHasValue && (before.isQuantityTyped() || contradictsPrior);
            if (own && !before.getQuantity().equals(calculated.getQuantity())) {
                String counted = calculated.getQuantity();
                calculated.copyDispenseFieldsFrom(before);
                calculated.setNoQuantityReason(null, "");
                calculated.setDirectionsCountedQuantity(counted);
            } else if (carriedHasValue && carriedCount != null && carriedCount.equals(before.getQuantity())
                    && !before.getQuantity().equals(calculated.getQuantity())) {
                calculated.setPreviousCarriedQuantity(before.getQuantity());
            }
            return;
        }
        calculated.copyDispenseFieldsFrom(before);
        if (RxUtil.hasUnitName(calculated.getUnitName())) {
            return;
        }
        // A carried renewal whose old quantity matched its old directions is emptied when new directions give none.
        boolean matchingRenewal = carriedHasValue && !before.isQuantityTyped()
                && carriedCount != null && carriedCount.equals(before.getQuantity());
        if (!calculated.isQuantitySuggested() && !matchingRenewal) {
            return;
        }
        NoQuantityReason reason = calculated.getNoQuantityReason();
        if (reason == NoQuantityReason.NO_LENGTH && calculated.getDefaultQuantity() != null) {
            RxUtil.applyQuantityText(calculated, calculated.getDefaultQuantity());
            calculated.suggestQuantity(calculated.getQuantity());
        } else {
            calculated.leaveQuantityBlank();
        }
    }

    /**
     * Computes the localized quantity notice shown beside the card's quantity field, derived purely
     * from the card's staged state so redrawing the card yields the identical message.
     *
     * @param card    Prescription staged card
     * @param request ServletRequest whose locale selects message wording
     * @return String notice message, or empty string when no notice is needed
     */
    public static String notice(Prescription card, ServletRequest request) {
        NoQuantityReason reason = card.getNoQuantityReason();
        if (card.hasChangedProduct() && (card.hasStructuredOverrides() || (!card.isQuantitySuggested()
                && (reason == null || reason == NoQuantityReason.NO_LENGTH || RxUtil.hasUnitName(card.getUnitName()))))) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.productChanged");
        }
        if (card.isCustomNote()) {
            return "";
        }
        String counted = card.getDirectionsCountedQuantity();
        if (reason == null && !counted.isEmpty() && !counted.equals(card.getQuantity())) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.directionsComeTo")
                    .replace("{0}", counted);
        }
        if (card.hasEditedDosingField() && !card.getDispenseQuantityText().isEmpty()) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.dosingFieldChanged");
        }
        String previous = card.getPreviousCarriedQuantity();
        if (reason == null && !previous.isEmpty() && card.isQuantitySuggested()
                && !previous.equals(card.getQuantity())) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.wasCarried")
                    .replace("{0}", previous);
        }
        boolean missingLength = StringUtils.isBlank(card.getDuration()) || "0".equals(card.getDuration().strip());
        if (!Boolean.TRUE.equals(card.getLongTerm())
                && !card.getDispenseQuantityText().isEmpty()
                && StringUtils.isNotBlank(card.getSpecial())
                && !card.isMitte()
                && !RxUtil.hasUnitName(card.getUnitName())
                && missingLength
                && ((reason == null && card.isQuantitySuggested())
                    || (reason == NoQuantityReason.NO_LENGTH && card.getPrn() && !card.isQuantitySuggested()))) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.noLengthOnCounted");
        }
        if (reason == null || RxUtil.hasUnitName(card.getUnitName())) {
            if (reason == null && !RxUtil.hasUnitName(card.getUnitName())
                    && card.isQuantitySuggested() && !card.getDispenseQuantityText().isEmpty()) {
                return calculatedNotice(card, request);
            }
            return "";
        }
        String holds;
        if (card.getDispenseQuantityText().isEmpty()) {
            holds = "blank";
        } else if (card.isQuantitySuggested()) {
            holds = "default";
        } else if (reason == NoQuantityReason.NO_LENGTH) {
            // The days are worked out from the number the prescriber gave, so nothing is left to check.
            return "";
        } else {
            holds = "kept";
        }
        String why = LocaleUtils.getMessage(request, "WriteScript.noQuantity." + reason)
                .replace("{0}", StringUtils.abbreviate(card.getUnreadDirections(), LONGEST_UNREAD_TEXT));
        return LocaleUtils.getMessage(request, "WriteScript.quantityNotice." + holds).replace("{0}", why);
    }

    /**
     * Checks all save-blocking clinical direction policies (ambiguous eye directions and clinic
     * forbidden-abbreviation rules) for a non-custom-note prescription card.
     *
     * @param directions String directions text to check (trimmed/unheaded as appropriate)
     * @param rx         Prescription card providing product context
     * @param request    ServletRequest whose locale selects message wording, possibly {@code null}
     * @return String blocking clarification or policy message, or {@code null} when clear to save
     */
    public static String saveBlockerMessage(String directions, Prescription rx, ServletRequest request) {
        String clarification = RxUtil.eyeDirectionClarification(directions, rx, request);
        if (clarification != null) {
            return clarification;
        }
        List<String> policyViolations = RxInstructionPolicy.checkInstructions(
                StringUtils.defaultString(directions).trim(), request);
        if (!policyViolations.isEmpty()) {
            return String.join(" ", policyViolations);
        }
        return null;
    }

    /**
     * Returns localized instruction policy violations and parser clarification prompts for a card.
     *
     * @param rx      Prescription card whose directions and clarifications are localized
     * @param request ServletRequest whose locale selects message wording, possibly {@code null}
     * @return List of localized blocking messages
     */
    public static List<String> localizedPolicyViolations(Prescription rx, ServletRequest request) {
        if (request == null) {
            return rx.getPolicyViolations() == null ? List.of() : rx.getPolicyViolations();
        }
        String written = StringUtils.defaultString(rx.getSpecial()).trim();
        List<String> localized = new ArrayList<>(RxInstructionPolicy.checkInstructions(written, request));
        for (SigClarification clarification : rx.getClarifications()) {
            localized.add(RxUtil.clarificationMessage(clarification, request));
        }
        return localized;
    }

    private static String carriedCalculatedQuantity(Prescription carried) {
        if (carried.isQuantitySuggested() || carried.getSpecial() == null || carried.getSpecial().isBlank()) {
            return null;
        }
        Prescription counted = carried.copyForCalculation();
        RxUtil.instrucParser(counted);
        return counted.isQuantitySuggested() && !"0".equals(counted.getQuantity()) ? counted.getQuantity() : null;
    }

    private static String calculatedNotice(Prescription card, ServletRequest request) {
        StringBuilder out = new StringBuilder();
        if (card.isQuantityAtMost()) {
            String unit = card.getCalculatedQuantityUnit();
            String shown = unit.isEmpty() ? card.getQuantity() : card.getQuantity() + " " + unit;
            out.append(LocaleUtils.getMessage(request, "WriteScript.quantityNotice.atMost").replace("{0}", shown));
        }
        String skipped = card.getSkippedDirections();
        if (!skipped.isEmpty()) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(LocaleUtils.getMessage(request, "WriteScript.quantityNotice.skipped")
                    .replace("{0}", StringUtils.abbreviate(skipped, LONGEST_UNREAD_TEXT)));
        }
        return out.toString();
    }
}
