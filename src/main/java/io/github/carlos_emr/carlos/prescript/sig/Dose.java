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

/**
 * How much is taken at one time.
 *
 * @param min      ExactAmount smallest amount
 * @param max      ExactAmount largest amount; equal to {@code min} unless a range is written
 * @param unit     DoseUnit what the amount counts or measures
 * @param second   ExactAmount the second amount of a combination, 125 in {@code 875/125 mg}, or {@code null}
 * @param strength Strength the strength written beside a count, or {@code null}
 * @param reversed boolean whether the range was written from high to low, which is usually a typing mistake
 * @since 2026-12-22
 */
record Dose(ExactAmount min, ExactAmount max, DoseUnit unit, ExactAmount second, Strength strength, boolean reversed)
        implements SigPhrase {

    /** A bare number up to this one may count tablets, and doses of one drug seldom differ by more. */
    private static final ExactAmount FEW = ExactAmount.of(4);

    /** What the strength beside a count belongs to. */
    enum Scope {
        /** {@code 2 x 500 mg tabs}: to every unit. */
        EACH,
        /** {@code 500 mg (2 tabs)}: to the whole dose. */
        TOTAL,
        /**
         * {@code 1 tab daily. 50 mg in the morning and 50 mg at bedtime}: to the whole dose, if the product's own
         * strength confirms that both sentences are about the same dose.
         */
        RESTATED,
        /** {@code 2 tabs (500 mg)}: either; the product's own strength decides. */
        UNSAID
    }

    /**
     * A strength written beside a count.
     *
     * @param amount ExactAmount how much
     * @param second ExactAmount the second amount of a combination, or {@code null}
     * @param unit   DoseUnit in what
     * @param scope  Scope what it belongs to
     */
    record Strength(ExactAmount amount, ExactAmount second, DoseUnit unit, Scope scope) {
    }

    /**
     * A dose without a strength beside it.
     *
     * @param min      ExactAmount smallest amount
     * @param max      ExactAmount largest amount
     * @param unit     DoseUnit unit
     * @param reversed boolean whether the range was written from high to low
     * @return Dose the dose
     */
    static Dose of(ExactAmount min, ExactAmount max, DoseUnit unit, boolean reversed) {
        return new Dose(min, max, unit, null, null, reversed);
    }

    /**
     * A dose of a combination product, written with the amounts of two ingredients.
     *
     * @param first  ExactAmount amount of the first ingredient
     * @param second ExactAmount amount of the second ingredient
     * @param unit   DoseUnit unit of both
     * @return Dose the dose
     */
    static Dose ofCombination(ExactAmount first, ExactAmount second, DoseUnit unit) {
        return new Dose(first, first, unit, second, null, false);
    }

    /**
     * This bare number in the unit of the dose before it, when it is about as large:
     * {@code 5 mL in the morning and 5 at bedtime}. {@code 500 mg in the morning and 1 at bedtime} counts something
     * else.
     *
     * @param before Dose the dose before it
     * @return Dose the dose with that unit, or this dose
     */
    Dose inUnitOf(Dose before) {
        boolean measured = before.unit == DoseUnit.MILLILITRE || before.unit.isStrength() && min.isAbove(FEW);
        boolean alike = !max.isAbove(before.max.times(FEW)) && !before.max.isAbove(max.times(FEW));
        return unit == DoseUnit.UNSTATED && measured && alike ? of(min, max, before.unit, reversed) : this;
    }

    /**
     * This dose with a strength beside it.
     *
     * @param amount       ExactAmount how much
     * @param strengthUnit DoseUnit in what
     * @param scope        Scope what the strength belongs to
     * @return Dose the dose with its strength
     */
    Dose withStrength(ExactAmount amount, DoseUnit strengthUnit, Scope scope) {
        return new Dose(min, max, unit, second, new Strength(amount, null, strengthUnit, scope), reversed);
    }

    /**
     * This count with an amount of drug as the strength beside it.
     *
     * @param drug  Dose the amount, of one ingredient or of two
     * @param scope Scope what the strength belongs to
     * @return Dose the count with its strength
     */
    Dose withStrengthOf(Dose drug, Scope scope) {
        return new Dose(min, max, unit, second, new Strength(drug.max, drug.second, drug.unit, scope), reversed);
    }

    /**
     * Whether the direction says what one unit holds: {@code 2 x 500 mg}.
     *
     * @return boolean {@code true} when it does
     */
    boolean saysWhatEachUnitHolds() {
        return strength != null && strength.scope() == Scope.EACH;
    }

    /**
     * Whether a count of units may still be written beside this amount of drug.
     *
     * @return boolean {@code true} for {@code 500 mg} and {@code 2 x 500 mg}, {@code false} for {@code 2 tabs} and for
     *         {@code 500 mg (2 tabs)}
     */
    boolean awaitsCount() {
        return unit.isStrength() && (strength == null || strength.scope() == Scope.EACH);
    }

    /**
     * This count as what an amount written before it comes to: {@code 500 mg (2 tabs)}.
     *
     * @param whole Dose the amount written first, which is for the whole dose
     * @return Dose the count with its strength
     */
    Dose asCountOf(Dose whole) {
        return new Dose(min, max, unit, null, new Strength(whole.max, whole.second, whole.unit, Scope.TOTAL), reversed
                || whole.reversed && !whole.isPairOrRange());
    }

    /**
     * Whether this combination is another dose split into its two ingredients: {@code 97/103 mg} of {@code 200 mg}.
     *
     * @param whole Dose the other dose
     * @return boolean {@code true} when both ingredients add up to it
     */
    boolean isSplitOf(Dose whole) {
        return second != null && unit == whole.unit && max.plus(second).sameValue(whole.max);
    }

    /**
     * Makes an amount of drug written from high to low, {@code 100-50 mg}: the strengths of both ingredients or, for a
     * product with one ingredient, a range.
     *
     * @param high ExactAmount the first amount
     * @param low  ExactAmount the second, smaller amount
     * @param unit DoseUnit unit of both
     * @return Dose the dose
     */
    static Dose ofPairOrRange(ExactAmount high, ExactAmount low, DoseUnit unit) {
        return new Dose(high, high, unit, low, null, true);
    }

    /**
     * Whether this amount may be the strengths of both ingredients or a range.
     *
     * @return boolean {@code true} for {@code 100-50 mg}
     */
    boolean isPairOrRange() {
        return reversed && second != null;
    }

    /**
     * Reads {@link #isPairOrRange() such an amount} as a range.
     *
     * @return Dose the range from low to high
     */
    Dose asRange() {
        return of(second, max, unit, false);
    }

    /**
     * Whether this combination strength is named by the amount of one ingredient: {@code 49/51 mg} by {@code 49 mg}.
     *
     * @param part Dose the amount of one ingredient
     * @return boolean {@code true} when one of the two ingredients is that amount
     */
    boolean isNamedBy(Dose part) {
        return second != null && part.second == null && unit == part.unit && part.isFixed()
                && (max.sameValue(part.max) || second.sameValue(part.max));
    }

    /**
     * Whether this dose is one fixed amount.
     *
     * @return boolean {@code false} for a range
     */
    boolean isFixed() {
        return min.sameValue(max);
    }

    /**
     * Whether this count of units with their strength comes to an amount of drug: {@code 2 x 500 mg tabs} to
     * {@code 1000 mg}.
     *
     * @param whole Dose the amount of drug
     * @return boolean {@code true} when it does
     */
    boolean isMadeOf(Dose whole) {
        if (unit.isStrength()) {
            return holdsAsMuchAs(whole);
        }
        boolean each = strength != null && strength.scope() == Scope.EACH;
        return each && of(min.times(strength.amount()), max.times(strength.amount()), strength.unit(), false)
                .holdsAsMuchAs(whole);
    }

    /**
     * Whether another amount of drug is as much as this one: {@code 1 g} and {@code 2 x 500 mg}.
     *
     * @param other Dose dose to compare with
     * @return boolean {@code true} when both are strengths and both limits are equal
     */
    boolean holdsAsMuchAs(Dose other) {
        return unit.isStrength() && unit.measuresSameAs(other.unit) && second == null && other.second == null
                && unit.inBaseUnits(min).sameValue(other.unit.inBaseUnits(other.min))
                && unit.inBaseUnits(max).sameValue(other.unit.inBaseUnits(other.max));
    }

    /**
     * Whether another dose is the same amount, when a number without a unit counts what the other one names:
     * {@code 1 tab in the morning and 1 at bedtime}.
     *
     * @param other Dose dose to compare with
     * @return boolean {@code true} when both are equal
     */
    boolean isAsMany(Dose other) {
        boolean unsaid = unit == DoseUnit.UNSTATED && !other.unit.isStrength()
                || other.unit == DoseUnit.UNSTATED && !unit.isStrength();
        return sameAmount(other) || unsaid && min.sameValue(other.min) && max.sameValue(other.max);
    }

    /**
     * Whether another dose is the same amount of the same unit.
     *
     * @param other Dose dose to compare with
     * @return boolean {@code true} when both limits, and the second amounts of a combination, are equal
     */
    boolean sameAmount(Dose other) {
        boolean sameSecond = second == null || other.second == null ? second == other.second
                : second.sameValue(other.second);
        return unit == other.unit && min.sameValue(other.min) && max.sameValue(other.max) && sameSecond;
    }
}
