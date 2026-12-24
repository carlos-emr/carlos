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
 * Reads doses that belong to one event and not to a day: {@code the night before surgery},
 * {@code the day before and the day of the procedure}, {@code 13 hours, 7 hours and 1 hour before CT}, and those of a
 * series that is counted from its first dose: {@code at 0, 2 and 6 months}.
 *
 * <p>Nobody writes how often a course of chemotherapy or {@code each flight} comes back, so those are read but marked.
 *
 * @since 2026-12-23
 */
final class EventDoseParser {

    private static final String[] JOINTS = {",", "and", "&", "+"};
    /** Words between two moments of a series: {@code in 1 month and then in 6 months}. */
    private static final String[] SERIES_JOINTS = {",", "and", "&", "then", "again", "at", "in"};
    private static final String[] BEFORE = {"before", "prior"};
    private static final String[] BESIDE = {"before", "prior", "of", "after", "following"};
    /** Words between {@code before} and the event: {@code before your next heart surgery}. */
    private static final int MOST_WORDS = 3;
    /** More moments than anyone lists for one event. */
    private static final int MOST_MOMENTS = 12;
    /** How many tokens after a moment the event is looked for. */
    private static final int EVENT_REACH = 40;

    private final SigTokens tokens;
    private final AmountParser amounts;

    /**
     * The moments around one event.
     *
     * @param count   int how many there are
     * @param days    boolean whether each is a whole day: {@code the day before and the day of surgery}
     * @param repeats boolean whether the event comes back an unknown number of times
     * @param next    int position after the last one
     */
    record Moments(int count, boolean days, boolean repeats, int next) {
    }

    /**
     * Doses at times that are counted from the first one.
     *
     * @param count     int how many times are named
     * @param fromStart boolean whether the first dose is one of them: {@code at 0, 2 and 6 months}
     * @param next      int position after the last one
     */
    record Series(int count, boolean fromStart, int next) {
    }

    /**
     * One moment.
     *
     * @param day   boolean whether it is a whole day
     * @param side  boolean whether it says before or after, which {@code 13 hours, 7 hours and 1 hour before} does once
     * @param event int position after the event it names, or -1
     * @param next  int position after the moment
     */
    private record Moment(boolean day, boolean side, int event, int next) {
    }

    /**
     * Creates the reader for one direction.
     *
     * @param tokens  SigTokens the direction
     * @param amounts AmountParser reader for numbers
     */
    EventDoseParser(SigTokens tokens, AmountParser amounts) {
        this.tokens = tokens;
        this.amounts = amounts;
    }

    /**
     * Reads the moments around an event.
     *
     * @param i     int position
     * @param known boolean whether the event was named earlier: {@code the night before the MRI and 1 tab 1 h before}
     * @return Moments the moments, or {@code null} when there are none or no event is named
     */
    Moments moments(int i, boolean known) {
        Moment last = null;
        int count = 0;
        boolean days = true;
        boolean named = known;
        boolean repeats = false;
        for (Moment one = moment(i); one != null && count < MOST_MOMENTS; one = moment(joint(last))) {
            last = one;
            count++;
            days &= one.day();
            named |= one.event() > 0;
            repeats |= one.event() > 0 && comesBack(one);
        }
        boolean understood = last != null && (named || last.day() || tokens.is(i, "the") || nameFollows(last.next()));
        return last == null || !last.side() || !understood ? null
                : new Moments(count, days, repeats, last.next());
    }

    /**
     * Reads the times of a series: {@code at 0, 2 and 6 months}, {@code at weeks 0, 4 and 12},
     * {@code in 1 month and in 6 months}, {@code at 0, 8, 24 and 36 hours}.
     *
     * @param i     int position
     * @param later boolean whether the first dose is taken now, so that these are the ones after it
     * @return Series the times, or {@code null} when fewer than two are named
     */
    Series series(int i, boolean later) {
        int from = tokens.skip(i, "at", "in", "on", "time", "age");
        boolean hoursFirst = tokens.is(from, "hour", "hours");
        boolean unitFirst = hoursFirst || isLongUnit(from) && !tokens.is(from, "day", "days");
        int at = unitFirst ? from + 1 : from;
        boolean fromStart = tokens.at(at).wholeValue() == 0;
        boolean led = from > i || unitFirst || fromStart || later;
        int count = 0;
        int last = -1;
        int next = at;
        int unit = -1;
        boolean and = false;
        for (int n = at; led && n > 0; ) {
            AmountParser.Range when = amounts.range(n);
            if (when != null && unitFirst && when.min().sameValue(when.max()) == false) {
                return null;                                                       // "on weeks 1 to 4 and 17 to 20"
            }
            if (when == null || when.reversed() || when.whole() <= last) {
                break;                                                             // "at 8, 12, 4": the hours of a day
            }
            and |= tokens.is(n - 1, "and", "&") || count > 0 && unit > 0;
            count++;
            last = when.whole();
            unit = isLongUnit(when.next()) || tokens.in(when.next(), SigVocabulary.HOUR_WORDS) ? when.next() : -1;
            next = unit > 0 ? unit + 1 : when.next();
            if (unit < 0 && tokens.is(next, "at", "in")) {
                break;                                                             // "one in 3 days" is a dose, not 1 and 3 days
            }
            int joint = tokens.skip(next, SERIES_JOINTS);
            n = joint > next ? joint : -1;
        }
        boolean hours = hoursFirst || unit > 0 && !isLongUnit(unit);
        boolean days = unit > 0 && SigVocabulary.DAYS_IN.getOrDefault(tokens.at(unit).word(), 0) == 1;
        boolean clear = unitFirst || fromStart || later || and || count > 2 && !days;
        boolean read = count > 1 && (unit > 0 || unitFirst) && clear && (!hours || later || fromStart && last >= 24);
        return read ? new Series(count, fromStart, next) : null;
    }

    private boolean isLongUnit(int i) {
        return SigVocabulary.DAYS_IN.containsKey(tokens.at(i).word());
    }

    private int joint(Moment last) {
        int next = tokens.skip(last.next(), JOINTS);
        return next > last.next() ? next : -1;
    }

    /** {@code the night before surgery}, {@code day of procedure}, {@code 1 hour before}, or {@code 13 h} in a list. */
    private Moment moment(int i) {
        if (i < 0) {
            return null;
        }
        int at = tokens.skip(i, "on", "at", "the");
        boolean day = tokens.is(at, "day");
        if (day || tokens.is(at, "night", "evening", "morning", "afternoon")) {
            boolean before = tokens.is(at + 1, BEFORE);
            Moment one = tokens.is(at + 1, BESIDE) ? beside(at + 1, day) : null;
            return one != null && (one.event() > 0 || before || isEnd(one.next())) ? one : null;
        }
        AmountParser.Range count = amounts.range(at);
        int unit = count == null ? -1 : count.next();
        if (tokens.in(unit, SigVocabulary.HOUR_WORDS) || tokens.in(unit, SigVocabulary.SHORT_TIME_WORDS)) {
            Moment after = tokens.is(unit + 1, "after") ? beside(unit + 1, false) : null;
            return after != null && after.event() > 0 ? after                      // "6 hours after surgery"
                    : tokens.is(unit + 1, BEFORE) ? beside(unit + 1, false) : inList(unit + 1);
        }
        return count == null ? null : inList(unit);
    }

    /** {@code 13} or {@code 13 hours} before the other lengths of a list. */
    private Moment inList(int next) {
        return tokens.is(next, JOINTS) ? new Moment(false, false, -1, next) : null;
    }

    private Moment beside(int side, boolean day) {
        int at = tokens.is(side, "prior") && tokens.is(side + 1, "to") ? side + 2 : side + 1;
        int event = event(at);
        return event > 0 || isEnd(at) ? new Moment(day, true, event, event > 0 ? event : at) : null;
    }

    private boolean isEnd(int i) {
        return tokens.isEnd(i) || tokens.endsSentence(i) || tokens.is(i, JOINTS)
                || tokens.is(i, ")", "\n", "x", "then");
    }

    /** The position after the event that {@code before} is followed by, or -1. */
    private int event(int i) {
        int at = tokens.skip(i, "the", "your", "a", "an", "each", "every", "any");
        int first = at;
        int most = tokens.isFrench() ? 0 : MOST_WORDS;                             // "le soir de préférence"
        while (at < first + most && tokens.isWord(at) && !tokens.in(at, SigVocabulary.EVENTS) && !isEnd(at)) {
            at++;
        }
        if (!tokens.in(at, SigVocabulary.EVENTS)) {
            return -1;
        }
        while (tokens.in(at, SigVocabulary.EVENTS)) {
            at++;
        }
        return at;
    }

    /** {@code each flight}, {@code chemo}: how many there will be is not written. */
    private boolean comesBack(Moment one) {
        boolean each = false;
        for (int at = one.event() - 1; at > one.event() - 1 - MOST_WORDS - 1; at--) {
            each |= tokens.is(at, "each", "every", "any");
        }
        return each || tokens.in(one.event() - 1, SigVocabulary.REPEATED_EVENTS);
    }

    /** {@code 1 tab 12 hours before and 1 tab 2 hours before CT}: the event is named at the end. */
    private boolean nameFollows(int i) {
        for (int at = i; at < i + EVENT_REACH && !tokens.isEnd(at) && !tokens.endsSentence(at); at++) {
            if (tokens.is(at, BESIDE) && event(at + 1) > 0) {
                return true;
            }
        }
        return false;
    }
}
