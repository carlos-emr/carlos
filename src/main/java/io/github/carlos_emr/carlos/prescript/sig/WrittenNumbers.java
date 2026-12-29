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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The ways a number is written in directions, each read as one token.
 *
 * <p>{@code 1,000}, {@code 1 000}, {@code one thousand}, {@code 1 1/2}, {@code one and a half},
 * {@code 1-1/2}, {@code three quarters} and {@code 2 (two)} are one number each. Digits that could
 * be read more than one way, such as {@code 1,5}, become a token without a value, so no dose is
 * taken from them; so does a pair such as {@code 250/50}, which is a strength or a blood pressure
 * and never a fraction of a tablet.
 *
 * @since 2026-12-22
 */
final class WrittenNumbers {

    private static final Map<String, Integer> WORDS = buildWords();

    private static final Map<String, ExactAmount> PARTS = Map.of("half", ExactAmount.fraction(1, 2),
            "halves", ExactAmount.fraction(1, 2), "quarter", ExactAmount.fraction(1, 4),
            "quarters", ExactAmount.fraction(1, 4), "third", ExactAmount.fraction(1, 3),
            "thirds", ExactAmount.fraction(1, 3));

    private static final Map<String, String> ORDINALS = Map.of("1st", "first", "2nd", "second", "3rd", "third",
            "4th", "fourth");

    private static final Set<String> RANGE_HEADERS = Set.of("day", "days", "week", "weeks",
            "month", "months", "step", "phase", "cycle", "stage", "hour", "hours", "hr", "hrs");

    private static final Set<String> RANGE_SEPARATORS = Set.of("-", "to", "through", "thru", ",");

    private static Map<String, Integer> buildWords() {
        Map<String, Integer> map = new HashMap<>();
        String[] small = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen"
                + " fifteen"
                + " sixteen seventeen eighteen nineteen")
                .split(" ");
        for (int i = 0; i < small.length; i++) {
            map.put(small[i], i);
        }
        String[] tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(" ");
        for (int i = 0; i < tens.length; i++) {
            map.put(tens[i], 10 * (i + 2));
        }
        return Map.copyOf(map);
    }

    private WrittenNumbers() {
    }

    /**
     * The value of a fraction that is a single character.
     *
     * @param c char character
     * @return ExactAmount the fraction, or {@code null} for any other character
     */
    static ExactAmount singleCharacterFraction(char c) {
        return switch (c) {
            case '\u00bd' -> ExactAmount.fraction(1, 2);
            case '\u00bc' -> ExactAmount.fraction(1, 4);
            case '\u00be' -> ExactAmount.fraction(3, 4);
            case '\u2153' -> ExactAmount.fraction(1, 3);
            case '\u2154' -> ExactAmount.fraction(2, 3);
            case '\u215b' -> ExactAmount.fraction(1, 8);
            default -> null;
        };
    }

    /**
     * Joins the tokens of every written number into one.
     *
     * @param tokens SigTokens tokens after abbreviations were read
     * @return SigTokens the tokens with each number as one token
     */
    static SigTokens read(SigTokens tokens) {
        SigTokens joined = tokens.join(WrittenNumbers::digits)
                .join(WrittenNumbers::word)
                .join(WrittenNumbers::part)
                .join(WrittenNumbers::saidTwice);
        return joinWholeAndParts(joined)
                .join(WrittenNumbers::saidTwice)
                .join(WrittenNumbers::countInBrackets);
    }

    /** {@code (2) times daily}: the brackets say nothing. */
    private static SigTokens.Joined countInBrackets(SigTokens tokens, int i) {
        boolean count = tokens.is(i, "(") && tokens.isNumber(i + 1) && tokens.is(i + 2, ")")
                && tokens.is(i + 3, "times", "time");
        SigToken number = tokens.at(i + 1);
        return count ? tokens.joined(i, i + 2, SigToken.Kind.NUMBER, number.word(), number.value()) : null;
    }

    // ---- digits and the signs between them

    private static SigTokens.Joined digits(SigTokens tokens, int i) {
        SigToken first = tokens.at(i);
        if (!isDigits(first)) {
            return null;
        }
        if (isDigits(tokens.at(i + 1)) && tokens.at(i + 1).attached()) {
            return unreadable(tokens, i, lastAttached(tokens, i, "."));            // 1.2.3
        }
        if (tokens.at(i + 1).attached() && first.wholeValue() >= 0 && tokens.is(i + 1, "st", "nd", "rd", "th")) {
            String written = first.word() + tokens.at(i + 1).word();
            return tokens.joined(i, i + 1, SigToken.Kind.WORD, ORDINALS.getOrDefault(written, written), first.value());
        }
        if (isDigits(tokens.at(i + 2))) {
            return switch (tokens.at(i + 1).word()) {
                case "/" -> slashes(tokens, i);
                case "-" -> dashedDate(tokens, i);
                case ":" -> clockTime(tokens, i);
                case "," -> commas(tokens, i);
                default -> null;
            };
        }
        return spacedThousands(tokens, i);
    }

    private static SigTokens.Joined slashes(SigTokens tokens, int i) {
        int last = i + 2;
        while (tokens.is(last + 1, "/") && isDigits(tokens.at(last + 2))) {
            last += 2;
        }
        int parts = (last - i) / 2 + 1;
        if (parts > 3 || tokens.at(i + 2).value().isZero()) {
            return unreadable(tokens, i, last);
        }
        if (parts == 3) {
            boolean date = isYear(tokens.at(i)) || isYear(tokens.at(last));
            return joined(tokens, i, last, date ? SigToken.Kind.DATE : SigToken.Kind.RATIO, null);
        }
        int above = tokens.at(i).wholeValue();
        int below = tokens.at(last).wholeValue();
        if (above < 0 || below < 0) {
            return joined(tokens, i, last, SigToken.Kind.RATIO, null);             // 62.5/25
        }
        // Such a pair as 10/7 is a strength, a blood pressure or a short form of days, but 3/2 tabs is an amount.
        DoseUnit.Written unit = DoseUnit.of(tokens.at(last + 1).word());
        boolean units = unit != null && unit.unit().isCounted() && !tokens.isNumber(i - 1) && below <= 4
                && above % below != 0;
        boolean amount = above < 10 && below <= 10 && (above <= below || units);
        return joined(tokens, i, last, amount
                ? SigToken.Kind.NUMBER : SigToken.Kind.RATIO, ExactAmount.fraction(above, below));
    }

    private static SigTokens.Joined dashedDate(SigTokens tokens, int i) {
        boolean three = tokens.is(i + 3, "-") && isDigits(tokens.at(i + 4)) && allAttached(tokens, i + 1, i + 4);
        return three && (isYear(tokens.at(i)) || isYear(tokens.at(i + 4)))
                ? joined(tokens, i, i + 4, SigToken.Kind.DATE, null) : null;
    }

    private static SigTokens.Joined clockTime(SigTokens tokens, int i) {
        int hour = tokens.at(i).wholeValue();
        int minute = tokens.at(i + 2).wholeValue();
        // "Day 1:30 mg" is day 1 and 30 mg.
        boolean time = allAttached(tokens, i + 1, i + 2) && hour >= 0 && hour <= 24 && minute >= 0 && minute < 60
                && tokens.at(i + 2).text().length() == 2 && DoseUnit.of(tokens.at(i + 3).word()) == null;
        return time ? joined(tokens, i, i + 2, SigToken.Kind.CLOCK_TIME, ExactAmount.of(hour * 60L + minute)) : null;
    }

    /** {@code days 1,8,15} and {@code 0,2,6 months}: a short number is in a list with the two beside it. */
    private static boolean isInList(SigTokens tokens, int i) {
        int before = shortNumbers(tokens, i, -2);
        return isShort(tokens.at(i)) && before + shortNumbers(tokens, i, 2) >= 2;
    }

    /** How many short numbers, up to two, follow a number in one direction, with commas and no blanks between them. */
    private static int shortNumbers(SigTokens tokens, int i, int step) {
        int count = 0;
        for (int at = i + step; count < 2 && isShort(tokens.at(at)); at += step, count++) {
            int comma = at - step / 2;
            if (!tokens.is(comma, ",") || !allAttached(tokens, comma, comma + 1)) {
                return count;
            }
        }
        return count;
    }

    private static boolean isShort(SigToken token) {
        return isDigits(token) && token.text().length() <= 2;
    }

    private static SigTokens.Joined commas(SigTokens tokens, int i) {
        if (!allAttached(tokens, i + 1, i + 2) || isInList(tokens, i)) {
            return null;
        }
        int last = lastAttached(tokens, i, ",");
        boolean thousands = startsThousands(tokens.at(i));
        StringBuilder digits = new StringBuilder(tokens.at(i).text());
        for (int k = i + 2; k <= last; k += 2) {
            thousands &= isGroupOfThree(tokens.at(k));
            digits.append(tokens.at(k).text());
        }
        if (thousands && !tokens.isFrench()) {
            return number(tokens, i, last, digits.toString());
        }
        DoseUnit.Written unit = DoseUnit.of(tokens.at(last + 1).word());
        // "2,5 mL" can only be two and a half; "2,5 tabs" may be a slip for "2.5" or for "2-5"
        boolean measured = unit != null && (unit.unit() == DoseUnit.MILLILITRE || unit.unit().isStrength());
        boolean decimal = (tokens.isFrench() || measured) && last == i + 2 && !thousands
                && tokens.at(i).wholeValue() >= 0
                && tokens.at(last).wholeValue() >= 0;
        return decimal ? number(tokens, i, last, tokens.at(i).text() + "." + tokens.at(last).text())
                : unreadable(tokens, i, last);
    }

    /**
     * {@code 1 000}. A bare {@code 1 500 mg} stays two numbers, because it may be one 500 mg tablet. In French it may
     * as well be 1500 mg, so it has no value there.
     */
    private static SigTokens.Joined spacedThousands(SigTokens tokens, int i) {
        DoseUnit.Written unit = DoseUnit.of(tokens.at(i + 2).word());
        if (tokens.isFrench() && startsThousands(tokens.at(i)) && isGroupOfThree(tokens.at(i + 1))
                && !tokens.at(i + 1).attached() && !tokens.at(i + 1).text().startsWith("0") && unit != null
                && unit.unit().isStrength()) {
            return unreadable(tokens, i, i + 1);
        }
        int last = i;
        StringBuilder digits = new StringBuilder(tokens.at(i).text());
        while (startsThousands(tokens.at(i)) && isGroupOfThree(tokens.at(last + 1)) && !tokens.at(last + 1).attached()
                && tokens.at(last + 1).text().startsWith("0")) {
            last++;
            digits.append(tokens.at(last).text());
        }
        return last == i ? null : number(tokens, i, last, digits.toString());
    }

    private static boolean startsThousands(SigToken token) {
        return token.wholeValue() > 0 && token.text().length() <= 3 && !token.text().startsWith("0")
                && token.text().indexOf('.') < 0;
    }

    private static boolean isGroupOfThree(SigToken token) {
        return isDigits(token) && token.text().length() == 3 && token.text().indexOf('.') < 0;
    }

    private static boolean isYear(SigToken token) {
        return token.text().length() == 4 && token.wholeValue() >= 1900 && token.wholeValue() < 2100;
    }

    /** A number typed as digits, so not a word and not a one-character fraction. */
    private static boolean isDigits(SigToken token) {
        char first = token.isNumber() ? token.text().charAt(0) : ' ';
        return first == '.' || first >= '0' && first <= '9' && token.text().indexOf('/') < 0;
    }

    private static boolean allAttached(SigTokens tokens, int first, int last) {
        for (int k = first; k <= last; k++) {
            if (!tokens.at(k).attached()) {
                return false;
            }
        }
        return true;
    }

    /** The last of the digits that follow each other without a space, with nothing but one sign between them. */
    private static int lastAttached(SigTokens tokens, int i, String sign) {
        int last = i;
        while (true) {
            int next = tokens.is(last + 1, sign) && tokens.at(last + 1).attached() ? last + 2 : last + 1;
            if (!isDigits(tokens.at(next)) || !tokens.at(next).attached()) {
                return last;
            }
            last = next;
        }
    }

    // ---- words

    private static SigTokens.Joined word(SigTokens tokens, int i) {
        Integer value = spelled(tokens, i);
        if (value == null) {
            return tokens.isNumber(i) && tokens.is(i + 1, "hundred", "thousand") && tokens.at(i).wholeValue() > 0
                    ? number(tokens, i, i + 1, Long.toString(tokens.at(i).wholeValue() * scale(tokens.at(i + 1))))
                    : null;
        }
        int next = i + 1;
        int second = tokens.is(next, "-") ? next + 1 : next;
        Integer unit = spelled(tokens, second);
        if (value >= 20 && unit != null && unit > 0 && unit < 10) {                // twenty-four
            value += unit;
            next = second + 1;
        }
        long total = value;
        while (value > 0 && tokens.is(next, "hundred", "thousand") && total <= 1_000_000_000L) {
            total *= scale(tokens.at(next));
            next++;
        }
        if (total >= 100) {
            if (total % 1000 == 0) {
                int afterAnd = tokens.is(next, "and") ? next + 1 : next;
                Integer hundreds = spelled(tokens, afterAnd);
                if (hundreds != null && hundreds > 0 && hundreds < 10 && tokens.is(afterAnd + 1, "hundred")) {
                    total += hundreds * 100L;
                    next = afterAnd + 2;
                }
            }
            int rest = tokens.is(next, "and") ? next + 1 : next;
            Integer more = spelled(tokens, rest);
            // one hundred and fifty, one hundred twenty-five, one hundred and twenty five
            if (more != null && more > 0 && more < 100) {
                int afterMore = rest + 1;
                int unitPos = tokens.is(afterMore, "-") ? afterMore + 1 : afterMore;
                Integer unitVal = more >= 20 ? spelled(tokens, unitPos) : null;
                if (unitVal != null && unitVal > 0 && unitVal < 10) {
                    more += unitVal;
                    afterMore = unitPos + 1;
                }
                total += more;
                next = afterMore;
            }
        }
        String written = next == i + 1 ? tokens.at(i).word() : Long.toString(total);
        return tokens.joined(i, next - 1, SigToken.Kind.NUMBER, written, ExactAmount.of(total));
    }

    private static Integer spelled(SigTokens tokens, int i) {
        return tokens.at(i).kind() == SigToken.Kind.WORD ? WORDS.get(tokens.at(i).word()) : null;
    }

    private static long scale(SigToken token) {
        return token.is("hundred") ? 100 : 1000;
    }

    /** {@code half}, {@code a quarter}, {@code one half}, {@code 3 half tablets}, {@code two thirds}. */
    private static SigTokens.Joined part(SigTokens tokens, int i) {
        SigToken token = tokens.at(i);
        int count = token.isNumber() ? token.wholeValue() : -1;
        int at = count > 0 || token.is("a") ? i + 1 : i;
        at = at > i && tokens.is(at, "-") ? at + 1 : at;
        ExactAmount part = PARTS.get(tokens.at(at).word());
        if (part == null || tokens.at(at).kind() != SigToken.Kind.WORD) {
            return null;
        }
        boolean third = tokens.is(at, "third", "thirds");
        if (count > 0) {
            // "take 1 half hour before meals" is one, half an hour before.
            boolean ofAnHour = tokens.in(at + 1, SigVocabulary.HOUR_WORDS);
            boolean ordinal = third && !tokens.is(at + 1, "of") && DoseUnit.of(tokens.at(at + 1).word()) == null;
            return ofAnHour || ordinal ? null
                    : tokens.joined(i, at, SigToken.Kind.NUMBER, "part", part.times(count));
        }
        // "cut in half" and "every quarter" are no amounts, "rub well in half a capsule" is, and
        // "the third dose" is an ordinal.
        boolean unitFollows = DoseUnit.of(tokens.at(at + 1).word()) != null;
        boolean amount = third ? tokens.is(at + 1, "of")
                : unitFollows || !tokens.is(i - 1, "in", "into", "every", "each", "per");
        return amount
                ? tokens.joined(i, at, SigToken.Kind.NUMBER, tokens.at(at).word(), part)
                : null;
    }

    /**
     * Joins mixed fractions while precomputing header/range positions in one linear pass so long
     * comma- or hyphen-separated number sequences stay strictly O(N).
     */
    private static SigTokens joinWholeAndParts(SigTokens tokens) {
        boolean[] afterHeader = new boolean[tokens.size()];
        for (int i = 1; i < afterHeader.length; i++) {
            afterHeader[i] = tokens.in(i - 1, RANGE_HEADERS)
                    || i >= 2 && tokens.in(i - 1, RANGE_SEPARATORS) && tokens.isNumber(i - 2) && afterHeader[i - 2];
        }
        return tokens.join((current, i) -> wholeAndPart(current, i, afterHeader[i]));
    }

    /** {@code 1 1/2}, {@code 1-1/2}, {@code one and a half}, {@code 2 + 1/2}, {@code one-and-one-half}. */
    private static SigTokens.Joined wholeAndPart(SigTokens tokens, int i, boolean afterHeader) {
        SigToken whole = tokens.at(i);
        if (afterHeader || !whole.isNumber() || whole.wholeValue() < 1 || whole.text().indexOf('/') >= 0) {
            return null;                                                           // "day 1 1/2 tab", "days 1-3 1/2 tab"
        }
        int at = i + 1;
        boolean dash = tokens.is(at, "-") && tokens.at(at).attached() && tokens.at(at + 1).attached();
        at = dash ? at + 1 : at;
        boolean and = tokens.is(at, "and", "&", "+", "plus");
        if (and && tokens.is(i - 1, "at", "@")) {
            // "1 tab at 8 and 1/2 tab at 20"
            return null;
        }
        if (and) {
            at = tokens.is(at + 1, "-") ? at + 2 : at + 1;
        }
        SigToken part = tokens.at(at);
        boolean proper = part.isNumber() && part.value().numerator().signum() > 0
                && !part.value().isAbove(ExactAmount.ONE)
                && !part.value().sameValue(ExactAmount.ONE) && !part.text().contains(".");
        // Without "and" the part has to be a written fraction: "2 half tablets" was read
        // already, "1-half" is not a sum.
        boolean written = part.text().indexOf('/', 1) >= 0 || part.text().length() == 1;
        return proper && (and || written)
                ? number(tokens, i, at, whole.value().plus(part.value())) : null;
    }

    /**
     * {@code 2 (two)}, {@code one (1)}: the same number said twice. Two different numbers are
     * left for the grammar to refuse.
     */
    private static SigTokens.Joined saidTwice(SigTokens tokens, int i) {
        boolean bracketed = tokens.isNumber(i) && tokens.is(i + 1, "(") && tokens.isNumber(i + 2)
                && tokens.is(i + 3, ")");
        return bracketed && tokens.at(i).value().sameValue(tokens.at(i + 2).value())
                ? tokens.joined(i, i + 3, SigToken.Kind.NUMBER, tokens.at(i).word(), tokens.at(i).value())
                : null;
    }

    private static SigTokens.Joined number(SigTokens tokens, int first, int last, String digits) {
        return number(tokens, first, last, ExactAmount.parse(digits));
    }

    private static SigTokens.Joined number(SigTokens tokens, int first, int last, ExactAmount value) {
        int whole = value.wholeValue();
        String word = whole >= 0 ? Integer.toString(whole) : "part";
        return tokens.joined(first, last, SigToken.Kind.NUMBER, word, value);
    }

    private static SigTokens.Joined joined(SigTokens tokens, int first, int last,
            SigToken.Kind kind, ExactAmount value) {
        StringBuilder word = new StringBuilder();
        for (int k = first; k <= last; k++) {
            word.append(tokens.at(k).word());
        }
        return tokens.joined(first, last, kind, word.toString(), value);
    }

    private static SigTokens.Joined unreadable(SigTokens tokens, int first, int last) {
        return joined(tokens, first, last, SigToken.Kind.UNREADABLE_NUMBER, null);
    }
}
