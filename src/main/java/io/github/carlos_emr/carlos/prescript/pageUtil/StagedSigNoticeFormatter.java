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
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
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
        if (reason == NoQuantityReason.DISPENSED_DIFFERS && RxUtil.confirmsRefillOrder(RxUtil.trimSpecial(card), card)) {
            reason = null;
        }
        if (isProductChangeNoticeActive(card, reason)) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.productChanged");
        }
        if (card.isCustomNote()) {
            return "";
        }
        String changeNotice = quantityComparisonNotice(card, reason, resolved);
        if (changeNotice != null) {
            return changeNotice;
        }
        if (isMissingLengthOnCountedCard(card, reason)) {
            return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice.noLengthOnCounted");
        }
        return reasonOrCalculatedNotice(card, reason, resolved);
    }

    private static boolean isProductChangeNoticeActive(Prescription card, NoQuantityReason reason) {
        if (!card.hasChangedProduct()) {
            return false;
        }
        if (card.hasStructuredOverrides()) {
            return true;
        }
        return !card.isQuantitySuggested()
                && (reason == null || reason == NoQuantityReason.NO_LENGTH || RxUtil.hasUnitName(card.getUnitName()));
    }

    private static String quantityComparisonNotice(Prescription card, NoQuantityReason reason, Locale resolved) {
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
        return null;
    }

    private static boolean isMissingLengthOnCountedCard(Prescription card, NoQuantityReason reason) {
        boolean missingLength = StringUtils.isBlank(card.getDuration()) || "0".equals(card.getDuration().strip());
        if (!missingLength || Boolean.TRUE.equals(card.getLongTerm()) || card.getDispenseQuantityText().isEmpty()
                || StringUtils.isBlank(card.getSpecial()) || card.isMitte()
                || RxUtil.hasUnitName(card.getUnitName())) {
            return false;
        }
        boolean countedSuggested = reason == null && card.isQuantitySuggested();
        boolean prnNoLength = reason == NoQuantityReason.NO_LENGTH && card.getPrn() && !card.isQuantitySuggested();
        return countedSuggested || prnNoLength;
    }

    private static String reasonOrCalculatedNotice(Prescription card, NoQuantityReason reason, Locale resolved) {
        if (reason == null || RxUtil.hasUnitName(card.getUnitName())) {
            if (reason == null && !RxUtil.hasUnitName(card.getUnitName())
                    && card.isQuantitySuggested() && !card.getDispenseQuantityText().isEmpty()) {
                return calculatedNotice(card, resolved);
            }
            return "";
        }
        String holds = withholdingMode(card, reason);
        if (holds == null) {
            return "";
        }
        String why = LocaleUtils.getMessage(resolved, "WriteScript.noQuantity." + reason)
                .replace("{0}", StringUtils.abbreviate(card.getUnreadDirections(), LONGEST_UNREAD_TEXT));
        return LocaleUtils.getMessage(resolved, "WriteScript.quantityNotice." + holds).replace("{0}", why);
    }

    private static String withholdingMode(Prescription card, NoQuantityReason reason) {
        if (card.getDispenseQuantityText().isEmpty()) {
            return "blank";
        }
        if (card.isQuantitySuggested()) {
            return "default";
        }
        // The days are worked out from the number the prescriber gave, so nothing is left to check.
        return reason == NoQuantityReason.NO_LENGTH ? null : "kept";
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
        return missingEndDate(rx, locale);
    }

    /**
     * Says that the course of a card would be stored without an end date, because it ends after the year 9999. A
     * favourite asks the prescriber for the end date instead.
     *
     * <p>An unchanged renewal is not exempt: the directions of an issued prescription are not checked again, but its end
     * date is a new one.</p>
     *
     * @return the message, or {@code null} if the course has an end date
     */
    static String missingEndDate(Prescription rx, Locale locale) {
        return rx.isFavoriteCourse() || !rx.isEndBeyondCalendar()
                ? null : LocaleUtils.getMessage(effectiveLocale(locale), "WriteScript.policy.noEndDate");
    }

    /**
     * What a card has to say before it is saved.
     *
     * @param unchangedRenewal whether the card repeats an issued prescription as it is, so that its directions are not
     *                         checked again
     */
    static List<String> openQuestions(Prescription rx, boolean unchangedRenewal, Locale locale) {
        if (!unchangedRenewal || rx.isCustomNote()) {
            return localizedPolicyViolations(rx, locale);
        }
        String missingEndDate = missingEndDate(rx, locale);
        return missingEndDate == null ? List.of() : List.of(missingEndDate);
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
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return List of localized blocking messages
     */
    public static List<String> localizedPolicyViolations(Prescription rx, Locale locale) {
        if (rx == null || rx.isCustomNote()) {
            return List.of();
        }
        Locale resolved = effectiveLocale(locale);
        String written = RxUtil.trimSpecial(rx).trim();
        List<String> localized = new ArrayList<>(RxInstructionPolicy.checkInstructions(written, resolved));
        boolean unreadable = rx.isDirectionsUnreadable();
        List<SigClarification> clarifications;
        if (needsLiveClarificationRead(rx)) {
            ParsedSig live = RxUtil.readStoredDirections(rx);
            unreadable = live == ParsedSig.UNREADABLE;
            clarifications = live.clarifications();
        } else {
            clarifications = rx.getClarifications();
        }
        if (unreadable) {
            localized.add(RxUtil.unreadableDirectionsMessage(resolved));
        }
        for (SigClarification clarification : clarifications) {
            // Quantity and repeats can be edited after the directions were parsed.
            if (clarification != SigClarification.DISPENSING || !RxUtil.confirmsRefillOrder(written, rx)) {
                localized.add(RxUtil.clarificationMessage(clarification, resolved));
            }
        }
        String missingEndDate = missingEndDate(rx, resolved);
        if (missingEndDate != null) {
            localized.add(missingEndDate);
        }
        return localized;
    }

    /**
     * Cards staged verbatim (such as favorites or renewed drafts whose directions have not yet been parsed
     * on this card) carry no parsed clarifications yet. Checking them live until directions are parsed keeps
     * client rendering aligned with server-side S19 save blockers even after quantity-only edits advance
     * {@code calculationSequence}.
     */
    private static boolean needsLiveClarificationRead(Prescription rx) {
        return !rx.isDirectionsParsed()
                && rx.getClarifications().isEmpty()
                && StringUtils.isNotBlank(RxUtil.trimSpecial(rx));
    }

    /**
     * Returns the localized initial policy notice rendered on a staged card, omitting violations of the directions only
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
        if (rx == null) {
            return "";
        }
        return String.join(" ", openQuestions(rx, rx.isUnchangedIssuedRenewal(), locale));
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
            String key = card.getPrn() ? "WriteScript.quantityNotice.atMost" : "WriteScript.quantityNotice.upperBound";
            out.append(LocaleUtils.getMessage(locale, key).replace("{0}", shown));
        }
        String skipped = card.getSkippedDirections();
        if (!skipped.isEmpty()) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(LocaleUtils.getMessage(locale, "WriteScript.quantityNotice.skipped")
                    .replace("{0}", StringUtils.abbreviate(skipped, LONGEST_UNREAD_TEXT)));
        }
        return out.toString();
    }
}
