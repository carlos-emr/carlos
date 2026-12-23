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
 * One word, number or symbol of written directions.
 *
 * <p>The lexer decides everything that depends on spelling, so no later stage looks at characters:
 * a parser compares {@link #word()}, which is one agreed spelling ({@code b.i.d.}, {@code BID} and
 * {@code bid} are all {@code bid}), and reads an amount from {@link #value()}. {@link #text()} keeps
 * the directions as typed for the few rules where capitals matter ({@code OS} is an eye, {@code os}
 * after {@code per} is the mouth).
 *
 * @param kind     Kind what the token is
 * @param text     String the characters as typed
 * @param word     String the agreed lower-case spelling the parsers compare; a digit string for a number
 * @param value    ExactAmount the amount of a {@link Kind#NUMBER}, the day of an ordinal such as
 *                 {@code 15th}, or {@code null}
 * @param start    int index of the first character in the directions
 * @param end      int index after the last character
 * @param attached boolean whether nothing separates this token from the one before it
 * @since 2026-12-22
 */
record SigToken(Kind kind, String text, String word, ExactAmount value, int start, int end, boolean attached) {

    /** What a token is. */
    enum Kind {
        /**
         * An amount with an exact value: {@code 2}, {@code 0.5}, {@code 1/2},
         * {@code 1 1/2}, {@code one}, {@code 1,000}.
         */
        NUMBER,
        /** Two or three numbers with a slash that are not an amount: {@code 250/50}, {@code 140/90}, {@code 2/52}. */
        RATIO,
        /** Digits that make no number anyone can be sure of: {@code 1,5}, {@code 1/0}, {@code 1.2.3}. */
        UNREADABLE_NUMBER,
        /** A time of day with minutes: {@code 8:30}. */
        CLOCK_TIME,
        /** A calendar date in digits: {@code 2026-12-22}. */
        DATE,
        /** A word or an abbreviation. */
        WORD,
        /** Something that is measured, not taken: {@code BP}, {@code INR}, {@code blood sugar}. */
        MEASUREMENT,
        /** {@code <}, {@code >=}, {@code =}. */
        COMPARISON,
        /** Any other symbol; brackets of every shape are round and dashes of every length are {@code -}. */
        PUNCTUATION,
        /** The end of a line. */
        LINE_BREAK,
        /** The place before the first token and after the last one. */
        NONE
    }

    /** What a parser finds before the first token and after the last one. */
    static final SigToken ABSENT = new SigToken(Kind.NONE, "", "", null, 0, 0, false);

    /**
     * Whether this token is one of some words or symbols.
     *
     * @param words String[] agreed spellings
     * @return boolean {@code true} when the token's {@link #word()} is one of them
     */
    boolean is(String... words) {
        for (String candidate : words) {
            if (word.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether this token is an amount with a known value.
     *
     * @return boolean {@code true} for a {@link Kind#NUMBER}
     */
    boolean isNumber() {
        return kind == Kind.NUMBER;
    }

    /**
     * Whether this token is the number one in letters, which often stands for a dose: {@code the last one at bedtime}.
     *
     * @return boolean {@code true} for {@code one}, but not for {@code 1}
     */
    boolean isWordOne() {
        return isNumber() && value.sameValue(ExactAmount.ONE) && Character.isLetter(text.charAt(0));
    }

    /**
     * Whether this token is a word or something measured.
     *
     * @return boolean {@code true} when the token is spelled with letters
     */
    boolean isWord() {
        return kind == Kind.WORD || kind == Kind.MEASUREMENT;
    }

    /**
     * Whether the word was typed with an optional plural, as in {@code eye(s)}: the reader is left
     * to decide how many.
     *
     * @return boolean {@code true} when {@code (s)} or {@code (es)} followed the word
     */
    boolean hasOptionalPlural() {
        return kind == Kind.WORD && text.endsWith(")");
    }

    /**
     * The numbers of a {@link Kind#RATIO}.
     *
     * @return List of ExactAmount the numbers in written order
     */
    List<ExactAmount> ratioParts() {
        List<ExactAmount> parts = new ArrayList<>();
        int start = 0;
        for (int slash = word.indexOf('/'); start >= 0; slash = word.indexOf('/', start)) {
            parts.add(ExactAmount.parse(slash < 0 ? word.substring(start) : word.substring(start, slash)));
            start = slash < 0 ? -1 : slash + 1;
        }
        return parts;
    }

    /**
     * The whole number this token holds.
     *
     * @return int the value of a whole number small enough for an {@code int}, otherwise {@code -1}
     */
    int wholeValue() {
        return value == null ? -1 : value.wholeValue();
    }
}
