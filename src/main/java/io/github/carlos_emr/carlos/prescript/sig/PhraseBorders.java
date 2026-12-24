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
import java.util.Set;

/**
 * Checks the border between two phrases. A phrase that ends on a number may not leave the unit of that number to the
 * next reader ({@code Dispense 90 | -day supply}, {@code no more than 4 | per day}), and a word that limits what follows
 * may not be passed over in front of something that is read ({@code until | day 10}). Such a reading is a guess, so it
 * gives no quantity.
 *
 * @since 2026-12-24
 */
final class PhraseBorders {

    private static final String[] LIMITS_WHAT_FOLLOWS = {"until", "till", "til", "through", "thru", "per"};
    private static final String[] LIMITS = {"than", "max", "maximum", "to", "exceed", "exceeding", "most", "limit"};
    private static final String[] INSIDE_A_MEASURE = {"-", "/", "per", "a", "an", "in", "every"};
    private static final Set<String> UNITS = Set.of("day", "days", "week", "weeks", "wk", "wks", "month", "months",
            "mo", "mos", "year", "years", "hour", "hours", "h", "hr", "hrs", "minute", "minutes", "min", "night",
            "nights", "d", "daily", "tab", "tabs", "tablets", "cap", "caps", "capsules", "doses");

    private final SigPhraseScan scan;
    private boolean limitPassed;
    private boolean wordPassed;

    PhraseBorders(SigPhraseScan scan) {
        this.scan = scan;
    }

    /**
     * Looks at the border in front of and behind what one reader has just taken.
     *
     * @param i      int first token that the reader took
     * @param next   int first token that it left
     * @param inNote boolean whether it was read as part of a note
     * @param known  int number of phrases before
     */
    void check(int i, int next, boolean inNote, int known) {
        SigTokens tokens = scan.tokens;
        List<SigPhrase> phrases = scan.phrases();
        boolean read = phrases.size() > known;
        SigPhrase last = read ? phrases.getLast() : null;
        boolean oneDay = read && wordPassed && next == i + 2 && tokens.is(i, "day", "d");
        boolean limit = last instanceof SigPhrase.OnCondition && tokens.is(next - 2, LIMITS);
        boolean cut = (limit || last instanceof SigPhrase.Dispensed) && tokens.isNumber(next - 1)
                && isInsideMeasure(next);
        if (read && limitPassed || oneDay || cut) {
            scan.doubt(SigDoubt.UNREAD_AMOUNT, i);
        }
        wordPassed = !read && next > i && tokens.isWord(next - 1);
        limitPassed = wordPassed && !inNote && tokens.is(next - 1, LIMITS_WHAT_FOLLOWS);
        if (limitPassed && tokens.is(next - 1, "per") && tokens.isNumber(next)) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, next);
        }
    }

    /** {@code 90-day}, {@code 4 per day}, {@code 4 every 24 hours}: the measure goes on behind its first number. */
    private boolean isInsideMeasure(int next) {
        int at = scan.tokens.skip(next, INSIDE_A_MEASURE);
        at = scan.tokens.isNumber(at) ? scan.tokens.skip(at + 1, "-") : at;
        return scan.tokens.in(at, UNITS);
    }
}
