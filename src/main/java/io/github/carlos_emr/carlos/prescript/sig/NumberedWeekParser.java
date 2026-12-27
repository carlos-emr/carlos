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
 * Reads weeks that are named by a number: {@code Week 1: 1 tab daily, week 2: 2 tabs daily}.
 *
 * <p>Weeks that begin with the first and follow each other are the steps of a course, so each step lasts as long as
 * its weeks. Any other numbered week, as in {@code weeks 0, 2 and 6}, belongs to a plan that nobody can count.
 *
 * @since 2026-12-22
 */
final class NumberedWeekParser {

    private static final int DAYS_A_WEEK = 7;
    private static final String[] WEEK = {"week", "weeks", "wk", "wks"};

    /**
     * Weeks that are named together.
     *
     * @param start  int position of the first word
     * @param first  int number of the first week
     * @param last   int number of the last week
     * @param inARow boolean whether no week between them is left out
     * @param next   int position after them
     */
    private record Weeks(int start, int first, int last, boolean inARow, int next) {
    }

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    /** The weeks of each step, or nothing when the numbered weeks do not make up a course. */
    private final List<Weeks> steps;

    /**
     * Finds the numbered weeks of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reads units, because a number with a unit is the next dose
     * @param schedules ScheduleParser reads schedules, because a number with a schedule is the next dose
     */
    NumberedWeekParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        List<Weeks> named = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            Weeks weeks = weeksAt(i);
            if (weeks != null) {
                named.add(weeks);
                i = weeks.next() - 1;
            }
        }
        steps = isCourse(named) ? List.copyOf(named) : List.of();
    }

    /**
     * Reads the weeks of a step: {@code week 1}, {@code for the first week}, {@code in weeks 5 to 8}.
     *
     * @param i int position
     * @return PhraseMatch how long they are, or {@code null}
     */
    PhraseMatch<Course> step(int i) {
        int start = start(i);
        for (Weeks weeks : steps) {
            if (weeks.start() == start) {
                int count = weeks.last() - weeks.first() + 1;
                return new PhraseMatch<>(Course.of(ExactAmount.of(count), DAYS_A_WEEK), weeks.next());
            }
        }
        return null;
    }

    /**
     * Reads weeks that are no steps of a course: {@code in week 3}, {@code in weeks 0, 2 and 6}.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int uncounted(int i) {
        int start = start(i);
        Weeks weeks = step(i) == null && !isOrdinal(start) ? weeksAt(start) : null;
        // "0,1" cannot be read as a number
        boolean unreadable = tokens.is(start, WEEK)
                && tokens.at(start + 1).kind() == SigToken.Kind.UNREADABLE_NUMBER;
        return weeks != null ? weeks.next() : unreadable && amounts.unit(start + 2) == null ? start + 2 : -1;
    }

    private int start(int i) {
        return tokens.skip(i, "in", "on", "at", "during", "for", "x", "the");
    }

    /** Whether the weeks start with the first, leave none out and are all of the course. */
    private boolean isCourse(List<Weeks> named) {
        int before = 0;
        for (Weeks weeks : named) {
            int after = tokens.is(weeks.next(), "and") ? weeks.next() + 1 : weeks.next();
            boolean open = tokens.is(weeks.next(), "of", "on", "+")
                    || tokens.is(after, "onward", "onwards", "after", "beyond", "thereafter");
            if (!weeks.inARow() || weeks.first() != before + 1 || open) {
                return false;
            }
            before = weeks.last();
        }
        return named.size() > 1 || named.size() == 1 && isBeforeThen(named.getFirst().next());
    }

    private boolean isBeforeThen(int i) {
        int at = i;
        while (!tokens.isEnd(at) && !tokens.is(at, "then")) {
            at++;
        }
        return !tokens.isEnd(at);
    }

    /** {@code week 1}, {@code weeks 1 to 4}, {@code weeks 1 and 2}, {@code first week}, but not {@code x 1 week}. */
    private Weeks weeksAt(int i) {
        if (isOrdinal(i)) {
            boolean recurring = tokens.is(i - 1, "every", "each", "other");
            return recurring ? null : new Weeks(i, ordinal(i), ordinal(i), true, i + 2);
        }
        if (!tokens.is(i, WEEK) || tokens.isNumber(i - 1) || !isNumberOfWeek(i + 1)) {
            return null;
        }
        int first = tokens.at(i + 1).wholeValue();
        int last = first;
        int next = i + 2;
        boolean inARow = true;
        for (int more = nextWeek(next); more > next && isNumberOfWeek(more); more = nextWeek(next)) {
            int week = tokens.at(more).wholeValue();
            inARow &= week > last && (tokens.in(next, SigVocabulary.RANGE) || week == last + 1);
            last = week;
            next = more + 1;
        }
        return new Weeks(i, first, last, inARow, next);
    }

    private int nextWeek(int i) {
        int at = tokens.in(i, SigVocabulary.RANGE) ? i + 1 : tokens.skip(i, ",", "and", "&");
        return at > i && !tokens.is(i, ",") && tokens.is(at, WEEK) ? at + 1 : at;  // "week 1 and week 2"
    }

    /** A number with a unit or a schedule is the next dose: {@code in week 1, 2 tabs BID}. */
    private boolean isNumberOfWeek(int i) {
        return tokens.isNumber(i) && tokens.at(i).wholeValue() >= 0 && amounts.unit(i + 1) == null
                && (schedules.schedule(i + 1) == null || tokens.is(i - 1, WEEK));
    }

    /** {@code first week}, {@code 2nd week}. */
    private boolean isOrdinal(int i) {
        return tokens.is(i + 1, "week", "wk") && ordinal(i) > 0;
    }

    private int ordinal(int i) {
        SigToken token = tokens.at(i);
        return token.isWord() && token.wholeValue() > 0
                ? token.wholeValue() : SigVocabulary.ORDINALS.getOrDefault(token.word(), 0);
    }
}
