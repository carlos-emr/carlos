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
 * Written directions with their white space in one normal form, which the lexer reads.
 *
 * <p>Directions are often pasted, with blank lines, tabs or Windows line ends. The normal form changes white space
 * only: a run that holds a line break becomes one {@code \n}, and any other run becomes its first character. It is
 * built in one pass, so that its cost grows with the length of the text and nothing else.
 *
 * <p>Longer directions than {@link #MAX_LENGTH} are {@link #tooLong()}: they are saved as written and nothing in them
 * is read (owner decision D3).
 *
 * @since 2026-12-20
 */
final class SigText {

    private final String written;
    private final String text;
    private final int[] offsets;

    private SigText(String written, String text) {
        this.written = written;
        this.text = text;
        offsets = text.length() == written.length() || tooLong() ? null : sourceOffsets(written, text.length());
    }

    /** A string already normalized by a caller. Its indices are its own source positions. */
    static SigText normalized(String text) {
        return new SigText(text, text);
    }

    String text() {
        return text;
    }

    /** Half-open UTF-16 interval in the original directions, as used by text selection on the card. */
    record Span(int start, int end, String words) {
    }

    Span span(int from, int to) {
        int start = offsets == null ? from : offsets[from];
        int end = offsets == null ? to : offsets[to];
        return new Span(start, end, written.substring(start, end));
    }

    /** Only whitespace runs and supported base/mark pairs collapse more than one code unit. */
    private static int[] sourceOffsets(String written, int length) {
        int[] positions = new int[length + 1];
        int i = 0;
        for (int at = 0; at < length; at++) {
            positions[at] = i;
            char c = written.charAt(i++);
            if (Character.isWhitespace(c)) {
                while (i < written.length() && Character.isWhitespace(written.charAt(i))) {
                    i++;
                }
            } else if (i < written.length() && LATIN_COMPOSED.containsKey((c << 16) | written.charAt(i))) {
                i++;
            }
        }
        positions[length] = i;
        return positions;
    }

    /** The longest normal form, in characters, that is read. */
    static final int MAX_LENGTH = 8_000;

    // Existing records may contain pasted runs of 64,000 CRLF pairs. Bound the input
    // before constructing offsets, then enforce the normal-form limit before lexing.
    private static final int MAX_STORED_LENGTH = 128 * 1024;

    /**
     * Brings written directions into the normal form.
     *
     * @param written String directions as written; {@code null} counts as empty
     * @return SigText the normal form
     */
    static SigText of(String written) {
        if (written == null) return normalized("");
        return new SigText(written, written.length() > MAX_STORED_LENGTH ? written : normalise(written));
    }

    /**
     * Whether the directions are too long to be read.
     *
     * @return boolean {@code true} above {@link #MAX_LENGTH}
     */
    boolean tooLong() {
        return text.length() > MAX_LENGTH;
    }

    private static String normalise(String written) {
        String composed = composeLatinAccents(written);
        int length = composed.length();
        StringBuilder out = null;
        int i = 0;
        while (i < length) {
            char c = composed.charAt(i);
            if (!Character.isWhitespace(c)) {
                char folded = isApostrophe(c) ? '\'' : c;
                if (folded != c && out == null) {
                    out = new StringBuilder(length);
                    out.append(composed, 0, i);
                }
                if (out != null) {
                    out.append(folded);
                }
                i++;
                continue;
            }
            int runEnd = i;
            boolean lineBreak = false;
            while (runEnd < length && Character.isWhitespace(composed.charAt(runEnd))) {
                char w = composed.charAt(runEnd);
                lineBreak |= w == '\n' || w == '\r';
                runEnd++;
            }
            char separator = lineBreak ? '\n' : c;
            boolean unchanged = runEnd - i == 1 && separator == c;
            if (!unchanged && out == null) {
                // Copy lazily: most directions are already in normal form and are returned as they are.
                out = new StringBuilder(length);
                out.append(composed, 0, i);
            }
            if (out != null) {
                out.append(separator);
            }
            i = runEnd;
        }
        return out == null ? composed : out.toString();
    }

    private static boolean isApostrophe(char c) {
        return c == '\u2019' || c == '\u2018' || c == '\u02BC' || c == '\u2032';
    }

    /**
     * ASCII case-insensitive equality for short clinical codes and words.
     *
     * @param first  String first text; may be {@code null}
     * @param second String second text; may be {@code null}
     * @return boolean {@code true} when equal after folding ASCII {@code A-Z} to {@code a-z}
     */
    static boolean sameAscii(String first, String second) {
        if (first == null || second == null || first.length() != second.length()) {
            return first == null && second == null;
        }
        for (int i = 0; i < first.length(); i++) {
            if (foldAsciiLower(first.charAt(i)) != foldAsciiLower(second.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Folds ASCII {@code A-Z} to {@code a-z}, leaving every other character as written.
     *
     * @param value String text to fold
     * @return String folded text
     */
    static String asciiLower(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                char[] out = value.toCharArray();
                for (int j = i; j < out.length; j++) {
                    out[j] = foldAsciiLower(out[j]);
                }
                return new String(out);
            }
        }
        return value;
    }

    /**
     * Folds ASCII {@code a-z} to {@code A-Z}, leaving every other character as written.
     *
     * @param value String text to fold
     * @return String folded text
     */
    static String asciiUpper(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'a' && c <= 'z') {
                char[] out = value.toCharArray();
                for (int j = i; j < out.length; j++) {
                    out[j] = foldAsciiUpper(out[j]);
                }
                return new String(out);
            }
        }
        return value;
    }

    /**
     * Whether {@code value} contains no lowercase ASCII letter {@code a-z}.
     *
     * @param value String text to inspect
     * @return boolean {@code true} when every ASCII letter in {@code value} is uppercase
     */
    static boolean isAsciiUpper(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'a' && c <= 'z') {
                return false;
            }
        }
        return true;
    }

    /**
     * Lowers letters code-point by code-point (including French accented capitals such as {@code \u00C9} to
     * {@code \u00E9}) without locale-dependent string expansion.
     *
     * @param value String text to lower
     * @return String lowered text
     */
    static String lowerLetters(String value) {
        int length = value.length();
        StringBuilder out = null;
        for (int i = 0; i < length; ) {
            int cp = value.codePointAt(i);
            int lower = Character.toLowerCase(cp);
            if (lower != cp && out == null) {
                out = new StringBuilder(length);
                out.append(value, 0, i);
            }
            if (out != null) {
                out.appendCodePoint(lower);
            }
            i += Character.charCount(cp);
        }
        return out == null ? value : out.toString();
    }

    /** Maximum schedule or cycle period in days accepted without treating the number as an overflow/mistake. */
    static final int MAX_PERIOD_DAYS = 36_500;

    /** Common Latin base + combining diacritic pairs (French, Spanish, Portuguese, Polish) composed without Normalizer. */
    private static final java.util.Map<Integer, Character> LATIN_COMPOSED = java.util.Map.ofEntries(
            composed('a', '\u0300', '\u00E0'), composed('A', '\u0300', '\u00C0'),
            composed('a', '\u0301', '\u00E1'), composed('A', '\u0301', '\u00C1'),
            composed('a', '\u0302', '\u00E2'), composed('A', '\u0302', '\u00C2'),
            composed('a', '\u0303', '\u00E3'), composed('A', '\u0303', '\u00C3'),
            composed('c', '\u0301', '\u0107'), composed('C', '\u0301', '\u0106'),
            composed('c', '\u0327', '\u00E7'), composed('C', '\u0327', '\u00C7'),
            composed('e', '\u0300', '\u00E8'), composed('E', '\u0300', '\u00C8'),
            composed('e', '\u0301', '\u00E9'), composed('E', '\u0301', '\u00C9'),
            composed('e', '\u0302', '\u00EA'), composed('E', '\u0302', '\u00CA'),
            composed('e', '\u0308', '\u00EB'), composed('E', '\u0308', '\u00CB'),
            composed('i', '\u0301', '\u00ED'), composed('I', '\u0301', '\u00CD'),
            composed('i', '\u0302', '\u00EE'), composed('I', '\u0302', '\u00CE'),
            composed('i', '\u0308', '\u00EF'), composed('I', '\u0308', '\u00CF'),
            composed('n', '\u0301', '\u0144'), composed('N', '\u0301', '\u0143'),
            composed('n', '\u0303', '\u00F1'), composed('N', '\u0303', '\u00D1'),
            composed('o', '\u0301', '\u00F3'), composed('O', '\u0301', '\u00D3'),
            composed('o', '\u0302', '\u00F4'), composed('O', '\u0302', '\u00D4'),
            composed('o', '\u0303', '\u00F5'), composed('O', '\u0303', '\u00D5'),
            composed('s', '\u0301', '\u015B'), composed('S', '\u0301', '\u015A'),
            composed('u', '\u0300', '\u00F9'), composed('U', '\u0300', '\u00D9'),
            composed('u', '\u0301', '\u00FA'), composed('U', '\u0301', '\u00DA'),
            composed('u', '\u0302', '\u00FB'), composed('U', '\u0302', '\u00DB'),
            composed('u', '\u0308', '\u00FC'), composed('U', '\u0308', '\u00DC'),
            composed('z', '\u0301', '\u017A'), composed('Z', '\u0301', '\u0179'));

    private static java.util.Map.Entry<Integer, Character> composed(char base, char mark, char combined) {
        return java.util.Map.entry((base << 16) | mark, combined);
    }

    /**
     * Composes common decomposed Latin base+diacritic pairs (such as {@code e\u0301} to {@code \u00E9}) in a single
     * linear pass without invoking Unicode {@code Normalizer} (preserving distinct symbols such as Kelvin
     * {@code \u212A} and micro/mu {@code \u00B5}/{@code \u03BC}).
     *
     * @param value String text to compose
     * @return String composed text
     */
    static String composeLatinAccents(String value) {
        int length = value.length();
        StringBuilder out = null;
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            Character combined = null;
            if (i + 1 < length) {
                char next = value.charAt(i + 1);
                if (next >= '\u0300' && next <= '\u036F') {
                    combined = LATIN_COMPOSED.get((c << 16) | next);
                }
            }
            if (combined != null) {
                if (out == null) {
                    out = new StringBuilder(length);
                    out.append(value, 0, i);
                }
                out.append(combined.charValue());
                i++;
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? value : out.toString();
    }

    /**
     * Multiplies a positive count by a positive unit length in days, returning {@code -1} on non-positive input or
     * when the product exceeds {@link #MAX_PERIOD_DAYS}.
     *
     * @param count int positive count
     * @param unit  int positive days per unit
     * @return int bounded product in days, or {@code -1}
     */
    static int safeMultiplyDays(int count, int unit) {
        if (count <= 0 || unit <= 0) {
            return -1;
        }
        long product = (long) count * unit;
        return product > MAX_PERIOD_DAYS ? -1 : (int) product;
    }

    /**
     * Adds two positive day counts, returning {@code -1} on non-positive input or when the sum exceeds
     * {@link #MAX_PERIOD_DAYS}.
     *
     * @param first  int first positive day count
     * @param second int second positive day count
     * @return int bounded sum in days, or {@code -1}
     */
    static int safeAddDays(int first, int second) {
        if (first <= 0 || second <= 0) {
            return -1;
        }
        long sum = (long) first + second;
        return sum > MAX_PERIOD_DAYS ? -1 : (int) sum;
    }

    private static char foldAsciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    private static char foldAsciiUpper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - ('a' - 'A')) : c;
    }
}
