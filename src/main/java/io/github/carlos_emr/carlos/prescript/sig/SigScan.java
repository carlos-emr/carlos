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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Character-level helpers of {@code io.github.carlos_emr.carlos.prescript.sig}: case folding with
 * {@link Locale#ROOT}, digit and word characters, whitespace skipping, the word at or before an
 * offset, and same-length rewrites of a region. They decide nothing about what a word means; that
 * is {@link SigLexer}'s and {@link SigVocabulary}'s.
 *
 * @since 2026-12-20
 */
final class SigScan {

    private static final Pattern WORD = Pattern.compile("\\w++");

    static String lowerCase(String text) {
        return text == null ? null : text.toLowerCase(Locale.ROOT);
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static boolean isWordCharacter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || isDigit(c) || c == '_';
    }

    static int decimalEndAt(String text, int start) {
        if (start < 0 || start >= text.length()) {
            return -1;
        }
        int index = start;
        while (index < text.length() && isDigit(text.charAt(index))) {
            index++;
        }
        if (index < text.length() && text.charAt(index) == '.') {
            int dot = index;
            index++;
            int fracStart = index;
            while (index < text.length() && isDigit(text.charAt(index))) {
                index++;
            }
            if (index > fracStart) {
                return index;
            }
            return dot > start ? dot : -1;
        }
        return index > start ? index : -1;
    }

    static int skipWhitespaceForward(String text, int start) {
        int index = Math.max(0, start);
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    static int skipWhitespaceBackward(String text, int endExclusive) {
        int index = Math.min(endExclusive, text.length());
        while (index > 0 && Character.isWhitespace(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    static boolean hasTokenBoundaryAt(String text, int index) {
        return index >= text.length() || Character.isWhitespace(text.charAt(index));
    }

    static boolean hasTokenBoundaryBefore(String text, int index) {
        return index <= 0 || Character.isWhitespace(text.charAt(index - 1));
    }

    static String wordAt(String text, int start, int limit) {
        int end = start;
        int stop = Math.min(limit, text.length());
        while (end < stop && Character.isLetter(text.charAt(end))) {
            end++;
        }
        if (end == start || (end < text.length() && Character.isLetterOrDigit(text.charAt(end)))) {
            return null;
        }
        return text.substring(start, end);
    }

    static String wordBefore(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        return text.substring(start, wordEnd);
    }

    static int wordBeforeStart(String text, int end) {
        int wordEnd = skipWhitespaceBackward(text, end);
        int start = wordEnd;
        while (start > 0 && (Character.isLetter(text.charAt(start - 1))
                || text.charAt(start - 1) == '\'' || text.charAt(start - 1) == '\u2019')) {
            start--;
        }
        return start;
    }

    static List<String> wordsOf(String text) {
        List<String> words = new ArrayList<>();
        Matcher word = WORD.matcher(text);
        while (word.find()) {
            words.add(lowerCase(word.group()));
        }
        return words;
    }

    static String replaceRegionWithSpaces(String text, int start, int end) {
        return text.substring(0, start) + " ".repeat(end - start) + text.substring(end);
    }

    static String stripTrailingCommas(String segment) {
        int start = 0;
        int end = segment.length();
        while (start < end && segment.charAt(start) <= ' ') {
            start++;
        }
        while (end > start && (segment.charAt(end - 1) <= ' ' || segment.charAt(end - 1) == ',')) {
            end--;
        }
        return segment.substring(start, end);
    }

    private SigScan() {
    }
}
