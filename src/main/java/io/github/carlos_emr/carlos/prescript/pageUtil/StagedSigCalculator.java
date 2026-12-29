/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * The instruction, quantity and duration calculations in applyStagedInstructions,
 * applyQuantityEdit, applySubmittedQuantity, deriveDurationKeepingRecordedCourse
 * and deriveDurationFromQuantity adapt code from RxWriteScriptController.java.
 * The same applies to the product field resets in clearSelectedProduct.
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.Objects;

/**
 * Pure domain coordinator for staged prescribing-card calculation, quantity settlement, duration
 * derivation, and product-change re-evaluation.
 *
 * <p>Deliberately free of servlet and UI dependencies; localized card notices and save-time policy
 * blockers live in {@link StagedSigNoticeFormatter}, and non-mutating legacy editor previews live in
 * {@link LegacySigPreviewService}.
 *
 * @since 2026-12-24
 */
public final class StagedSigCalculator {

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
            rx.clearParsedRoute();
        }
    }

    /**
     * Applies DrugRef monograph dosage form and catalog route metadata onto a staged card, preferring
     * {@code ORAL} when present and otherwise capturing any ophthalmic/otic catalog organ route hint.
     * Null-safe on {@code monograph}, {@code monograph.drugForm}, and {@code monograph.route}.
     *
     * @param rx        Prescription card to populate
     * @param monograph RxDrugData.DrugMonograph DrugRef monograph, possibly {@code null}
     */
    public static void applyMonographFormAndRoute(Prescription rx, RxDrugData.DrugMonograph monograph) {
        if (rx == null || monograph == null) {
            return;
        }
        String forms = monograph.drugForm;
        String firstForm = forms == null ? "" : StringUtils.substringBefore(forms, ",").strip();
        rx.setDrugForm(firstForm);
        rx.setDrugFormList(forms);
        if (monograph.route == null || monograph.route.isEmpty()) {
            rx.recordCatalogRouteIfOrgan(firstForm);
            return;
        }
        boolean oral = false;
        String firstRoute = null;
        StringBuilder catalogRoutes = new StringBuilder();
        for (Object entry : monograph.route) {
            if (entry instanceof String routeText) {
                if (firstRoute == null) {
                    firstRoute = routeText;
                }
                if (Strings.CI.equals("ORAL", routeText)) {
                    oral = true;
                }
                if (!routeText.isBlank()) {
                    if (!catalogRoutes.isEmpty()) {
                        catalogRoutes.append(' ');
                    }
                    catalogRoutes.append(routeText);
                }
            }
        }
        if (oral) {
            rx.setRoute("ORAL");
        } else if (firstRoute != null) {
            rx.setRoute(firstRoute);
            rx.recordCatalogRouteFromPersisted(catalogRoutes.toString(), firstForm);
        } else {
            rx.recordCatalogRouteIfOrgan(firstForm);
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
        String normalizedQuantity = submittedQuantity == null || Strings.CI.equals("null", submittedQuantity)
                ? "" : submittedQuantity;
        if (rx.isDurationFromMitte()) {
            rx.setDurationSpecifiedByUser(false);
        }
        boolean carriedDispensing = rx.hasRecordedDispenseFields();
        applySubmittedQuantity(rx, normalizedQuantity, rx.getDispenseQuantityText(), carriedDispensing);
        if (!rx.isDurationSpecifiedByUser()) {
            deriveDurationKeepingRecordedCourse(rx, carriedDispensing);
        }
    }

    /**
     * Compares a numeric card edit with the last confirmed directions count. A structured
     * dose edit invalidates that count. Defaults and as-needed ceilings are not fixed totals.
     */
    static void compareEditedQuantity(Prescription before, Prescription edited) {
        if (!edited.isQuantityTyped() || !before.isDirectionsParsed() || before.hasEditedDosingField()
                || before.hasStructuredOverrides() || before.isQuantityAtMost()
                || !RxUtil.isBareQuantity(edited.getDispenseQuantityText())) {
            return;
        }
        String counted = before.getStagedSig().quantityOrigin() == StagedSig.QuantityOrigin.SUGGESTED
                ? before.getDispenseQuantityText() : before.getDirectionsCountedQuantity();
        if (counted.isEmpty() && before.getNoQuantityReason() == null && !before.isQuantitySuggested()) {
            // A matching typed amount, a blank, or a package has no discrepancy to display.
            // Recover the fixed count when the prescriber next enters a bare number.
            counted = carriedCalculatedQuantity(edited);
        }
        if (RxUtil.isBareQuantity(counted)) {
            edited.setDirectionsCountedQuantity(counted);
        }
    }

    private static void applySubmittedQuantity(Prescription rx, String normalizedQuantity,
                                               String displayedQuantity, boolean carriedDispensing) {
        if (normalizedQuantity.isBlank() && !(carriedDispensing && displayedQuantity.isEmpty())) {
            // The page echoes a blank after an unsuccessful calculation. A real edit has already
            // claimed ownership on input or is clearing a previously visible amount.
            if (rx.isQuantityBlank() && (rx.isQuantitySuggested() || rx.isQuantityTyped())) {
                return;
            }
            // An emptied field is the prescriber's choice of no quantity: nothing is printed and nothing comes back.
            rx.leaveQuantityBlank();
            rx.claimQuantity();
            return;
        }
        boolean normalizeNewCount = !carriedDispensing && StringUtils.isBlank(rx.getUnitName())
                && RxUtil.isBareQuantity(normalizedQuantity);
        boolean needsApply = normalizeNewCount
                || (!carriedDispensing && !rx.isQuantityBlank() && displayedQuantity.isEmpty())
                || !displayedQuantity.equals(normalizedQuantity);
        if (!needsApply) {
            return;
        }
        StagedSig.QuantityOrigin priorOrigin = rx.getStagedSig().quantityOrigin();
        String priorDefault = rx.getDefaultQuantity();
        // The page echoes the displayed amount on mount and blur. Normalizing its spelling
        // must not claim it as a manual edit or acknowledge a discrepancy with the directions.
        boolean unchanged = displayedQuantity.equals(normalizedQuantity);
        if (unchanged && priorOrigin == StagedSig.QuantityOrigin.DEFAULT && priorDefault != null) {
            RxUtil.applyDefaultQuantity(rx, priorDefault);
        } else {
            RxUtil.applyQuantityText(rx, normalizedQuantity);
            // The browser may still show "30.0" after the server stored "30".
            if (unchanged || displayedQuantity.equals(rx.getDispenseQuantityText())) {
                rx.restoreQuantityOriginAndDefault(priorOrigin, priorDefault);
            } else {
                rx.claimQuantity();
            }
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
        rx.applyEstimatedDuration(length == null ? null : length.amount(), length == null ? null : length.unit());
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
        if (card.issuedCardDirections() != null) {
            return card.issuedCardDirections();
        }
        String written = Objects.toString(card.getSpecial(), "");
        String name = card.getPrescribingName();
        if (name.isBlank() || !written.stripLeading().startsWith(name)) {
            return written;
        }
        // Parsed edits are raw textarea content, including edits to renewals and favorites.
        // Require a dispensing footer before treating a leading name as a generated heading.
        if (card.isDirectionsParsed()
                && written.equals(PrescriptionDispensingFooter.removeFrom(written, card.getRecordedQuantity(),
                card.getRecordedUnitName(), card.getRecordedRepeat(), card.getSpecialInstruction(), card.getNosubs()))) {
            return written;
        }
        return RxUtil.trimSpecial(card);
    }

    /**
     * Clears catalog-selected product identity fields (including immutable catalog route metadata)
     * on {@code rx} when converting to a custom name.
     *
     * @param rx Prescription card copy to clear
     */
    public static void clearSelectedProduct(Prescription rx) {
        rx.setBrandName(null);
        rx.setGenericName(null);
        rx.setDrugPrescribed(null);
        rx.setDrugForm("");
        rx.setDrugFormList("");
        rx.setDosage("");
        rx.setUnit("");
        rx.setGCN_SEQNO("0");
        rx.setRegionalIdentifier("");
        rx.setAtcCode("");
        rx.setCatalogRoute("");
    }

    /**
     * Maps a DrugRef or staged {@code drugForm} string to the canonical administration unit label
     * used when redrawing single-step directions in {@code WriteScript.jsp} (S14).
     *
     * @param drugForm String drug form name (e.g. {@code TABLET}, {@code ORAL SUSPENSION}, {@code SOLUTION})
     * @return String administration unit label, or empty string when none is safe
     */
    public static String administrationUnit(String drugForm) {
        return RxUtil.administrationUnit(drugForm);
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
        // An intervening edit can remove the length or temporarily match a pack count. Neither
        // turns the original dispense amount (e.g. one inhaler) into a replaceable dose count.
        if (carriedHasValue && !before.isQuantityTyped()
                && (before.getStagedSig().quantityOrigin() == StagedSig.QuantityOrigin.CARRIED_OVERRIDE
                || carriedCount != null && !carriedCount.equals(before.getQuantity()))) {
            if (calculated.isQuantitySuggested() && !Objects.equals(before.getQuantity(), calculated.getQuantity())) {
                keepPriorQuantityWithNotice(before, calculated);
            } else {
                calculated.copyDispenseFieldsFrom(before);
            }
            calculated.restoreQuantityOriginAndDefault(StagedSig.QuantityOrigin.CARRIED_OVERRIDE,
                    before.getDefaultQuantity());
            return;
        }
        if (calculated.isQuantitySuggested()) {
            settleSuggestedQuantity(before, calculated, carriedCount, carriedHasValue);
        } else {
            settleUncountedQuantity(before, calculated, carriedCount, carriedHasValue);
        }
    }

    private static void settleSuggestedQuantity(Prescription before, Prescription calculated,
                                                String carriedCount, boolean carriedHasValue) {
        // A typed zero and a deliberate clear are both owned by the prescriber.
        if (!carriedHasValue && !before.isQuantityTyped()) {
            return;
        }
        if (Objects.equals(before.getQuantity(), calculated.getQuantity())) {
            if (before.isQuantityTyped()
                    || before.getCardOrigin() != StagedSig.CardOrigin.NEW
                    || RxUtil.hasUnitName(before.getUnitName())
                    || before.getStagedSig().storedProvenance().dispenseStorage() == StagedSig.DispenseStorage.PRESERVED_STORED) {
                calculated.copyDispenseFieldsFrom(before);
            }
            calculated.setNoQuantityReason(null, "");
            return;
        }
        if (before.isQuantityTyped()) {
            keepPriorQuantityWithNotice(before, calculated);
            return;
        }
        boolean keepPrior = switch (before.getCardOrigin()) {
            case NEW -> {
                if (carriedCount != null && carriedCount.equals(before.getQuantity())) {
                    calculated.setPreviousCarriedQuantity(before.getQuantity());
                }
                yield false;
            }
            case RENEWAL_FROM_ISSUED, FAVORITE_TEMPLATE -> {
                if (isReplaceableCarriedQuantity(before, carriedCount)) {
                    calculated.setPreviousCarriedQuantity(before.getQuantity());
                    yield false;
                }
                yield true;
            }
        };
        if (keepPrior) {
            keepPriorQuantityWithNotice(before, calculated);
        }
    }

    private static void keepPriorQuantityWithNotice(Prescription before, Prescription calculated) {
        String counted = calculated.getQuantity();
        calculated.copyDispenseFieldsFrom(before);
        calculated.setNoQuantityReason(null, "");
        calculated.setDirectionsCountedQuantity(counted);
    }

    private static boolean isReplaceableCarriedQuantity(Prescription before, String carriedCount) {
        return (carriedCount != null && carriedCount.equals(before.getQuantity()))
                || (before.getCardOrigin() == StagedSig.CardOrigin.RENEWAL_FROM_ISSUED
                        && StringUtils.isNotBlank(RxUtil.trimSpecial(before)));
    }

    private static void settleUncountedQuantity(Prescription before, Prescription calculated,
                                                String carriedCount, boolean carriedHasValue) {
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
        if (before.getStagedSig().quantityOrigin() == StagedSig.QuantityOrigin.DEFAULT
                && StringUtils.isBlank(before.getSpecial())
                && StringUtils.isBlank(calculated.getSpecial())) {
            // Initial mount of a newly staged card parses empty directions before the clinician types
            // anything; keep the prescriber's default quantity until directions are entered or deleted.
            return;
        }
        if (calculated.getNoQuantityReason() == NoQuantityReason.NO_LENGTH && calculated.getDefaultQuantity() != null) {
            RxUtil.applyDefaultQuantity(calculated, calculated.getDefaultQuantity());
        } else {
            calculated.leaveQuantityBlank();
        }
    }

    private static String carriedCalculatedQuantity(Prescription carried) {
        if (carried.isQuantitySuggested() || carried.getSpecial() == null || carried.getSpecial().isBlank()) {
            return null;
        }
        String trimmed = carried.issuedCardDirections() == null
                ? RxUtil.trimSpecial(carried) : carried.issuedCardDirections();
        if (trimmed.isBlank()) {
            return null;
        }
        Prescription counted = carried.copyForCalculation();
        counted.setSpecial(trimmed);
        RxUtil.instrucParser(counted);
        return counted.isQuantitySuggested() && !"0".equals(counted.getQuantity()) ? counted.getQuantity() : null;
    }
}
