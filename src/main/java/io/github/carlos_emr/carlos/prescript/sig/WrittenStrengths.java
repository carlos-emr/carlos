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

import java.util.ArrayList;
import java.util.List;

/**
 * Compares the strengths that a direction names with that of the product: {@code (250 mg/5 mL)}, {@code 1 500/125 tab},
 * {@code Strength: 500 mg}. Directions for another strength have a dose that was meant for that one.
 *
 * <p>This is the only place where they are compared, so that it does not matter which rule passes over the words.
 *
 * @since 2026-12-24
 */
final class WrittenStrengths {

    /** How far two strengths may lie apart: 10 g in 15 mL is 667 mg in each, 24/26 is 24.3 mg/25.7 mg. */
    private static final ExactAmount TOLERANCE = ExactAmount.fraction(1, 40);
    /** The volumes a strength is given for, when the card has only the amount: 125 mg may be in 1 mL or in 5 mL. */
    private static final List<ExactAmount> USUAL_VOLUMES =
            List.of(ExactAmount.ONE, ExactAmount.of(5), ExactAmount.of(15), ExactAmount.of(20), ExactAmount.of(30));

    private final SigTokens tokens;
    private final ProductStrength strength;
    private final boolean poured;
    private final boolean patch;

    private WrittenStrengths(SigTokens tokens, ProductStrength strength, ProductForm form) {
        this.tokens = tokens;
        this.strength = strength;
        this.poured = form.is(ProductForm.Trait.LIQUID) || form.is(ProductForm.Trait.DROPS)
                || strength.volume() != null;
        this.patch = form.is(ProductForm.Trait.PATCH) || strength.hourly();
    }

    /**
     * Whether a direction names the strength of another product.
     *
     * @param tokens   SigTokens the direction
     * @param strength ProductStrength the strength of the product
     * @param form     ProductForm its form
     * @return boolean {@code true} when one of the strengths in it is not that of the product
     */
    static boolean contradict(SigTokens tokens, ProductStrength strength, ProductForm form) {
        WrittenStrengths written = new WrittenStrengths(tokens, strength, form);
        for (int i = 0; !strength.ingredients().isEmpty() && !strength.isNumberOnly() && !tokens.isEnd(i); i++) {
            if (written.isOfAnother(i)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOfAnother(int i) {
        List<ExactAmount> amounts = new ArrayList<>();                             // in the common unit
        List<DoseUnit> units = new ArrayList<>();
        DoseUnit unit = null;
        int next = i;
        for (int at = i; !numbersAt(at).isEmpty(); at = next + 1) {
            DoseUnit.Written own = DoseUnit.of(tokens.at(at + 1).word());
            if (own == null || !own.unit().isStrength() || !strength.isComparableWith(own.unit())) {
                break;
            }
            unit = own.unit();
            for (ExactAmount number : numbersAt(at)) {
                amounts.add(own.unit().inBaseUnits(number));
                units.add(own.unit());
            }
            next = at + 2;
            if (!tokens.is(next, "/")) {
                break;
            }
        }
        if (unit != null && tokens.is(next, "/", "per")) {
            return isOtherConcentration(amounts, units, next + 1);
        }
        boolean label = unit != null && tokens.is(tokens.is(i - 1, ":") ? i - 2 : i - 1, "strength");
        if (label && amounts.size() == 1) {
            return !isHeld(amounts.getFirst(), units.getFirst(), ExactAmount.ONE);
        }
        boolean bare = unit == null && tokens.at(i).kind() == SigToken.Kind.RATIO;
        List<ExactAmount> pair = bare ? inUnitOfTheProduct(tokens.at(i).ratioParts()) : amounts;
        return pair.size() == 2 && (!bare || strength.ingredients().size() > 1)
                && isOtherPair(pair, bare ? null : units, i, bare ? i + 1 : next, label);
    }

    private List<ExactAmount> numbersAt(int i) {
        SigToken token = tokens.at(i);
        return token.isNumber() ? List.of(token.value())
                : token.kind() == SigToken.Kind.RATIO ? token.ratioParts() : List.of();
    }

    private List<ExactAmount> inUnitOfTheProduct(List<ExactAmount> parts) {
        return parts.stream().map(strength.ingredients().getFirst().unit()::inBaseUnits).toList();
    }

    /** A rate, per-unit strength or volume concentration named in the directions. */
    private boolean isOtherConcentration(List<ExactAmount> amounts, List<DoseUnit> units, int i) {
        boolean number = tokens.isNumber(i);
        int at = number ? i + 1 : i;
        ExactAmount denominator = number ? tokens.at(i).value() : ExactAmount.ONE;
        if (patch && tokens.in(at, SigVocabulary.HOUR_WORDS)) {
            // Check the time basis here. The dose resolver checks the amount for one or several patches.
            return !strength.hourly() || !strength.hours().sameValue(denominator);
        }
        DoseUnit.Written per = DoseUnit.of(tokens.at(at).word());
        if (per == null) {
            return false;
        }
        if (denominator.isZero()) {
            return true;
        }
        if (per.unit().isCounted() && strength.volume() == null) {
            // "500 mg/tab" describes one tablet. "500 mg/2 tabs" describes both, and "125 mg/0.5 tab" a half.
            for (int k = 0; k < amounts.size(); k++) {
                if (!isHeld(amounts.get(k), units.get(k), denominator)) {
                    return true;
                }
            }
            return false;
        }
        return poured && per.unit() == DoseUnit.MILLILITRE && isOtherVolume(amounts, units, denominator.times(per.scale()));
    }

    /** {@code 250 mg/5 mL} of a product with 125 mg in 5 mL. */
    private boolean isOtherVolume(List<ExactAmount> amounts, List<DoseUnit> units, ExactAmount volume) {
        for (int k = 0; k < amounts.size(); k++) {
            ExactAmount written = amounts.get(k);
            DoseUnit writtenUnit = units.get(k);
            if (written.isZero()) {
                return true;
            }
            boolean matches = strength.ingredients().stream()
                    .filter(each -> each.unit().measuresSameAs(writtenUnit))
                    .anyMatch(each -> {
                        ExactAmount own = each.unit().inBaseUnits(each.amount());
                        // so many mL hold what the card says
                        ExactAmount held = volume.times(own.dividedBy(written));
                        return strength.volume() != null ? isAbout(held, strength.volume())
                                : isAbout(held, volume)
                                || USUAL_VOLUMES.stream().anyMatch(usual -> isAbout(held, usual));
                    });
            if (!matches) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAbout(ExactAmount amount, ExactAmount other) {
        if (other.isZero()) {
            return amount.isZero();
        }
        ExactAmount ratio = amount.dividedBy(other);
        return !ratio.isAbove(ExactAmount.ONE.plus(TOLERANCE)) && !ExactAmount.ONE.isAbove(ratio.plus(TOLERANCE));
    }

    /**
     * {@code 1 tab (500/125)} of an 875 mg/125 mg tablet. {@code 1000/250 mg} of a 500 mg/125 mg tablet is a dose of
     * two. Elsewhere two numbers without a unit are a blood pressure or a date.
     */
    private boolean isOtherPair(List<ExactAmount> pair, List<DoseUnit> pairUnits, int i, int next, boolean label) {
        ExactAmount count = countBefore(tokens.is(i - 1, "(", "of") ? i - 1 : i);
        boolean beside = label || count != null || isCount(tokens.skip(next, ":", ",", "-")) || isCounted(next);
        boolean bare = next == i + 1;
        if (bare && (!beside || Course.daysInPart(pair.get(1).wholeValue()) > 0 && strength.volume() == null
                && !isHeld(pair.get(0), pairUnits == null ? null : pairUnits.get(0), ExactAmount.ONE))) {
            return false;                                                          // "1 tab 5/7": five days
        }
        for (ProductStrength.Ingredient first : strength.ingredients()) {
            if (pairUnits != null && !first.unit().measuresSameAs(pairUnits.get(0))) {
                continue;
            }
            for (ProductStrength.Ingredient second : strength.ingredients()) {
                if (pairUnits != null && !second.unit().measuresSameAs(pairUnits.get(1))) {
                    continue;
                }
                ExactAmount units = pair.get(0).dividedBy(first.unit().inBaseUnits(first.amount()));
                boolean both = first != second                                      // 24/26 is 24.3 mg/25.7 mg
                        && isAbout(pair.get(1).dividedBy(second.unit().inBaseUnits(second.amount())), units);
                if (both && (!beside || isAbout(units, ExactAmount.ONE) || count != null && isAbout(units, count))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean isHeld(ExactAmount amount, DoseUnit unit, ExactAmount units) {
        return strength.ingredients().stream()
                .filter(each -> unit == null || each.unit().measuresSameAs(unit))
                .anyMatch(each -> each.unit().inBaseUnits(each.amount()).times(units).sameValue(amount));
    }

    /** The count in {@code 1 tab (500/125)} and {@code 1 (500/125) tab}, or {@code null}. */
    private ExactAmount countBefore(int i) {
        return isCounted(i - 1) && tokens.isNumber(i - 2) ? tokens.at(i - 2).value()
                : tokens.isNumber(i - 1) ? tokens.at(i - 1).value() : null;
    }

    private boolean isCount(int i) {
        return tokens.isNumber(i) && isCounted(i + 1);
    }

    private boolean isCounted(int i) {
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i).word());
        return unit != null && unit.unit().isCounted();
    }
}
