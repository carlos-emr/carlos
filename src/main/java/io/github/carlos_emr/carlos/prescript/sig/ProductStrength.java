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
 * The strength of a product, read from the text on the prescription: {@code 500.0mg},
 * {@code 875.0mg 125.0mg}, {@code 250.0mg/5.0ml}, {@code 100.0mcg/act}, {@code 25.0mcg/hr}.
 *
 * @param ingredients List of Ingredient how much of each active ingredient, in written order; empty when the text gives
 *                    no amount that a dose can be compared with, as in {@code 1 %}
 * @param volume      ExactAmount the millilitres that hold these amounts, or {@code null} when they are for one unit
 * @param hours       ExactAmount the hours over which a patch releases the stated amount, or {@code null} without a rate
 * @param written     boolean whether the product has a strength text at all
 * @since 2026-12-22
 */
record ProductStrength(List<Ingredient> ingredients, ExactAmount volume, ExactAmount hours, boolean written) {

    /**
     * How much of one active ingredient.
     *
     * @param amount ExactAmount how much
     * @param unit   DoseUnit in what
     */
    record Ingredient(ExactAmount amount, DoseUnit unit) {
    }

    /** A product without a strength. */
    static final ProductStrength NONE = new ProductStrength(List.of(), null, null, false);

    static final ProductStrength UNREADABLE = new ProductStrength(List.of(), null, null, true);

    /** These can name either fractions or ingredients. Neither interpretation is safe on a product label. */
    private static final List<String> COMMON_FRACTIONS = List.of("1/2", "1/3", "2/3", "1/4", "3/4", "1/8");

    /** Milligrams of drug in a gram that has next to nothing else in it. */
    private static final ExactAmount PURE = ExactAmount.of(990);

    /** Words after a slash that mean one press of an inhaler or spray. */
    private static final String[] METERED = {"act", "acts", "actuation", "actuations", "inh", "blister",
            "blisters", "metered"};

    /**
     * The strength of a product.
     *
     * @param product ProductContext the product
     * @return ProductStrength the strength on record, or that in a name of the product when none is recorded
     */
    static ProductStrength of(ProductContext product) {
        if (product == null) {
            return NONE;
        }
        if (product.dosage().isBlank()) {
            return inNames(product.names());
        }
        ProductStrength recorded = of(product.dosage());
        if (recorded.volume() != null || recorded.hourly()) {
            return recorded;
        }
        ProductForm form = ProductForm.of(product);
        if (form.is(ProductForm.Trait.PATCH)) {
            return recorded.withPatchRateIn(product.names());
        }
        return form.is(ProductForm.Trait.LIQUID) || form.is(ProductForm.Trait.DROPS)
                ? recorded.withVolumeIn(product.names()) : recorded;
    }

    /**
     * Reads a strength.
     *
     * @param text String strength on the prescription; may be {@code null}
     * @return ProductStrength what it says
     */
    static ProductStrength of(String text) {
        if (text == null || text.isBlank()) {
            return NONE;
        }
        SigTokens tokens = SigLexer.tokenize(text);
        if (tokens.isNumber(0) && tokens.at(0).value().sameValue(ExactAmount.of(100)) && tokens.is(1, "%")) {
            return NONE;                                                           // all of the product is the drug
        }
        List<Ingredient> ingredients = new ArrayList<>();
        List<ExactAmount> amounts = new ArrayList<>();
        int i = 0;
        while (!tokens.isEnd(i)) {
            i = tokens.skip(i, "/", "-", "+", ",", "and", "(", ")");
            if (tokens.isEnd(i)) {
                break;
            }
            List<ExactAmount> numbers = numbersAt(tokens.at(i));
            DoseUnit.Written product = DoseUnit.of(tokens.at(i).word());
            if (numbers.isEmpty() && !ingredients.isEmpty() && amounts.isEmpty() && product != null
                    && product.unit().isCounted() && tokens.isEnd(i + 1)) {
                break;                                                             // "20.0mg tablet"
            }
            if (numbers.isEmpty()) {
                return UNREADABLE;
            }
            // "5-325 mg": both amounts have the unit
            amounts.addAll(numbers);
            DoseUnit.Written unit = DoseUnit.of(tokens.at(i + 1).word());
            if (unit == null || !unit.unit().isStrength()) {
                i++;
                continue;
            }
            for (ExactAmount amount : amounts) {
                ingredients.add(new Ingredient(amount, unit.unit()));
            }
            amounts.clear();
            i += 2;
            if (tokens.is(i, "/", "per")
                    && !isAnotherIngredient(tokens, i + 1, unit.unit(), ingredients.getLast().amount())) {
                return perUnitOrVolume(tokens, i + 1, ingredients);
            }
        }
        return amounts.isEmpty() ? read(ingredients, null, null) : UNREADABLE;
    }

    /** What was read, or {@link #UNREADABLE} when it has no amount or an amount of zero. */
    private static ProductStrength read(List<Ingredient> ingredients, ExactAmount volume, ExactAmount hours) {
        boolean known = !ingredients.isEmpty() && ingredients.stream().noneMatch(each -> each.amount().isZero());
        return known ? new ProductStrength(List.copyOf(ingredients), volume, hours, true) : UNREADABLE;
    }

    /**
     * Finds the strength in the name of a drug that was typed in by hand, the only thing known about it:
     * {@code Amoxicillin 250 mg caps}.
     *
     * @param names String the names, one on each line
     * @return ProductStrength what the first name with an amount says, or {@link #NONE} when no name has one
     */
    static ProductStrength inNames(String names) {
        return names.lines().map(name -> inName(SigLexer.tokenize(name))).filter(ProductStrength::written).findFirst()
                .orElse(NONE);
    }

    private static ProductStrength inName(SigTokens name) {
        List<Ingredient> found = new ArrayList<>();
        List<Ingredient> currentGroup = new ArrayList<>();
        List<ExactAmount> pending = new ArrayList<>();
        ExactAmount rateVolume = null;
        ExactAmount rateHours = null;
        boolean hasRate = false;
        for (int i = 0; !name.isEnd(i); i++) {
            List<ExactAmount> numbers = numbersAt(name.at(i));
            DoseUnit.Written unit = DoseUnit.of(name.at(i + 1).word());
            if (unit != null && unit.unit().isStrength() && COMMON_FRACTIONS.contains(name.at(i).word())) {
                return UNREADABLE;
            }
            if (numbers.isEmpty() || unit == null || !unit.unit().isStrength()) {
                if (!numbers.isEmpty() && name.is(i + 1, "-", "+", "/") && !isNumberMarkerBefore(name, i)) {
                    pending.addAll(numbers);
                } else if (!name.is(i, "-", "+", "/")) {
                    pending.clear();
                }
                continue;
            }
            for (ExactAmount leading : pending) {
                currentGroup.add(new Ingredient(leading, unit.unit()));
            }
            pending.clear();
            numbers.forEach(amount -> currentGroup.add(new Ingredient(amount, unit.unit())));
            int per = i + 3;
            boolean rate = name.isNumber(per) || DoseUnit.of(name.at(per).word()) != null || name.is(per, METERED)
                    || name.in(per, SigVocabulary.HOUR_WORDS);                     // but not "50 mg / HCTZ 12.5 mg"
            if (name.is(i + 2, "/", "per") && rate
                    && !isAnotherIngredient(name, per, unit.unit(), currentGroup.getLast().amount())) {
                int rateEnd = endOfRate(name, per);
                ProductStrength rated = perUnitOrVolume(
                        new SigTokens(name.text(), name.asList().subList(0, rateEnd)), per, currentGroup);
                if (rated.ingredients().isEmpty()) {
                    return UNREADABLE;
                }
                if (hasRate && (!sameOptionalAmount(rateHours, rated.hours())
                        || !sameOptionalAmount(rateVolume, rated.volume()))) {
                    return UNREADABLE;
                }
                hasRate = true;
                rateVolume = rated.volume();
                rateHours = rated.hours();
                found.addAll(rated.ingredients());
                currentGroup.clear();
                i = rateEnd - 1;
                continue;
            }
            i++;
        }
        if (hasRate) {
            return currentGroup.isEmpty() ? read(found, rateVolume, rateHours) : UNREADABLE;
        }
        found.addAll(currentGroup);
        if (found.isEmpty()) {
            addNumbers(name, found);
        }
        return !found.isEmpty() ? read(found, null, null) : mayHoldStrength(name) ? UNREADABLE : NONE;
    }

    private static boolean isNumberMarkerBefore(SigTokens name, int i) {
        int before = name.is(i - 1, ".") ? i - 2 : i - 1;
        return name.is(before, "#", "x", "no", "type");
    }

    private static boolean sameOptionalAmount(ExactAmount first, ExactAmount second) {
        return first == null ? second == null : second != null && first.sameValue(second);
    }

    /** {@code Valium 5 tab}, {@code Metoprolol-50}, {@code Amoxil 250/5}: a strength, but nothing says of what. */
    private static boolean mayHoldStrength(SigTokens name) {
        for (int i = 0; !name.isEnd(i); i++) {
            int dash = name.at(i).word().lastIndexOf('-') + 1;
            boolean counted = !numbersAt(name.at(i)).isEmpty() && DoseUnit.of(name.at(i + 1).word()) != null;
            String end = name.at(i).word().substring(dash);
            boolean run = dash > 1 && end.length() > 1 && end.length() < 5 && end.chars().allMatch(Character::isDigit);
            if (counted || run || isPerSpoonful(name.at(i))) {
                return true;
            }
        }
        return false;
    }

    /** {@code 250/5}: so much in 5 mL, or a tablet with two ingredients. */
    private static boolean isPerSpoonful(SigToken token) {
        return token.kind() == SigToken.Kind.RATIO && token.ratioParts().getLast().sameValue(ExactAmount.of(5));
    }

    /** {@code ASA 81}, {@code Advair 250/50}, but not {@code Tylenol No. 3} or {@code x 90}. */
    private static void addNumbers(SigTokens name, List<Ingredient> ingredients) {
        for (int i = 0; ingredients.isEmpty() && !name.isEnd(i); i++) {
            int before = name.is(i - 1, ".") ? i - 2 : i - 1;
            if (!name.is(before, "#", "x", "no") && DoseUnit.of(name.at(i + 1).word()) == null
                    && !isPerSpoonful(name.at(i))) {
                numbersAt(name.at(i)).forEach(amount -> ingredients.add(new Ingredient(amount, DoseUnit.UNSTATED)));
            }
        }
    }

    /** Where {@code 5 mL} ends in {@code 250 mg/5 mL suspension 100 mL}. */
    private static int endOfRate(SigTokens name, int i) {
        return Math.min(name.size(), name.isNumber(i) ? i + 2 : i + 1);
    }

    /**
     * Reads ingredient amounts from a product label. The lexer treats small ratios such as {@code 5/10}
     * as fractions in directions, but {@code 5/10 mg} on a combination product names two ingredients.
     *
     * @param token SigToken a possible ingredient amount
     * @return List of ExactAmount in the order written, or empty for a non-numeric or ambiguous token
     */
    static List<ExactAmount> numbersAt(SigToken token) {
        if (token.kind() == SigToken.Kind.RATIO || token.isNumber() && token.word().indexOf('/') > 0) {
            return COMMON_FRACTIONS.contains(token.word()) ? List.of() : token.ratioParts();
        }
        return token.isNumber() ? List.of(token.value()) : List.of();
    }

    /** {@code 875 mg / 125 mg}: a second ingredient. {@code 10 g / 100 g}: a weight-by-weight concentration. */
    private static boolean isAnotherIngredient(SigTokens tokens, int i, DoseUnit first, ExactAmount firstAmount) {
        if (tokens.is(i - 1, "per")) {
            return false;
        }
        DoseUnit.Written unit = tokens.isNumber(i) || tokens.at(i).kind() == SigToken.Kind.RATIO
                ? DoseUnit.of(tokens.at(i + 1).word()) : null;
        if (unit == null || !unit.unit().isStrength()) {
            return false;
        }
        if (unit.unit() == DoseUnit.GRAM) {
            return first == DoseUnit.GRAM && tokens.isNumber(i) && firstAmount.isAbove(tokens.at(i).value());
        }
        return true;
    }

    private static ProductStrength perUnitOrVolume(SigTokens tokens, int i, List<Ingredient> ingredients) {
        if (ingredients.stream().anyMatch(each -> each.amount().isZero())) {
            return UNREADABLE;                                                     // "0 mg/5 mL"
        }
        boolean number = tokens.isNumber(i);
        ExactAmount per = number ? tokens.at(i).value() : ExactAmount.ONE;
        int at = number ? i + 1 : i;
        DoseUnit.Written unit = DoseUnit.of(tokens.at(at).word());
        boolean last = tokens.isEnd(tokens.skip(at + 1, ")", "dose", "."));
        ProductStrength whole = read(ingredients, null, null);
        if (unit != null && unit.unit() == DoseUnit.GRAM && last && per.sameValue(ExactAmount.ONE) && whole.isPure()) {
            return whole;                                                          // "1 G / G"
        }
        if (unit != null && unit.unit() == DoseUnit.MILLILITRE && last && !per.isZero()) {
            return read(ingredients, per.times(unit.scale()), null);
        }
        if (last && tokens.in(at, SigVocabulary.HOUR_WORDS) && !per.isZero()) {
            return read(ingredients, null, per);
        }
        boolean oneUnit = unit != null && (unit.unit().isCounted() || unit.unit() == DoseUnit.DOSE)
                || tokens.is(at, METERED);
        return last && oneUnit && per.sameValue(ExactAmount.ONE) ? whole : UNREADABLE;
    }

    /**
     * Whether this label describes a release rate.
     *
     * @return boolean {@code true} for both per-hour and multi-hour strengths
     */
    boolean hourly() {
        return hours != null;
    }

    /**
     * Whether only a number is known, as from the name {@code Lipitor 20}.
     *
     * @return boolean {@code true} when nothing says 20 of what
     */
    boolean isNumberOnly() {
        return !ingredients.isEmpty() && ingredients.getFirst().unit() == DoseUnit.UNSTATED;
    }

    /**
     * Whether the product has one ingredient, of which each tablet holds an amount in a unit.
     *
     * @param unit DoseUnit the unit
     * @return boolean {@code true} for {@code 25 mcg} and {@link DoseUnit#MICROGRAM}
     */
    boolean isOnlyIn(DoseUnit unit) {
        return volume == null && ingredients.size() == 1 && ingredients.getFirst().unit() == unit;
    }

    /**
     * Whether an amount can be compared with this strength.
     *
     * @param unit DoseUnit unit of the amount
     * @return boolean {@code true} when an ingredient is measured in the same way
     */
    boolean isComparableWith(DoseUnit unit) {
        return ingredients.stream().anyMatch(each -> each.unit().measuresSameAs(unit));
    }

    /**
     * Whether comparing this amount would require an ingredient-specific conversion between IU and mass.
     * A combination may already list a matching ingredient in the written measure.
     *
     * @param unit DoseUnit the measure in the directions
     * @return boolean whether the product gives only the other measure for this comparison
     */
    boolean requiresActivityConversion(DoseUnit unit) {
        if (unit == DoseUnit.INTERNATIONAL_UNIT) {
            return !isComparableWith(unit) && isComparableWith(DoseUnit.MILLIGRAM);
        }
        return unit.isMass() && !isComparableWith(unit) && isComparableWith(DoseUnit.INTERNATIONAL_UNIT);
    }

    /**
     * Whether all of the product is the drug, as in {@code 1 g} and {@code 999 mg} for each gram.
     *
     * @return boolean {@code true} when an amount of the drug is as much of the product
     */
    boolean isPure() {
        if (volume != null || ingredients.size() != 1 || !ingredients.getFirst().unit().isMass()) {
            return false;
        }
        ExactAmount milligrams = ingredients.getFirst().unit().inBaseUnits(ingredients.getFirst().amount());
        return !PURE.isAbove(milligrams) && !milligrams.isAbove(DoseUnit.GRAM.inBaseUnits(ExactAmount.ONE));
    }

    /**
     * Whether an ingredient reaches an amount.
     *
     * @param amount ExactAmount the least amount
     * @param unit   DoseUnit in what
     * @return boolean {@code true} for {@code 3 g} and an amount of 1 g
     */
    boolean isAtLeast(ExactAmount amount, DoseUnit unit) {
        return ingredients.stream().filter(each -> each.unit().measuresSameAs(unit))
                .anyMatch(each -> !unit.inBaseUnits(amount).isAbove(each.unit().inBaseUnits(each.amount())));
    }

    /**
     * The strength of every ingredient on its own.
     *
     * @param unit DoseUnit the unit of an amount
     * @return List of ProductStrength one for each ingredient that can be compared with the unit
     */
    List<ProductStrength> parts(DoseUnit unit) {
        return ingredients.stream().filter(each -> each.unit().measuresSameAs(unit))
                .map(each -> new ProductStrength(List.of(each), volume, hours, written)).toList();
    }

    /**
     * How much of its first ingredient one unit or volume holds.
     *
     * @return ExactAmount the amount in the common unit of its measure
     */
    ExactAmount held() {
        return ingredients.getFirst().unit().inBaseUnits(ingredients.getFirst().amount());
    }

    /**
     * Whether so much of the product holds an amount of one of its ingredients.
     *
     * @param amount ExactAmount how much of the ingredient
     * @param unit   DoseUnit in what
     * @param units  ExactAmount units of the product, or millilitres when the strength is per volume
     * @return boolean {@code true} for 325 mg, one tablet and a product of 5 mg/325 mg
     */
    boolean isHeldBy(ExactAmount amount, DoseUnit unit, ExactAmount units) {
        return parts(unit).stream().anyMatch(part -> part.holding(amount, unit).sameValue(units));
    }

    /**
     * Adds the volume that only the name of the product says. The card passes {@code 250mg} as the strength of a
     * liquid with 250 mg in 5 mL, and {@code AMOXIL 250MG/5ML} as its name.
     *
     * @param names String the names of the product, one in each line
     * @return ProductStrength the same amounts with their volume, or this strength when no name says it
     */
    ProductStrength withVolumeIn(String names) {
        return names.lines().map(name -> inName(SigLexer.tokenize(name)))
                .filter(named -> named.volume != null && sameAmounts(named))
                .findFirst().orElse(this);
    }

    /** A bare patch strength may get its release period from a matching name, e.g. "25 mcg" and "MED 25 mcg/24h". */
    private ProductStrength withPatchRateIn(String names) {
        ExactAmount period = null;
        for (String name : names.lines().toList()) {
            ProductStrength named = inName(SigLexer.tokenize(name));
            if (!named.hourly()) {
                continue;
            }
            if (!sameAmounts(named) || period != null && !period.sameValue(named.hours())) {
                return this;                                                       // no reliable time basis
            }
            period = named.hours();
        }
        return period == null ? this : read(ingredients, null, period);
    }

    private boolean sameAmounts(ProductStrength named) {
        return named.ingredients.size() == ingredients.size() && named.ingredients.stream()
                .allMatch(each -> isHeldBy(each.amount(), each.unit(), ExactAmount.ONE));
    }

    /**
     * How much of a product with one ingredient holds an amount of it.
     *
     * @param amount ExactAmount how much
     * @param unit   DoseUnit in what; comparable with this strength
     * @return ExactAmount units of the product, or millilitres when the strength is per volume
     */
    ExactAmount holding(ExactAmount amount, DoseUnit unit) {
        Ingredient first = ingredients.getFirst();
        ExactAmount units = unit.inBaseUnits(amount).dividedBy(first.unit().inBaseUnits(first.amount()));
        return volume == null ? units : units.times(volume);
    }
}
