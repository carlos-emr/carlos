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
 * Joins the strengths of a combination product where the direction writes them one after the other, so that they are
 * read as {@code 875/125 mg} is: {@code 875 mg / 125 mg}, {@code 5/10 mg}, {@code 1 inhalation of 200/6}.
 *
 * <p>Only the strength on record tells these apart from other numbers. {@code 5/10 mg} is half a milligram of most
 * products and {@code 50 mg - 100 mg} a range.
 *
 * @since 2026-12-23
 */
final class CombinedStrengths {

    /** More numbers than any product has ingredients: such a list is not looked at any further. */
    private static final int MOST_AMOUNTS = 8;

    /**
     * Amounts that stand together.
     *
     * @param amounts List of ExactAmount two or more numbers
     * @param unit    SigToken the unit of the last one, or {@code null} without a unit
     * @param each    boolean whether every number has the same unit
     * @param slashes boolean whether only slashes stand between them
     * @param next    int position after them
     */
    private record Group(List<ExactAmount> amounts, SigToken unit, boolean each, boolean slashes, int next) {
    }

    private final SigTokens tokens;
    private final ProductStrength strength;

    private CombinedStrengths(SigTokens tokens, ProductStrength strength) {
        this.tokens = tokens;
        this.strength = strength;
    }

    /**
     * Joins the strengths in a direction.
     *
     * @param tokens   SigTokens the direction
     * @param strength ProductStrength the strength on record
     * @return SigTokens the direction with every pair of strengths as one token and its unit
     */
    static SigTokens joined(SigTokens tokens, ProductStrength strength) {
        return new CombinedStrengths(tokens, strength).joined();
    }

    private SigTokens joined() {
        List<SigToken> read = new ArrayList<>(tokens.size());
        int i = 0;
        while (i < tokens.size()) {
            Group group = strengthAt(i);
            if (group == null) {
                read.add(tokens.at(i));
                i++;
                continue;
            }
            SigToken from = tokens.at(i);
            int end = tokens.at(group.next() - 1).end();
            read.add(new SigToken(SigToken.Kind.RATIO, tokens.text().substring(from.start(), end),
                    group.amounts().get(0) + "/" + group.amounts().get(1), null, from.start(), end, from.attached()));
            read.add(group.unit() != null ? group.unit() : new SigToken(SigToken.Kind.WORD, "",
                    strength.ingredients().getFirst().unit().symbol(), null, end, end, true));
            i = group.next();
        }
        return tokens.with(read);
    }

    private Group strengthAt(int i) {
        Group pair = explicitContainerPair(i);
        if (pair != null) {
            return pair;
        }
        Group candidate = group(i);
        return candidate != null && namesTheProduct(candidate, i) ? candidate : null;
    }

    /** Keep both amounts in {@code 1 vial (1 g/500 mg)} even when the selected product lists only one. */
    private Group explicitContainerPair(int i) {
        if (!tokens.is(i - 1, "(") || !tokens.is(i + 2, "/") || !tokens.is(i + 5, ")")
                || !isPlainNumber(i) || !isPlainNumber(i + 3)) {
            return null;
        }
        DoseUnit.Written container = DoseUnit.of(tokens.at(i - 2).word());
        if (container == null || container.unit() != DoseUnit.VIAL && container.unit() != DoseUnit.MILLILITRE) {
            return null;
        }
        DoseUnit.Written first = DoseUnit.of(tokens.at(i + 1).word());
        DoseUnit.Written second = DoseUnit.of(tokens.at(i + 4).word());
        if (first == null || second == null || !first.unit().isMass() || !second.unit().isMass()) {
            return null;
        }
        // The smaller mass unit keeps both numbers decimal in the slash-separated token.
        boolean useSecond = first.unit().inBaseUnits(ExactAmount.ONE)
                .isAbove(second.unit().inBaseUnits(ExactAmount.ONE));
        DoseUnit unit = useSecond ? second.unit() : first.unit();
        List<ExactAmount> amounts = List.of(first.unit().inUnitOf(tokens.at(i).value(), unit),
                second.unit().inUnitOf(tokens.at(i + 3).value(), unit));
        return new Group(amounts, tokens.at(useSecond ? i + 4 : i + 1), true, true, i + 5);
    }

    /** The numbers at a position with their units, or {@code null} when they are no group or are read as one anyway. */
    private Group group(int i) {
        SigToken token = tokens.at(i);
        if (token.word().indexOf('/') <= 0) {
            return separated(i);
        }
        List<ExactAmount> amounts = ProductStrength.numbersAt(token);
        SigToken unit = unitAt(i + 1);
        boolean readAnyway = amounts.size() == 2 && unit != null && token.kind() == SigToken.Kind.RATIO;
        return amounts.size() < 2 || readAnyway ? null
                : new Group(amounts, unit, false, true, unit == null ? i + 1 : i + 2);
    }

    /** {@code 875 mg / 125 mg}, {@code 50 mg - 12.5 mg}, {@code 5-325 mg}. */
    private Group separated(int i) {
        List<ExactAmount> amounts = new ArrayList<>();
        SigToken unit = null;
        boolean each = true;
        boolean slashes = true;
        int next = i;
        boolean more = isPlainNumber(i);
        while (more) {
            SigToken own = unitAt(next + 1);
            amounts.add(tokens.at(next).value());
            each = each && own != null;
            unit = own == null ? unit : own;
            next = own == null ? next + 1 : next + 2;
            more = tokens.is(next, "/", "-") && isPlainNumber(next + 1) && isSameUnit(unit, unitAt(next + 2))
                    && amounts.size() < MOST_AMOUNTS;
            slashes = slashes && (!more || tokens.is(next, "/"));
            next = more ? next + 1 : next;
        }
        boolean complete = amounts.size() > 1 && unitAt(next - 1) != null;
        return complete ? new Group(amounts, unit, each, slashes, next) : null;
    }

    private boolean isPlainNumber(int i) {
        return tokens.isNumber(i) && !tokens.at(i).value().isFraction();
    }

    private SigToken unitAt(int i) {
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i).word());
        return unit != null && unit.unit().isStrength() ? tokens.at(i) : null;
    }

    private static boolean isSameUnit(SigToken unit, SigToken other) {
        return unit == null || other == null || DoseUnit.of(unit.word()).equals(DoseUnit.of(other.word()));
    }

    private boolean namesTheProduct(Group group, int i) {
        boolean combination = strength.ingredients().size() > 1 && !strength.isNumberOnly()
                && strength.ingredients().getFirst().unit().isStrength();
        if (combination && isOnRecord(group)) {
            return group.unit() != null || !isLength(group);
        }
        if (combination && group.unit() == null) {
            return isStrengthOfAnother(group) && isBesideACount(i, group.next());
        }
        // "800 mg/160 mg" of a 400 mg/80 mg tablet, "one 80 mg/12.5 mg tablet" of an unknown product
        boolean pair = group.amounts().size() == 2 && group.slashes() && group.unit() != null;
        int before = tokens.is(i - 1, "x", "(", "of") ? i - 2 : i - 1;
        return pair && (combination || group.each() && tokens.isNumber(before));
    }

    /** Whether every amount is that of another ingredient. Of three or more ingredients two are enough. */
    private boolean isOnRecord(Group group) {
        List<ProductStrength.Ingredient> left = new ArrayList<>(strength.ingredients());
        for (ExactAmount amount : group.amounts()) {
            ProductStrength.Ingredient same = left.stream().filter(each -> isSame(each, amount, group.unit()))
                    .findFirst().orElse(null);
            if (same == null) {
                return false;
            }
            left.remove(same);
        }
        return group.amounts().size() == 2 || left.isEmpty();
    }

    /** {@code 50/500} of a tablet with 50 mg and 1000 mg: one amount fits, so the direction is for another strength. */
    private boolean isStrengthOfAnother(Group group) {
        long same = group.amounts().stream().filter(amount -> strength.ingredients().stream()
                .anyMatch(each -> isSame(each, amount, null))).count();
        return group.amounts().size() == 2 && same == 1 && !isLength(group);
    }

    /** {@code Janumet 50/500, 1 tab}, {@code 2 puffs (125/25)}. Elsewhere a pair may be a blood pressure or a date. */
    private boolean isBesideACount(int i, int next) {
        int after = tokens.skip(next, ":", ",", "-");
        int before = tokens.is(i - 1, "(", "of") ? i - 3 : i - 2;
        return isCount(after) || isCount(before);
    }

    /** {@code 1 tab}, {@code 1-2 tabs}. */
    private boolean isCount(int i) {
        int last = tokens.is(i + 1, "-", "to", "or") && tokens.isNumber(i + 2) ? i + 2 : i;
        DoseUnit.Written unit = tokens.isNumber(i) ? DoseUnit.of(tokens.at(last + 1).word()) : null;
        return unit != null && unit.unit().isCounted();
    }

    private boolean isSame(ProductStrength.Ingredient ingredient, ExactAmount amount, SigToken unit) {
        if (unit == null) {
            return ingredient.unit() == strength.ingredients().getFirst().unit()
                    && ingredient.amount().sameValue(amount);
        }
        DoseUnit written = DoseUnit.of(unit.word()).unit();
        return written.measuresSameAs(ingredient.unit())
                && written.inBaseUnits(amount).sameValue(ingredient.unit().inBaseUnits(ingredient.amount()));
    }

    /** {@code 5/7} is five days, also for a tablet with 7 mg and 5 mg. */
    private static boolean isLength(Group group) {
        return group.amounts().size() == 2 && Course.daysInPart(group.amounts().get(1).wholeValue()) > 0;
    }
}
