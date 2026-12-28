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

import java.util.Set;

/**
 * Reads amounts, ranges of amounts and the units written after them.
 *
 * <p>{@link SigLexer} has already made one token of every written number, so an amount here is one
 * number, or {@code a} before a unit: {@code a tablet}, {@code half of a tablet}, {@code 1-2}.
 *
 * @since 2026-12-22
 */
final class AmountParser {

    /**
     * An amount.
     *
     * @param value ExactAmount its value
     * @param next  int position after it
     */
    record Amount(ExactAmount value, int next) {
    }

    /**
     * A range of amounts, or one amount.
     *
     * @param min        ExactAmount smaller limit
     * @param max        ExactAmount larger limit
     * @param reversed   boolean whether the larger limit was written first
     * @param hyphenated boolean whether two limits were joined by a hyphen ({@code -})
     * @param start      int position of its first number
     * @param next       int position after it
     */
    record Range(ExactAmount min, ExactAmount max, boolean reversed, boolean hyphenated, int start, int next) {
        Range(ExactAmount min, ExactAmount max, boolean reversed, int start, int next) {
            this(min, max, reversed, false, start, next);
        }

        /**
         * The range as a whole number of things, such as days or times.
         *
         * @return int the larger limit when it is a whole number, otherwise {@code -1}
         */
        int whole() {
            return max.wholeValue();
        }
    }

    /**
     * A unit.
     *
     * @param unit  DoseUnit the unit
     * @param scale int how many of it the written word stands for
     * @param next  int position after it
     */
    record Unit(DoseUnit unit, int scale, int next) {
    }

    /** Words that can open {@link #amount(int)} as a {@link SigToken.Kind#WORD}. */
    private static final Set<String> AMOUNT_WORDS = Set.of("a", "an", "full");

    /** Words that can open {@link #range(int)} as a {@link SigToken.Kind#WORD}. */
    static final Set<String> RANGE_WORDS = Set.of("between", "a", "an", "full");

    /** Words for one filled syringe or pen when a number stands before them. */
    private static final String[] INJECTIONS = {"injection", "injections", "inj", "shot", "shots", "autoinjector",
            "autoinjectors"};
    private static final int MAX_ADJECTIVES = 3;

    private final SigTokens tokens;
    private final ProductForm product;

    /**
     * Reads amounts of one direction.
     *
     * @param tokens  SigTokens the direction
     * @param product ProductForm the product's form
     */
    AmountParser(SigTokens tokens, ProductForm product) {
        this.tokens = tokens;
        this.product = product;
    }

    /**
     * Reads one amount: {@code 2}, {@code 1/2 of a}, {@code a} before a unit.
     *
     * @param i int position
     * @return Amount the amount, or {@code null}
     */
    Amount amount(int i) {
        SigToken token = tokens.at(i);
        if (token.isNumber()) {
            boolean part = !token.value().isZero() && ExactAmount.ONE.isAbove(token.value());
            return new Amount(token.value(), part ? afterOfOne(i + 1) : i + 1);
        }
        Unit unit = AMOUNT_WORDS.contains(token.word()) ? unit(i + 1) : null;
        boolean one = unit != null && (!token.is("full") || unit.unit().isCounted());  // "then full tab daily"
        return one ? new Amount(ExactAmount.ONE, i + 1) : null;
    }

    /** {@code half of a tablet}, {@code 1/2 a tablet}: the words between a part and its unit. */
    private int afterOfOne(int i) {
        int next = tokens.is(i, "of") ? i + 1 : i;
        next = tokens.is(next, "a", "an", "the", "one") ? next + 1 : next;
        return next != i && unit(next) != null ? next : i;
    }

    /**
     * Reads one amount or a range: {@code 1-2}, {@code 1 to 2}, {@code 1 or 2}, {@code between 1 and 2}.
     *
     * @param i int position
     * @return Range the range, or {@code null}
     */
    Range range(int i) {
        boolean between = tokens.is(i, "between");
        Amount first = amount(between ? i + 1 : i);
        if (first == null || between && !tokens.is(first.next(), "and", "&")) {
            return null;
        }
        Amount second = between || tokens.is(first.next(), "-", "to", "or", "ou") ? amount(first.next() + 1) : null;
        // "1 OU BID": both eyes. "1 ou 2 co", and "1 ou 2 times daily" of a tablet: French for or.
        boolean capitals = tokens.at(first.next()).text().equals("OU")
                && (product.is(ProductForm.Trait.EYE) || product.is(ProductForm.Trait.DROPS)); // "1 OU 2 drops BID"
        boolean eyes = tokens.is(first.next(), "ou") && second != null && (capitals || unit(second.next()) == null)
                && !(product.is(ProductForm.Trait.ORAL_SOLID) && tokens.is(second.next(), "times", "time", "x"));
        if (between && second == null) {
            return null;
        }
        if (second == null || eyes) {
            return new Range(first.value(), first.value(), false, false, i, first.next());
        }
        boolean hyphenated = !between && tokens.is(first.next(), "-");
        return first.value().isAbove(second.value())
                ? new Range(second.value(), first.value(), !tokens.is(first.next(), "or", "ou"), hyphenated,
                        i, second.next())
                : new Range(first.value(), second.value(), false, hyphenated, i, second.next());
    }

    /** {@code 1 t} is a tablet when the product is one, or may be. */
    private boolean isTablet() {
        return product.isUnknown() || product.is(ProductForm.Trait.ORAL_SOLID);
    }

    /**
     * Reads a unit, with the words that may stand before it: {@code chewable tablets}, {@code mg}.
     *
     * @param i int position
     * @return Unit the unit, or {@code null}
     */
    Unit unit(int i) {
        // "tb" may be a tablespoon too, unless the product is a tablet
        boolean tablet = isTablet() && tokens.is(i, "t", "co")
                || product.is(ProductForm.Trait.ORAL_SOLID) && tokens.is(i, "tb");
        if (tablet && tokens.isNumber(i - 1)) {
            return new Unit(DoseUnit.TABLET, 1, i + 1);
        }
        int at = afterTestWords(i);
        int adjectives = 0;
        while (tokens.in(at, SigVocabulary.UNIT_ADJECTIVES) && adjectives < MAX_ADJECTIVES) {
            at++;
            adjectives++;
        }
        if (tokens.is(at, INJECTIONS) && tokens.isNumber(i - 1)) {
            return new Unit(DoseUnit.VIAL, 1, at + 1);                             // "1 injection monthly"
        }
        DoseUnit.Written written = DoseUnit.of(tokens.at(at).word());
        boolean powder = product.is(ProductForm.Trait.POWDER) && !product.is(ProductForm.Trait.ORAL_SOLID);
        boolean spoon = written != null && written.unit() == DoseUnit.MILLILITRE && written.scale() > 1
                && !product.is(ProductForm.Trait.LIQUID);
        if (powder && (spoon || tokens.is(at, "cap", "caps"))) {
            return new Unit(DoseUnit.SCOOP, 1, at + 1);                            // a tablespoon or a capful of powder
        }
        return written == null || adjectives > 0 && !written.unit().isCounted() ? null
                : new Unit(written.unit(), written.scale(), at + 1);
    }

    /** {@code blood glucose test strips}: the words before the strips. */
    private int afterTestWords(int i) {
        int at = tokens.skip(i, "blood", "glucose", "blood glucose", "blood sugar", "test", "ketone", "urine");
        return at > i && tokens.is(at, "strip", "strips", "lancet", "lancets") ? at : i;
    }

    /**
     * Whether a unit that is counted stands at a position.
     *
     * @param i int position
     * @return boolean {@code true} for tablets, puffs, drops and the like
     */
    boolean isCountedUnit(int i) {
        Unit unit = unit(i);
        return unit != null && unit.unit().isCounted();
    }
}
