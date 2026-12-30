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
package io.github.carlos_emr.carlos.prescript.sig;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Reads the written directions of a prescription. The package description explains the stages.
 *
 * <p>Saved-code duration conversion, legacy preview arithmetic, and product/dispensing-unit helpers
 * live in {@link SigDispense}.
 *
 * @since 2026-12-15
 */
public final class SigParser {

    private SigParser() {
    }

    /**
     * Whether the selected product supplies a strength with a unit, on file or in a typed name.
     *
     * @param product ProductContext the product before or after an edit
     * @return boolean whether an amount and its unit are known
     */
    public static boolean hasKnownStrength(ProductContext product) {
        ProductStrength strength = ProductStrength.of(product);
        return !strength.ingredients().isEmpty() && !strength.isNumberOnly();
    }

    /**
     * A length of treatment as the card shows it: {@code 4} and {@code W}.
     *
     * @param amount String length number
     * @param unit   String length unit ({@code D}, {@code W}, or {@code M})
     */
    public record Length(String amount, String unit) {
    }

    /**
     * How long a quantity lasts at the highest use that the directions allow.
     *
     * @param written  String the directions as typed
     * @param product  ProductContext the product they are for
     * @param quantity BigDecimal units of the product
     * @return Length the whole days, weeks or months, or {@code null} when the directions do not tell
     */
    public static Length lengthCoveredBy(String written, ProductContext product, BigDecimal quantity) {
        SigText text = SigText.of(written);
        ExactAmount boundedQuantity = ExactAmount.ofBounded(quantity);
        if (product == null || text.text().isBlank() || text.tooLong()
                || boundedQuantity == null || boundedQuantity.compareValueTo(ExactAmount.ZERO) <= 0) {
            return null;
        }
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = tokenize(text, product, strength);
        SigAnswerComposer.Length length = SigAnswerComposer.lengthCoveredBy(tokens,
                SigStepComposer.compose(SigPhraseParser.parse(tokens, form)),
                product, form, strength, boundedQuantity);
        return length == null ? null : new Length(length.amount(), length.unit());
    }

    /**
     * Reads directions for a product.
     *
     * @param written String the directions as typed; may be {@code null}
     * @param product ProductContext the product, or {@code null} to read the directions without product hints
     * @return ParsedSig what they come to
     */
    public static ParsedSig parse(String written, ProductContext product) {
        return parse(written, product, null);
    }

    /**
     * Also checks a proposed single fill against a pharmacy count confirmed by the course.
     *
     * @param written String the directions as typed
     * @param product ProductContext the product, or {@code null} to read the directions without product hints
     * @param singleFillCount BigDecimal proposed tablet or capsule count, or null outside that issue check
     * @return ParsedSig the reading including any dispensing conflict
     */
    public static ParsedSig parse(String written, ProductContext product, BigDecimal singleFillCount) {
        SigText text = SigText.of(written);
        if (text.text().isBlank()) {
            return ParsedSig.EMPTY;
        }
        if (text.tooLong()) {
            return ParsedSig.TOO_LONG;
        }
        ProductContext context = Objects.requireNonNullElse(product, ProductContext.EMPTY);
        ProductForm form = ProductForm.of(context);
        ProductStrength strength = ProductStrength.of(context);
        SigTokens tokens = tokenize(text, context, strength);
        SigPhraseParser.Result parsed = SigPhraseParser.parseWithSkipped(tokens, form);
        SigReading reading = SigStepComposer.compose(parsed.phrases());
        return SigAnswerComposer.compose(tokens, reading, context, form, strength, parsed.skipped(), singleFillCount);
    }

    /**
     * Whether an explicit per-fill order and the card's repeats supply the entire fixed course.
     * A missing product context cannot confirm an order.
     */
    public static boolean confirmsRefillOrder(String written, ProductContext product, BigDecimal quantity, int repeats,
            BigDecimal courseDays) {
        SigText text = SigText.of(written);
        ExactAmount fill = ExactAmount.ofBounded(quantity);
        if (product == null || repeats <= 0 || fill == null || fill.wholeValue() <= 0
                || text.tooLong() || text.text().isBlank()) {
            return false;
        }
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = tokenize(text, product, strength);
        if (!DispenseCountParser.matchesRefillOrder(tokens, fill, repeats)) {
            return false;
        }
        ProductForm form = ProductForm.of(product);
        SigPhraseParser.Result parsed = SigPhraseParser.parseWithSkipped(tokens, form);
        if (!parsed.skipped().isEmpty()) {
            return false;
        }
        SigReading reading = SigStepComposer.compose(parsed.phrases());
        return SigAnswerComposer.confirmsRefillOrder(tokens, reading, product, form, strength, fill, repeats, courseDays);
    }

    /**
     * Whether the chart must retain directions to distinguish later steps of a course.
     * Keep overlength directions distinct when they cannot be parsed within the input limit.
     *
     * @param written String directions without the product heading and dispensing footer
     * @return boolean whether the first step alone is insufficient
     */
    public static boolean hasMultipleDosingSteps(String written) {
        return regimen(written, false) != null;
    }

    /**
     * Whether structured fields omit later steps, dose allocations, conditional changes or
     * calendar restrictions needed to distinguish active prescriptions.
     *
     * @param written String directions without the product heading and dispensing footer
     * @return boolean whether the chart must compare the written regimen
     */
    public static boolean needsWrittenRegimen(String written) {
        return chartRegimen(written) != null;
    }

    /** A chart comparison key holding either the original directions or the timed doses and sites. */
    public record ChartRegimen(String directions, List<?> doses) {
        public ChartRegimen {
            doses = List.copyOf(doses);
        }

        public ChartRegimen(String directions) {
            this(directions, List.of());
        }
    }

    /**
     * Details of the regimen missing from the chart's structured fields. For a single schedule
     * compare the timed doses and sites independently of the length of the prescription. Keep the
     * whole text for tapers, conditional changes and uncertain readings.
     *
     * @param written String directions without the product heading and dispensing footer
     * @return ChartRegimen for equality comparison, or null when the structured fields suffice
     */
    public static ChartRegimen chartRegimen(String written) {
        return regimen(written, true);
    }

    private static final Set<Class<? extends SigPhrase>> SIMPLE_REGIMEN = Set.of(
            SigPhrase.Method.class, SigPhrase.Route.class, Dose.class, Site.class, SigPhrase.WholeDose.class,
            Schedule.class, Course.class);

    private static ChartRegimen regimen(String written, boolean forChart) {
        SigText text = SigText.of(written);
        if (text.tooLong()) return new ChartRegimen(written);
        if (text.text().isBlank()) return null;
        ProductContext product = ProductContext.EMPTY;
        SigTokens tokens = tokenize(text, product, ProductStrength.NONE);
        var parsed = SigPhraseParser.parseWithSkipped(tokens, ProductForm.of(product));
        SigReading reading = SigStepComposer.compose(parsed.phrases());
        if (reading.steps().size() != 1) return new ChartRegimen(written);
        if (!forChart) return null;
        if (hasFurtherInstruction(tokens)) return new ChartRegimen(written);
        SigReading.Step step = reading.steps().getFirst();
        if (!needsWrittenStep(step) && parsed.phrases().stream().noneMatch(SigParser::changesRegimen)) {
            return null;
        }
        return reading.doubts().isEmpty() && parsed.skipped().isEmpty()
                && parsed.phrases().stream().allMatch(SigParser::isSimpleRegimenPhrase)
                ? new ChartRegimen(null, step.doses().stream().map(SigParser::chartDose).toList())
                : new ChartRegimen(written);
    }

    // Compare the administered amounts, not "1/2" vs "0.5" or the hyphen in "1-2".
    private static SigReading.TimedDose chartDose(SigReading.TimedDose timed) {
        Dose dose = timed.dose();
        if (dose == null) {
            return timed;
        }
        Dose.Strength strength = dose.strength();
        if (strength != null) {
            strength = new Dose.Strength(strength.amount().asFraction(), fraction(strength.second()),
                    strength.unit(), strength.scope());
        }
        Dose amount = new Dose(dose.min().asFraction(), dose.max().asFraction(), dose.unit(),
                fraction(dose.second()), strength, dose.reversed());
        return new SigReading.TimedDose(amount, timed.schedule(), timed.site(), timed.wholeDose());
    }

    private static ExactAmount fraction(ExactAmount second) {
        return second == null ? null : second.asFraction();
    }

    // PRN is already a chart field. A separate allowance for additional doses is not.
    private static boolean isSimpleRegimenPhrase(SigPhrase phrase) {
        return SIMPLE_REGIMEN.contains(phrase.getClass())
                || phrase instanceof SigPhrase.AsNeeded asNeeded && !asNeeded.besides();
    }

    // The chart records an eye route and one amount. It cannot distinguish unequal doses by eye,
    // a shared total from the same amount per eye, or the treated side for other organs.
    private static boolean needsWrittenStep(SigReading.Step step) {
        if (step.calendarDependent()) {
            return true;
        }
        boolean oneAmount = step.hasOneAmount();
        return step.doses().stream().anyMatch(dose -> dose.site() != null
                && (dose.site().organ() != Site.Organ.EYE || dose.wholeDose() || !oneAmount));
    }

    // A conditional increase can leave just the opening dose. Days off can also be folded into
    // a single schedule, while historical rows still record only the opening frequency.
    private static boolean changesRegimen(SigPhrase phrase) {
        if (phrase instanceof Schedule schedule) {
            // Explicit times can share the same saved frequency, e.g. 08:00 and 20:00 both become OD.
            return !schedule.moments().isEmpty();
        }
        if (phrase instanceof SigPhrase.Doubtful doubt) {
            return doubt.why().isUnresolvedCourseChange() || doubt.why().reason() == NoQuantityReason.MAY_CHANGE
                    || doubt.why().reason() == NoQuantityReason.DAYS_OFF;
        }
        // A saved daily total omits the division into doses. Conditions can also qualify that total.
        return phrase instanceof SigPhrase.Divided || phrase instanceof SigPhrase.OnCondition
                || phrase instanceof SigPhrase.DaysOff || phrase instanceof SigPhrase.Again
                || phrase instanceof SigPhrase.AsNeeded asNeeded && asNeeded.besides();
    }

    // Holds and conditional stops can be read as notes without producing a second dosing step.
    // The lexer normalizes "followed by" to "then" and "d/c" to "discontinue".
    private static boolean hasFurtherInstruction(SigTokens tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.is(i, "then")) {
                int next = tokens.skip(i + 1, "\n", ",", ":", "please");
                int end = tokens.is(next, "stop", "discontinue", "dc") ? next + 1 : afterMonitoring(tokens, next);
                return end == next || !tokens.isEnd(tokens.skip(end, ".", ",", ";", "!", "\n"));
            }
        }
        return false;
    }

    // Ignore a check or visit only when it accounts for the entire remaining instruction.
    // "then INR in 3 days" is monitoring, but "then INR, continue every other day" changes dosing.
    private static int afterMonitoring(SigTokens tokens, int at) {
        int next = at + 1;
        if (tokens.is(at, "return") && tokens.is(next, "to") && tokens.is(next + 1, "clinic")) {
            next += 2;
        } else if (tokens.is(at, "repeat") || tokens.in(at, NoteParser.CHECKS)) {
            if (tokens.is(next, "lab", "labs", "bloodwork") || tokens.in(next, SigVocabulary.MEASUREMENTS)) {
                next++;
            } else if (tokens.is(at, "repeat")) {
                return at;
            }
        } else if (!tokens.in(at, SigVocabulary.VISITS) && !tokens.in(at, SigVocabulary.MEASUREMENTS)
                && !tokens.is(at, "weigh", "monitoring")) {
            return at;
        }
        if (tokens.is(next, "in", "after") && tokens.isNumber(next + 1)
                && (SigVocabulary.DAYS_IN.containsKey(tokens.at(next + 2).word())
                        || tokens.in(next + 2, SigVocabulary.HOUR_WORDS))) {
            next += 3;
        }
        return next;
    }

    /** Shared tokenization pipeline used by {@link #parse}, {@link #lengthCoveredBy}, and {@link SigDispense}. */
    static SigTokens tokenize(String text, ProductContext product, ProductStrength strength) {
        return tokenize(SigText.normalized(text), product, strength);
    }

    static SigTokens tokenize(SigText text, ProductContext product, ProductStrength strength) {
        return MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product, strength).removedFrom(SigLexer.read(text)), strength));
    }
}
