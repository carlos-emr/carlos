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
 * Single-pass O(N) detector for one-day procedure, laboratory, and visit hold clauses such as
 * {@code Hold the morning dose before surgery} or {@code Hold on the day of bloodwork}.
 *
 * <p>Unifies the event-hold checks used by both {@link ConditionParser} and {@link PassedText}
 * without quadratic nested rescans.
 *
 * @since 2026-12-25
 */
final class HoldClauseDetector {

    private HoldClauseDetector() {
    }

    /**
     * Whether tokens after position {@code from} up to the end of the sentence or enclosing bracket
     * describe a one-day hold timed to a procedure, measurement, lab, or visit.
     *
     * @param tokens SigTokens tokenized direction
     * @param from   int index of the hold/skip verb
     * @return boolean {@code true} when a cue ({@code before}/{@code prior}/{@code until}/{@code on day|the})
     *         precedes an event, measurement, lab, perioperative, or visit token in the same clause
     */
    static boolean isOneDayEventHold(SigTokens tokens, int from) {
        boolean seenCue = false;
        for (int at = from + 1; !tokens.isEnd(at) && !tokens.endsSentence(at) && !tokens.is(at, ")"); at++) {
            if (seenCue && isEventTarget(tokens, at, true)) {
                return true;
            }
            if (!seenCue && isHoldCue(tokens, at)) {
                seenCue = true;
            }
        }
        return false;
    }

    /**
     * Whether the sentence slice {@code [from, to)} describes a one-day hold timed to a procedure,
     * measurement, lab, or perioperative event.
     *
     * @param tokens SigTokens tokenized direction
     * @param from   int inclusive start index
     * @param to     int exclusive end index
     * @return boolean {@code true} when a cue precedes an event, measurement, or lab/perioperative token
     */
    static boolean isEventHoldSentence(SigTokens tokens, int from, int to) {
        boolean seenCue = false;
        for (int at = from; at < to; at++) {
            if (seenCue && isEventTarget(tokens, at, false)) {
                return true;
            }
            if (!seenCue && isHoldCue(tokens, at)) {
                seenCue = true;
            }
        }
        return false;
    }

    private static boolean isHoldCue(SigTokens tokens, int at) {
        return tokens.is(at, "before", "prior", "until")
                || tokens.is(at, "on") && tokens.is(at + 1, "day", "the");
    }

    private static boolean isEventTarget(SigTokens tokens, int at, boolean includeVisits) {
        return tokens.in(at, SigVocabulary.EVENTS)
                || tokens.in(at, SigVocabulary.MEASUREMENTS)
                || tokens.in(at, SigVocabulary.EVENT_HOLD_TARGETS)
                || includeVisits && tokens.in(at, SigVocabulary.VISITS);
    }
}
