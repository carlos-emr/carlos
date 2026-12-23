/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.ServletRequest;
import org.apache.commons.lang3.StringUtils;

/**
 * Decides what the quantity field of a prescribing card holds when its directions gave no quantity, and what the
 * card says about it.
 *
 * <p>The outcome depends on the directions and on who chose the present number, never on the order of the edits:
 * <ul>
 *   <li>A number CARLOS filled in (the prescriber's default or an earlier calculation) does not outlive directions
 *       that cannot be counted: the field is left blank. Directions that only lack a length take the default
 *       quantity, because that is what a default is for.</li>
 *   <li>A number the prescriber typed, or one recorded on the chart or in a favourite, always stays.</li>
 *   <li>A quantity with a dispensing unit ({@code 30 g}, {@code 1 month}) is never calculated, so there is nothing
 *       to take away or to explain.</li>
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
     * Settles the quantity of a card whose directions were just parsed. A calculated quantity stands.
     *
     * @param before     Prescription the card before the parse
     * @param calculated Prescription the parsed copy; its dispensing fields are updated
     */
    static void settle(Prescription before, Prescription calculated) {
        if (calculated.isCustomNote() || calculated.isQuantitySuggested()) {
            return;
        }
        calculated.copyDispenseFieldsFrom(before);
        if (!calculated.isQuantitySuggested() || RxUtil.hasUnitName(calculated.getUnitName())) {
            return;
        }
        NoQuantityReason reason = calculated.getNoQuantityReason();
        boolean onlyTheLengthIsMissing = reason == null || reason == NoQuantityReason.NO_LENGTH;
        if (onlyTheLengthIsMissing && calculated.getDefaultQuantity() != null) {
            RxUtil.applyQuantityText(calculated, calculated.getDefaultQuantity());
            calculated.suggestQuantity(calculated.getQuantity());
        } else {
            calculated.leaveQuantityBlank();
        }
    }

    /**
     * Returns the line a card shows when its quantity was not calculated from its directions. It is worked out from
     * the card alone, so a card that is drawn again says the same.
     *
     * @param card    Prescription staged card
     * @param request ServletRequest whose language the line is written in
     * @return String the line, or an empty string when the quantity was calculated or needs no explanation
     */
    public static String notice(Prescription card, ServletRequest request) {
        NoQuantityReason reason = card.getNoQuantityReason();
        if (card.hasChangedProduct() && (card.hasStructuredOverrides() || !card.isQuantitySuggested()
                && (reason == null || reason == NoQuantityReason.NO_LENGTH || RxUtil.hasUnitName(card.getUnitName())))) {
            return LocaleUtils.getMessage(request, "WriteScript.quantityNotice.productChanged");
        }
        if (reason == null || card.isCustomNote() || RxUtil.hasUnitName(card.getUnitName())) {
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
}
