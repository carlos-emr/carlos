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
 * Recognises lengths that are not those of the whole treatment: the part before or after an event, and the time that a
 * state has to last before the treatment ends.
 *
 * @since 2026-12-23
 */
final class EventLengthParser {

    /** A condition is searched back so far for its {@code until}. */
    private static final int CONDITION_REACH = 12;
    private static final String[] BEFORE = {"before", "prior", "pre", "preop", "preoperatively"};
    private static final String[] AFTER = {"after", "post", "following", "upon", "once", "postop", "postoperatively"};
    private static final String[] BEGINS = {"start", "starting", "starts", "begin", "beginning", "commence",
            "commencing", "take", "use"};
    /** Verbs and nouns of a sentence that says something else about the time around the event. */
    private static final String[] NOT_TREATMENT = {"stop", "stopping", "hold", "discontinue", "skip", "omit", "follow",
            "followup", "follow-up", "see", "visit", "appointment", "recheck", "labs", "bloodwork", "review", "return"};
    /** What {@code until} names when the treatment itself is over: {@code until finished x 7 days}. */
    private static final String[] COMPLETED = {"finished", "finish", "done", "complete", "completed", "gone", "used",
            "taken", "empty", "left", "longer", "seen", "reviewed", "review", "surgery", "appointment", "visit"};
    private static final String[] LASTING_STATES = {"afebrile", "free", "normal", "stable", "asymptomatic", "negative",
            "therapeutic", "no", "without"};

    private final SigTokens tokens;
    private final AmountParser amounts;

    /**
     * Reads the lengths of one direction.
     *
     * @param tokens  SigTokens the direction
     * @param amounts AmountParser reader of its amounts
     */
    EventLengthParser(SigTokens tokens, AmountParser amounts) {
        this.tokens = tokens;
        this.amounts = amounts;
    }

    /**
     * Whether a length covers only one side of an event: {@code start 1 day before surgery, continue for 14 days
     * after}, {@code x 3 days before surgery and 2 weeks after}, {@code x 3 days before and after surgery}.
     *
     * @param next int position after the length
     * @return boolean {@code true} when the direction also has a part on the other side of the event
     */
    boolean isOnePartAroundAnEvent(int next) {
        boolean before = tokens.is(next, BEFORE);
        String[] otherSide = before ? AFTER : BEFORE;
        boolean both = before && tokens.is(next + 1, "and", "&", "+", "/") && tokens.is(next + 2, AFTER);
        boolean besideAnEvent = before || tokens.is(next, AFTER);
        for (int at = 0; besideAnEvent && !both && at < tokens.size(); at++) {
            both = tokens.is(at, otherSide) && isPartOfTreatment(at, tokens.clauseStart(next));
        }
        return both;
    }

    /** {@code 3 days before}, {@code the day after}; in another sentence only after a word such as {@code start}. */
    private boolean isPartOfTreatment(int at, int sentence) {
        boolean time = SigVocabulary.DAYS_IN.containsKey(tokens.at(at - 1).word())
                || tokens.is(at - 1, "night", "evening");
        boolean counted = tokens.isNumber(at - 2) || tokens.is(at - 2, "the") || tokens.is(at - 2, BEGINS);
        boolean begins = tokens.clauseStart(at) == sentence;
        boolean other = !time || !counted;
        for (int k = at - 2; !other && k >= tokens.clauseStart(at) && !tokens.is(k, ","); k--) {
            other = tokens.is(k, NOT_TREATMENT);
            begins |= tokens.is(k, BEGINS);
        }
        return begins && !other;
    }

    /**
     * How long a state has to last before the treatment ends: {@code until afebrile x 48 hours}, {@code until INR 2-3
     * x 2 days}.
     *
     * @param i int position of {@code for} or {@code x}
     * @return int position after the length, or -1 when it may be that of the treatment
     */
    int lengthOfState(int i) {
        int until = tokens.is(i, "for", "x") ? openCondition(i) : -1;
        boolean lasting = false;
        for (int at = until + 1; until >= 0 && at < i; at++) {
            lasting |= tokens.is(at, LASTING_STATES) || tokens.at(at).kind() == SigToken.Kind.MEASUREMENT;
        }
        int from = tokens.skip(i + 1, "at", "least", "about", "a", "minimum", "of", "more", "than", "over", "the", "last");
        AmountParser.Range length = lasting ? amounts.range(from) : null;
        int unit = length == null ? 0 : tokens.is(length.next(), "-") ? length.next() + 1 : length.next();
        boolean time = tokens.in(unit, SigVocabulary.HOUR_WORDS)
                || SigVocabulary.DAYS_IN.containsKey(tokens.at(unit).word());
        return length != null && time ? unit + 1 : -1;
    }

    /**
     * Whether {@code for} may say how long a state has to last: {@code until clear for 14 days}. {@code Until clear x
     * 14 days} is written for the length of the treatment.
     *
     * @param i int position of the length
     * @return boolean {@code true} when the length can be read both ways
     */
    boolean mayBeLengthOfState(int i) {
        return tokens.is(i, "for") && openCondition(i) >= 0;
    }

    /** The {@code until} whose condition a length follows, or -1 when there is none or the treatment is completed. */
    private int openCondition(int i) {
        int first = Math.max(tokens.clauseStart(i), i - CONDITION_REACH);
        for (int at = i - 1; at >= first && !tokens.is(at, ",", ")", "or", "then") && !tokens.is(at, COMPLETED); at--) {
            if (tokens.is(at, "until", "till", "til")) {
                return at < i - 1 ? at : -1;
            }
        }
        return -1;
    }
}
