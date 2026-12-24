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
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.ServletRequest;
import org.apache.commons.lang3.StringUtils;

/**
 * Decides what the quantity field of a prescribing card holds after its directions are parsed, and what the
 * card says about it.
 *
 * <p>The outcome depends on the directions and on who chose the present number, never on the order of the edits:
 * <ul>
 *   <li>A number CARLOS filled in (the prescriber's default or an earlier calculation) does not outlive directions
 *       that cannot be counted: the field is left blank. Directions that only lack a length take the default
 *       quantity, because that is what a default is for; blank directions do not restore the default (S25).</li>
 *   <li>A number the prescriber typed on this card, or a carried quantity that never matched its own directions
 *       (such as {@code 1} for an inhaler), always stays — with a notice when the directions come to another
 *       count (Decisions 10 and 11).</li>
 *   <li>A carried renewal quantity that matched its own directions is recalculated when the directions change
 *       (noting what it was), and emptied when the new directions give no count (Decision 11).</li>
 *   <li>A quantity with a dispensing unit ({@code 30 g}, {@code 1 month}) is never calculated, so there is nothing
 *       to take away.</li>
 * </ul>
 * The notice never blocks saving.
 *
 * @since 2026-12-22
 */
public final class RxCardQuantityResolver {

    /** The line has to stay readable when a whole phrase was not understood. */
    private static final int LONGEST_UNREAD_TEXT = 40;

    private RxCardQuantityResolver() {
    }

    /**
     * Settles the quantity of a card whose directions were just parsed.
     *
     * @param before     Prescription the card before the parse
     * @param calculated Prescription the parsed copy; its dispensing fields and notice state are updated
     */
    static void settle(Prescription before, Prescription calculated) {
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
     * What a carried card's own directions calculate to, or {@code null} when they give no calculated count.
     * Distinguishes a carried renewal that matched its directions (recalculated on edit) from one that deliberately
     * differed, such as {@code 1} for an inhaler (kept with a notice).
     */
    private static String carriedCalculatedQuantity(Prescription carried) {
        if (carried.isQuantitySuggested() || carried.getSpecial() == null || carried.getSpecial().isBlank()) {
            return null;
        }
        Prescription counted = carried.copyForCalculation();
        RxUtil.instrucParser(counted);
        return counted.isQuantitySuggested() && !"0".equals(counted.getQuantity()) ? counted.getQuantity() : null;
    }

    /**
     * Returns the line a card shows when its quantity needs explanation or review. It is worked out from
     * the card alone, so a card that is drawn again says the same.
     *
     * @param card    Prescription staged card
     * @param request ServletRequest whose language the line is written in
     * @return String the line, or an empty string when the quantity was calculated and needs no explanation
     */
    public static String notice(Prescription card, ServletRequest request) {
        NoQuantityReason reason = card.getNoQuantityReason();
        if (card.hasChangedProduct() && (card.hasStructuredOverrides() || !card.isQuantitySuggested()
                && (reason == null || reason == NoQuantityReason.NO_LENGTH || RxUtil.hasUnitName(card.getUnitName())))) {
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

    /** Explains an as-needed upper bound ({@code at most N}) and/or skipped dosing fragments (Decision 3, S17, D2). */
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
