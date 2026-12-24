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
 * @param text String the normal form; never {@code null}
 * @since 2026-12-20
 */
record SigText(String text) {

    /** The longest normal form, in characters, that is read. */
    static final int MAX_LENGTH = 8_000;

    /**
     * Brings written directions into the normal form.
     *
     * @param written String directions as written; {@code null} counts as empty
     * @return SigText the normal form
     */
    static SigText of(String written) {
        return new SigText(written == null ? "" : normalise(written));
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
        int length = written.length();
        StringBuilder out = null;
        int i = 0;
        while (i < length) {
            char c = written.charAt(i);
            if (!Character.isWhitespace(c)) {
                char folded = isApostrophe(c) ? '\'' : c;
                if (folded != c && out == null) {
                    out = new StringBuilder(length);
                    out.append(written, 0, i);
                }
                if (out != null) {
                    out.append(folded);
                }
                i++;
                continue;
            }
            int runEnd = i;
            boolean lineBreak = false;
            while (runEnd < length && Character.isWhitespace(written.charAt(runEnd))) {
                char w = written.charAt(runEnd);
                lineBreak |= w == '\n' || w == '\r';
                runEnd++;
            }
            char separator = lineBreak ? '\n' : c;
            boolean unchanged = runEnd - i == 1 && separator == c;
            if (!unchanged && out == null) {
                // Copy lazily: most directions are already in normal form and are returned as they are.
                out = new StringBuilder(length);
                out.append(written, 0, i);
            }
            if (out != null) {
                out.append(separator);
            }
            i = runEnd;
        }
        return out == null ? written : out.toString();
    }

    private static boolean isApostrophe(char c) {
        return c == '\u2019' || c == '\u2018' || c == '\u02BC' || c == '\u2032';
    }
}
