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
        SigTokens tokens = tokenize(text.text(), product, strength);
        SigAnswerComposer.Length length = SigAnswerComposer.lengthCoveredBy(tokens,
                SigStepComposer.compose(SigPhraseParser.parse(tokens, form)),
                product, form, strength, boundedQuantity);
        return length == null ? null : new Length(length.amount(), length.unit());
    }

    /**
     * Reads directions for a product.
     *
     * @param written String the directions as typed; may be {@code null}
     * @param product ProductContext the product they are for
     * @return ParsedSig what they come to
     */
    public static ParsedSig parse(String written, ProductContext product) {
        SigText text = SigText.of(written);
        if (text.text().isBlank()) {
            return ParsedSig.EMPTY;
        }
        if (text.tooLong()) {
            return ParsedSig.TOO_LONG;
        }
        ProductForm form = ProductForm.of(product);
        ProductStrength strength = ProductStrength.of(product);
        SigTokens tokens = tokenize(text.text(), product, strength);
        SigPhraseParser.Result parsed = SigPhraseParser.parseWithSkipped(tokens, form);
        SigReading reading = SigStepComposer.compose(parsed.phrases());
        return SigAnswerComposer.compose(tokens, reading, product, form, strength, parsed.skipped());
    }

    /**
     * Whether the chart must retain directions to distinguish later steps of a course.
     * Keep overlength directions distinct when they cannot be parsed within the input limit.
     *
     * @param written String directions without the product heading and dispensing footer
     * @return boolean whether the first step alone is insufficient
     */
    public static boolean hasMultipleDosingSteps(String written) {
        return needsWrittenRegimen(written, false);
    }

    /**
     * Whether structured fields omit later steps, dose allocations, conditional changes or
     * calendar restrictions needed to distinguish active prescriptions.
     *
     * @param written String directions without the product heading and dispensing footer
     * @return boolean whether the chart must compare the written regimen
     */
    public static boolean needsWrittenRegimen(String written) {
        return needsWrittenRegimen(written, true);
    }

    private static boolean needsWrittenRegimen(String written, boolean forChart) {
        SigText text = SigText.of(written);
        if (text.tooLong() || text.text().isBlank()) {
            return text.tooLong();
        }
        ProductContext product = ProductContext.EMPTY;
        SigTokens tokens = tokenize(text.text(), product, ProductStrength.of(product));
        var phrases = SigPhraseParser.parse(tokens, ProductForm.of(product));
        SigReading reading = SigStepComposer.compose(phrases);
        return reading.steps().size() > 1
                || forChart && (reading.steps().stream().anyMatch(SigParser::needsWrittenStep)
                        || phrases.stream().anyMatch(SigParser::changesRegimen)
                        || hasFurtherInstruction(tokens));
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
            return doubt.why().reason() == NoQuantityReason.MAY_CHANGE
                    || doubt.why().reason() == NoQuantityReason.DAYS_OFF;
        }
        return phrase instanceof SigPhrase.DaysOff || phrase instanceof SigPhrase.Again;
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
        return MisspeltWords.mended(CombinedStrengths.joined(
                ProductNames.of(product, strength).removedFrom(SigLexer.tokenize(text)), strength));
    }
}
