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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The names of the product a direction is for. A direction may mention them, as in
 * {@code take one metformin tablet BID}; they say nothing about the dose, so they are
 * taken out before the grammar reads it.
 *
 * <p>Only words without a meaning in directions count as a name, so a product called "Daily Relief"
 * does not hide {@code daily}.
 *
 * @since 2026-12-22
 */
final class ProductNames {

    /**
     * Known single-word names with distinct active ingredients. Recognize only positive evidence.
     * An unfamiliar or multiword name does not establish a conflict. Compare before stripping
     * the selected brand so selection alone cannot hide a competing name in the directions.
     */
    static boolean competingNames(SigTokens tokens) {
        String first = ingredient(tokens.at(0).word());
        String second = ingredient(tokens.at(1).word());
        return first != null && second != null && !first.equals(second);
    }

    private static String ingredient(String name) {
        return switch (name) {
            case "corvasal", "molsidomine" -> "molsidomine";
            case "coversyl", "perindopril", "périndopril" -> "perindopril";
            case "glucophage", "metformin", "metformine" -> "metformin";
            case "lipitor", "atorvastatin", "atorvastatine" -> "atorvastatin";
            default -> null;
        };
    }

    /** A higher number after {@code #} is a count for the pharmacy, unless the product's name has it. */
    private static final int HIGHEST_IN_A_NAME = 10;
    /** Tablets with codeine are known by a number from 1 to 4: {@code Tylenol 3}, {@code Lenoltec No. 2}. */
    private static final Set<String> NUMBERED = Set.of("tylenol", "lenoltec");
    private static final Set<String> NUMBERED_IN_SHORT = Set.of("t1", "t2", "t3", "t4", "t1s", "t2s", "t3s", "t4s");
    private static final int HIGHEST_WITH_CODEINE = 4;
    /** An abbreviation of isoniazid that otherwise means "inhaled". */
    private static final String ISONIAZID = "inh";
    /** A shorter beginning, as in {@code met}, may be that of another drug. */
    private static final int SHORTEST_BEGINNING = 4;
    /** Words between a name and the dose that say what the product is: {@code Polysporin eye drops 2 drops}. */
    private static final Set<String> FORMS = Set.of("oint", "ointment", "cream", "gel", "lotion", "drops", "solution",
            "soln", "suspension", "susp", "liquid", "syrup", "elixir", "spray", "inhaler", "diskus", "turbuhaler",
            "handihaler", "respimat", "shampoo", "foam", "powder", "patch", "patches", "tablets", "capsules", "caps",
            "tabs");
    /** Words after a number that make it a count of times: {@code 3 times}, {@code 2/day}. */
    private static final String[] TIMES = {"times", "time", "x", "/", "per", "a"};
    /** Words after a number that make it a dose or a count of times. */
    private static final String[] COUNTED = {"times", "time", "x", "/", "per", "a", "daily", "or", "to"};

    private final Set<String> words = new HashSet<>();
    private final Set<String> numbers = new HashSet<>();
    /** The numbers that are no strength: {@code Omega-3}, {@code Tylenol No. 3}. */
    private final Set<String> ownNumbers = new HashSet<>();
    private final ProductStrength strength;
    /** Every name as it is written, with its strength. */
    private final List<SigTokens> wholeNames;

    private ProductNames(SigTokens names, List<SigTokens> wholeNames, ProductStrength strength) {
        this.strength = strength;
        this.wholeNames = wholeNames;
        for (int i = 0; i < names.size(); i++) {
            SigToken token = names.at(i);
            int dash = numberInWord(token);
            if (isNameWord(token)) {
                words.add(token.word());
            } else if (isNumber(token)) {
                numbers.add(token.word());
            }
            if (dash > 0) {
                words.add(token.word().substring(0, dash));                        // "Omega-3"
                ownNumbers.add(token.word().substring(dash + 1));
            } else if (token.isNumber() && (names.is(i - 1, "#", "no") || names.is(i - 2, "no"))) {
                ownNumbers.add(token.word());                                      // "Tylenol No. 3"
            }
        }
        numbers.addAll(ownNumbers);
    }

    /**
     * Reads the names of a product.
     *
     * @param product  ProductContext the product, with its brand, generic and typed names
     * @param strength ProductStrength its strength
     * @return ProductNames the words and numbers in them
     */
    static ProductNames of(ProductContext product, ProductStrength strength) {
        String names = SigText.of(product.names()).text();
        return new ProductNames(SigLexer.tokenize(names), names.lines().map(SigLexer::tokenize).toList(), strength);
    }

    private static boolean isNameWord(SigToken token) {
        return token.isWord() && token.word().length() > 1 && !SigVocabulary.hasMeaning(token.word());
    }

    private static boolean isNumber(SigToken token) {
        return token.isNumber() || token.kind() == SigToken.Kind.RATIO;
    }

    /** The position of the dash in {@code omega-3}, or 0. */
    private static int numberInWord(SigToken token) {
        int dash = token.word().lastIndexOf('-');
        boolean number = dash > 0 && dash < token.word().length() - 1
                && token.word().substring(dash + 1).chars().allMatch(Character::isDigit);
        return number ? dash : 0;
    }

    /**
     * Takes the product's names out of a direction: {@code metformin}, {@code Advair 250}, {@code Tylenol No. 3}, and
     * the number of its strength in front of the dose, as in {@code 81 1 tab daily}.
     *
     * @param tokens SigTokens the direction
     * @return SigTokens the direction without them
     */
    SigTokens removedFrom(SigTokens tokens) {
        List<SigToken> kept = new ArrayList<>(tokens.size());
        int i = competingNames(tokens) ? 2 : 0;
        if (i > 0) {
            kept.add(tokens.at(0));
            kept.add(tokens.at(1));
        }
        while (i < tokens.size()) {
            int next = endOfName(tokens, i);
            if (next == i) {
                kept.add(tokens.at(i));
                next++;
            }
            i = next;
        }
        return kept.size() == tokens.size() ? tokens : tokens.with(kept);
    }

    private int endOfName(SigTokens tokens, int i) {
        int whole = endOfWholeName(tokens, i);
        if (whole > i) {
            return whole;
        }
        if (isStrengthBeforeDose(tokens, i)) {
            return i + 1;
        }
        int first = tokens.is(i, "of", "the") ? i + 1 : i;                         // "1 tab of metformin"
        if (isNumber(tokens.at(first)) && numbers.contains(tokens.at(first).word()) && tokens.at(first + 1).attached()
                && words.contains(tokens.at(first + 1).word())) {
            return first + 2;                                                      // "3TC"
        }
        int numbered = endOfNumberedName(tokens, first);
        if (numbered > first) {
            return numbered;
        }
        int next = first;
        while (isNamed(tokens.at(next)) || next > first && isPartOfName(tokens, next)) {
            next++;
        }
        return next == first ? i : afterForm(tokens, afterNumber(tokens, next));
    }

    /**
     * {@code ONE-ALPHA 0.25 MCG CAPSULES} in front of the dose. Such a name may hold numbers and dosing words that
     * would be read on their own.
     */
    private int endOfWholeName(SigTokens tokens, int i) {
        if (i > 0 && !tokens.endsSentence(i - 1)) {
            return i;
        }
        for (SigTokens name : wholeNames) {
            int length = 0;
            while (length < name.size() && tokens.at(i + length).word().equals(name.at(length).word())) {
                length++;
            }
            int next = tokens.at(i + length).kind() == SigToken.Kind.LINE_BREAK ? i + length + 1 : i + length;
            next = tokens.in(next, SigVocabulary.METHODS) ? next + 1 : next;
            boolean dose = tokens.isNumber(next) && (DoseUnit.of(tokens.at(next + 1).word()) != null
                    || name.asList().stream().anyMatch(ProductNames::isNameWord));
            boolean strengthNext = name.asList().stream().noneMatch(ProductNames::isNumber)
                    && isPartOfName(tokens, next);                                 // "Percocet 5 tab"
            if (length > 0 && length == name.size() && dose && !strengthNext) {
                return i + length;
            }
        }
        return i;
    }

    /** {@code eye drops}, {@code eye oint} and {@code gel} after a name, when the dose follows. */
    private static int afterForm(SigTokens tokens, int i) {
        int at = tokens.skip(i, "eye", "ear", "nasal", "oral", "topical");
        return tokens.in(at, FORMS) && tokens.isNumber(at + 1) ? at + 1 : i;
    }

    private boolean isNamed(SigToken token) {
        int dash = numberInWord(token);
        boolean withNumber = dash > 0 && words.contains(token.word().substring(0, dash))
                && numbers.contains(token.word().substring(dash + 1));
        return withNumber || words.contains(token.word()) || token.is(ISONIAZID) && words.contains("isoniazid")
                || isBeginning(token);
    }

    /** {@code Amox} for amoxicillin. */
    private boolean isBeginning(SigToken token) {
        return isNameWord(token) && token.word().length() >= SHORTEST_BEGINNING
                && !ComplaintWords.contains(token.word())
                && words.stream().anyMatch(word -> word.startsWith(token.word()));
    }

    /**
     * {@code Tylenol 3}, {@code Tylenol No. 3}, {@code T3}, whether or not the product's own name has the number.
     * {@code Tylenol 3 times daily} holds a count. {@code Tylenol 3 tabs} may be three tablets, so the number is taken
     * out and the dose is missing.
     */
    private int endOfNumberedName(SigTokens tokens, int i) {
        boolean inShort = tokens.in(i, NUMBERED_IN_SHORT) && (i == 0 || tokens.isNumber(i - 1)
                || tokens.endsSentence(i - 1) || tokens.in(i - 1, SigVocabulary.METHODS));
        boolean apart = tokens.is(i, "t") && tokens.is(i + 1, "#");
        int at = inShort ? i : tokens.in(i, NUMBERED) || apart ? tokens.skip(i + 1, "no", "number", ".", "#") : i;
        if (at == i && !inShort) {
            return i;
        }
        String number = inShort ? tokens.at(i).word().substring(1, 2) : tokens.at(at).word();
        int value = inShort ? Integer.parseInt(number) : tokens.at(at).wholeValue();
        DoseUnit.Written unit = DoseUnit.of(tokens.at(at + 1).word());
        boolean counted = tokens.is(at + 1, COUNTED) || tokens.is(at + 1, "-")
                || unit != null && (value == 1 || !isTabletOrCapsule(unit));
        return value > 0 && value <= HIGHEST_WITH_CODEINE && !counted && mayHoldCodeine(number) ? at + 1 : i;
    }

    private static boolean isTabletOrCapsule(DoseUnit.Written unit) {
        return unit.unit() == DoseUnit.TABLET || unit.unit() == DoseUnit.CAPSULE;
    }

    /** Whether the product may be the one with this number: {@code Tylenol Extra Strength} has none. */
    private boolean mayHoldCodeine(String number) {
        return ownNumbers.isEmpty() ? words.isEmpty() || words.contains("codeine") : ownNumbers.contains(number);
    }

    /** {@code #3} and {@code No. 3} after the name, but not the count in {@code metformin #60}. */
    private int afterNumber(SigTokens tokens, int i) {
        int number = tokens.is(i, "#") ? i + 1 : tokens.is(i, "no", "number") ? tokens.skip(i + 1, ".", "#") : i;
        int value = number > i ? tokens.at(number).wholeValue() : 0;
        return value > 0 && (value <= HIGHEST_IN_A_NAME || numbers.contains(tokens.at(number).word())) ? number + 1 : i;
    }

    /**
     * {@code 81 1 tab daily} for an 81 mg tablet, {@code Ramipril 5. 1 cap daily} and {@code Ramipril 5 - 1 cap daily}
     * for a 5 mg capsule, but not {@code 10 20 mg}, which may be a range, nor {@code warfarin 2 2 mg tabs}, which are
     * two.
     */
    private boolean isStrengthBeforeDose(SigTokens tokens, int i) {
        if (!isStrength(tokens.at(i))) {
            return false;
        }
        boolean opens = i == 0 || tokens.endsSentence(i - 1);
        boolean named = i > 0 && isNameWord(tokens.at(i - 1));
        boolean smallerNext = tokens.isNumber(i + 2) && tokens.at(i).value().isAbove(tokens.at(i + 2).value());
        boolean apart = named && (tokens.is(i + 1, ",", ":") || tokens.is(i + 1, "-") && smallerNext);
        int next = apart ? i + 2 : i + 1;
        DoseUnit.Written unit = tokens.isNumber(next) ? DoseUnit.of(tokens.at(next + 1).word()) : null;
        boolean dose = tokens.isNumber(next) && (unit == null ? !tokens.is(next + 1, TIMES)
                : unit.unit().isCounted() || unit.unit() == DoseUnit.MILLILITRE);   // "Jevity 1.5: 250 mL"
        return dose && (opens || named) || named && tokens.endsSentence(i + 1);
    }

    /**
     * {@code Advair 250 1 puff}, but not the amount in {@code Advil 200 mg}; {@code with} between two names.
     * {@code omega 3 caps} may be three capsules or the capsules of Omega-3, so the number is taken out and the dose
     * is missing. {@code Take metformin 500 BID} has no other dose than the 500.
     */
    private boolean isPartOfName(SigTokens tokens, int i) {
        if (tokens.is(i, "with", "and", "/", "-", "+")) {
            return words.contains(tokens.at(i + 1).word());
        }
        if (isStrength(tokens.at(i)) && isNamed(tokens.at(i + 1))) {
            return true;                                                           // "Advair 250 Diskus"
        }
        if (!isNumber(tokens.at(i)) || !numbers.contains(tokens.at(i).word()) && !isStrength(tokens.at(i))
                || tokens.is(i + 1, COUNTED)) {
            return false;
        }
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i + 1).word());
        if (unit != null) {
            // "Percocet 5 tab" and "Butrans 10 patch" name the strength; "Suboxone 2 tabs" are two of 8 mg/2 mg
            boolean few = tokens.at(i + 1).word().endsWith("s") && tokens.at(i).wholeValue() <= HIGHEST_WITH_CODEINE;
            return ownNumbers.contains(tokens.at(i).word()) && isTabletOrCapsule(unit) && tokens.at(i).wholeValue() > 1
                    || isStrength(tokens.at(i)) && unit.unit().isCounted() && !few
                    && !tokens.at(i).value().sameValue(ExactAmount.ONE);
        }
        return !isStrength(tokens.at(i)) || isStrengthBeforeDose(tokens, i) || isAfterNumber(tokens, i);
    }

    private boolean isStrength(SigToken token) {
        return token.isNumber()
                && strength.ingredients().stream().anyMatch(each -> each.amount().sameValue(token.value()));
    }

    /** Whether a number stands before this position in the same clause, as in {@code 1 metformin 500}. */
    private static boolean isAfterNumber(SigTokens tokens, int i) {
        for (int at = tokens.clauseStart(i); at < i; at++) {
            if (tokens.isNumber(at)) {
                return true;
            }
        }
        return false;
    }
}
