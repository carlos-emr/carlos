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
 * Reads what stands beside a dose to show how it is made up: {@code 2 tabs (250 mg x 2 = 500 mg)},
 * {@code 500 mg (2 tabs of 250 mg)}, {@code 2 (250 mg strength)}, {@code 1 tab (total dose 75 mg)}.
 *
 * <p>Such a remark is a sum, so it has to add up. Only a bracket, or the words after an equals sign, that hold
 * nothing else are read here; {@link DoseParser} reads an amount that stands alone in its bracket.
 *
 * @since 2026-12-23
 */
final class DoseSumParser {

    /** Words that link the parts of a sum and say nothing themselves. */
    private static final String[] LINKS = {"=", ":", "of", "the", "is", "as", "using", "use", "from", "given", "taken",
        "contains", "containing"};
    private static final String[] HOLDS = {"=", "is", "contains", "has"};

    private final SigTokens tokens;
    private final AmountParser amounts;

    /**
     * A sum that was read.
     *
     * @param dose  Dose the dose with what the sum says about it, or {@code null} when the sum does not add up
     * @param total boolean whether it says how much is taken in all
     * @param next  int position after the sum
     */
    record Sum(Dose dose, boolean total, int next) {
    }

    /**
     * One side of an equals sign; whatever it does not say is {@code null}.
     *
     * @param count  Dose how many units are taken
     * @param each   Dose what each unit holds
     * @param all    Dose what they hold together
     * @param stated boolean whether a word says so: {@code total dose 75 mg}
     * @param next   int position after it
     */
    private record Side(Dose count, Dose each, Dose all, boolean stated, int next) {
    }

    /**
     * Creates the reader for one direction.
     *
     * @param tokens  SigTokens the direction
     * @param amounts AmountParser reader for amounts and units
     */
    DoseSumParser(SigTokens tokens, AmountParser amounts) {
        this.tokens = tokens;
        this.amounts = amounts;
    }

    /**
     * Reads a dose that is written as a sum: {@code 250 mg x 2 = 500 mg}, {@code 2 tabs of 250 mg (500 mg)}.
     *
     * @param i int position of the first number
     * @return Sum the dose and the position after the sum, or after its first side when the sum does not add up;
     *         {@code null} when no sum stands there
     */
    Sum dose(int i) {
        Side side = tokens.isNumber(i) ? side(i, false) : null;
        if (side == null || side.count() == null || side.each() == null || !side.each().isFixed()
                || !tokens.is(side.next(), "=", "(")) {
            return null;
        }
        Dose taken = side.count().unit() == DoseUnit.UNSTATED ? product(side.count(), side.each(), 1) : side.count();
        Dose dose = taken.withStrength(side.each().max(), side.each().unit(), Dose.Scope.EACH);
        Sum sum = sum(dose, side.next(), 1);
        return sum == null || sum.dose() != null ? sum : new Sum(dose, false, side.next());
    }

    /**
     * Reads another product that is taken with a dose: {@code 25 mg tab to equal 75 mg}, {@code 2 x 25 mg}. What the
     * total leaves has to be what the dose holds.
     *
     * @param dose  Dose the dose
     * @param i     int position of the amount of the other product
     * @param daily boolean whether the total may be that of the day, which is not checked
     * @return Sum the dose with what is known about it, or {@code null} when no amount of drug stands there
     */
    Sum withOther(Dose dose, int i, boolean daily) {
        Side side = tokens.isNumber(i) ? side(i, false) : null;
        boolean several = side != null && side.count() != null && side.each() != null;
        Dose other = side == null ? null : several ? product(side.count(), side.each(), 1)
                : side.all() != null ? side.all() : side.each();
        if (other == null || !other.isFixed()) {
            return null;
        }
        Side total = total(side.next());
        Dose beside = dose.strength() != null ? dose : dose.withStrength(other.max(), other.unit(), Dose.Scope.BESIDE);
        if (total == null || daily) {
            return new Sum(beside, total != null, total == null ? side.next() : total.next());
        }
        DoseUnit unit = total.all().unit();
        ExactAmount rest = !unit.measuresSameAs(other.unit()) ? ExactAmount.ZERO : total.all().max()
                .plus(other.unit().inBaseUnits(other.max()).dividedBy(unit.inBaseUnits(ExactAmount.ONE)).times(-1));
        Side left = new Side(null, null, Dose.of(rest, rest, unit, false), false, total.next());
        Dose whole = rest.isAbove(ExactAmount.ZERO) ? new Facts(dose, List.of(left)).dose(1, false) : null;
        return new Sum(whole != null && dose.unit().isStrength() ? beside : whole, true, total.next());
    }

    /** {@code = 75 mg}, {@code total 75 mg}, {@code (75 mg total)}. */
    private Side total(int i) {
        boolean bracket = tokens.is(i, "(");
        boolean equals = tokens.is(bracket ? i + 1 : i, "=");
        Side side = bracket || equals ? side(i + 1, bracket) : tokens.is(i, "total") ? side(i, false) : null;
        boolean read = side != null && side.all() != null && (equals || side.stated())
                && (!bracket || tokens.is(side.next(), ")"));
        return read ? new Side(null, null, side.all(), true, bracket ? side.next() + 1 : side.next()) : null;
    }

    /**
     * Reads the sum beside a dose.
     *
     * @param dose  Dose the dose
     * @param i     int position of the opening bracket, the equals sign or the word {@code total}
     * @param times int how often a day the dose is taken when the sum stands after the schedule, otherwise 1: a total
     *              may then be that of the day
     * @return Sum the sum, or {@code null} when something else stands there
     */
    Sum sum(Dose dose, int i, int times) {
        boolean bracket = tokens.is(i, "(");
        boolean countable = dose.unit().isStrength() || dose.unit().isCounted() || dose.unit() == DoseUnit.UNSTATED;
        if (!bracket && !tokens.is(i, "=", "total") || !countable || dose.second() != null
                || dose.strength() != null && dose.strength().second() != null) {
            return null;
        }
        List<Side> sides = new ArrayList<>();
        int next = tokens.is(i, "total") ? i - 1 : i;
        do {
            Side side = side(next + 1, bracket);
            if (side == null) {
                return null;
            }
            sides.add(side);
            next = side.next();
        } while (tokens.is(next, "="));
        boolean total = sides.stream().anyMatch(side -> side.all() != null);
        // "2 tabs total 500 mg daily": the total of the day is that of the dose, so it has to be the same
        boolean ofDay = !bracket && tokens.is(i, "total") && (tokens.is(next, "daily", "everyday")
                || tokens.is(next, "/", "per", "a", "each", "every") && tokens.is(next + 1, "day"));
        Side only = sides.size() == 1 ? sides.getFirst() : null;
        // "(500 mg)" and "(2 tabs)" can mean several things and are no sum
        boolean equals = tokens.is(i, "=") || tokens.is(i + 1, "=");
        boolean alone = only != null && only.each() == null && !only.stated() && dose.strength() == null
                && (times > 1 || !equals);
        return alone || bracket && !tokens.is(next, ")") ? null
                : new Sum(new Facts(dose, sides).dose(times, !ofDay), total, bracket ? next + 1 : next);
    }

    // ---- one side

    private Side side(int i, boolean bracket) {
        int at = i;
        boolean each = false;
        boolean stated = false;
        while (!tokens.isNumber(at)) {
            boolean unit = amounts.isCountedUnit(at) && (each || tokens.is(at + 1, "strength"));
            boolean ofOne = unit || tokens.is(at, "each", "strength");
            boolean ofAll = tokens.is(at, "total", "dose");
            if (!ofOne && !ofAll && !tokens.is(at, LINKS)) {
                return null;
            }
            each |= ofOne;
            stated |= ofAll;
            at++;
        }
        AmountParser.Range number = amounts.range(at);
        AmountParser.Unit unit = amounts.unit(number.next());
        if (unit != null && unit.unit().isStrength()) {
            return strengthFirst(of(number, unit), unit.next(), each, stated, bracket);
        }
        return each || stated ? null : countFirst(number, unit);
    }

    /** {@code 250 mg tabs}, {@code 250 mg x 2}, {@code 500 mg total}, {@code 500 mg}. */
    private Side strengthFirst(Dose drug, int i, boolean each, boolean stated, boolean bracket) {
        boolean ofOne = each;
        boolean ofAll = stated;
        int next = i;
        if (tokens.is(next, "/", "per")) {
            DoseUnit.Written per = DoseUnit.of(tokens.at(next + 1).word());
            if (per == null && !each && tokens.is(next + 1, "day")) {
                return new Side(null, null, drug, ofAll, next);                    // "total 500 mg per day"
            }
            if (per == null || !per.unit().isCounted() && per.unit() != DoseUnit.DOSE) {
                return null;                                                       // "250 mg/5 mL", "25 mcg/hr"
            }
            ofAll |= per.unit() == DoseUnit.DOSE;
            ofOne |= per.unit() != DoseUnit.DOSE;
            next += 2;
        }
        AmountParser.Unit solid = amounts.unit(next);
        boolean named = solid != null && solid.unit().isCounted();
        ofOne |= named;
        next = named ? solid.next() : next;
        while (bracket && tokens.is(next, "each", "strength", "only", "total", "altogether", "dose", "in")) {
            ofOne |= tokens.is(next, "each", "strength");
            ofAll |= tokens.is(next, "total", "altogether", "dose");
            next++;
        }
        AmountParser.Range times = tokens.is(next, "x") && tokens.isNumber(next + 1) ? amounts.range(next + 1) : null;
        AmountParser.Unit taken = times == null ? null : amounts.unit(times.next());
        boolean counted = taken != null && taken.unit().isCounted();
        if (counted || times != null && tokens.is(times.next(), "(", ")", "=")) {
            DoseUnit unit = counted ? taken.unit() : named ? solid.unit() : DoseUnit.UNSTATED;
            return new Side(countOf(times, unit), drug, null, false, counted ? taken.next() : times.next());
        }
        return ofOne ? new Side(null, drug, null, false, next) : new Side(null, null, drug, ofAll, next);
    }

    /** {@code 2 tabs}, {@code 2 x 250 mg}, {@code 2 tabs of 250 mg}, {@code 1 tab = 250 mg}. */
    private Side countFirst(AmountParser.Range number, AmountParser.Unit unit) {
        if (unit != null && !unit.unit().isCounted()) {
            return null;
        }
        int next = unit == null ? number.next() : unit.next();
        boolean ofOne = unit != null && number.min().sameValue(ExactAmount.ONE)
                && number.max().sameValue(ExactAmount.ONE) && tokens.is(next, HOLDS);
        int at = ofOne ? next + 1 : tokens.skip(next, "x", "of", "the");
        AmountParser.Range amount = tokens.isNumber(at) ? amounts.range(at) : null;
        AmountParser.Unit drug = amount == null ? null : amounts.unit(amount.next());
        if (drug == null || !drug.unit().isStrength()) {
            return unit == null ? null : new Side(countOf(number, unit.unit()), null, null, false, next);
        }
        AmountParser.Unit solid = amounts.unit(drug.next());
        boolean named = solid != null && solid.unit().isCounted();
        if (unit == null && at == next && !named) {
            return null;                                                           // "2 250 mg"
        }
        DoseUnit taken = unit != null ? unit.unit() : named ? solid.unit() : DoseUnit.UNSTATED;
        return new Side(ofOne ? null : countOf(number, taken), of(amount, drug), null, false,
                tokens.skip(named ? solid.next() : drug.next(), "each"));
    }

    private static Dose of(AmountParser.Range range, AmountParser.Unit unit) {
        return Dose.of(range.min().times(unit.scale()), range.max().times(unit.scale()), unit.unit(), false);
    }

    private static Dose countOf(AmountParser.Range range, DoseUnit unit) {
        return Dose.of(range.min(), range.max(), unit, false);
    }

    /** What all units hold together when they are taken so many times. */
    private static Dose product(Dose count, Dose each, int times) {
        ExactAmount one = each.max().times(times);
        return Dose.of(count.min().times(one), count.max().times(one), each.unit(), false);
    }

    // ---- the whole sum

    /** What the dose and the sides of the sum say, as long as they agree. */
    private static final class Facts {

        private final Dose written;
        private Dose count;
        private Dose each;
        private Dose all;
        /** Whether a word calls the amount the total, which may include what is taken from another product. */
        private boolean stated;
        private boolean fits = true;

        Facts(Dose dose, List<Side> sides) {
            written = dose;
            if (dose.unit().isStrength()) {
                all = Dose.of(dose.min(), dose.max(), dose.unit(), false);
            } else {
                count = dose;
            }
            Dose.Strength held = dose.strength();
            Dose beside = held == null ? null : Dose.of(held.amount(), held.amount(), held.unit(), false);
            if (beside != null && held.scope() == Dose.Scope.EACH) {
                each = beside;
            } else if (beside != null && held.scope() != Dose.Scope.UNSAID && held.scope() != Dose.Scope.BESIDE) {
                addAll(beside, false);
            }
            sides.forEach(this::add);
            if (beside != null && held.scope() == Dose.Scope.UNSAID && !(all != null && all.holdsAsMuchAs(beside))) {
                addEach(beside);                                                   // "2 tabs 250 mg (500 mg)"
            }
        }

        private void add(Side side) {
            if (side.count() != null) {
                fits &= count == null || side.count().isAsMany(count);
                count = count == null || count.unit() == DoseUnit.UNSTATED ? side.count() : count;
            }
            if (side.each() != null) {
                addEach(side.each());
            }
            if (side.all() != null) {
                addAll(side.all(), side.stated());
            }
        }

        private void addEach(Dose held) {
            fits &= held.isFixed() && !held.max().isZero() && (each == null || each.holdsAsMuchAs(held));
            each = each == null ? held : each;
        }

        private void addAll(Dose held, boolean open) {
            fits &= all == null || all.holdsAsMuchAs(held) || open && isAbove(held, all);
            stated |= all == null && open;
            all = all == null ? held : all;
        }

        /**
         * The dose with what the sum says about it, or {@code null} when the parts do not come to the whole.
         *
         * @param times int how often a day the dose is taken, when the total may be that of the day
         * @param open  boolean whether a total that is called so may hold more than the dose
         */
        Dose dose(int times, boolean open) {
            if (!fits) {
                return null;
            }
            if (count == null) {
                return each == null ? written : ofUnits();
            }
            if (each == null) {
                return all == null ? count : count.withStrength(all.max(), all.unit(),
                        open && stated ? Dose.Scope.IN_ALL : Dose.Scope.TOTAL);
            }
            Dose product = product(count, each, 1);
            boolean whole = all == null || all.holdsAsMuchAs(product)
                    || all.holdsAsMuchAs(product(count, each, times)) || open && stated && isAbove(all, product);
            boolean unnamed = written.unit().isStrength() && count.unit() == DoseUnit.UNSTATED;
            return !whole ? null : (unnamed ? written : count).withStrength(each.max(), each.unit(),
                    Dose.Scope.EACH);
        }

        private static boolean isAbove(Dose more, Dose less) {
            return more.unit().measuresSameAs(less.unit())
                    && more.unit().inBaseUnits(more.max()).isAbove(less.unit().inBaseUnits(less.max()));
        }

        /** {@code 500 mg (250 mg tabs)}: the amount stays the dose, and has to come to whole tablets or quarters. */
        private Dose ofUnits() {
            boolean comparable = each.unit().measuresSameAs(written.unit());
            ExactAmount held = comparable ? each.unit().inBaseUnits(each.max())
                    .dividedBy(written.unit().inBaseUnits(ExactAmount.ONE)) : ExactAmount.ZERO;
            boolean parts = !held.isZero() && written.max().dividedBy(held).times(4).wholeValue() > 0;
            return parts ? written.withStrength(held, written.unit(), Dose.Scope.EACH) : null;
        }
    }
}
