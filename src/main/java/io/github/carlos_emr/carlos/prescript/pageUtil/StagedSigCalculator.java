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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
import io.github.carlos_emr.carlos.prescript.sig.SigClarification;
import io.github.carlos_emr.carlos.prescript.util.RxInstructionPolicy;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.ServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
        if (rx == null || rx.isCustomNote()) {
            return List.of();
        }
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

    /**
     * Returns the localized initial policy notice rendered on a staged card, omitting violations on
     * unchanged carried renewals so client rendering matches the server-side S19 {@code asIssued}
     * renewal rule.
     *
     * @param rx      Prescription staged card
     * @param request ServletRequest whose locale selects message wording, possibly {@code null}
     * @return String joined localized policy/clarification notice, or empty string when clear or exempt
     */
    public static String initialPolicyNotice(Prescription rx, ServletRequest request) {
        if (rx == null || rx.isCustomNote()
                || (rx.hasCarriedDirections() && rx.getCalculationSequence() == 0)) {
            return "";
        }
        return String.join(" ", localizedPolicyViolations(rx, request));
    }

    /**
     * Server-derived form metadata for the full-page {@code WriteScript.jsp} editor.
     *
     * @param administrationUnit  String administration unit mapped from the product's drug form, or empty
     * @param canRedrawFromFields boolean whether single-step controls can safely redraw the directions
     * @param quantityNotice      String localized quantity notice for the staged card
     * @since 2026-12-24
     */
    public record LegacyEditorView(String administrationUnit, boolean canRedrawFromFields, String quantityNotice) {
    }

    /**
     * Input parameters for server-side legacy quantity suggestion previews.
     *
     * @param takeMin                   String lower dose field value
     * @param takeMax                   String upper dose field value
     * @param useExactMin               boolean whether {@code takeMin} still matches the card's recorded minimum
     * @param useExactMax               boolean whether {@code takeMax} still matches the card's recorded maximum
     * @param frequencyCode             String selected frequency code
     * @param dailyMin                  String clinic frequency table minimum daily rate, optional
     * @param dailyMax                  String clinic frequency table maximum daily rate, optional
     * @param duration                  String course duration value
     * @param durationUnit              String course duration unit ({@code D}, {@code W}, or {@code M})
     * @param doseUnit                  String currently selected dose unit display text
     * @param unitName                  String dispensing unit text, possibly empty
     * @param quantity                  String current quantity field text, possibly empty
     * @param sitesOverride             Integer client-side site count override (only {@code 0} may downgrade), optional
     * @param calendarDependentOverride Boolean client-side calendar-dependency flag, optional
     * @since 2026-12-24
     */
    public record LegacyQuantityRequest(
            String takeMin,
            String takeMax,
            boolean useExactMin,
            boolean useExactMax,
            String frequencyCode,
            String dailyMin,
            String dailyMax,
            String duration,
            String durationUnit,
            String doseUnit,
            String unitName,
            String quantity,
            Integer sitesOverride,
            Boolean calendarDependentOverride) {
    }

    /**
     * Server-computed quantity suggestion preview for {@code WriteScript.jsp}.
     *
     * @param available           boolean whether a valid suggestion range was calculated
     * @param suggestedMin        Long lower suggested dispense count, or {@code null} when unavailable
     * @param suggestedMax        Long upper suggested dispense count, or {@code null} when unavailable
     * @param administrationUnit  String administration unit mapped from the product's drug form, or empty
     * @param canRedrawFromFields boolean whether single-step controls can safely redraw the directions
     * @param quantityNotice      String localized quantity notice for the staged card
     * @since 2026-12-24
     */
    public record LegacyQuantityPreview(
            boolean available,
            Long suggestedMin,
            Long suggestedMax,
            String administrationUnit,
            boolean canRedrawFromFields,
            String quantityNotice) {
    }

    private static final BigInteger MAX_SAFE_JS_INTEGER = BigInteger.valueOf(9_007_199_254_740_991L);
    private static final int MAX_DECIMAL_TEXT_LENGTH = 64;
    private static final int MAX_EXPONENT_SCALE = 32;
    private static final Pattern PLAIN_DECIMAL = Pattern.compile("^(\\d+(?:\\.\\d+)?|\\.\\d+)$");
    private static final Pattern STAGED_DECIMAL = Pattern.compile("^(\\d+(?:\\.\\d+)?|\\.\\d+)(?:[Ee]([+-]?\\d{1,2}))?$");
    private static final Pattern HOURLY_FREQUENCY = Pattern.compile("^Q(?:1|2|1-2|3-4|4|4-6|6|8|12)H$");
    private static final Map<String, Long> PERIODIC_INTERVAL_DAYS = Map.of(
            "Q1WEEK", 7L,
            "Q2WEEK", 14L,
            "Q1MONTH", 30L,
            "Q3MONTH", 90L,
            "TWICE WEEKLY", 7L);
    private static final Map<String, Long> DURATION_UNIT_DAYS = Map.of("D", 1L, "W", 7L, "M", 30L);
    private static final Pattern WHITESPACE_RUN = Pattern.compile("[ \\t]+");
    private static final Pattern TAB_ALIAS = Pattern.compile("\\b(?:tabs?|tablets?)\\b");
    private static final Pattern CAP_ALIAS = Pattern.compile("\\b(?:caps?|capsules?)\\b");
    private static final Pattern PLURAL_UNIT = Pattern.compile(
            "\\b(puff|drop|inhaler|bottle|tube|vial|syringe|pen|pack|sachet|spray|unit|day|week|month)s\\b");
    private static final Pattern PLURAL_ES_UNIT = Pattern.compile("\\b(patch|box)es\\b");
    private static final Pattern SUPPOSITORIES_UNIT = Pattern.compile("\\bsuppositories\\b");
    private static final Set<String> STRENGTH_UNIT_TOKENS = Set.of(
            "MG", "MCG", "MICG", "UG", "\u00B5G", "\u03BCG", "G", "GM", "%", "IU", "MEQ", "MMOL");

    /**
     * Derives the server-side metadata {@code WriteScript.jsp} needs for safe redraws and notices.
     *
     * @param rx      Prescription currently selected staged card, possibly {@code null}
     * @param parsed  ParsedSig parsed directions of {@code rx}, possibly {@code null}
     * @param request ServletRequest providing the user's locale, possibly {@code null}
     * @return LegacyEditorView form metadata
     */
    public static LegacyEditorView legacyEditorView(Prescription rx, ParsedSig parsed, ServletRequest request) {
        String form = rx == null ? "" : StringUtils.defaultString(rx.getDrugForm());
        String adminUnit = administrationUnit(form);
        boolean canRedraw = parsed == null || (!parsed.calendarDependent() && parsed.suggestionSites() != 0);
        String cardNotice = rx == null ? "" : notice(rx, request);
        return new LegacyEditorView(adminUnit, canRedraw, cardNotice);
    }

    /**
     * Maps a DrugRef or staged {@code drugForm} string to the canonical administration unit label
     * used when redrawing single-step directions in {@code WriteScript.jsp} (S14).
     *
     * @param drugForm String drug form name (e.g. {@code TABLET}, {@code ORAL SUSPENSION}, {@code SOLUTION})
     * @return String administration unit label ({@code Tabs}, {@code Caps}, {@code Drops}, {@code mL},
     *         {@code Patch}, {@code Puffs}, {@code Squirts}, {@code Supp}, {@code gm}), or empty string
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal drug form names, not a security decision")
    public static String administrationUnit(String drugForm) {
        String upper = StringUtils.defaultString(drugForm).trim().toUpperCase(Locale.ROOT);
        if (upper.isEmpty()) {
            return "";
        }
        if (containsAny(upper, "TABLET", "CAPLET", "LOZENGE", "WAFER")) {
            return "Tabs";
        }
        if (upper.contains("CAPSULE")) {
            return "Caps";
        }
        if (containsAny(upper, "OPHTHALMIC", "OTIC", "DROPS")) {
            return "Drops";
        }
        if (containsAny(upper, "SUSPENSION", "SYRUP", "ELIXIR", "SOLUTION", "LIQUID", "TINCTURE")) {
            return "mL";
        }
        if (upper.contains("PATCH")) {
            return "Patch";
        }
        if (containsAny(upper, "AEROSOL", "INHALER", "INHALATION")) {
            return "Puffs";
        }
        if (upper.contains("SPRAY")) {
            return "Squirts";
        }
        if (upper.contains("SUPPOSITORY")) {
            return "Supp";
        }
        if (containsAny(upper, "CREAM", "OINTMENT", "GEL", "LOTION", "PASTE", "POWDER")) {
            return "gm";
        }
        return "";
    }

    /**
     * Computes a non-mutating suggested dispense quantity range for {@code WriteScript.jsp} using
     * exact rational arithmetic.
     *
     * @param rx      Prescription currently staged card (read-only), possibly {@code null}
     * @param input   LegacyQuantityRequest submitted form values
     * @param request ServletRequest providing the user's locale, possibly {@code null}
     * @return LegacyQuantityPreview server-computed preview
     */
    public static LegacyQuantityPreview previewLegacyQuantity(Prescription rx, LegacyQuantityRequest input,
                                                              ServletRequest request) {
        ParsedSig stored = rx == null ? null : RxUtil.readStoredDirections(rx);
        LegacyEditorView view = legacyEditorView(rx, stored, request);
        if (input == null) {
            return unavailablePreview(view);
        }
        boolean calendarDependent = Boolean.TRUE.equals(input.calendarDependentOverride())
                || (stored != null && stored.calendarDependent());
        int storedSites = stored == null ? 1 : stored.suggestionSites();
        int effectiveSites = resolveEffectiveSites(rx != null, storedSites, input.sitesOverride());
        if (calendarDependent || (effectiveSites != 1 && effectiveSites != 2)) {
            return unavailablePreview(view);
        }
        String quantity = StringUtils.trimToEmpty(input.quantity());
        if (!quantity.isEmpty() && !RxUtil.isBareQuantity(quantity)) {
            return unavailablePreview(view);
        }
        String supply = StringUtils.trimToEmpty(input.unitName());
        String doseUnit = StringUtils.trimToEmpty(input.doseUnit());
        if (!supply.isEmpty() && !isCompatibleDispensingUnit(supply, doseUnit, view.administrationUnit())) {
            return unavailablePreview(view);
        }

        BigDecimal minVal = parsePositivePlainDecimal(input.takeMin());
        BigDecimal maxVal = parsePositivePlainDecimal(input.takeMax());
        if (minVal == null || maxVal == null || maxVal.compareTo(minVal) < 0) {
            return unavailablePreview(view);
        }

        String exactMin = resolveRecordedExactDose(rx, input.takeMin(), input.useExactMin(), true);
        String exactMax = resolveRecordedExactDose(rx, input.takeMax(), input.useExactMax(), false);

        Long suggestedMin = ceilDispenseQuantity(input.takeMin(), exactMin, input.dailyMin(),
                input.duration(), input.frequencyCode(), input.durationUnit(), effectiveSites);
        Long suggestedMax = ceilDispenseQuantity(input.takeMax(), exactMax, input.dailyMax(),
                input.duration(), input.frequencyCode(), input.durationUnit(), effectiveSites);
        if (suggestedMin == null || suggestedMax == null) {
            return unavailablePreview(view);
        }
        return new LegacyQuantityPreview(true, suggestedMin, suggestedMax,
                view.administrationUnit(), view.canRedrawFromFields(), view.quantityNotice());
    }

    /**
     * Calculates a single exact upward-rounded dispense count for the given dose, frequency,
     * duration, and site multiplier without floating-point drift.
     *
     * @param dose          String decimal dose text
     * @param exactDose     String optional exact staged ratio (e.g. {@code 1/3}), or {@code null}
     * @param dailyRate     String optional clinic frequency daily rate
     * @param duration      String course duration value
     * @param frequencyCode String frequency code (e.g. {@code OD}, {@code Q4-6H}, {@code Q1Week}, {@code twice weekly})
     * @param durationUnit  String duration unit ({@code D}, {@code W}, or {@code M})
     * @param sites         int administration site multiplier ({@code 1} or {@code 2})
     * @return Long positive safe-integer dispense count, or {@code null} when incalculable
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal clinical duration and frequency codes, not a security decision")
    static Long ceilDispenseQuantity(String dose, String exactDose, String dailyRate, String duration,
                                     String frequencyCode, String durationUnit, int sites) {
        if (sites != 1 && sites != 2) {
            return null;
        }
        Long durationScale = DURATION_UNIT_DAYS.get(StringUtils.trimToEmpty(durationUnit).toUpperCase(Locale.ROOT));
        if (durationScale == null) {
            return null;
        }
        String code = StringUtils.trimToEmpty(frequencyCode).toUpperCase(Locale.ROOT);
        Long periodicInterval = PERIODIC_INTERVAL_DAYS.get(code);
        boolean hourly = HOURLY_FREQUENCY.matcher(code).matches();

        Rational doseRatio = parseDoseRatio(dose, exactDose);
        Rational course = parseDecimalRational(duration, false);
        Rational visits = resolveVisitsPerInterval(code, periodicInterval, dailyRate);
        if (doseRatio == null || course == null || visits == null
                || doseRatio.num().signum() <= 0 || course.num().signum() <= 0 || visits.num().signum() <= 0) {
            return null;
        }

        BigInteger administrations = BigInteger.valueOf(durationScale)
                .multiply(visits.num())
                .multiply(course.num());
        BigInteger scale = BigInteger.valueOf(periodicInterval != null ? periodicInterval : 1L)
                .multiply(visits.den())
                .multiply(course.den());
        if (periodicInterval != null || hourly) {
            administrations = ceilDivide(administrations, scale);
            scale = BigInteger.ONE;
        }
        BigInteger numerator = BigInteger.valueOf(sites).multiply(doseRatio.num()).multiply(administrations);
        BigInteger denominator = doseRatio.den().multiply(scale);
        BigInteger result = ceilDivide(numerator, denominator);
        if (result.signum() <= 0 || result.compareTo(MAX_SAFE_JS_INTEGER) > 0) {
            return null;
        }
        return result.longValueExact();
    }

    /**
     * Normalizes a dose or dispensing unit label into a comparable canonical token.
     *
     * @param value String unit text, possibly {@code null}
     * @return String normalized unit key
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal clinical unit names, not a security decision")
    static String comparableDispensingUnit(String value) {
        String normalized = Normalizer.normalize(StringUtils.trimToEmpty(value), Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
        normalized = WHITESPACE_RUN.matcher(normalized).replaceAll(" ");
        normalized = TAB_ALIAS.matcher(normalized).replaceAll("tablet");
        normalized = CAP_ALIAS.matcher(normalized).replaceAll("capsule");
        normalized = PLURAL_UNIT.matcher(normalized).replaceAll("$1");
        normalized = PLURAL_ES_UNIT.matcher(normalized).replaceAll("$1");
        return SUPPOSITORIES_UNIT.matcher(normalized).replaceAll("suppository");
    }

    private record Rational(BigInteger num, BigInteger den) {
    }

    private static LegacyQuantityPreview unavailablePreview(LegacyEditorView view) {
        return new LegacyQuantityPreview(false, null, null,
                view.administrationUnit(), view.canRedrawFromFields(), view.quantityNotice());
    }

    private static int resolveEffectiveSites(boolean hasStagedCard, int storedSites, Integer sitesOverride) {
        if (!hasStagedCard) {
            return sitesOverride == null ? 1 : sitesOverride;
        }
        if (storedSites == 0) {
            return 0;
        }
        if (sitesOverride == null) {
            return storedSites;
        }
        return sitesOverride == storedSites ? storedSites : 0;
    }

    private static boolean isCompatibleDispensingUnit(String supply, String doseUnit, String adminUnit) {
        String supplyKey = comparableDispensingUnit(supply);
        if (supplyKey.equals(comparableDispensingUnit(doseUnit))) {
            return true;
        }
        return !adminUnit.isEmpty() && isStrengthUnitToken(doseUnit)
                && supplyKey.equals(comparableDispensingUnit(adminUnit));
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal clinical strength unit tokens, not a security decision")
    private static boolean isStrengthUnitToken(String unit) {
        String trimmed = StringUtils.trimToEmpty(unit).toUpperCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return false;
        }
        int slash = trimmed.indexOf('/');
        String prefix = slash >= 0 ? trimmed.substring(0, slash).trim() : trimmed;
        return slash >= 0 || STRENGTH_UNIT_TOKENS.contains(prefix);
    }

    private static String resolveRecordedExactDose(Prescription rx, String submitted, boolean useExact, boolean min) {
        if (!useExact || rx == null) {
            return null;
        }
        String recorded = min ? rx.getTakeMinString() : rx.getTakeMaxString();
        String exact = min ? rx.getExactTakeMin() : rx.getExactTakeMax();
        if (StringUtils.isBlank(exact) || !Objects.equals(StringUtils.trimToEmpty(submitted),
                StringUtils.trimToEmpty(recorded))) {
            return null;
        }
        return exact;
    }

    private static BigDecimal parsePositivePlainDecimal(String value) {
        String trimmed = StringUtils.trimToEmpty(value);
        if (trimmed.isEmpty() || trimmed.length() > MAX_DECIMAL_TEXT_LENGTH
                || !PLAIN_DECIMAL.matcher(trimmed).matches()) {
            return null;
        }
        BigDecimal parsed = new BigDecimal(trimmed);
        return parsed.signum() > 0 ? parsed : null;
    }

    private static Rational parseDoseRatio(String dose, String exactDose) {
        if (StringUtils.isBlank(exactDose)) {
            return parseDecimalRational(dose, false);
        }
        String[] parts = exactDose.split("/", -1);
        if (parts.length != 2) {
            return null;
        }
        Rational top = parseDecimalRational(parts[0], true);
        Rational bottom = parseDecimalRational(parts[1], true);
        if (top == null || bottom == null || bottom.num().signum() <= 0) {
            return null;
        }
        return new Rational(top.num().multiply(bottom.den()), top.den().multiply(bottom.num()));
    }

    private static Rational parseDecimalRational(String value, boolean fromStage) {
        String trimmed = StringUtils.trimToEmpty(value);
        if (trimmed.isEmpty() || trimmed.length() > MAX_DECIMAL_TEXT_LENGTH) {
            return null;
        }
        Matcher match = (fromStage ? STAGED_DECIMAL : PLAIN_DECIMAL).matcher(trimmed);
        if (!match.matches()) {
            return null;
        }
        String mantissa = match.group(1);
        int exp = fromStage && match.group(2) != null ? Integer.parseInt(match.group(2)) : 0;
        int dot = mantissa.indexOf('.');
        String whole = dot >= 0 ? mantissa.substring(0, dot) : mantissa;
        String fraction = dot >= 0 ? mantissa.substring(dot + 1) : "";
        int scale = fraction.length() - exp;
        if (Math.abs(scale) > MAX_EXPONENT_SCALE) {
            return null;
        }
        BigInteger digits = new BigInteger((whole.isEmpty() ? "0" : whole) + fraction);
        if (scale >= 0) {
            return new Rational(digits, BigInteger.TEN.pow(scale));
        }
        return new Rational(digits.multiply(BigInteger.TEN.pow(-scale)), BigInteger.ONE);
    }

    private static Rational resolveVisitsPerInterval(String code, Long periodicInterval, String dailyRate) {
        if (periodicInterval != null) {
            return new Rational(BigInteger.valueOf("TWICE WEEKLY".equals(code) ? 2L : 1L), BigInteger.ONE);
        }
        Rational explicit = parseDecimalRational(dailyRate, false);
        if (explicit != null && explicit.num().signum() > 0) {
            return explicit;
        }
        if (code.isEmpty()) {
            return null;
        }
        Double perDay = RxUtil.findNPerDay(code);
        if (perDay == null || !Double.isFinite(perDay) || perDay <= 0.0d) {
            return null;
        }
        BigDecimal decimal = BigDecimal.valueOf(perDay).stripTrailingZeros();
        return parseDecimalRational(decimal.toPlainString(), false);
    }

    private static BigInteger ceilDivide(BigInteger numerator, BigInteger denominator) {
        return numerator.add(denominator).subtract(BigInteger.ONE).divide(denominator);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) {
                return true;
            }
        }
        return false;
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
