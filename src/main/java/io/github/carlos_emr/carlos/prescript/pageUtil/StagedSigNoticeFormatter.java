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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Formats localized quantity notices, policy violation lists, and save-time clinical direction
 * blockers for staged prescription cards.
 *
 * <p>All formatting logic operates purely on {@link Prescription} and {@link Locale}; thin
 * {@link ServletRequest} convenience overloads resolve the negotiated bundle locale at the
 * web/JSP boundary via {@link LocaleUtils#resolveBundleLocale(ServletRequest)}.
 *
 * @since 2026-12-25
 */
public final class StagedSigNoticeFormatter {

    /** Maximum length of an unread-text snippet shown inline in a card quantity notice. */
    static final int LONGEST_UNREAD_TEXT = 40;

    private StagedSigNoticeFormatter() {
    }

    /**
     * Computes the localized quantity notice shown beside the card's quantity field, derived purely
     * from the card's staged state so redrawing the card yields the identical message.
     *
     * @param card    Prescription staged card
     * @param request ServletRequest whose locale selects message wording, possibly {@code null}
     * @return String notice message, or empty string when no notice is needed
     */
    public static String notice(Prescription card, ServletRequest request) {
        return notice(card, resolveLocale(request));
    }

    /**
     * Computes the localized quantity notice shown beside the card's quantity field for {@code locale}.
     *
     * @param card   Prescription staged card
     * @param locale Locale negotiated bundle locale; {@code null} falls back to English
     * @return String notice message, or empty string when no notice is needed
     */
    public static String notice(Prescription card, Locale locale) {
        Locale resolved = effectiveLocale(locale);
        NoQuantityReason reason = card.getNoQuantityReason();
        if (card.hasChangedProduct() && (card.hasStructuredOverrides() || (!card.isQuantitySuggested()
                && (reason == null || reason == NoQuantityReason.NO_LENGTH || RxUtil.hasUnitName(card.getUnitName()))))) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.productChanged");
        }
        if (card.isCustomNote()) {
            return "";
        }
        String counted = card.getDirectionsCountedQuantity();
        if (reason == null && !counted.isEmpty() && !counted.equals(card.getQuantity())) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.directionsComeTo")
                    .replace("{0}", counted);
        }
        if (card.hasEditedDosingField() && !card.getDispenseQuantityText().isEmpty()) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.dosingFieldChanged");
        }
        String previous = card.getPreviousCarriedQuantity();
        if (reason == null && !previous.isEmpty() && card.isQuantitySuggested()
                && !previous.equals(card.getQuantity())) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.wasCarried")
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
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.noLengthOnCounted");
        }
        if (reason == null || RxUtil.hasUnitName(card.getUnitName())) {
            if (reason == null && !RxUtil.hasUnitName(card.getUnitName())
                    && card.isQuantitySuggested() && !card.getDispenseQuantityText().isEmpty()) {
                return calculatedNotice(card, resolved);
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
        String why = LocaleUtils.getMessage(resolved, "WriteScript.noQuantity." + reason)
                .replace("{0}", StringUtils.abbreviate(card.getUnreadDirections(), LONGEST_UNREAD_TEXT));
        return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice." + holds).replace("{0}", why);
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
        return saveBlockerMessage(directions, rx, resolveLocale(request));
    }

    /**
     * Checks all save-blocking clinical direction policies for {@code locale}.
     *
     * @param directions String directions text to check
     * @param rx         Prescription card providing product context
     * @param locale     Locale negotiated bundle locale, or {@code null} for English
     * @return String blocking clarification or policy message, or {@code null} when clear to save
     */
    public static String saveBlockerMessage(String directions, Prescription rx, Locale locale) {
        String clarification = RxUtil.eyeDirectionClarification(directions, rx, locale);
        if (clarification != null) {
            return clarification;
        }
        List<String> policyViolations = RxInstructionPolicy.checkInstructions(
                StringUtils.defaultString(directions).trim(), locale);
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
        return localizedPolicyViolations(rx, resolveLocale(request));
    }

    /**
     * Returns localized instruction policy violations and parser clarification prompts for {@code locale}.
     *
     * @param rx     Prescription card whose directions and clarifications are localized
     * @param locale Locale negotiated bundle locale, or {@code null} to return stored English violations
     * @return List of localized blocking messages
     */
    public static List<String> localizedPolicyViolations(Prescription rx, Locale locale) {
        if (rx == null || rx.isCustomNote()) {
            return List.of();
        }
        if (locale == null) {
            return rx.getPolicyViolations() == null ? List.of() : rx.getPolicyViolations();
        }
        String written = StringUtils.defaultString(rx.getSpecial()).trim();
        List<String> localized = new ArrayList<>(RxInstructionPolicy.checkInstructions(written, locale));
        for (SigClarification clarification : rx.getClarifications()) {
            localized.add(RxUtil.clarificationMessage(clarification, locale));
        }
        return localized;
    }

    /**
     * Returns the localized initial policy notice rendered on a staged card, omitting violations only
     * on unchanged renewals of already-issued prescriptions (never newly staged favorite templates or
     * newly authored cards) so client rendering matches the server-side S19 {@code asIssued} rule.
     *
     * @param rx      Prescription staged card
     * @param request ServletRequest whose locale selects message wording, possibly {@code null}
     * @return String joined localized policy/clarification notice, or empty string when clear or exempt
     */
    public static String initialPolicyNotice(Prescription rx, ServletRequest request) {
        return initialPolicyNotice(rx, resolveLocale(request));
    }

    /**
     * Returns the localized initial policy notice rendered on a staged card for {@code locale}.
     *
     * @param rx     Prescription staged card
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return String joined localized policy/clarification notice, or empty string when clear or exempt
     */
    public static String initialPolicyNotice(Prescription rx, Locale locale) {
        if (rx == null || rx.isCustomNote() || rx.isUnchangedIssuedRenewal()) {
            return "";
        }
        return String.join(" ", localizedPolicyViolations(rx, locale));
    }

    static Locale resolveLocale(ServletRequest request) {
        return request == null ? null : LocaleUtils.resolveBundleLocale(request);
    }

    static Locale effectiveLocale(Locale locale) {
        return locale == null ? Locale.ENGLISH : locale;
    }

    private static String calculatedNotice(Prescription card, Locale locale) {
        StringBuilder out = new StringBuilder();
        if (card.isQuantityAtMost()) {
            String unit = card.getCalculatedQuantityUnit();
            String shown = unit.isEmpty() ? card.getQuantity() : card.getQuantity() + " " + unit;
            out.append(LocaleUtils.getMessage(locale, "WriteScript.quantityNotice.atMost").replace("{0}", shown));
        }
        String skipped = card.getSkippedDirections();
        if (!skipped.isEmpty()) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(LocaleUtils.getMessage(locale, "WriteScript.quantityNotice.skipped")
                    .replace("{0}", StringUtils.abbreviate(skipped, LONGEST_UNREAD_TEXT)));
        }
        return out.toString();
    }
}
