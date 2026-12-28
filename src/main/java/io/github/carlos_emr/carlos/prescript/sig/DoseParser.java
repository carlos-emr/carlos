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

import io.github.carlos_emr.carlos.prescript.sig.Dose.Scope;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads how much is taken at one time, with the strength or the second wording beside it:
 * {@code 1-2 tabs}, {@code 500 mg (2 tabs)}, {@code 2 x 250 mg caps}, {@code 1 tab and a half}.
 *
 * <p>An amount that is not a dose is left alone: a dose per kilogram, a concentration such as
 * {@code 250 mg/5 mL} and a volume of water.
 *
 * @since 2026-12-22
 */
final class DoseParser {

    /** A larger number before {@code am} or {@code pm} is a time on the clock. */
    private static final ExactAmount MOST_AT_A_TIME = ExactAmount.of(4);
    /** More counts with a time than a day has hours: such a list is not read any further. */
    private static final int MOST_LISTED = 24;
    /** From this amount on, two numbers without a unit are the strengths of two ingredients: {@code 875/125 BID}. */
    private static final ExactAmount LEAST_COMBINED = ExactAmount.of(20);
    private static final String[] DRINKS = {"water", "fluid", "fluids", "juice", "milk"};
    private static final String[] LIQUID_MEASURES = {"spoon", "spoons", "spoonful", "spoonfuls",
            "spoonsful", "spoonsfuls",
            "syringe", "syringes", "measure", "measures"};

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final DoseSumParser sums;
    private final ScheduleParser schedules;
    private final SiteParser sites;
    private final CourseParser courses;
    private final boolean patch;
    private final boolean topical;
    private DoseUnit.Written[] unitBefore;

    /**
     * Reads doses of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param product   ProductForm the product's form
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param sites     SiteParser reader of its places
     * @param courses   CourseParser reader of its lengths
     */
    DoseParser(SigTokens tokens, ProductForm product, AmountParser amounts, DoseSumParser sums,
            ScheduleParser schedules, SiteParser sites, CourseParser courses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.sums = sums;
        this.schedules = schedules;
        this.sites = sites;
        this.courses = courses;
        this.patch = product.is(ProductForm.Trait.PATCH);
        this.topical = product.is(ProductForm.Trait.TOPICAL);
    }

    /**
     * Reads a dose with its unit.
     *
     * @param i int position
     * @return PhraseMatch the dose, or {@code null}
     */
    PhraseMatch<Dose> dose(int i) {
        AmountParser.Range count = amounts.range(i);
        if (count == null) {
            int size = tokens.skip(i, "a", "the");
            boolean ribbon = tokens.in(size, SigVocabulary.ROUGH_SIZES) && tokens.is(size + 1, "ribbon");
            return ribbon ? new PhraseMatch<>(Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.APPLICATION, false),
                    size + 2) : combinationStrength(i);                            // "a thin ribbon"
        }
        DoseSumParser.Sum whole = sums.dose(i);
        if (whole != null) {
            return new PhraseMatch<>(whole.dose(), whole.next());
        }
        PhraseMatch<Dose> found = combinationProduct(count);
        found = found == null ? ribbon(count) : found;
        found = found == null ? measuresOfLiquid(count) : found;
        found = found == null ? timesUnit(count) : found;
        found = found == null ? unitsOfStrength(count) : found;
        found = found == null ? amountAndUnit(count) : found;
        DoseSumParser.Sum sum = found == null ? null : sums.sum(found.phrase(), found.next(), 1);
        return sum == null || sum.dose() == null ? found : new PhraseMatch<>(sum.dose(), sum.next());
    }

    private static Dose of(AmountParser.Range range, DoseUnit unit, int scale) {
        return Dose.of(range.min().times(scale), range.max().times(scale), unit, range.reversed(), range.hyphenated());
    }

    /** {@code 875/125} without a unit, which is neither a date nor {@code 10/7} for ten days. */
    private List<ExactAmount> combinedStrengths(int i) {
        return tokens.at(i).kind() == SigToken.Kind.RATIO && courses.shortForm(i) == null
                ? tokens.at(i).ratioParts() : List.of();
    }

    /** {@code 875/125 mg}, {@code 5/325 mg tablet (1 tab)}: the strengths of both ingredients as the dose. */
    private PhraseMatch<Dose> combinationStrength(int i) {
        List<ExactAmount> parts = tokens.at(i).kind() == SigToken.Kind.RATIO ? tokens.at(i).ratioParts() : List.of();
        AmountParser.Unit unit = parts.size() == 2 ? amounts.unit(i + 1) : null;
        int next = unit == null || !unit.unit().isStrength() ? -1 : afterStrength(null, unit.next());
        if (next < 0) {
            return null;
        }
        next = amounts.isCountedUnit(next) ? amounts.unit(next).next() : next;
        Dose dose = Dose.ofCombination(parts.get(0), parts.get(1), unit.unit());
        PhraseMatch<Dose> counted = bracketed(dose, next);
        return counted == null ? new PhraseMatch<>(dose, next) : counted;
    }

    /**
     * {@code 2 250/50 inhalations}, {@code 2 (40/25 mg each) tablets}, {@code 2 x 10/325 mg}: the pair names the
     * product. {@code 1 3/2 tablet} is a slip.
     */
    private PhraseMatch<Dose> combinationProduct(AmountParser.Range count) {
        boolean bracket = tokens.is(count.next(), "(");
        int at = bracket || tokens.is(count.next(), "x") ? count.next() + 1 : count.next();
        List<ExactAmount> pair = tokens.at(at).kind() == SigToken.Kind.RATIO ? tokens.at(at).ratioParts() : List.of();
        AmountParser.Unit unit = amounts.unit(at + 1);
        boolean strength = unit != null && unit.unit().isStrength();
        boolean slip = !strength && pair.stream().noneMatch(part -> part.isAbove(ExactAmount.of(9)));
        int close = bracket && strength ? tokens.skip(unit.next(), "each") : -1;
        if (pair.isEmpty() || slip || bracket && !tokens.is(close, ")")) {
            return null;
        }
        AmountParser.Unit counted = unit;
        if (strength) {
            int countedAt = bracket ? close + 1 : unit.next();
            counted = amounts.unit(countedAt);
        }
        if (counted != null && counted.unit().isCounted()) {
            return new PhraseMatch<>(of(count, counted.unit(), 1), counted.next());
        }
        boolean whole = strength && !bracket && pair.size() == 2 && isPlainCount(count)
                && !isPerBodyOrTime(unit.next());
        if (!whole) {
            return null;
        }
        ExactAmount first = pair.getFirst();
        Dose dose = count.min().sameValue(count.max())
                ? Dose.ofCombination(first.times(count.max()), pair.getLast().times(count.max()), unit.unit())
                : Dose.of(first.times(count.min()), first.times(count.max()), unit.unit(), count.reversed());
        return new PhraseMatch<>(dose.withStrength(first, unit.unit(), Scope.EACH), unit.next());
    }

    /**
     * Whether a number before a strength is a count of units: {@code take two 500 mg}, {@code 2 x 500 mg}. After a name
     * or a day it belongs to that: {@code omega 3 1000 mg}, {@code day 2 250 mg}.
     */
    private boolean isPlainCount(AmountParser.Range count) {
        if (tokens.is(count.next(), "x", "of") || count.max().sameValue(ExactAmount.ONE)) {
            return true;
        }
        SigToken before = tokens.at(count.start() - 1);
        return !before.isWord() || before.is("then", "and", "or", "to")
                || SigVocabulary.METHODS.contains(before.word());
    }

    /** {@code 1 cm ribbon}, {@code 1/2 inch strip}: how long the ribbon of one application is. */
    private PhraseMatch<Dose> ribbon(AmountParser.Range count) {
        boolean measured = tokens.is(count.next(), "cm", "mm", "inch", "inches", "in");
        int at = measured || tokens.in(count.next(), SigVocabulary.ROUGH_SIZES) ? count.next() + 1 : count.next();
        if (!tokens.is(at, "ribbon", "ribbons") && !(measured && tokens.is(at, "strip", "strips"))) {
            return null;
        }
        return new PhraseMatch<>(measured ? Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.APPLICATION, false)
                : of(count, DoseUnit.APPLICATION, 1), at + 1);
    }

    /** {@code 2 x tablets}, {@code 1 x 1 tab}. In {@code 2 x 1 tab} the first number may say how often. */
    private PhraseMatch<Dose> timesUnit(AmountParser.Range count) {
        if (!tokens.is(count.next(), "x")) {
            return null;
        }
        AmountParser.Amount one = amounts.amount(count.next() + 1);
        boolean once = one != null && one.value().sameValue(ExactAmount.ONE) && !count.reversed()
                && count.min().sameValue(ExactAmount.ONE) && count.max().sameValue(ExactAmount.ONE);
        AmountParser.Unit unit = amounts.unit(once ? one.next() : count.next() + 1);
        boolean spoon = unit != null && unit.unit() == DoseUnit.MILLILITRE && unit.scale() > 1;
        return unit == null || !unit.unit().isCounted() && !spoon ? null
                : new PhraseMatch<>(of(count, unit.unit(), unit.scale()), unit.next());
    }

    /** {@code three 5 mL spoonfuls}, {@code 2 x 5 mL}. */
    private PhraseMatch<Dose> measuresOfLiquid(AmountParser.Range count) {
        boolean times = tokens.is(count.next(), "x");
        AmountParser.Amount each = amounts.amount(times ? count.next() + 1 : count.next());
        AmountParser.Unit unit = each == null ? null : amounts.unit(each.next());
        if (unit == null || unit.unit() != DoseUnit.MILLILITRE) {
            return null;
        }
        boolean measure = tokens.is(unit.next(), LIQUID_MEASURES);
        ExactAmount volume = each.value().times(unit.scale());
        return !measure && !times
                ? null : new PhraseMatch<>(Dose.of(count.min().times(volume), count.max().times(volume),
                DoseUnit.MILLILITRE, count.reversed()), measure ? unit.next() + 1 : unit.next());
    }

    /**
     * {@code 2 x 500 mg tabs}, {@code 1 (500 mg) tablet}, {@code half of a 50 mg tablet},
     * {@code 2 x 60 mg}, {@code two 500 mg}.
     */
    private PhraseMatch<Dose> unitsOfStrength(AmountParser.Range count) {
        boolean part = ExactAmount.ONE.isAbove(count.max());
        boolean of = tokens.is(count.next(), "of") || part && tokens.is(count.next(), "a", "an", "the");
        boolean times = tokens.is(count.next(), "x") || of;
        int at = tokens.skip(count.next(), of
                ? new String[] {"of", "a", "an", "the", "one", "your"} : new String[] {"x"});
        boolean bracket = tokens.is(at, "(");
        AmountParser.Amount each = amounts.amount(bracket ? at + 1 : at);
        AmountParser.Unit strength = each == null ? null : amounts.unit(each.next());
        if (strength == null || !strength.unit().isStrength()) {
            return null;
        }
        int next = afterProductUnit(strength.next());
        next = bracket ? tokens.skip(next, "each") : next;
        if (bracket && !tokens.is(next, ")")) {
            return null;
        }
        next = bracket ? next + 1 : next;
        AmountParser.Unit unit = amounts.unit(next);
        ExactAmount amount = each.value().times(strength.scale());
        if (unit != null && unit.unit().isCounted()) {
            return new PhraseMatch<>(of(count, unit.unit(), 1).withStrength(amount, strength.unit(), Scope.EACH),
                    unit.next());
        }
        // "2 500 mg" leaves the word "tablets" out, so 500 mg has to be the product's strength. In "10 20 mg" the word
        // "to" may be missing. Package weights like "4 90 g" are never tablets.
        boolean range = !times && !count.max().sameValue(ExactAmount.ONE) && each.value().isAbove(count.max())
                && !each.value().isAbove(count.max().times(2));
        boolean bulkGrams = !times && strength.unit() == DoseUnit.GRAM
                && (topical || amount.isAbove(ExactAmount.of(2)));
        if (bracket || range || bulkGrams || isPerBodyOrTime(next) || !isPlainCount(count)) {
            return null;
        }
        return new PhraseMatch<>(times ? ofUnits(count, amount, strength.unit())
                : of(count, DoseUnit.TABLET, 1).withStrength(amount, strength.unit(), Scope.EACH), next);
    }

    /** {@code 2 x 500 mg}: the whole amount of drug, with what each unit holds beside it. */
    private static Dose ofUnits(AmountParser.Range count, ExactAmount each, DoseUnit eachUnit) {
        return Dose.of(count.min().times(each), count.max().times(each), eachUnit, count.reversed())
                .withStrength(each, eachUnit, Scope.EACH);
    }

    /**
     * Reads the strengths of a combination product beside a count: {@code 160 mcg / 4.5 mcg},
     * {@code 75 mg/50 mg/100 mg}.
     *
     * @param i int position
     * @return PhraseMatch the first strength, which ends after the last one, or {@code null}
     */
    PhraseMatch<Dose> strengths(int i) {
        PhraseMatch<Dose> first = strength(i);
        int count = 0;
        int next = i;
        for (PhraseMatch<Dose> more = first; more != null; more = tokens.is(next, "/") ? strength(next + 1) : null) {
            next = more.next();
            count++;
        }
        if (count < 2 || tokens.is(next, "/", "per")) {
            return null;
        }
        return new PhraseMatch<>(first.phrase(), amounts.isCountedUnit(next) ? amounts.unit(next).next() : next);
    }

    private PhraseMatch<Dose> strength(int i) {
        AmountParser.Amount amount = amounts.amount(i);
        AmountParser.Unit unit = amount == null ? null : amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return null;
        }
        ExactAmount held = amount.value().times(unit.scale());
        return new PhraseMatch<>(Dose.of(held, held, unit.unit(), false), unit.next());
    }

    private PhraseMatch<Dose> amountAndUnit(AmountParser.Range range) {
        AmountParser.Unit unit = amounts.unit(range.next());
        if (unit == null || unit.unit() == DoseUnit.DOSE) {
            return null;
        }
        if (!unit.unit().isStrength() && isPerBodyOrTime(unit.next())) {
            return null;                                                           // "30 mL per square metre"
        }
        int drink = tokens.is(unit.next(), "of") ? unit.next() + 1 : unit.next();
        if (unit.unit() == DoseUnit.MILLILITRE && tokens.is(drink, DRINKS)) {
            return null;
        }
        boolean pair = range.hyphenated() && range.reversed() && unit.unit().isStrength()
                && unit.unit() != DoseUnit.GRAM && unit.unit() != DoseUnit.INTERNATIONAL_UNIT;
        Dose dose = pair ? Dose.ofPairOrRange(range.max().times(unit.scale()), range.min().times(unit.scale()),
                unit.unit()) : of(range, unit.unit(), unit.scale());               // "100-50 mcg"
        int next = unit.next();
        if (unit.unit().isStrength()) {
            Dose both = secondIngredient(dose, next);
            dose = both == null ? dose : both;
            next = afterStrength(dose, next);
            if (next < 0) {
                return null;
            }
            PhraseMatch<Dose> counted = next > unit.next() ? countInBrackets(dose, next) : null;
            if (counted != null) {
                return counted;                                                    // "100 mg/tab (2 tabs)"
            }
            next = amounts.isCountedUnit(next) ? amounts.unit(next).next() : next;  // "500 mg tablet"
            if (patch && dose.isFixed() && next > unit.next()) {
                // "25 mcg/hr", "25 mcg patch": what a patch gives off, not an amount that is swallowed
                dose = dose.withStrength(dose.max(), dose.unit(), Scope.EACH);
            }
        }
        PhraseMatch<Dose> whole = alternative(dose, next);
        whole = whole == null ? andAPart(dose, next) : whole;
        whole = whole == null ? bracketed(dose, next) : whole;
        return whole == null ? new PhraseMatch<>(dose, next) : whole;
    }

    // ---- what may follow a strength

    /**
     * {@code 50 mg/200 mcg}, {@code 10 mg/20 mg}: the amounts of both ingredients, or {@code null}. Of a product with
     * one ingredient they are two doses.
     */
    private Dose secondIngredient(Dose first, int i) {
        boolean slash = first.isFixed() && tokens.is(i, "/") && tokens.at(i).attached() && tokens.isNumber(i + 1);
        AmountParser.Unit unit = slash ? amounts.unit(i + 2) : null;
        if (unit == null || !unit.unit().isStrength() || !unit.unit().measuresSameAs(first.unit())) {
            return null;
        }
        ExactAmount second = unit.unit().inBaseUnits(tokens.at(i + 1).value().times(unit.scale()));
        ExactAmount inFirstUnit = second.dividedBy(first.unit().inBaseUnits(ExactAmount.ONE));
        return Dose.ofPairOrRange(first.max(), inFirstUnit, first.unit());
    }

    /** {@code 10 mg/g}, {@code 10 mg per 1 g}: the strength of a cream. The position after it, or -1. */
    private int afterGram(int i) {
        int one = tokens.isNumber(i + 1) && tokens.at(i + 1).value().sameValue(ExactAmount.ONE) ? i + 2 : i + 1;
        AmountParser.Unit unit = tokens.is(i, "/", "per") ? amounts.unit(one) : null;
        return unit != null && unit.unit() == DoseUnit.GRAM ? unit.next() : -1;
    }

    /** The position after a strength's own additions, or -1 when the amount is no dose. */
    private int afterStrength(Dose dose, int i) {
        if (afterGram(i) > 0) {
            return -1;
        }
        int next = i;
        boolean second = tokens.is(next, "/", "-") && tokens.at(next).attached() && tokens.isNumber(next + 1);
        AmountParser.Unit unit = second ? amounts.unit(next + 2) : null;
        boolean range = unit != null && dose != null && tokens.is(next, "-") && unit.unit().measuresSameAs(dose.unit())
                && unit.unit().inUnitOf(tokens.at(next + 1).value(), dose.unit()).isAbove(dose.max());
        if (unit != null && unit.unit().isStrength() && !range) {
            next = unit.next();                                              // "500 mg/125 mg", but not "160 mg-320 mg"
        }
        if (isPerBodyOrTime(next)) {
            return -1;
        }
        int after = afterProductUnit(next);
        DoseUnit.Written product = after > next ? DoseUnit.of(tokens.at(after - 1).word()) : null;
        return product != null && product.unit() == DoseUnit.MILLILITRE ? -1 : after;  // "250 mg/5 mL"
    }

    /**
     * {@code mg/kg}, {@code mg/m2}, {@code mcg/min}: the amount still has to be multiplied by
     * a weight, an area or a time.
     */
    private boolean isPerBodyOrTime(int i) {
        if (!tokens.is(i, "/", "per")) {
            return false;
        }
        boolean area = tokens.is(i + 1, "m") && tokens.is(i + 2, "2") || isOfTheBody(i + 1);
        boolean time = tokens.is(i + 1, "min", "minute", "minutes") || tokens.in(i + 1, SigVocabulary.HOUR_WORDS)
                && !patch && !tokens.is(i + 2, "patch", "patches", "transdermal");
        return area || time;
    }

    /** {@code kg}, {@code 10 kg}, {@code m2}, {@code square metre}: what a dose per weight or area is for. */
    boolean isOfTheBody(int i) {
        int at = tokens.isNumber(i) ? i + 1 : i;
        if (tokens.is(at, "square", "sq")) {
            int meter = tokens.is(at + 1, ".") ? at + 2 : at + 1;
            return tokens.is(meter, "m", "meter", "meters", "metre", "metres");
        }
        return tokens.is(at, "m2", "m\u00b2", "kg", "kilogram", "kilograms", "kilo", "lb",
                "lbs", "pound", "pounds");
    }

    /** {@code /tab}, {@code /5 mL}, {@code per puff}: the position after words that describe the product. */
    private int afterProductUnit(int i) {
        if (!tokens.is(i, "/", "per")) {
            return i;
        }
        AmountParser.Amount per = amounts.amount(i + 1);
        int at = per == null ? i + 1 : per.next();
        DoseUnit.Written unit = DoseUnit.of(tokens.at(at).word());
        // "200/5 mcg/2 puffs BID": more than one counted unit is the dose, not a part of the strength.
        boolean several = per != null && per.value().isAbove(ExactAmount.ONE) && unit != null && unit.unit().isCounted()
                && unit.unit() != DoseUnit.MILLILITRE;
        boolean product = unit != null && !unit.unit().isStrength() && !several;
        // A numbered release period belongs to a patch. Elsewhere "150 mg/12h" can be a schedule.
        boolean rate = tokens.in(at, SigVocabulary.HOUR_WORDS) && (patch || per == null && tokens.is(i, "/"));
        return product || rate ? at + 1 : i;
    }

    /** Each tablet holds the stated amount in "500 mg/tab (2 tabs)". In "50 mcg/hr (2 patches)" it is the total. */
    private PhraseMatch<Dose> countInBrackets(Dose strength, int i) {
        AmountParser.Range count = tokens.is(i, "(") ? amounts.range(i + 1) : null;
        AmountParser.Unit unit = count == null ? null : amounts.unit(count.next());
        if (unit == null || !unit.unit().isCounted() || !tokens.is(unit.next(), ")")) {
            return null;
        }
        Scope scope = DoseUnit.isFormInAStrength(tokens.at(i - 1).word()) ? Scope.EACH : Scope.TOTAL;
        return new PhraseMatch<>(of(count, unit.unit(), 1).withStrengthOf(strength, scope), unit.next() + 1);
    }

    // ---- what may follow any amount

    /** {@code 1 tab or 2 tabs} or {@code 1 tab or 1/2 tab}: a range in either order when joined by {@code or}. */
    private PhraseMatch<Dose> alternative(Dose dose, int next) {
        AmountParser.Range second = tokens.is(next, "or", "to", "-") ? amounts.range(next + 1) : null;
        AmountParser.Unit unit = second == null ? null : amounts.unit(second.next());
        if (unit == null || !unit.unit().measuresSameAs(dose.unit())) {
            return null;
        }
        ExactAmount high = unit.unit().inUnitOf(second.max().times(unit.scale()), dose.unit());  // "500 mg to 1 g"
        boolean descending = dose.min().isAbove(high);
        boolean reversed = descending && !tokens.is(next, "or", "ou");
        return new PhraseMatch<>(
                Dose.of(descending ? high : dose.min(), descending ? dose.min() : high, dose.unit(), reversed,
                        tokens.is(next, "-")),
                unit.next());
    }

    /** {@code 1 tab and a half}, {@code 2 tabs and 1/2 tab}. */
    private PhraseMatch<Dose> andAPart(Dose dose, int next) {
        AmountParser.Amount part = dose.unit().isCounted() && tokens.is(next, "and", "&", "+")
                ? amounts.amount(next + 1) : null;
        AmountParser.Unit unit = part == null ? null : amounts.unit(part.next());
        if (part == null || unit != null && unit.unit() != dose.unit()) {
            return null;
        }
        if (unit != null && tokens.is(unit.next(), "together")) {                // "2 pink tabs + 1 white tab together"
            return new PhraseMatch<>(Dose.of(dose.min().plus(part.value()), dose.max().plus(part.value()), dose.unit(),
                    dose.reversed()), unit.next() + 1);
        }
        if (part.value().compareValueTo(ExactAmount.ONE) >= 0) {
            return null;
        }
        int end = unit == null ? part.next() : unit.next();
        PhraseMatch<Schedule> schedule = schedules.schedule(end);
        // "1 tab and 1/2 at bedtime" may be a second dose at another time; "a tablet and a half at bedtime" is one.
        boolean second = schedule != null && schedule.phrase().isMoments()
                && !tokens.at(next + 1).text().regionMatches(true, 0, "a ", 0, 2);
        boolean ends = unit != null || schedule != null || sites.route(end) != null || tokens.isEnd(end)
                || tokens.is(end, ",", "x", "for", "(");
        return ends && !second ? new PhraseMatch<>(Dose.of(dose.min().plus(part.value()), dose.max().plus(part.value()),
                dose.unit(), dose.reversed()), end) : null;
    }

    /** {@code (2 tabs)}, {@code (1 spray each nostril)}, {@code (500 mg)}, or a sum, after an amount. */
    private PhraseMatch<Dose> bracketed(Dose dose, int next) {
        DoseSumParser.Sum sum = sums.sum(dose, next, 1);
        if (sum != null) {
            return sum.dose() == null ? null : new PhraseMatch<>(sum.dose(), sum.next());
        }
        boolean bracket = tokens.is(next, "(");
        PhraseMatch<Dose> times = bracket ? timesInBrackets(dose, next + 1) : null;
        if (times != null) {
            return times;
        }
        PhraseMatch<Dose> parts = bracket && dose.unit().isStrength() ? combinationStrength(next + 1) : null;
        if (parts != null && tokens.is(parts.next(), ")") && parts.phrase().isSplitOf(dose)) {
            return new PhraseMatch<>(dose, parts.next() + 1);                      // "200 mg (97/103 mg)"
        }
        int start = bracket && tokens.is(next + 1, "=") ? next + 2 : next + 1;
        boolean equals = tokens.is(start - 1, "=");
        AmountParser.Range range = bracket || equals ? amounts.range(start) : null;
        AmountParser.Unit unit = range == null ? null : amounts.unit(range.next());
        if (unit == null || unit.unit() == DoseUnit.DOSE || concentration(start) > 0
                || dose.unit() == DoseUnit.GRAM && topical) {
            return null;                                                           // "10 mL (125 mg/5 mL)", "15 g (2 pumps)"
        }
        Dose second = of(range, unit.unit(), unit.scale());
        if (second.unit() == dose.unit()) {
            return bracket ? sameUnitInBrackets(dose, second, unit.next()) : null;
        }
        int end = tokens.skip(afterProductUnit(unit.next()), ".");                 // "(500 mg.)"
        boolean closes = !bracket || tokens.is(end, ")");
        boolean sameKind = second.unit().isStrength() == dose.unit().isStrength()
                && (second.unit() == DoseUnit.MILLILITRE) == (dose.unit() == DoseUnit.MILLILITRE);
        if (!closes || sameKind) {
            return null;
        }
        // The count is the dose whichever was written first; the strength is checked against the product. After
        // "2 tabs =" it is that of both.
        Dose counted = dose.unit().isStrength() ? second.asCountOf(dose)
                : dose.withStrength(second.max(), second.unit(), equals ? Scope.TOTAL : Scope.UNSAID);
        return new PhraseMatch<>(counted, bracket ? end + 1 : end);
    }

    /**
     * {@code 10 mg (5 mg x 2)}, {@code 2 tabs (1 tab x 2)}, {@code 1 tab (x 1)}: the dose again, as so many times a
     * part of it.
     *
     * @param dose Dose the dose before the bracket
     * @param i    int position after the opening bracket
     * @return PhraseMatch of the dose and the position after the bracket, or {@code null}
     */
    PhraseMatch<Dose> timesInBrackets(Dose dose, int i) {
        AmountParser.Amount part = amounts.amount(i);
        AmountParser.Unit unit = part == null ? null : amounts.unit(part.next());
        int at = unit == null ? i : tokens.skip(unit.next(), ",");
        int times = tokens.is(at, "x") ? tokens.at(at + 1).wholeValue() : 0;
        int close = amounts.isCountedUnit(at + 2) ? amounts.unit(at + 2).next() : at + 2;
        // "(10 mg x 1, xyzzy)"
        close = tokens.is(close, ",") && !SigVocabulary.hasMeaning(tokens.at(close + 1).word())
                && tokens.isWord(close + 1) ? close + 2 : close;
        if (times < 1 || !tokens.is(close, ")") || !dose.isFixed() || dose.second() != null) {
            return null;
        }
        if (unit == null) {
            return times == 1 && part == null ? new PhraseMatch<>(dose, close + 1) : null;
        }
        ExactAmount each = part.value().times(unit.scale());
        boolean again = unit.unit().equals(dose.unit()) && each.times(times).sameValue(dose.max());
        // "2 tabs (500 mg x 2)"
        boolean counted = isCount(dose) && unit.unit().isStrength()
                && dose.max().sameValue(ExactAmount.of(times));
        boolean divided = counted || again && times > 1 && dose.unit().isStrength();
        return again || counted ? new PhraseMatch<>(divided && dose.strength() == null
                ? dose.withStrength(each, unit.unit(), Scope.EACH) : dose, close + 1) : null;
    }

    /**
     * {@code 1 tab BID (1 tab x 2)}, {@code 10 mg daily (10 mg x 1)}: the dose and how often it is taken, again.
     *
     * @param dose  Dose the dose, or {@code null}
     * @param often Schedule its schedule, or {@code null}
     * @param i     int position after the opening bracket
     * @return int position after the bracket, or -1
     */
    int scheduleInBrackets(Dose dose, Schedule often, int i) {
        PhraseMatch<Dose> times = dose == null || often == null ? null : timesInBrackets(dose, i);
        if (times != null) {
            return times.next();
        }
        PhraseMatch<Dose> again = dose == null || often == null || often.days() != 1 || !tokens.isNumber(i)
                ? null : dose(i);
        boolean restated = again != null && again.phrase().sameAmount(dose) && tokens.is(again.next(), "x")
                && tokens.at(again.next() + 1).wholeValue() == often.times() && tokens.is(again.next() + 2, ")");
        return restated ? again.next() + 3 : -1;
    }

    private PhraseMatch<Dose> sameUnitInBrackets(Dose dose, Dose second, int next) {
        if (tokens.is(next, ")") && second.max().sameValue(dose.max())) {
            return new PhraseMatch<>(dose, next + 1);
        }
        // "2 sprays (1 spray in each nostril)": the smaller amount goes into each place, which is read next.
        PhraseMatch<Site> each = sites.site(next);
        boolean shared = each != null && each.phrase().places() > 0
                && second.max().times(each.phrase().places()).sameValue(dose.max());
        return shared ? new PhraseMatch<>(second, next) : null;
    }

    private static boolean isCount(Dose dose) {
        return dose.unit().isCounted() || dose.unit() == DoseUnit.UNSTATED;
    }

    /** {@code 2 (500 mg) BID}, {@code 1 (one tablet) daily}: the bracket says that the number counts tablets. */
    private PhraseMatch<Dose> confirmedCount(Dose count, int next) {
        AmountParser.Range again = tokens.is(next, "(") ? amounts.range(next + 1) : null;
        AmountParser.Unit unit = again == null ? null : amounts.unit(again.next());
        if (unit != null && !unit.unit().isStrength() && tokens.is(unit.next(), ")")) {
            boolean same = again.min().sameValue(count.min()) && again.max().sameValue(count.max());
            return same ? new PhraseMatch<>(of(again, unit.unit(), unit.scale()), unit.next() + 1) : null;
        }
        PhraseMatch<Dose> both = tokens.is(next, "(") ? combinationStrength(next + 1) : null;
        if (both != null && tokens.is(both.next(), ")")) {
            return new PhraseMatch<>(count.withStrengthOf(both.phrase(), Scope.UNSAID), both.next() + 1);
        }
        PhraseMatch<Dose> found = tokens.is(next, "(", "=", "total") ? bracketed(count, next) : null;
        return found != null && found.phrase().strength() != null ? found : null;
    }

    /**
     * Reads a number of units that are not named, where the words after it show it is a dose:
     * {@code Take 1 BID}, {@code 2 at bedtime}, {@code 2 (500 mg)}.
     *
     * @param i int position
     * @return PhraseMatch the dose, or {@code null}
     */
    PhraseMatch<Dose> bareDose(int i) {
        if (isPrecededByNonDoseLabel(i)) {
            return null;                                                           // "cycle 1", "day -3 to -1", "DOL 1 and 2"
        }
        AmountParser.Range count = courses.shortForm(i) != null ? null : amounts.range(i);
        List<ExactAmount> parts = count == null || !count.reversed() ? combinedStrengths(i)
                : List.of(count.max(), count.min());                               // "875-125 BID"
        boolean combined = parts.size() == 2 && parts.stream().noneMatch(LEAST_COMBINED::isAbove);
        if (count == null && !combined) {
            return null;                                                           // "3/7" is three days
        }
        int at = count == null ? i + 1 : count.next();
        if (isBareNumberInSeries(i, at)) {
            return null;
        }
        at = tokens.is(at, "of") && tokens.is(at + 1, "these", "them") ? at + 2 : at;
        PhraseMatch<Dose> confirmed = count == null ? null : confirmedCount(of(count, DoseUnit.UNSTATED, 1), at);
        if (confirmed != null) {
            return confirmed;
        }
        if (!isValidBareDoseTail(at)) {
            return null;
        }
        Dose dose = combined
                ? Dose.ofCombination(parts.getFirst(), parts.getLast(), DoseUnit.MILLIGRAM)
                : inSpoons(count, i);
        return new PhraseMatch<>(dose, at);
    }

    private boolean isPrecededByNonDoseLabel(int i) {
        return tokens.is(i - 1, "cycle", "cycles", "course", "courses", "regimen", "day", "days", "week", "weeks",
                "month", "months", "step", "stage", "phase", "line", "arm", "lot", "batch", "?", "#")
                || tokens.is(i - 1, "-") && tokens.is(i - 2, "to", "day", "days", "week", "weeks", "from", ",")
                || tokens.is(i - 1, "and") && tokens.isNumber(i - 2)
                        && (tokens.isWord(i - 3) || tokens.is(i - 3, ","));
    }

    private boolean isBareNumberInSeries(int i, int at) {
        if (tokens.is(i - 1, ",") && tokens.isNumber(i - 2)
                && (tokens.at(i - 2).value().isZero()
                        || tokens.is(i - 3, "course", "courses", "cycle", "cycles", "day", "days", "week", "weeks",
                                "month", "months", "w"))) {
            return true;                                                           // "w 0, 2, 6 weeks", "courses 1, 3 and 5"
        }
        int afterAnd = tokens.is(at, "and") ? tokens.skip(at + 1, "on") : -1;
        return afterAnd > 0 && !tokens.in(i - 1, SigVocabulary.METHODS)
                && tokens.is(afterAnd, "day", "days") && tokens.isNumber(afterAnd + 1); // "1 and day 15"
    }

    private boolean isValidBareDoseTail(int at) {
        if (tokens.is(at, ",") && amounts.unit(at + 1) != null) {
            return false;                                                          // "8,MG,ONCE" is a comma-separated strength
        }
        if (tokens.is(at, "/") && SigVocabulary.DAYS_IN.containsKey(tokens.at(at + 1).word())) {
            return false;                                                          // "1/week" is a frequency, not a dose
        }
        boolean ends = tokens.isEnd(at) || tokens.is(at, ".", ",", "\n", ";", "and", "with", "for", "per", "a", "/");
        return ends || isBareDoseTailPhrase(at) || schedules.schedule(at) != null || sites.route(at) != null
                || asNeeded(at) > 0 || sites.site(at) != null || courses.course(at, false) != null;
    }

    private boolean isBareDoseTailPhrase(int at) {
        return tokens.is(at, "at") && schedules.dayTimes.timesOfDay(at) != null
                || tokens.is(at, "to") && (tokens.is(at + 1, "be") || tokens.in(at + 1, SigVocabulary.PURPOSES))
                || tokens.is(at, "up") && tokens.is(at + 1, "to") && schedules.single(at + 2) != null
                || tokens.is(at, "on", "under") && tokens.is(tokens.skip(at + 1, "the", "your"), "tongue")
                || tokens.is(at, "each") && tokens.is(at + 1, "time")
                || tokens.is(at, "at") && tokens.is(at + 1, "a") && tokens.is(at + 2, "time")
                || tokens.is(at, "in") && tokens.isNumber(at + 1)
                        && SigVocabulary.DAYS_IN.containsKey(tokens.at(at + 2).word()); // "one today and one in 3 days"
    }

    /** {@code 1 tsp in the morning and 2 at bedtime}: a bare number counts spoons after a spoon. */
    private Dose inSpoons(AmountParser.Range count, int i) {
        DoseUnit.Written before = previousUnit(i);
        boolean spoon = before != null && before.unit() == DoseUnit.MILLILITRE && before.scale() > 1;
        return spoon ? of(count, before.unit(), before.scale()) : of(count, DoseUnit.UNSTATED, 1);
    }

    /** Preceding non-parenthesized dose unit at each token position, computed lazily in O(N). */
    private DoseUnit.Written previousUnit(int i) {
        int size = tokens.size();
        if (i <= 1 || i >= size) {
            return null;
        }
        if (unitBefore == null) {
            DoseUnit.Written[] index = new DoseUnit.Written[size];
            DoseUnit.Written last = null;
            int depth = 0;
            for (int at = 0; at < size; at++) {
                index[at] = last;
                if (tokens.is(at, "(")) {
                    depth++;
                } else if (tokens.is(at, ")")) {
                    depth = Math.max(0, depth - 1);
                } else if (at > 0 && depth == 0) {
                    DoseUnit.Written found = DoseUnit.of(tokens.at(at).word());
                    if (found != null) {
                        last = found;
                    }
                }
            }
            unitBefore = index;
        }
        return unitBefore[i];
    }

    /**
     * Reads a unit in front of its number: {@code tabs ii po od}, {@code supp 1 PR}.
     *
     * @param i int position
     * @return PhraseMatch the dose, or {@code null}
     */
    PhraseMatch<Dose> unitBeforeCount(int i) {
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i).word());
        PhraseMatch<Dose> count = unit != null && unit.unit().isCounted() && !tokens.isNumber(i - 1)
                && tokens.isNumber(i + 1) ? bareDose(i + 1) : null;
        return count == null ? null : new PhraseMatch<>(Dose.of(count.phrase().min(), count.phrase().max(), unit.unit(),
                count.phrase().reversed()), count.next());
    }

    /**
     * A count for one time of the day.
     *
     * @param count ExactAmount how many
     * @param time  PhraseMatch the time of day after it
     */
    record CountAtTime(ExactAmount count, PhraseMatch<Schedule> time) {
    }

    /**
     * Reads small numbers before times of the day: {@code 2 am and 2 pm}, {@code 1 am, 1 noon, 2 hs}. Whether they are
     * counts or times on the clock is for the caller to decide.
     *
     * @param i int position
     * @return List of CountAtTime the counts; empty when there are none
     */
    List<CountAtTime> countsAtTimes(int i) {
        List<CountAtTime> counts = new ArrayList<>();
        int at = i;
        while (tokens.isNumber(at) && !tokens.at(at).value().isZero() && !tokens.at(at).value().isAbove(MOST_AT_A_TIME)
                && counts.size() < MOST_LISTED && (counts.isEmpty()
                        ? tokens.is(at + 1, "am", "pm")
                        : SigVocabulary.DAY_PARTS.containsKey(tokens.at(at + 1).word()))) {
            counts.add(new CountAtTime(tokens.at(at).value(), schedules.dayTimes.timesOfDay(at + 1)));
            at = tokens.skip(at + 2, "and", ",", "&", "+", "/");
        }
        // "at 8 am - 1 pm - 6 pm": after a time on the clock the next number is one as well.
        int before = i - 1;
        while (tokens.is(before, "-", ",", "and", "&", "/", "(")) {
            before--;
        }
        boolean clock = tokens.is(before, "at", "@", "around", "by", "am", "pm")
                || tokens.at(before).kind() == SigToken.Kind.CLOCK_TIME;
        return clock ? List.of() : counts;
    }

    /**
     * Reads {@code PRN} or {@code as needed}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int asNeeded(int i) {
        if (tokens.is(i, "prn")) {
            return i + 1;
        }
        return tokens.is(i, "as", "if", "when") && tokens.is(i + 1, "needed", "required", "necessary", "nec")
                ? i + 2 : -1;
    }

    /**
     * Whether a dose, with or without a unit, stands at a position.
     *
     * @param i int position
     * @return boolean {@code true} when one can be read
     */
    boolean opensDose(int i) {
        return dose(i) != null || bareDose(i) != null;
    }

    /**
     * Whether an amount at a position is the strength of a product and not a dose: {@code 250 mg/5 mL}, or the
     * sentence {@code 250 mg in 5 mL.}
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int concentration(int i) {
        AmountParser.Range amount = amounts.range(i);
        AmountParser.Unit unit = amount == null ? null : amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return -1;
        }
        if (tokens.is(unit.next(), "in") && tokens.clauseStart(i) == i) {
            AmountParser.Range volume = amounts.range(unit.next() + 1);
            AmountParser.Unit millilitres = volume == null ? null : amounts.unit(volume.next());
            boolean sentence = millilitres != null && millilitres.unit() == DoseUnit.MILLILITRE
                    && tokens.endsSentence(millilitres.next());
            return sentence ? millilitres.next() : -1;
        }
        if (!tokens.is(unit.next(), "/", "per")) {
            return -1;
        }
        int weighed = afterGram(unit.next());
        if (weighed > 0) {
            return weighed;
        }
        int end = afterProductUnit(unit.next());
        DoseUnit.Written per = DoseUnit.of(tokens.at(end - 1).word());
        return end > unit.next() && per != null && per.unit() == DoseUnit.MILLILITRE ? end : -1;
    }
}
