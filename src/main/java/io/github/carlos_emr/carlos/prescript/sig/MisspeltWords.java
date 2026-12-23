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

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Mends a misspelt dosing word that can only stand for one word: {@code 1 tabelt dialy x 4 weks}.
 *
 * <p>One letter may be wrong, missing, doubled or swapped with its neighbour, never the first one. The word is then
 * read as the one dosing word it is nearest to. A word that could be two of them ({@code weeky}), an ordinary word
 * ({@code dairy}) and a misspelt number are not mended, so they stay unread. A unit or a period is mended only after
 * its number.
 *
 * @since 2026-12-22
 */
final class MisspeltWords {

    /** Shorter words have too many neighbours that mean something else. */
    private static final int SHORTEST = 4;

    /** Words that are mended wherever they stand: times, meals, places of a spray and the supply. */
    private static final Set<String> ANYWHERE = Set.of("daily", "every", "twice", "once", "morning", "evening",
            "bedtime", "nightly", "weekly", "monthly", "hourly", "nostril", "nostrils", "supply", "dispense", "before",
            "after", "needed", "directed", "maximum", "breakfast", "supper", "dinner", "swallow", "regularly");
    /** Short spellings that are usual on prescriptions. */
    private static final Map<String, String> SHORT = Map.ofEntries(Map.entry("nite", "night"),
            Map.entry("nites", "nights"), Map.entry("nitely", "nightly"), Map.entry("tonite", "tonight"),
            Map.entry("bkfst", "breakfast"), Map.entry("bfast", "breakfast"), Map.entry("brkfst", "breakfast"),
            Map.entry("bkft", "breakfast"), Map.entry("brkfast", "breakfast"), Map.entry("pls", "please"),
            Map.entry("plz", "please"));
    /** Units and periods. */
    private static final Set<String> COUNTED = Set.of("tablet", "tablets", "capsule", "capsules", "caplet", "caplets",
            "puff", "puffs", "spray", "sprays", "drops", "patch", "patches", "inhalation", "inhalations", "suppository",
            "suppositories", "teaspoon", "teaspoons", "tablespoon", "tablespoons", "lozenge", "lozenges", "sachet",
            "sachets", "days", "weeks", "months", "hours");
    /** Words of their own that differ from one of the others by a letter. */
    private static final Set<String> ORDINARY = Set.of("dairy", "doily", "ever", "emery", "moaning", "mourning",
            "weakly", "trice", "twine", "supple", "alter", "aster", "super", "needled");

    private MisspeltWords() {
    }

    /**
     * Mends the misspelt words of a direction. A mended token keeps the text that was typed.
     *
     * @param tokens SigTokens the direction without the names of its product
     * @return SigTokens the direction with the words that were meant
     */
    static SigTokens mended(SigTokens tokens) {
        return tokens.join(MisspeltWords::mend);
    }

    private static SigTokens.Joined mend(SigTokens tokens, int i) {
        String word = tokens.at(i).word();
        if (SHORT.containsKey(word)) {
            return tokens.joined(i, i, SigToken.Kind.WORD, SHORT.get(word), null);
        }
        boolean unknown = tokens.at(i).kind() == SigToken.Kind.WORD && word.length() >= SHORTEST
                && !SigVocabulary.hasMeaning(word) && !ComplaintWords.contains(word) && !ORDINARY.contains(word);
        String meant = unknown ? meant(word) : null;
        boolean mended = meant != null && (ANYWHERE.contains(meant) || tokens.isNumber(i - 1));
        return mended ? tokens.joined(i, i, SigToken.Kind.WORD, meant, null) : null;
    }

    /** The only word that is one slip away, or {@code null} when there is none or more than one. */
    private static String meant(String word) {
        String found = null;
        for (Set<String> group : List.of(ANYWHERE, COUNTED)) {
            for (String other : group) {
                if (other.charAt(0) != word.charAt(0) || Spelling.distance(word, other) != 1) {
                    continue;
                }
                if (found != null && !meansTheSame(found, other)) {
                    return null;
                }
                found = found == null || other.length() < found.length() ? other : found;
            }
        }
        return found;
    }

    /** {@code tablet} and {@code tablets}. */
    private static boolean meansTheSame(String one, String other) {
        return other.equals(one + "s") || one.equals(other + "s");
    }
}
