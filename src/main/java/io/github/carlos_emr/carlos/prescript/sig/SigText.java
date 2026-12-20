/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

/**
 * Written directions in the normal form every parsing stage reads, beside the text as written.
 *
 * <p>Directions are free text, often pasted, so they can hold long runs of blank lines, CRLF line
 * ends or tabs. Normalising them once, before any scan, means no later pattern meets a whitespace
 * run it could backtrack over, and the same directions read the same however they were spaced.
 * The normal form changes whitespace only:
 * <ul>
 *   <li>{@code \r\n} and a lone {@code \r} become {@code \n};</li>
 *   <li>a run of whitespace that holds a line break becomes one {@code \n};</li>
 *   <li>any other run of two or more whitespace characters becomes its first character.</li>
 * </ul>
 * Whitespace is what {@link Character#isWhitespace(char)} accepts. The normal form is built in one
 * pass over the characters, so it is linear in the length of the input.
 *
 * <p>Directions whose normal form is longer than {@link #MAX_LENGTH} are {@link #tooLong()}: they
 * are saved as written and nothing in them is parsed (owner decision D3), which bounds the work
 * any later stage can be asked to do.
 *
 * @param raw  String the directions as written; never {@code null}
 * @param text String the normal form of {@code raw}; never {@code null}
 * @since 2026-12-20
 */
public record SigText(String raw, String text) {

    /** The longest normal form, in characters, that is parsed. */
    public static final int MAX_LENGTH = 8_000;

    /**
     * Ensures neither text is {@code null}.
     */
    public SigText {
        raw = raw == null ? "" : raw;
        text = text == null ? "" : text;
    }

    /**
     * Normalises written directions.
     *
     * @param raw String directions as written, possibly {@code null} (read as empty)
     * @return SigText the directions and their normal form
     */
    public static SigText of(String raw) {
        String written = raw == null ? "" : raw;
        return new SigText(written, normalise(written));
    }

    /**
     * Whether the normal form is longer than {@link #MAX_LENGTH}, so the directions are not parsed.
     *
     * @return boolean {@code true} above the bound
     */
    public boolean tooLong() {
        return text.length() > MAX_LENGTH;
    }

    private static String normalise(String written) {
        int length = written.length();
        StringBuilder out = null;
        int i = 0;
        while (i < length) {
            char c = written.charAt(i);
            if (!Character.isWhitespace(c)) {
                if (out != null) {
                    out.append(c);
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
}
