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
import io.github.carlos_emr.carlos.prescript.sig.ExactAmount;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.ServletRequest;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/**
 * Non-mutating server-side preview service for the full-page {@code WriteScript.jsp} legacy editor.
 *
 * <p>Uses exact rational {@link ExactAmount} arithmetic without regular expressions, enforces
 * {@code suggestedMin <= suggestedMax}, respects user-selected strength units vs. catalog-seeded
 * units, and localizes notices from a negotiated {@link Locale}.
 *
 * @since 2026-12-25
 */
public final class LegacySigPreviewService {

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
     * @param autoQty                   boolean whether automatic quantity synchronization is checked
     * @param doseUnitUserSelected      boolean whether the prescriber explicitly chose {@code doseUnit} in the form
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
            Boolean calendarDependentOverride,
            boolean autoQty,
            boolean doseUnitUserSelected) {

        /**
         * Creates a legacy quantity preview request with {@code doseUnitUserSelected} defaulted to {@code false}.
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
         * @param sitesOverride             Integer client-side site count override, optional
         * @param calendarDependentOverride Boolean client-side calendar-dependency flag, optional
         * @param autoQty                   boolean whether automatic quantity synchronization is checked
         */
        public LegacyQuantityRequest(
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
                Boolean calendarDependentOverride,
                boolean autoQty) {
            this(takeMin, takeMax, useExactMin, useExactMax, frequencyCode, dailyMin, dailyMax,
                    duration, durationUnit, doseUnit, unitName, quantity, sitesOverride,
                    calendarDependentOverride, autoQty, false);
        }

        /**
         * Creates a legacy quantity preview request with {@code autoQty} and {@code doseUnitUserSelected}
         * defaulted to {@code false}.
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
         * @param sitesOverride             Integer client-side site count override, optional
         * @param calendarDependentOverride Boolean client-side calendar-dependency flag, optional
         */
        public LegacyQuantityRequest(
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
            this(takeMin, takeMax, useExactMin, useExactMax, frequencyCode, dailyMin, dailyMax,
                    duration, durationUnit, doseUnit, unitName, quantity, sitesOverride,
                    calendarDependentOverride, false, false);
        }
    }

    /**
     * Server-computed quantity suggestion preview for {@code WriteScript.jsp}.
     *
     * @param available           boolean whether a valid suggestion range was calculated
     * @param suggestedMin        Long lower suggested whole dispense count (ceiling), or {@code null} when unavailable
     * @param suggestedMax        Long upper suggested whole dispense count (ceiling), or {@code null} when unavailable
     * @param administrationUnit  String administration unit mapped from the product's drug form, or empty
     * @param canRedrawFromFields boolean whether single-step controls can safely redraw the directions
     * @param quantityNotice      String localized quantity notice for the current preview state
     * @param suggestedMinAmount  BigDecimal exact lower suggested amount (up to 6 decimal places for measured units), or {@code null}
     * @param suggestedMaxAmount  BigDecimal exact upper suggested amount (up to 6 decimal places for measured units), or {@code null}
     * @param suggestedMinText    String plain-decimal formatted lower suggested quantity, or empty when unavailable
     * @param suggestedMaxText    String plain-decimal formatted upper suggested quantity, or empty when unavailable
     * @param quantityUnit        String measured dispense unit ({@code mL} or {@code g}), or empty for counted units
     * @since 2026-12-24
     */
    public record LegacyQuantityPreview(
            boolean available,
            Long suggestedMin,
            Long suggestedMax,
            String administrationUnit,
            boolean canRedrawFromFields,
            String quantityNotice,
            BigDecimal suggestedMinAmount,
            BigDecimal suggestedMaxAmount,
            String suggestedMinText,
            String suggestedMaxText,
            String quantityUnit) {

        /**
         * Backward-compatible constructor for callers supplying integer counts only.
         *
         * @param available           boolean whether a valid suggestion range was calculated
         * @param suggestedMin        Long lower suggested dispense count, or {@code null} when unavailable
         * @param suggestedMax        Long upper suggested dispense count, or {@code null} when unavailable
         * @param administrationUnit  String administration unit mapped from the product's drug form, or empty
         * @param canRedrawFromFields boolean whether single-step controls can safely redraw the directions
         * @param quantityNotice      String localized quantity notice for the current preview state
         */
        public LegacyQuantityPreview(
                boolean available,
                Long suggestedMin,
                Long suggestedMax,
                String administrationUnit,
                boolean canRedrawFromFields,
                String quantityNotice) {
            this(available, suggestedMin, suggestedMax, administrationUnit, canRedrawFromFields, quantityNotice,
                    suggestedMin == null ? null : BigDecimal.valueOf(suggestedMin),
                    suggestedMax == null ? null : BigDecimal.valueOf(suggestedMax),
                    suggestedMin == null ? "" : Long.toString(suggestedMin),
                    suggestedMax == null ? "" : Long.toString(suggestedMax),
                    "");
        }
    }

    private record DispenseCalculation(Long count, BigDecimal amount, String text, NoQuantityReason reason) {
    }

    private static final BigDecimal MAX_SAFE_JS_INTEGER = BigDecimal.valueOf(9_007_199_254_740_991L);
    private static final BigDecimal MAX_PREVIEW_DAYS = BigDecimal.valueOf(36_500);
    private static final int MEASURED_DECIMAL_SCALE = 6;

    private LegacySigPreviewService() {
    }

    /**
     * Derives the server-side metadata {@code WriteScript.jsp} needs for safe redraws and notices.
     *
     * @param rx      Prescription currently selected staged card, possibly {@code null}
     * @param parsed  ParsedSig parsed directions of {@code rx}, possibly {@code null}
     * @param request ServletRequest providing the user's locale, possibly {@code null}
     * @return LegacyEditorView form metadata
     */
    public static LegacyEditorView legacyEditorView(Prescription rx, ParsedSig parsed, ServletRequest request) {
        return legacyEditorView(rx, parsed, StagedSigNoticeFormatter.resolveLocale(request));
    }

    /**
     * Derives the server-side metadata {@code WriteScript.jsp} needs for safe redraws and notices in {@code locale}.
     *
     * @param rx     Prescription currently selected staged card, possibly {@code null}
     * @param parsed ParsedSig parsed directions of {@code rx}, possibly {@code null}
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return LegacyEditorView form metadata
     */
    public static LegacyEditorView legacyEditorView(Prescription rx, ParsedSig parsed, Locale locale) {
        String adminUnit = administrationUnitForRedraw(rx, parsed);
        boolean canRedraw = parsed == null || (!parsed.calendarDependent() && parsed.suggestionSites() != 0);
        String cardNotice = rx == null ? "" : StagedSigNoticeFormatter.notice(rx, locale);
        return new LegacyEditorView(adminUnit, canRedraw, cardNotice);
    }

    /**
     * The legacy form stores both catalog strength labels and explicitly chosen dose units in
     * {@code unit}. A saved "5 mg" on a 5 mg tablet may therefore have a structured dose of 5 (mg)
     * or 1 (tablet). Redraw can substitute the product unit only for a confirmed administration count.
     */
    private static String administrationUnitForRedraw(Prescription rx, ParsedSig parsed) {
        if (rx == null) {
            return "";
        }
        boolean storedStrengthDose = RxUtil.isStrengthUnit(rx.getUnit()) && (rx.getTakeMin() > 0 || rx.getTakeMax() > 0);
        if (storedStrengthDose && !matchesRecordedDose(rx, parsed)) {
            return "";
        }
        return RxUtil.administrationUnit(rx);
    }

    private static boolean matchesRecordedDose(Prescription rx, ParsedSig parsed) {
        return parsed != null
                && matchesBound(parsed.minDose(), rx.getExactTakeMinAmount(), rx.getTakeMinString())
                && matchesBound(parsed.maxDose(), rx.getExactTakeMaxAmount(), rx.getTakeMaxString());
    }

    private static boolean matchesBound(ExactAmount parsed, ExactAmount exact, String displayed) {
        return parsed.sameValue(exact != null ? exact : parsePlainDecimalAmount(displayed));
    }

    /**
     * Initial form-field snapshot passed by {@code WriteScript.jsp} when computing the zero-XHR
     * server-rendered quantity preview.
     *
     * @param takeMin       String initial lower dose field value
     * @param takeMax       String initial upper dose field value
     * @param frequencyCode String initial frequency code
     * @param dailyMin      String clinic frequency table minimum daily rate, optional
     * @param dailyMax      String clinic frequency table maximum daily rate, optional
     * @param duration      String initial duration value
     * @param durationUnit  String initial duration unit ({@code D}, {@code W}, or {@code M})
     * @param unitValue     String initial {@code <select name="unit">} option value
     * @param unitName      String initial dispensing unit text
     * @param quantity      String initial quantity field text
     * @since 2026-12-25
     */
    public record InitialPreviewInput(
            String takeMin,
            String takeMax,
            String frequencyCode,
            String dailyMin,
            String dailyMax,
            String duration,
            String durationUnit,
            String unitValue,
            String unitName,
            String quantity) {
    }

    /**
     * Computes the initial server-rendered quantity preview for {@code WriteScript.jsp} so page load
     * displays the exact suggested range, {@code autoQty} state, and localized notice with zero XHRs.
     *
     * @param rx      Prescription currently staged card, possibly {@code null}
     * @param input   InitialPreviewInput initial form field values
     * @param request ServletRequest providing the user's locale, possibly {@code null}
     * @return LegacyQuantityPreview initial seeded preview
     */
    public static LegacyQuantityPreview initialLegacyPreview(
            Prescription rx, InitialPreviewInput input, ServletRequest request) {
        return initialLegacyPreview(rx, input, StagedSigNoticeFormatter.resolveLocale(request));
    }

    /**
     * Computes the initial server-rendered quantity preview for {@code WriteScript.jsp} in {@code locale}.
     *
     * @param rx     Prescription currently staged card, possibly {@code null}
     * @param input  InitialPreviewInput initial form field values
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return LegacyQuantityPreview initial seeded preview
     */
    public static LegacyQuantityPreview initialLegacyPreview(
            Prescription rx, InitialPreviewInput input, Locale locale) {
        if (input == null) {
            return previewLegacyQuantity(rx, null, locale);
        }
        boolean useExactMin = rx != null && rx.getExactTakeMinAmount() != null
                && sameText(input.takeMin(), rx.getTakeMinString());
        boolean useExactMax = rx != null && rx.getExactTakeMaxAmount() != null
                && sameText(input.takeMax(), rx.getTakeMaxString());
        LegacyQuantityRequest initial = new LegacyQuantityRequest(
                input.takeMin(),
                input.takeMax(),
                useExactMin,
                useExactMax,
                input.frequencyCode(),
                input.dailyMin(),
                input.dailyMax(),
                input.duration(),
                input.durationUnit(),
                legacyDoseUnitLabel(input.unitValue()),
                input.unitName(),
                input.quantity(),
                null,
                null,
                false,
                false);
        return previewLegacyQuantity(rx, initial, locale);
    }

    /**
     * Computes a non-mutating suggested dispense quantity range and live localized notice for
     * {@code WriteScript.jsp} using exact rational arithmetic.
     *
     * @param rx      Prescription currently staged card (read-only), possibly {@code null}
     * @param input   LegacyQuantityRequest submitted form values
     * @param request ServletRequest providing the user's locale, possibly {@code null}
     * @return LegacyQuantityPreview server-computed preview
     */
    public static LegacyQuantityPreview previewLegacyQuantity(Prescription rx, LegacyQuantityRequest input,
                                                              ServletRequest request) {
        return previewLegacyQuantity(rx, input, StagedSigNoticeFormatter.resolveLocale(request));
    }

    /**
     * Computes a non-mutating suggested dispense quantity range and live localized notice for
     * {@code WriteScript.jsp} in {@code locale} using exact rational arithmetic.
     *
     * @param rx     Prescription currently staged card (read-only), possibly {@code null}
     * @param input  LegacyQuantityRequest submitted form values
     * @param locale Locale negotiated bundle locale, or {@code null} for English
     * @return LegacyQuantityPreview server-computed preview
     */
    public static LegacyQuantityPreview previewLegacyQuantity(Prescription rx, LegacyQuantityRequest input,
                                                              Locale locale) {
        Locale resolved = StagedSigNoticeFormatter.effectiveLocale(locale);
        ParsedSig stored = rx == null ? null : RxUtil.readStoredDirections(rx);
        LegacyEditorView view = legacyEditorView(rx, stored, locale);
        if (input == null) {
            return unavailablePreview(view, view.quantityNotice());
        }
        String supply = StringUtils.trimToEmpty(input.unitName());
        String effectiveDoseUnit = resolveEffectiveDoseUnit(
                rx, input.doseUnit(), supply, view.administrationUnit(), input.doseUnitUserSelected());
        // Custom liquids can have a measured dose in the directions and no unit in the form.
        // An unlabelled preview would otherwise round a fractional volume up to a whole item.
        if ("".equals(effectiveDoseUnit) && stored != null && !stored.quantityUnit().isEmpty()) {
            effectiveDoseUnit = !input.doseUnitUserSelected()
                    && RxUtil.isSameDispensingUnit(stored.quantityUnit(), view.administrationUnit())
                    ? stored.quantityUnit() : null;
        }
        PreviewContext ctx = new PreviewContext(
                rx, stored, view, resolved,
                matchesStagedFields(rx, stored, input),
                rx != null && rx.isCustomNote(),
                StringUtils.trimToEmpty(input.quantity()),
                input.autoQty(),
                effectiveDoseUnit,
                resolveQuantityUnit(effectiveDoseUnit, supply));
        int effectiveSites = resolveEffectiveSites(
                rx != null, stored == null ? 1 : stored.suggestionSites(), input.sitesOverride());
        LegacyQuantityPreview blocked = checkPreviewEligibility(ctx, input, effectiveSites);
        if (blocked != null) {
            return blocked;
        }
        return computeSuggestedRange(ctx, input, effectiveSites);
    }

    private record PreviewContext(
            Prescription rx,
            ParsedSig stored,
            LegacyEditorView view,
            Locale resolved,
            boolean unchanged,
            boolean customNote,
            String quantity,
            boolean autoQty,
            String effectiveDoseUnit,
            String quantityUnit) {

        private LegacyQuantityPreview unavailable(NoQuantityReason reason) {
            return unavailablePreview(view, resolveUnavailableNotice(
                    unchanged, customNote, view, reason, quantity, autoQty, resolved));
        }
    }

    private static LegacyQuantityPreview checkPreviewEligibility(PreviewContext ctx, LegacyQuantityRequest input,
                                                                 int effectiveSites) {
        boolean calendarDependent = Boolean.TRUE.equals(input.calendarDependentOverride())
                || (ctx.stored() != null && ctx.stored().calendarDependent());
        if (calendarDependent) {
            return ctx.unavailable(NoQuantityReason.DAYS_OFF);
        }
        if (effectiveSites != 1 && effectiveSites != 2) {
            int storedSites = ctx.stored() == null ? 1 : ctx.stored().suggestionSites();
            return ctx.unavailable(storedSites == 2 ? NoQuantityReason.SITES_UNCLEAR : NoQuantityReason.UNCLEAR);
        }
        if (hasIncompatibleQuantityOrUnit(ctx, input)) {
            return unavailablePreview(ctx.view(), ctx.unchanged() ? ctx.view().quantityNotice() : "");
        }
        return validateDosesAndRates(ctx, input);
    }

    private static boolean hasIncompatibleQuantityOrUnit(PreviewContext ctx, LegacyQuantityRequest input) {
        if (!ctx.quantity().isEmpty() && !RxUtil.isBareQuantity(ctx.quantity())) {
            return true;
        }
        if (ctx.effectiveDoseUnit() == null) {
            return true;
        }
        String supply = StringUtils.trimToEmpty(input.unitName());
        return !supply.isEmpty() && !RxUtil.isSameDispensingUnit(supply, ctx.effectiveDoseUnit());
    }

    private static LegacyQuantityPreview validateDosesAndRates(PreviewContext ctx, LegacyQuantityRequest input) {
        BigDecimal minVal = ExactAmount.parsePositivePlainDecimal(input.takeMin());
        BigDecimal maxVal = ExactAmount.parsePositivePlainDecimal(input.takeMax());
        if (minVal == null || maxVal == null || maxVal.compareTo(minVal) < 0) {
            return ctx.unavailable(NoQuantityReason.NO_DOSE);
        }
        ExactAmount minRateOverride = parseDailyRateOverride(input.dailyMin());
        ExactAmount maxRateOverride = parseDailyRateOverride(input.dailyMax());
        if (minRateOverride != null && maxRateOverride != null && minRateOverride.isAbove(maxRateOverride)) {
            return ctx.unavailable(NoQuantityReason.NO_FREQUENCY);
        }
        return null;
    }

    private static LegacyQuantityPreview computeSuggestedRange(PreviewContext ctx, LegacyQuantityRequest input,
                                                               int effectiveSites) {
        ExactAmount exactMin = resolveRecordedExactDose(ctx.rx(), input.takeMin(), input.useExactMin(), true);
        ExactAmount exactMax = resolveRecordedExactDose(ctx.rx(), input.takeMax(), input.useExactMax(), false);
        DispenseCalculation minCalc = calculateDispenseQuantity(new DispenseInputs(
                input.takeMin(), exactMin, input.dailyMin(), input.duration(),
                input.frequencyCode(), input.durationUnit(), effectiveSites, ctx.quantityUnit()), ctx.rx());
        DispenseCalculation maxCalc = calculateDispenseQuantity(new DispenseInputs(
                input.takeMax(), exactMax, input.dailyMax(), input.duration(),
                input.frequencyCode(), input.durationUnit(), effectiveSites, ctx.quantityUnit()), ctx.rx());
        if (minCalc.amount() == null || maxCalc.amount() == null) {
            NoQuantityReason reason = maxCalc.reason() != null ? maxCalc.reason() : minCalc.reason();
            return ctx.unavailable(reason == null ? NoQuantityReason.UNCLEAR : reason);
        }
        if (maxCalc.amount().compareTo(minCalc.amount()) < 0) {
            return ctx.unavailable(NoQuantityReason.NO_FREQUENCY);
        }
        String previewNoticeText = resolveAvailableNotice(
                ctx.unchanged(), ctx.customNote(), ctx.view(), input.autoQty(),
                ctx.quantity(), maxCalc.amount(), maxCalc.text(), ctx.resolved());
        return new LegacyQuantityPreview(true, minCalc.count(), maxCalc.count(),
                ctx.view().administrationUnit(), ctx.view().canRedrawFromFields(), previewNoticeText,
                minCalc.amount(), maxCalc.amount(), minCalc.text(), maxCalc.text(), ctx.quantityUnit());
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
    static Long ceilDispenseQuantity(String dose, String exactDose, String dailyRate, String duration,
                                     String frequencyCode, String durationUnit, int sites) {
        ExactAmount parsedExact = null;
        if (StringUtils.isNotBlank(exactDose)) {
            parsedExact = parseExactDoseText(exactDose);
            if (parsedExact == null) {
                return null;
            }
        }
        return calculateDispenseQuantity(
                new DispenseInputs(dose, parsedExact, dailyRate, duration, frequencyCode, durationUnit, sites, ""),
                null).count();
    }

    /**
     * Normalizes a dose or dispensing unit label into a comparable canonical token.
     *
     * @param value String unit text, possibly {@code null}
     * @return String normalized unit key
     */
    static String comparableDispensingUnit(String value) {
        return RxUtil.comparableDispensingUnit(value);
    }

    private record DispenseInputs(
            String dose,
            ExactAmount exactDose,
            String dailyRate,
            String duration,
            String frequencyCode,
            String durationUnit,
            int sites,
            String quantityUnit) {
    }

    private static DispenseCalculation calculateDispenseQuantity(DispenseInputs inputs, Prescription rx) {
        ExactAmount doseAmount = inputs.exactDose() != null
                ? inputs.exactDose() : parsePlainDecimalAmount(inputs.dose());
        if (doseAmount == null || doseAmount.numerator().signum() <= 0) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.NO_DOSE);
        }
        BigDecimal durationDecimal = ExactAmount.parsePositivePlainDecimal(inputs.duration());
        int daysPerUnit = switch (StringUtils.trimToEmpty(inputs.durationUnit())) {
            case "D", "d" -> 1;
            case "W", "w" -> 7;
            case "M", "m" -> 30;
            default -> 0;
        };
        if (durationDecimal == null || daysPerUnit == 0) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.NO_LENGTH);
        }
        if (durationDecimal.multiply(BigDecimal.valueOf(daysPerUnit)).compareTo(MAX_PREVIEW_DAYS) > 0) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.IMPLAUSIBLE);
        }
        if (StringUtils.isBlank(inputs.frequencyCode())) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.NO_FREQUENCY);
        }
        ExactAmount rateOverride = parseDailyRateOverride(inputs.dailyRate());
        ExactAmount total = RxUtil.previewDispenseAmount(
                doseAmount, inputs.sites(), inputs.frequencyCode(), rateOverride,
                ExactAmount.of(durationDecimal), inputs.durationUnit(), rx);
        if (total == null) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.NO_FREQUENCY);
        }
        return formatDispenseAmount(total, inputs.quantityUnit());
    }

    private static DispenseCalculation formatDispenseAmount(ExactAmount total, String quantityUnit) {
        BigDecimal ceiling = total.numerator().divide(total.denominator(), 0, RoundingMode.CEILING);
        if (StringUtils.isEmpty(quantityUnit)) {
            if (ceiling.signum() <= 0 || ceiling.compareTo(MAX_SAFE_JS_INTEGER) > 0) {
                return new DispenseCalculation(null, null, "", NoQuantityReason.IMPLAUSIBLE);
            }
            long whole = ceiling.longValueExact();
            return new DispenseCalculation(whole, ceiling, Long.toString(whole), null);
        }
        BigDecimal scaled = total.numerator().divide(total.denominator(), MEASURED_DECIMAL_SCALE, RoundingMode.CEILING);
        boolean exact = scaled.multiply(total.denominator()).compareTo(total.numerator()) == 0;
        BigDecimal amount = exact ? normalizePlainDecimal(scaled) : ceiling;
        if (amount.signum() <= 0 || amount.compareTo(MAX_SAFE_JS_INTEGER) > 0) {
            return new DispenseCalculation(null, null, "", NoQuantityReason.IMPLAUSIBLE);
        }
        Long wholeCount = ceiling.signum() > 0 && ceiling.compareTo(MAX_SAFE_JS_INTEGER) <= 0
                ? ceiling.longValueExact() : null;
        return new DispenseCalculation(wholeCount, amount, amount.toPlainString(), null);
    }

    private static BigDecimal normalizePlainDecimal(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private static LegacyQuantityPreview unavailablePreview(LegacyEditorView view, String quantityNotice) {
        return new LegacyQuantityPreview(false, null, null,
                view.administrationUnit(), view.canRedrawFromFields(), quantityNotice);
    }

    private static boolean matchesStagedFields(Prescription rx, ParsedSig stored, LegacyQuantityRequest input) {
        if (rx == null || input == null) {
            return false;
        }
        int storedSites = stored == null ? 1 : stored.suggestionSites();
        if (input.sitesOverride() != null && input.sitesOverride() != storedSites) {
            return false;
        }
        boolean storedCalendar = stored != null && stored.calendarDependent();
        if (Boolean.TRUE.equals(input.calendarDependentOverride()) && !storedCalendar) {
            return false;
        }
        return !input.doseUnitUserSelected()
                && sameText(input.takeMin(), rx.getTakeMinString())
                && sameText(input.takeMax(), rx.getTakeMaxString())
                && sameText(input.frequencyCode(), rx.getFrequencyCode())
                && sameText(input.duration(), rx.getDuration())
                && sameText(input.durationUnit(), rx.getDurationUnit())
                && sameText(input.doseUnit(), legacyDoseUnitLabel(rx.getUnit()))
                && sameText(input.unitName(), rx.getUnitName())
                && sameText(input.quantity(), Objects.toString(rx.getRecordedQuantity(), ""));
    }

    private static boolean sameText(String a, String b) {
        return StringUtils.trimToEmpty(a).equals(StringUtils.trimToEmpty(b));
    }

    private static String legacyDoseUnitLabel(String unitValue) {
        String trimmed = StringUtils.trimToEmpty(unitValue);
        return switch (trimmed) {
            case "tab" -> "Tabs";
            case "sqrt" -> "Squirts";
            case "micg" -> "\u00B5g";
            case "drop" -> "Drops";
            case "patc" -> "Patch";
            case "puff" -> "Puffs";
            case "units" -> "Units";
            default -> trimmed;
        };
    }

    private static String resolveAvailableNotice(
            boolean unchanged,
            boolean customNote,
            LegacyEditorView view,
            boolean autoQty,
            String quantity,
            BigDecimal suggestedMaxAmount,
            String suggestedMaxText,
            Locale locale) {
        if (customNote) {
            return "";
        }
        if (unchanged) {
            return view.quantityNotice();
        }
        if (autoQty || quantity.isEmpty() || quantityMatchesAmount(quantity, suggestedMaxAmount)) {
            return "";
        }
        return LocaleUtils.getMessage(locale, "WriteScript.quantityNotice.directionsComeTo")
                .replace("{0}", suggestedMaxText);
    }

    private static String resolveUnavailableNotice(
            boolean unchanged,
            boolean customNote,
            LegacyEditorView view,
            NoQuantityReason reason,
            String quantity,
            boolean autoQty,
            Locale locale) {
        if (customNote) {
            return "";
        }
        if (unchanged) {
            return view.quantityNotice();
        }
        if (reason == NoQuantityReason.NO_LENGTH && !quantity.isEmpty() && !autoQty) {
            return "";
        }
        String holds = quantity.isEmpty() ? "blank" : "kept";
        String why = LocaleUtils.getMessage(locale, "WriteScript.noQuantity." + reason);
        return LocaleUtils.getMessage(locale, "WriteScript.quantityNotice." + holds).replace("{0}", why);
    }

    private static boolean quantityMatchesAmount(String quantity, BigDecimal expected) {
        ExactAmount parsed = parseDailyRateOverride(quantity);
        return parsed != null
                && parsed.numerator().compareTo(expected.multiply(parsed.denominator())) == 0;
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

    private static String resolveEffectiveDoseUnit(
            Prescription rx, String doseUnit, String supply, String adminUnit, boolean doseUnitUserSelected) {
        String trimmedDose = StringUtils.trimToEmpty(doseUnit);
        if (!RxUtil.isStrengthUnit(trimmedDose)) {
            return trimmedDose;
        }
        if (trimmedDose.indexOf('/') >= 0 || trimmedDose.startsWith("%")) {
            return adminUnit.isEmpty() ? null : adminUnit;
        }
        if (doseUnitUserSelected) {
            // The preview multiplies administration counts. A raw mg dose cannot yield a bare count.
            // Grams can be the measured unit of the dispensed product itself.
            boolean measuredGrams = RxUtil.isSameDispensingUnit(trimmedDose, "g")
                    && (adminUnit.isEmpty() || RxUtil.isSameDispensingUnit(adminUnit, "g"));
            return !supply.isEmpty() || measuredGrams ? trimmedDose : null;
        }
        if (adminUnit.isEmpty() && rx != null && RxUtil.isStrengthUnit(rx.getUnit())) {
            return null;
        }
        if (matchesCatalogStrengthUnit(rx, trimmedDose)) {
            return adminUnit;
        }
        if (!supply.isEmpty() && !adminUnit.isEmpty() && !RxUtil.isSameDispensingUnit(supply, trimmedDose)) {
            return adminUnit;
        }
        return trimmedDose;
    }

    private static boolean matchesCatalogStrengthUnit(Prescription rx, String doseUnit) {
        return rx != null && RxUtil.matchesSimpleCatalogStrengthUnit(rx.getDosage(), rx.getUnit(), doseUnit);
    }

    private static String resolveQuantityUnit(String effectiveDoseUnit, String supply) {
        if (effectiveDoseUnit == null) {
            return "";
        }
        String candidate = !effectiveDoseUnit.isEmpty() ? effectiveDoseUnit : supply;
        return switch (RxUtil.comparableDispensingUnit(candidate)) {
            case "ml" -> "mL";
            case "g" -> "g";
            default -> "";
        };
    }

    private static ExactAmount resolveRecordedExactDose(Prescription rx, String submitted, boolean useExact, boolean min) {
        if (!useExact || rx == null) {
            return null;
        }
        String recorded = min ? rx.getTakeMinString() : rx.getTakeMaxString();
        ExactAmount exact = min ? rx.getExactTakeMinAmount() : rx.getExactTakeMaxAmount();
        if (exact == null || exact.numerator().signum() <= 0
                || !Objects.equals(StringUtils.trimToEmpty(submitted), StringUtils.trimToEmpty(recorded))) {
            return null;
        }
        return exact;
    }

    private static ExactAmount parsePlainDecimalAmount(String value) {
        BigDecimal decimal = ExactAmount.parsePositivePlainDecimal(value);
        return decimal == null ? null : ExactAmount.of(decimal);
    }

    private static ExactAmount parseExactDoseText(String exactDose) {
        int slash = exactDose.indexOf('/');
        if (slash < 0 || exactDose.indexOf('/', slash + 1) >= 0) {
            return null;
        }
        ExactAmount parsed = ExactAmount.parse(exactDose);
        return parsed.numerator().signum() > 0 ? parsed : null;
    }

    private static ExactAmount parseDailyRateOverride(String dailyRate) {
        String trimmed = StringUtils.trimToEmpty(dailyRate);
        if (trimmed.isEmpty()) {
            return null;
        }
        int slash = trimmed.indexOf('/');
        if (slash >= 0) {
            if (trimmed.indexOf('/', slash + 1) >= 0) {
                return null;
            }
            BigDecimal top = ExactAmount.parsePositivePlainDecimal(trimmed.substring(0, slash));
            BigDecimal bottom = ExactAmount.parsePositivePlainDecimal(trimmed.substring(slash + 1));
            return top == null || bottom == null ? null : new ExactAmount(top, bottom);
        }
        return parsePlainDecimalAmount(trimmed);
    }
}
