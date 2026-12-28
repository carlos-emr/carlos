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

import java.util.Set;

/**
 * Recognises a word that is nearly one of a list of words: a letter wrong, missing, doubled or swapped.
 *
 * <p>Such a word is reported to the prescriber, unless {@link MisspeltWords} knows which word was meant.
 *
 * @since 2026-12-22
 */
final class Spelling {

    /** Shorter words have too many neighbours that mean something else. */
    private static final int SHORTEST = 4;
    private static final int LONG = 7;

    private Spelling() {
    }

    /**
     * Whether a word is nearly one of several others. Words of seven letters and more may differ by two letters.
     *
     * @param word  String agreed lower-case spelling
     * @param words Set of String the words it is compared with
     * @return boolean {@code true} when it is nearly one of them
     */
    static boolean isNearly(String word, Set<String> words) {
        if (word.length() < SHORTEST || !Character.isLetter(word.charAt(0))) {
            return false;
        }
        int slips = word.length() >= LONG ? 2 : 1;
        for (String other : words) {
            if (Math.abs(other.length() - word.length()) <= slips && distance(word, other) <= slips) {
                return true;
            }
        }
        return false;
    }

    /**
     * How many slips turn one word into the other: a letter put in, left out or replaced, or two neighbours swapped.
     *
     * @param a String one word
     * @param b String the other
     * @return int the number of slips
     */
    static int distance(String a, String b) {
        int[][] slips = new int[a.length() + 1][b.length() + 1];                   // between the first i and j letters
        for (int i = 0; i <= a.length(); i++) {
            for (int j = 0; j <= b.length(); j++) {
                if (i == 0 || j == 0) {
                    slips[i][j] = i + j;
                    continue;
                }
                int replaced = slips[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                slips[i][j] = Math.min(replaced, Math.min(slips[i - 1][j], slips[i][j - 1]) + 1);
                boolean swapped = i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2)
                        && a.charAt(i - 2) == b.charAt(j - 1);
                if (swapped) {
                    slips[i][j] = Math.min(slips[i][j], slips[i - 2][j - 2] + 1);
                }
            }
        }
        return slips[a.length()][b.length()];
    }
}
