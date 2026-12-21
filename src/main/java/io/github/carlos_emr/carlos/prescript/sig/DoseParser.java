/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.AmountKind;
import io.github.carlos_emr.carlos.prescript.sig.ProductContext.StrengthMeasure;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Extracts the administered dose bounds ({@code minDose}, {@code maxDose}) and administration
 * method verb from normalized prescription directions, converting product strengths via
 * {@link ProductContext} while excluding vehicles, ceilings, dates, and comparison thresholds.
 *
 * @since 2026-12-15
 */
public final class DoseParser {

    /** Shared stateless default dose parser instance. */
    public static final DoseParser DEFAULT = new DoseParser();

    /**
     * Parsed per-administration dose result.
     *
     * @param minDose        ExactAmount minimum dose per administration
     * @param maxDose        ExactAmount maximum dose per administration
     * @param method         String administration method verb (e.g. {@code "Take"}, {@code "Apply"}, {@code "Instill"})
     * @param reversedBounds boolean {@code true} when {@code maxDose < minDose}
     * @param spans          List&lt;TextSpan&gt; where the amounts the dose was read from are written, as
     *                       offsets in the instructions the parser read: the dose or its range; the
     *                       strength or concentration a dose was converted by or written beside; a time
     *                       read before the dose ({@code 30 min before breakfast}); a combination
     *                       strength written after the count ({@code 1 875/125 tab})
     * @param setAside       List&lt;TextSpan&gt; where every other amount of the dosing clause is written that
     *                       the parser read and set aside as not a dose: one written with a strength unit,
     *                       a vehicle, ceiling or dispensing count, a date, a compared threshold, and a
     *                       fraction no dose is read from ({@code 5/7}, {@code 3/12}); same offsets
     * @since 2026-12-15
     */
    public record DoseResult(ExactAmount minDose, ExactAmount maxDose, String method, boolean reversedBounds,
            List<TextSpan> spans, List<TextSpan> setAside) {

        /** Copies {@code spans} and {@code setAside}. */
        public DoseResult {
            spans = List.copyOf(spans);
            setAside = List.copyOf(setAside);
        }
    }

    private record NumberToken(int start, int end, String value, boolean mixedNumber) {
        NumberToken(String text, int start, int end) {
            this(start, end, text.substring(start, end), false);
        }
    }

    private record NumberRange(int start, String min, String max, int end) {}

    private record UnitAmount(String min, String max, boolean range, TextSpan span) {}

    private record ScannedAmount(UnitAmount amount, int end, boolean chained) {}

    private static final Pattern STRENGTH_UNIT = Pattern.compile(
            "(?:mc?gs?|[\u00b5\u03bcu]g|g(?:rams?|ms?)?|iu|meq|mmol|milligrams?|micrograms?"
                    + "|milliequivalents?|millimoles?|international\\s++units?)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DOSE_UNIT = Pattern.compile("(?:ml|units?|grams?|gms?|g|iu)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_TOKEN = Pattern.compile("(?<![\\w.#/-])(\\d++(?:\\.\\d++)?(?:/\\d++)?)");
    /** An amount as {@link #AMOUNT_TOKEN} reads one, and also one written after {@code #} ({@code #30}). */
    private static final Pattern SET_ASIDE_AMOUNT = Pattern.compile("(?<![\\w.,/-])(\\d++(?:\\.\\d++)?(?:/\\d++)?)");
    private static final Pattern BODY_SIZE_BASIS = Pattern.compile("(?:kg|m2|m\u00b2|m\\^2)(?!\\w)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONCENTRATION_SEPARATOR = Pattern.compile("(?:/|per\\b)\\s*+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PER_DOSE = Pattern.compile("(?:/|per\\b)\\s*+dose\\b", Pattern.CASE_INSENSITIVE);
    /** Digits, a slash and digits, whatever is written against them ({@code 1/2tab}). */
    private static final Pattern WRITTEN_FRACTION_TEXT = Pattern.compile("[0-9]++/[0-9]++");
    private static final Pattern MIXED_JOIN = Pattern.compile("and\\s++", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE_BOUND = Pattern.compile(COUNT + "|\\.[0-9]++", Pattern.CASE_INSENSITIVE);

    private static final Pattern LEADING_DROP_TOTAL = Pattern.compile(
            DROP_TOTAL_PREFIX + "(?=" + DROP_COUNT + ")", Pattern.CASE_INSENSITIVE);

    private static final Set<String> NOT_A_DOSE_WORDS = Set.of(
            "in", "into", "with", "of", "mixed", "dissolved", "diluted", "over", "plus", "via",
            "max", "maximum", "limit", "upto", "dispense", "disp", "mitte", "qty", "quantity", "supply", "total");
    private static final Set<String> NOT_A_DOSE_PHRASES = Set.of(
            "up to", "no more than", "not more than", "not to exceed", "not exceeding");
    private static final BigDecimal LARGEST_DOSE_FRACTION_DENOMINATOR = BigDecimal.valueOf(8);
    /** The three administration methods OSCAR 19 knew, in lower case. */
    private static final Set<String> TYPED_UNIT_METHODS = Set.of("take", "apply", "rub well in");

    private static final class InstructionSegment {
        AmountKind productAmount;
        String productMin;
        String productMax;
        String productUnit;
        int productEnd = -1;
        /** Where the product amount and its unit (and any denominator) are written. */
        TextSpan productSpan;
        /** Where a time read before the dose is written ({@code 30 min} of {@code 30 min before breakfast}). */
        TextSpan timeSpan;
        /** Where a combination strength written after the count is ({@code 875/125} of {@code 1 875/125 tab}). */
        TextSpan combinationSpan;
        int frequencyStart = -1;
        int frequencyEnd = -1;
        boolean solidProductInInternationalUnits;
        boolean topicalProduct;
        String route;
        String method;
        /** The method is Inhale, Inject, Insert or Use, which the base parser did not read before a mass. */
        boolean countedMethod;
        String takeMin;
        String takeMax;
        TextSpan takeSpan;
        String amountMethod;
        TextSpan amountMethodSpan;
        String amountFrequency;
        TextSpan amountFrequencySpan;

        boolean hasLeadingAmount() {
            return takeMin != null || amountMethod != null || amountFrequency != null;
        }

        boolean inFrequency(int position) {
            return position >= frequencyStart && position < frequencyEnd;
        }

        /**
         * Whether an amount written in units or IU is kept as the dose. OSCAR 19 read one only
         * directly after Take, Apply or Rub well in. Without such a method ("20 units SC BID",
         * "20 IU qhs") the direction is how insulin and heparin are written: the product is
         * dispensed in mL, pens or vials, a total of units is not a dispense quantity, and the
         * prescriber enters the quantity. An oral IU strength converted into a count of tablets or
         * capsules is not a typed amount and is unaffected. Issue #7335 reviews whether keeping and
         * multiplying every typed unit amount, as CARLOS did before PR #7327, is preferred.
         */
        boolean keepsTypedUnits() {
            return method != null && TYPED_UNIT_METHODS.contains(lowerCase(method));
        }

        /** Classification of an amount the prescriber typed in units or IU. */
        AmountKind typedUnits() {
            return keepsTypedUnits() ? AmountKind.ADMINISTERED : AmountKind.PRODUCT_ONLY;
        }
    }

    /**
     * Parses dose bounds and administration verb from normalized instructions given the resolved
     * route, frequency span, product context, and dosing-clause text.
     *
     * @param instructions  String fraction-normalized administration text
     * @param dosingClause  String dosing-clause prefix used to reject ambiguous numeric commas
     * @param route         String resolved route
     * @param frequencyStart int inclusive start of the matched frequency, or {@code -1}
     * @param frequencyEnd  int exclusive end of the matched frequency, or {@code -1}
     * @param separateDose  boolean {@code true} when a parenthesized dose was separated from a supply count
     * @param product       ProductContext product strength and dosage form metadata
     * @return DoseResult extracted dose bounds and method
     */
    public DoseResult parse(String instructions, String dosingClause, String route,
            int frequencyStart, int frequencyEnd, boolean separateDose, ProductContext product) {
        ProductContext ctx = product == null ? ProductContext.EMPTY : product;
        String takeMin = "0";
        String takeMax = "0";
        String method = "";
        String takeMinMethod = "";
        String takeMaxMethod = "";
        String takeMinFrequency = "";
        String takeMaxFrequency = "";
        String amountMethod = "";
        String amountFrequency = "";
        TextSpan frequencyRangeSpan = null;
        TextSpan amountFrequencySpan = null;
        TextSpan segmentTakeSpan = null;
        TextSpan amountMethodSpan = null;
        NumberToken fractionBeforeFrequency = null;
        List<TextSpan> spans = new ArrayList<>(2);

        if (frequencyStart >= 0) {
            NumberRange frequencyRange = findRangeBefore(instructions, frequencyStart);
            if (frequencyRange != null) {
                if (!isDatedOrCompared(instructions, frequencyRange.start())) {
                    takeMinFrequency = frequencyRange.min();
                    takeMaxFrequency = frequencyRange.max();
                    frequencyRangeSpan = new TextSpan(frequencyRange.start(), frequencyRange.end());
                }
            } else {
                NumberToken frequencyAmount = findDecimalBefore(instructions, frequencyStart, true);
                if (frequencyAmount != null && isDatedOrCompared(instructions, frequencyAmount.start())) {
                    frequencyAmount = null;
                }
                if (frequencyAmount == null) {
                    fractionBeforeFrequency = findFractionBefore(instructions, frequencyStart);
                }
                if (frequencyAmount != null) {
                    amountFrequency = frequencyAmount.value();
                    amountFrequencySpan = spanOf(frequencyAmount);
                } else if (fractionBeforeFrequency == null) {
                    NumberToken word = findWordAmountBefore(instructions, frequencyStart);
                    if (word != null) {
                        amountFrequency = word.value();
                        amountFrequencySpan = spanOf(word);
                    }
                }
            }
        }

        if (!instructions.isEmpty()) {
            InstructionSegment segment = scanInstruction(instructions, route, ctx, frequencyStart, frequencyEnd);
            if (segment.productAmount == AmountKind.STRENGTH) {
                // The base parser counted a mass with no product strength as one unit. After Inhale,
                // Inject, Insert or Use, which it did not read before a mass, only the strength converts it.
                String[] units;
                if (ctx.keepsTypedGramAmount(segment.productUnit)) {
                    units = new String[] {segment.productMin, segment.productMax};
                } else if (segment.countedMethod) {
                    units = ctx.unitsPerDoseByStrength(segment.productMin, segment.productMax, segment.productUnit);
                } else {
                    units = ctx.unitsPerDose(segment.productMin, segment.productMax, segment.productUnit);
                }
                takeMin = units[0];
                takeMax = units[1];
            }
            if (segment.productSpan != null) {
                // The strength or concentration written with the dose describes the product, read
                // whether it converted the dose or another amount was the dose.
                spans.add(segment.productSpan);
            }
            if (segment.timeSpan != null) {
                spans.add(segment.timeSpan);
            }
            if (segment.combinationSpan != null) {
                spans.add(segment.combinationSpan);
            }
            if (segment.method != null) {
                method = segment.method;
            }
            if (segment.takeMin != null) {
                takeMinMethod = segment.takeMin;
                segmentTakeSpan = segment.takeSpan;
            }
            if (segment.takeMax != null) {
                takeMaxMethod = segment.takeMax;
            }
            if (segment.amountMethod != null) {
                amountMethod = segment.amountMethod;
                amountMethodSpan = segment.amountMethodSpan;
            }
            if (segment.amountFrequency != null) {
                amountFrequency = segment.amountFrequency;
                amountFrequencySpan = segment.amountFrequencySpan;
            }
            if (fractionBeforeFrequency != null && (fractionBeforeFrequency.mixedNumber()
                    || (!segment.hasLeadingAmount() && isPlainDoseFraction(instructions, fractionBeforeFrequency)))) {
                amountFrequency = fractionBeforeFrequency.value();
                amountFrequencySpan = spanOf(fractionBeforeFrequency);
            }
            if (segment.productAmount != null && frequencyStart >= 0
                    && amountFrequency.isEmpty() && takeMinFrequency.isEmpty()) {
                UnitAmount unitAmount = findAmountWithUnitBeforeFrequency(instructions, frequencyStart, segment);
                if (unitAmount == null) {
                    unitAmount = findExplicitAmountAfterProduct(instructions, segment.productEnd, frequencyStart,
                            segment.keepsTypedUnits());
                }
                if (unitAmount != null && unitAmount.range()) {
                    takeMinFrequency = unitAmount.min();
                    takeMaxFrequency = unitAmount.max();
                    frequencyRangeSpan = unitAmount.span();
                } else if (unitAmount != null) {
                    amountFrequency = unitAmount.min();
                    amountFrequencySpan = unitAmount.span();
                }
            }
        }

        TextSpan doseSpan = null;
        if (!takeMinFrequency.isEmpty()) {
            takeMin = takeMinFrequency;
            takeMax = takeMaxFrequency;
            doseSpan = frequencyRangeSpan;
        } else if (!takeMinMethod.isEmpty()) {
            takeMin = takeMinMethod;
            takeMax = takeMaxMethod;
            doseSpan = segmentTakeSpan;
        }
        if (!amountFrequency.isEmpty()) {
            takeMin = amountFrequency;
            takeMax = amountFrequency;
            doseSpan = amountFrequencySpan;
        } else if (!amountMethod.isEmpty()) {
            takeMin = amountMethod;
            takeMax = amountMethod;
            doseSpan = amountMethodSpan;
        }
        if (doseSpan != null) {
            spans.add(doseSpan);
        }
        List<TextSpan> setAside = new ArrayList<>();
        addSetAsideAmounts(instructions, dosingClause.length(), setAside);

        if (separateDose || NUMERIC_COMMA.matcher(dosingClause).find()) {
            takeMin = "0";
            takeMax = "0";
        }
        ExactAmount minimumDose = ExactAmount.parse(takeMin);
        ExactAmount maximumDose = ExactAmount.parse(takeMax);
        boolean reversed = maximumDose.compareValueTo(minimumDose) < 0;
        return new DoseResult(minimumDose, maximumDose, method, reversed, spans, setAside);
    }

    /**
     * Returns {@code true} when the words immediately preceding {@code amountStart} label the
     * amount as a vehicle, ceiling, or dispensing quantity ({@code in 100 mL}, {@code max 8 tabs},
     * {@code #30}, {@code dispense 30}).
     *
     * @param instructions String instruction text
     * @param amountStart  int inclusive start offset of the amount
     * @return boolean {@code true} when the amount is not an administered dose
     */
    static boolean isLabelledNotADose(String instructions, int amountStart) {
        int start = amountStart;
        while (true) {
            int end = start;
            boolean afterHyphen = false;
            while (end > 0 && !isWordCharacter(instructions.charAt(end - 1))) {
                char c = instructions.charAt(end - 1);
                if (c == '#') {
                    return true;
                }
                afterHyphen |= c == '-';
                end--;
            }
            int lowerStart = afterHyphen ? numberStartBefore(instructions, end) : -1;
            if (lowerStart < 0) {
                return endsWithNotADoseLabel(wordsOf(instructions.substring(Math.max(0, end - 40), end)));
            }
            start = lowerStart;
        }
    }

    private InstructionSegment scanInstruction(String instructions, String route, ProductContext product,
            int frequencyStart, int frequencyEnd) {
        InstructionSegment segment = new InstructionSegment();
        segment.route = route == null ? "" : route;
        segment.frequencyStart = frequencyStart;
        segment.frequencyEnd = frequencyEnd;
        segment.solidProductInInternationalUnits = product.isSolidProductInInternationalUnits();
        segment.topicalProduct = product.isTopicalProduct();

        for (Pattern methodPattern : METHOD_PATTERNS) {
            Matcher m = methodPattern.matcher(instructions);
            if (m.find() && opensDose(instructions, m.start(), segment)) {
                segment.method = instructions.substring(m.start(), m.end()).trim();
                segment.countedMethod = methodPattern == COUNTED_METHOD_PATTERN;
                scanAfterMethod(segment, instructions, m.end());
                break;
            }
        }
        if (segment.method == null) {
            scanAfterMethod(segment, instructions, 0);
        }
        return segment;
    }

    private static boolean opensDose(String instructions, int methodStart, InstructionSegment segment) {
        int frequencyStart = segment.frequencyStart;
        if (frequencyStart < 0 || methodStart < frequencyStart) {
            return true;
        }
        int afterFrequencyCount = Math.clamp(segment.frequencyEnd, frequencyStart, methodStart);
        Matcher number = DOSE_NUMBER.matcher(instructions);
        return !number.region(0, frequencyStart).find() && !number.region(afterFrequencyCount, methodStart).find();
    }

    private static void scanAfterMethod(InstructionSegment segment, String instructions, int methodEnd) {
        int amountStart = skipWhitespaceForward(instructions, methodEnd);
        Matcher total = LEADING_DROP_TOTAL.matcher(instructions).region(amountStart, instructions.length());
        if (total.lookingAt()) {
            amountStart = total.end();
        }
        if (segment.inFrequency(amountStart)
                || FREQUENCY_RANGE.matcher(instructions).region(amountStart, instructions.length()).lookingAt()) {
            return;
        }
        NumberToken lower = doseBound(instructions, amountStart);
        NumberRange range = findRangeAt(instructions, lower);
        int timeEnd = timeAmountEnd(instructions, lower, range);
        if (timeEnd >= 0) {
            segment.timeSpan = new TextSpan(lower.start(), timeEnd);
            readDoseAfterTime(segment, instructions, timeEnd);
            return;
        }
        if (range != null) {
            setRangeAfterMethod(segment, instructions, range);
            return;
        }
        if (setDecimalAfterMethod(segment, instructions, amountStart)) {
            return;
        }
        if (setFractionAfterMethod(segment, instructions, amountStart)) {
            return;
        }
        NumberToken word = findWordAmountAt(instructions, amountStart);
        if (word == null) {
            return;
        }
        // The base parser read a number word after Take, Apply, Rub well in or Instill as a count
        // whatever unit followed it. After Inhale, Inject, Insert or Use "two mg" is a mass, as "2 mg" is.
        if (segment.countedMethod
                && describesProduct(segment, instructions, word.start(), word.end(), word.value(), word.value())) {
            return;
        }
        segment.amountMethod = word.value();
        segment.amountMethodSpan = spanOf(word);
    }

    private static void setRangeAfterMethod(InstructionSegment segment, String instructions, NumberRange range) {
        if (describesProduct(segment, instructions, range.start(), range.end(), range.min(), range.max())) {
            return;
        }
        if (hasTokenBoundaryAt(instructions, range.end()) || hasAmountUnitAfter(instructions, range.end())) {
            segment.takeMin = range.min();
            segment.takeMax = range.max();
            segment.takeSpan = new TextSpan(range.start(), range.end());
        }
    }

    private static boolean setDecimalAfterMethod(InstructionSegment segment, String instructions, int amountStart) {
        NumberToken methodAmount = findDecimalAt(instructions, amountStart);
        if (methodAmount == null) {
            return false;
        }
        if (describesProduct(segment, instructions, methodAmount.start(), methodAmount.end(),
                methodAmount.value(), methodAmount.value())) {
            return true;
        }
        NumberToken mixed = findMixedNumberAt(instructions, methodAmount);
        if (mixed != null) {
            if (!describesProduct(segment, instructions, mixed.start(), mixed.end(), mixed.value(), mixed.value())) {
                segment.amountMethod = mixed.value();
                segment.amountMethodSpan = spanOf(mixed);
            }
            return true;
        }
        if (hasUnreadFractionAfter(instructions, methodAmount)) {
            // "1 1/0", "1 3/2", "1 and 1/2tab": the prescriber wrote a mixed number that cannot be
            // read. Its whole part alone is not the dose they entered, so no amount is taken from it.
            return true;
        }
        segment.combinationSpan = combinationStrengthAfter(instructions, methodAmount);
        if (!hasTokenBoundaryAt(instructions, methodAmount.end()) && !hasAmountUnitAfter(instructions, methodAmount.end())) {
            return false;
        }
        segment.amountMethod = methodAmount.value();
        segment.amountMethodSpan = spanOf(methodAmount);
        return true;
    }

    private static boolean setFractionAfterMethod(InstructionSegment segment, String instructions, int amountStart) {
        String fraction = findFractionAt(instructions, amountStart);
        if (fraction == null) {
            return false;
        }
        int amountEnd = amountStart + fraction.length();
        if (isDaysPerWeekFraction(fraction)
                || describesProduct(segment, instructions, amountStart, amountEnd, fraction, fraction)) {
            return true;
        }
        segment.amountFrequency = fraction;
        segment.amountFrequencySpan = new TextSpan(amountStart, amountEnd);
        return true;
    }

    private static boolean describesProduct(InstructionSegment segment, String instructions, int amountStart,
            int amountEnd, String minimum, String maximum) {
        AmountKind kind = classifyAmount(instructions, amountEnd, segment);
        if (kind == AmountKind.ADMINISTERED) {
            return false;
        }
        segment.productAmount = kind;
        segment.productMin = minimum;
        segment.productMax = maximum;
        Matcher unit = STRENGTH_UNIT.matcher(instructions)
                .region(skipWhitespaceForward(instructions, amountEnd), instructions.length());
        segment.productUnit = unit.lookingAt() ? unit.group() : null;
        segment.productEnd = amountEnd;
        segment.productSpan = new TextSpan(amountStart, productEnd(instructions, amountEnd));
        return true;
    }

    private static AmountKind classifyAmount(String instructions, int amountEnd, InstructionSegment segment) {
        int unitStart = skipWhitespaceForward(instructions, amountEnd);
        Matcher unit = STRENGTH_UNIT.matcher(instructions).region(unitStart, instructions.length());
        if (!unit.lookingAt()) {
            unit = DOSE_UNIT.matcher(instructions).region(unitStart, instructions.length());
            if (!unit.lookingAt()) {
                return AmountKind.ADMINISTERED;
            }
            if (hasDenominatorAfterUnit(instructions, unit.end())) {
                return AmountKind.PRODUCT_ONLY;
            }
            return isUnitsWord(unit.group()) ? segment.typedUnits() : AmountKind.ADMINISTERED;
        }
        if (hasDenominatorAfterUnit(instructions, unit.end())) {
            return AmountKind.PRODUCT_ONLY;
        }
        return classifyStrengthUnit(instructions, unit.group(), unit.end(), segment);
    }

    private static AmountKind classifyStrengthUnit(String instructions, String unit, int unitEnd,
            InstructionSegment segment) {
        boolean grams = ProductContext.isGramUnit(unit);
        StrengthMeasure measure = StrengthMeasure.of(unit);
        String measured = measure == null ? "" : measure.measure();
        boolean internationalUnits = "iu".equals(measured);
        boolean electrolyteUnits = "meq".equals(measured) || "mmol".equals(measured);
        if ((grams || internationalUnits) && PER_DOSE.matcher(instructions)
                .region(skipWhitespaceForward(instructions, unitEnd), instructions.length()).lookingAt()) {
            return internationalUnits ? segment.typedUnits() : AmountKind.ADMINISTERED;
        }
        if (grams) {
            return isTopical(instructions, segment) ? AmountKind.ADMINISTERED : AmountKind.STRENGTH;
        }
        if (internationalUnits) {
            return isOral(instructions, segment) ? AmountKind.STRENGTH : segment.typedUnits();
        }
        if (electrolyteUnits && hasNonOralRoute(instructions, segment)) {
            return AmountKind.ADMINISTERED;
        }
        return AmountKind.STRENGTH;
    }

    private static boolean hasNonOralRoute(String instructions, InstructionSegment segment) {
        boolean parsedNonOral = !segment.route.isEmpty()
                && !"PO".equalsIgnoreCase(segment.route) && !"SL".equalsIgnoreCase(segment.route);
        return parsedNonOral || hasNonOralWord(instructions);
    }

    private static boolean isOral(String instructions, InstructionSegment segment) {
        if ("PO".equalsIgnoreCase(segment.route) || "SL".equalsIgnoreCase(segment.route)) {
            return true;
        }
        if (!segment.route.isEmpty() || hasNonOralWord(instructions)) {
            return false;
        }
        return ORAL_CONTEXT.matcher(instructions).find()
                || "Take".equalsIgnoreCase(segment.method)
                || segment.solidProductInInternationalUnits;
    }

    private static boolean isTopical(String instructions, InstructionSegment segment) {
        return "TOP.".equalsIgnoreCase(segment.route)
                || "Apply".equalsIgnoreCase(segment.method)
                || "Rub well in".equalsIgnoreCase(segment.method)
                || hasTopicalWording(instructions)
                || segment.topicalProduct;
    }

    private static UnitAmount findAmountWithUnitBeforeFrequency(String instructions, int frequencyStart,
            InstructionSegment segment) {
        int unitEnd = skipWhitespaceBackward(instructions, frequencyStart);
        int unitStart = unitEnd;
        while (unitStart > 0 && Character.isLetter(instructions.charAt(unitStart - 1))) {
            unitStart--;
        }
        if (unitStart == unitEnd || !(DOSE_UNIT.matcher(instructions).region(unitStart, unitEnd).matches()
                || isCountedForm(instructions.substring(unitStart, unitEnd)))) {
            return null;
        }
        NumberRange range = findRangeBefore(instructions, unitStart);
        if (range != null) {
            return !followsConcentrationSeparator(instructions, range.start())
                    && !isLabelledNotADose(instructions, range.start())
                    && classifyAmount(instructions, range.end(), segment) == AmountKind.ADMINISTERED
                    ? new UnitAmount(range.min(), range.max(), true, new TextSpan(range.start(), range.end())) : null;
        }
        NumberToken amount = findDecimalBefore(instructions, unitStart, true);
        if (amount == null) {
            amount = findFractionBefore(instructions, unitStart);
        }
        if (amount == null || followsConcentrationSeparator(instructions, amount.start())
                || isLabelledNotADose(instructions, amount.start())
                || classifyAmount(instructions, amount.end(), segment) != AmountKind.ADMINISTERED) {
            return null;
        }
        return new UnitAmount(amount.value(), amount.value(), false, spanOf(amount));
    }

    private static UnitAmount findExplicitAmountAfterProduct(String instructions, int from, int frequencyStart,
            boolean keepsTypedUnits) {
        if (from < 0 || from >= frequencyStart) {
            return null;
        }
        Matcher amount = AMOUNT_TOKEN.matcher(instructions).region(from, frequencyStart).useTransparentBounds(true);
        UnitAmount found = null;
        int readTo = from;
        while (amount.find()) {
            if (amount.start() < readTo) {
                continue;
            }
            NumberToken first = new NumberToken(instructions, amount.start(), amount.end());
            ScannedAmount scanned = scanAmount(instructions, first, frequencyStart);
            readTo = scanned.end();
            boolean dose = isWrittenAsDose(instructions, first, readTo, frequencyStart, keepsTypedUnits);
            if (scanned.chained() || (dose && found != null)) {
                return null;
            }
            if (dose) {
                found = scanned.amount();
            }
        }
        return found;
    }

    private static ScannedAmount scanAmount(String instructions, NumberToken first, int limit) {
        NumberToken lower = first;
        if (lower.value().indexOf('/') < 0) {
            NumberToken mixed = findMixedNumberAt(instructions, lower);
            if (mixed != null && mixed.end() <= limit) {
                lower = mixed;
            }
        }
        NumberToken upper = rangeUpperBound(instructions, lower.end(), limit);
        if (upper == null) {
            return new ScannedAmount(new UnitAmount(lower.value(), lower.value(), false,
                    new TextSpan(first.start(), lower.end())), lower.end(), false);
        }
        int next = skipWhitespaceForward(instructions, upper.end());
        boolean chained = next < limit && instructions.charAt(next) == '-';
        return new ScannedAmount(new UnitAmount(lower.value(), upper.value(), true,
                new TextSpan(first.start(), upper.end())), upper.end(), chained);
    }

    private static boolean isWrittenAsDose(String instructions, NumberToken first, int end, int frequencyStart,
            boolean keepsTypedUnits) {
        if (isDatedOrCompared(instructions, first.start())
                || (first.value().indexOf('/') >= 0 && !isPlainDoseFraction(instructions, first))) {
            return false;
        }
        return namesExplicitAmount(instructions, end, frequencyStart, keepsTypedUnits)
                && !followsConcentrationSeparator(instructions, first.start())
                && !isLabelledNotADose(instructions, first.start());
    }

    private static boolean namesExplicitAmount(String text, int amountEnd, int limit, boolean keepsTypedUnits) {
        int wordStart = skipWhitespaceForward(text, amountEnd);
        if (wordStart < limit && (text.charAt(wordStart) == 'x' || text.charAt(wordStart) == 'X')
                && countsProductUnits(text, wordStart + 1, limit)) {
            return true;
        }
        String word = wordAt(text, wordStart, limit);
        if (word == null) {
            return false;
        }
        String lower = lowerCase(word);
        if (isCountedForm(word) || (MEASURED_DOSE_UNITS.contains(lower) && (keepsTypedUnits || !isUnitsWord(lower)))) {
            return true;
        }
        return wordStart > amountEnd && ("po".equals(lower) || "sl".equals(lower)
                || ("by".equals(lower) && "mouth".equals(lowerCase(wordAt(text,
                        skipWhitespaceForward(text, wordStart + word.length()), text.length())))));
    }

    private static boolean countsProductUnits(String text, int start, int limit) {
        NumberToken strength = findDecimalAt(text, skipWhitespaceForward(text, start));
        if (strength == null) {
            return false;
        }
        int unitStart = skipWhitespaceForward(text, strength.end());
        String unit = wordAt(text, unitStart, limit);
        if (unit == null || StrengthMeasure.of(unit) == null) {
            return false;
        }
        int afterUnit = skipWhitespaceForward(text, unitStart + unit.length());
        String form = wordAt(text, afterUnit, limit);
        if (form != null) {
            return isCountedForm(form);
        }
        return afterUnit >= limit || text.charAt(afterUnit) == ')' || text.charAt(afterUnit) == ',';
    }

    private static NumberToken rangeUpperBound(String instructions, int amountEnd, int limit) {
        int hyphen = skipWhitespaceForward(instructions, amountEnd);
        if (hyphen >= limit || instructions.charAt(hyphen) != '-') {
            return null;
        }
        NumberToken upper = findDecimalAt(instructions, skipWhitespaceForward(instructions, hyphen + 1));
        if (upper == null || upper.end() > limit || instructions.startsWith("/", upper.end())) {
            return null;
        }
        NumberToken mixed = findMixedNumberAt(instructions, upper);
        return mixed != null && mixed.end() <= limit ? mixed : upper;
    }

    private static boolean isPlainDoseFraction(String instructions, NumberToken fraction) {
        ExactAmount amount = ExactAmount.parse(fraction.value());
        if (isDaysPerWeekFraction(fraction.value())
                || amount.isZero() || amount.numerator().compareTo(amount.denominator()) >= 0
                || amount.denominator().compareTo(LARGEST_DOSE_FRACTION_DENOMINATOR) > 0
                || isDatedOrCompared(instructions, fraction.start())) {
            return false;
        }
        String previousWord = lowerCase(wordBefore(instructions, fraction.start()));
        return !("x".equals(previousWord) || "for".equals(previousWord));
    }

    /**
     * Returns {@code true} for a fraction over seven ({@code 5/7}): the shorthand for days a week,
     * or after {@code x} or {@code for} a course in days ({@link SigVocabulary#SHORTHAND_DURATION}).
     * It is never a dose, so no dose is read from it.
     */
    private static boolean isDaysPerWeekFraction(String fraction) {
        return fraction.endsWith("/7");
    }

    private static boolean followsConcentrationSeparator(String text, int amountStart) {
        int end = skipWhitespaceBackward(text, amountStart);
        if (end > 0 && text.charAt(end - 1) == '/') {
            return true;
        }
        return end >= 3 && text.regionMatches(true, end - 3, "per", 0, 3)
                && (end == 3 || !Character.isLetterOrDigit(text.charAt(end - 4)));
    }

    private static boolean hasDenominatorAfterUnit(String instructions, int unitEnd) {
        Matcher separator = CONCENTRATION_SEPARATOR.matcher(instructions)
                .region(skipWhitespaceForward(instructions, unitEnd), instructions.length());
        if (!separator.lookingAt()) {
            return false;
        }
        int denominatorStart = separator.end();
        if (BODY_SIZE_BASIS.matcher(instructions).region(denominatorStart, instructions.length()).lookingAt()) {
            return true;
        }
        NumberToken denominatorAmount = findDecimalAt(instructions, denominatorStart);
        if (denominatorAmount != null) {
            denominatorStart = denominatorAmount.end();
        }
        return hasAmountUnitAfter(instructions, denominatorStart);
    }

    private static boolean isUnitsWord(String word) {
        return word.regionMatches(true, 0, "unit", 0, 4);
    }

    private static boolean hasAmountUnitAfter(String instructions, int amountEnd) {
        int pos = skipWhitespaceForward(instructions, amountEnd);
        return STRENGTH_UNIT.matcher(instructions).region(pos, instructions.length()).lookingAt()
                || DOSE_UNIT.matcher(instructions).region(pos, instructions.length()).lookingAt();
    }

    private static int timeAmountEnd(String text, NumberToken amount, NumberRange range) {
        if (amount == null) {
            return -1;
        }
        int amountEnd = range == null ? amount.end() : range.end();
        int wordStart = skipWhitespaceForward(text, amountEnd);
        String word = wordAt(text, wordStart, text.length());
        return word != null && TIME_WORDS.contains(lowerCase(word)) ? wordStart + word.length() : -1;
    }

    private static void readDoseAfterTime(InstructionSegment segment, String instructions, int timeEnd) {
        if (segment.frequencyStart < 0) {
            return;
        }
        UnitAmount dose = findExplicitAmountAfterProduct(instructions, timeEnd, segment.frequencyStart,
                segment.keepsTypedUnits());
        if (dose == null) {
            return;
        }
        if (dose.range()) {
            segment.takeMin = dose.min();
            segment.takeMax = dose.max();
            segment.takeSpan = dose.span();
        } else {
            segment.amountMethod = dose.min();
            segment.amountMethodSpan = dose.span();
        }
    }

    private static NumberRange findRangeBefore(String text, int endExclusive) {
        int end = skipWhitespaceBackward(text, endExclusive);
        NumberToken max = findDecimalBefore(text, end, false);
        if (max == null || max.end() != end) {
            return null;
        }
        int hyphenIndex = skipWhitespaceBackward(text, max.start()) - 1;
        if (hyphenIndex < 0 || text.charAt(hyphenIndex) != '-') {
            return null;
        }
        NumberToken min = findDecimalBefore(text, hyphenIndex, true);
        if (min == null || min.end() != skipWhitespaceBackward(text, hyphenIndex)) {
            return null;
        }
        return new NumberRange(min.start(), min.value(), max.value(), max.end());
    }

    private static NumberRange findRangeAt(String text, NumberToken lower) {
        if (lower == null) {
            return null;
        }
        Matcher separator = RANGE_SEPARATOR.matcher(text).region(lower.end(), text.length());
        if (!separator.lookingAt()) {
            return null;
        }
        NumberToken upper = doseBound(text, separator.end());
        return upper == null ? null : new NumberRange(lower.start(), lower.value(), upper.value(), upper.end());
    }

    private static NumberToken doseBound(String text, int start) {
        String fraction = findFractionAt(text, start);
        if (fraction != null) {
            return new NumberToken(text, start, start + fraction.length());
        }
        Matcher token = RANGE_BOUND.matcher(text).region(start, text.length());
        if (!token.lookingAt()) {
            return null;
        }
        NumberToken number = new NumberToken(start, token.end(), convertWordToNumerical(token.group()), false);
        NumberToken mixed = findMixedNumberAt(text, number);
        return mixed == null ? number : mixed;
    }

    private static NumberToken findDecimalBefore(String text, int endExclusive, boolean requireBoundaryBefore) {
        int end = skipWhitespaceBackward(text, endExclusive);
        if (end == 0 || !isDigit(text.charAt(end - 1))) {
            return null;
        }
        int start = end;
        while (start > 0 && isDigit(text.charAt(start - 1))) {
            start--;
        }
        if (start > 0 && text.charAt(start - 1) == '.') {
            int tokenStart = start - 1;
            while (tokenStart > 0 && isDigit(text.charAt(tokenStart - 1))) {
                tokenStart--;
            }
            if (requireBoundaryBefore && !hasTokenBoundaryBefore(text, tokenStart)) {
                return null;
            }
            return new NumberToken(text, tokenStart, end);
        }
        if (requireBoundaryBefore && !hasTokenBoundaryBefore(text, start)) {
            return null;
        }
        return new NumberToken(text, start, end);
    }

    private static NumberToken findDecimalAt(String text, int start) {
        int end = decimalEndAt(text, start);
        return end < 0 ? null : new NumberToken(text, start, end);
    }

    private static String findFractionAt(String text, int start) {
        if (start < 0 || start >= text.length() || !isDigit(text.charAt(start))) {
            return null;
        }
        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index >= text.length() || text.charAt(index) != '/') {
            return null;
        }
        index++;
        int denominatorStart = index;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index == denominatorStart) {
            return null;
        }
        if (!hasTokenBoundaryAt(text, index) && !hasAmountUnitAfter(text, index)) {
            return null;
        }
        return text.substring(start, index);
    }

    private static NumberToken findMixedNumberAt(String instructions, NumberToken whole) {
        int fractionStart = mixedFractionStart(instructions, whole);
        String fraction = fractionStart < 0 ? null : findFractionAt(instructions, fractionStart);
        if (fraction == null) {
            return null;
        }
        int separator = fraction.indexOf('/');
        BigInteger numerator = new BigInteger(fraction.substring(0, separator));
        BigInteger denominator = new BigInteger(fraction.substring(separator + 1));
        if (numerator.signum() <= 0 || numerator.compareTo(denominator) >= 0) {
            return null;
        }
        BigInteger improper = new BigInteger(whole.value()).multiply(denominator).add(numerator);
        return new NumberToken(whole.start(), fractionStart + fraction.length(), improper + "/" + denominator, true);
    }

    /** Returns where the fraction of a mixed number would start after {@code whole}, or {@code -1}. */
    private static int mixedFractionStart(String instructions, NumberToken whole) {
        int fractionStart = skipWhitespaceForward(instructions, whole.end());
        if (fractionStart == whole.end() || whole.value().indexOf('.') >= 0) {
            return -1;
        }
        Matcher join = MIXED_JOIN.matcher(instructions).region(fractionStart, instructions.length());
        return join.lookingAt() ? join.end() : fractionStart;
    }

    /**
     * Returns {@code true} when {@code whole} is followed by a fraction that cannot complete a
     * mixed number, which is different from having no fraction after it at all: a malformed one
     * ({@code 1 1/0}, {@code 1 0/2}, {@code 1 3/2}), or one with a word other than an amount unit
     * written against it ({@code 1 and 1/2tab}). A count with its form written against it is not
     * read ({@code 1tablet}, {@code 1/2tab}), so neither is the mixed number.
     */
    private static boolean hasUnreadFractionAfter(String instructions, NumberToken whole) {
        int fractionStart = mixedFractionStart(instructions, whole);
        if (fractionStart < 0) {
            return false;
        }
        String fraction = findFractionAt(instructions, fractionStart);
        if (fraction == null) {
            Matcher written = WRITTEN_FRACTION_TEXT.matcher(instructions).region(fractionStart, instructions.length());
            return written.lookingAt();
        }
        int separator = fraction.indexOf('/');
        return isMalformedDoseFraction(new BigInteger(fraction.substring(0, separator)),
                new BigInteger(fraction.substring(separator + 1)));
    }

    /**
     * Where the combination strength written after a count is ({@code 875/125} of
     * {@code Take 1 875/125 tab}), or {@code null}: a well-formed fraction after the count that is
     * not the fraction of a mixed number, which {@link #hasUnreadFractionAfter} keeps as a strength.
     */
    private static TextSpan combinationStrengthAfter(String instructions, NumberToken whole) {
        int fractionStart = mixedFractionStart(instructions, whole);
        String fraction = fractionStart < 0 ? null : findFractionAt(instructions, fractionStart);
        if (fraction == null || findMixedNumberAt(instructions, whole) != null) {
            return null;
        }
        return new TextSpan(fractionStart, fractionStart + fraction.length());
    }

    /**
     * Adds the span of every amount in {@code instructions[0, limit)} that this parser sets aside as
     * not a dose: one written with a strength unit, which states a strength or concentration
     * ({@code 250 mg/5 mL}, {@code 2 x 500 mg tabs}); one labelled a vehicle, ceiling or dispensing
     * count ({@link #isLabelledNotADose}: {@code in 125 mL water}, {@code dispense 30}); and one that is
     * a date or a compared threshold ({@link SigVocabulary#isDatedOrCompared}: {@code starting 3-15},
     * {@code if SBP > 140}); and a fraction no dose is read from, over seven or over more than
     * {@link #LARGEST_DOSE_FRACTION_DENOMINATOR} ({@code x 3/7}, {@code 1/7 weekly}, {@code 3/12}),
     * a period shorthand or a combination strength. The dose is never read from such an amount, so
     * it is read, not left over. One pass over the clause.
     */
    private static void addSetAsideAmounts(String instructions, int limit, List<TextSpan> spans) {
        Matcher amount = SET_ASIDE_AMOUNT.matcher(instructions).region(0, limit);
        Matcher unit = STRENGTH_UNIT.matcher(instructions);
        while (amount.find()) {
            int start = amount.start();
            int end = amount.end();
            if (unit.region(skipWhitespaceForward(instructions, end), instructions.length()).lookingAt()) {
                spans.add(new TextSpan(start, productEnd(instructions, end)));
            } else if (isLabelledNotADose(instructions, start) || isDatedOrCompared(instructions, start)
                    || isNeverADoseFraction(amount.group(1))) {
                spans.add(new TextSpan(start, joinedNumbersEnd(instructions, end, limit)));
            }
        }
    }

    /** A fraction no dose is read from: over seven, or over more than the largest dose denominator. */
    private static boolean isNeverADoseFraction(String amount) {
        int slash = amount.indexOf('/');
        if (slash < 0) {
            return false;
        }
        BigDecimal denominator = new BigDecimal(amount.substring(slash + 1));
        return isDaysPerWeekFraction(amount) || denominator.compareTo(LARGEST_DOSE_FRACTION_DENOMINATOR) > 0;
    }

    /**
     * Where the numbers joined to an amount by a hyphen, slash or full stop end ({@code 3-15} of
     * {@code starting 3-15}, {@code 8-10} of {@code max 8-10 tabs}), so the whole date or range is
     * one span.
     */
    private static int joinedNumbersEnd(String instructions, int end, int limit) {
        int at = end;
        while (at + 1 < limit && "-/.".indexOf(instructions.charAt(at)) >= 0 && isDigit(instructions.charAt(at + 1))) {
            at++;
            while (at < limit && isDigit(instructions.charAt(at))) {
                at++;
            }
        }
        return at;
    }

    /**
     * A fraction with a zero numerator or denominator is never an amount. An improper one is
     * malformed only when its denominator is one a dose is divided by: the {@code 875/125} of a
     * combination product written after a count ({@code Take 1 875/125 tab}) is a strength, and the
     * count before it stays the dose.
     */
    private static boolean isMalformedDoseFraction(BigInteger numerator, BigInteger denominator) {
        if (numerator.signum() <= 0 || denominator.signum() <= 0) {
            return true;
        }
        return numerator.compareTo(denominator) >= 0
                && new BigDecimal(denominator).compareTo(LARGEST_DOSE_FRACTION_DENOMINATOR) <= 0;
    }

    private static NumberToken findFractionBefore(String text, int endExclusive) {
        int end = skipWhitespaceBackward(text, endExclusive);
        int denominatorStart = end;
        while (denominatorStart > 0 && isDigit(text.charAt(denominatorStart - 1))) {
            denominatorStart--;
        }
        if (denominatorStart == end || denominatorStart == 0 || text.charAt(denominatorStart - 1) != '/') {
            return null;
        }
        int numeratorEnd = denominatorStart - 1;
        int start = numeratorEnd;
        while (start > 0 && isDigit(text.charAt(start - 1))) {
            start--;
        }
        if (start == numeratorEnd || !hasTokenBoundaryBefore(text, start)) {
            return null;
        }
        int wholeEnd = skipWhitespaceBackward(text, start);
        int wholeStart = wholeEnd;
        while (wholeStart > 0 && isDigit(text.charAt(wholeStart - 1))) {
            wholeStart--;
        }
        if (wholeStart == wholeEnd) {
            return new NumberToken(text, start, end);
        }
        if (!hasTokenBoundaryBefore(text, wholeStart)) {
            return null;
        }
        BigInteger denominator = new BigInteger(text.substring(denominatorStart, end));
        BigInteger fractionNumerator = new BigInteger(text.substring(start, numeratorEnd));
        if (isMalformedDoseFraction(fractionNumerator, denominator)) {
            return null;
        }
        BigInteger numerator = new BigInteger(text.substring(wholeStart, wholeEnd)).multiply(denominator)
                .add(fractionNumerator);
        return new NumberToken(wholeStart, end, numerator + "/" + denominator, true);
    }

    private static NumberToken findWordAmountAt(String instructions, int amountStart) {
        String word = wordAt(instructions, amountStart, instructions.length());
        if (word == null) {
            return null;
        }
        int wordEnd = amountStart + word.length();
        if (wordEnd < instructions.length() && !Character.isWhitespace(instructions.charAt(wordEnd))) {
            return null;
        }
        String numeric = WORD_NUMBERS.get(lowerCase(word));
        return numeric == null ? null : new NumberToken(amountStart, wordEnd, numeric, false);
    }

    private static NumberToken findWordAmountBefore(String instructions, int frequencyStart) {
        int wordEnd = skipWhitespaceBackward(instructions, frequencyStart);
        int wordStart = wordEnd;
        while (wordStart > 0 && Character.isLetter(instructions.charAt(wordStart - 1))) {
            wordStart--;
        }
        if (wordStart == wordEnd) {
            return null;
        }
        if (wordStart > 0 && !Character.isWhitespace(instructions.charAt(wordStart - 1))) {
            return null;
        }
        String numeric = WORD_NUMBERS.get(lowerCase(instructions.substring(wordStart, wordEnd)));
        if (numeric == null || isDatedOrCompared(instructions, wordStart)) {
            return null;
        }
        return new NumberToken(wordStart, wordEnd, numeric, false);
    }

    /** The span of {@code amount} in the instructions it was read from. */
    private static TextSpan spanOf(NumberToken amount) {
        return new TextSpan(amount.start(), amount.end());
    }

    /**
     * Where a product amount ending at {@code amountEnd} ends with its unit and, for a
     * concentration, the denominator written after it ({@code 250 mg/5 mL}).
     */
    private static int productEnd(String instructions, int amountEnd) {
        int unitStart = skipWhitespaceForward(instructions, amountEnd);
        Matcher unit = STRENGTH_UNIT.matcher(instructions).region(unitStart, instructions.length());
        if (!unit.lookingAt()) {
            unit = DOSE_UNIT.matcher(instructions).region(unitStart, instructions.length());
            if (!unit.lookingAt()) {
                return amountEnd;
            }
        }
        int end = unit.end();
        Matcher separator = CONCENTRATION_SEPARATOR.matcher(instructions)
                .region(skipWhitespaceForward(instructions, end), instructions.length());
        if (!separator.lookingAt()) {
            return end;
        }
        int denominatorStart = separator.end();
        Matcher bodySize = BODY_SIZE_BASIS.matcher(instructions).region(denominatorStart, instructions.length());
        if (bodySize.lookingAt()) {
            // A dose per body size (100 mg/m2): the 2 of m2 is part of the basis, not a number.
            return bodySize.end();
        }
        NumberToken denominator = findDecimalAt(instructions, denominatorStart);
        if (denominator == null) {
            return end;
        }
        // The denominator's own unit belongs to the concentration (250 mg/5 mL).
        Matcher denominatorUnit = DOSE_UNIT.matcher(instructions)
                .region(skipWhitespaceForward(instructions, denominator.end()), instructions.length());
        return denominatorUnit.lookingAt() ? denominatorUnit.end() : denominator.end();
    }

    private static int numberStartBefore(String instructions, int end) {
        int start = end;
        while (start > 0 && (isDigit(instructions.charAt(start - 1)) || instructions.charAt(start - 1) == '.')) {
            start--;
        }
        boolean wholeNumber = start < end && (start == 0 || !isWordCharacter(instructions.charAt(start - 1)));
        return wholeNumber ? start : -1;
    }

    private static boolean endsWithNotADoseLabel(List<String> previous) {
        int count = previous.size();
        if (count == 0) {
            return false;
        }
        if (NOT_A_DOSE_WORDS.contains(previous.get(count - 1))) {
            return true;
        }
        for (int length = 2; length <= Math.min(3, count); length++) {
            if (NOT_A_DOSE_PHRASES.contains(String.join(" ", previous.subList(count - length, count)))) {
                return true;
            }
        }
        return false;
    }
}
