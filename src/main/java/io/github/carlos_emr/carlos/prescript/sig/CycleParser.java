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

import java.util.BitSet;
import java.util.Set;

/**
 * Reads treatment that is not taken on every day of the whole course: cycles with days of rest, days that are numbered
 * within a cycle or a month, and days that an event decides.
 *
 * @since 2026-12-22
 */
final class CycleParser {

    /** Days of a long treatment are numbered from its start: {@code D118-152}. */
    private static final int MOST_DAYS_NUMBERED = 1000;
    /** A period written without a unit, as in {@code Q28}, is at least this long; {@code q6} is six hours. */
    private static final int LEAST_BARE_PERIOD = 14;
    private static final int WEEK = 7;
    /** No numbered days stand before these. */
    static final int NOT_COUNTED = Integer.MIN_VALUE;
    private static final int DAYS_A_MONTH = 30;

    static final Set<String> REST_LEADERS = Set.of("rest", "wait", "skip", "pause", "allow", "leave");

    /** Reads weeks that are named by a number. */
    final NumberedWeekParser weeks;
    /** Before {@code days}, these name some of the days and do not say how many. */
    private static final String[] SOME_DAYS = {"bad", "good", "most", "some", "certain", "busy", "hot"};
    /** Before {@code days}, these leave no day out. */
    private static final String[] ALL_DAYS = {"all", "any", "each", "every", "consecutive", "successive", "sequential",
            "following", "subsequent", "remaining", "next", "first", "last", "same", "separate", "different"};

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;

    /**
     * Numbered days: {@code days 1 to 14}, {@code days 1, 8 and 15}, {@code D1-21}.
     *
     * @param named  BitSet their numbers
     * @param coded  boolean whether they are written as {@code D1}
     * @param next   int position after them
     */
    private record NumberedDays(BitSet named, boolean coded, int next) {

        int first() {
            return named.nextSetBit(0);
        }

        int last() {
            return named.length() - 1;
        }

        int count() {
            return named.cardinality();
        }

        boolean inARow() {
            return last() - first() + 1 == count();
        }

        /** The same days, 0 for the first day of the cycle. Some schemas start on day 0. */
        BitSet numbered() {
            return named.get(first() == 0 ? 0 : 1, named.length());
        }
    }

    /**
     * Starts reading cycles.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reads numbers
     * @param schedules ScheduleParser reads the period a cycle is repeated in
     */
    CycleParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        weeks = new NumberedWeekParser(tokens, amounts, schedules);
    }

    // ---- cycles

    /**
     * Reads treatment and rest in each cycle: {@code 3 weeks on, 1 week off}, {@code for 5 days every 28 days},
     * {@code 3 out of 4 weeks}, {@code on days 1 to 14 of a 21-day cycle}.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> cycle(int i) {
        PhraseMatch<Schedule> numbered = numberedDaysOfCycle(i);
        if (numbered != null) {
            return numbered;
        }
        int start = tokens.is(i, "for", "x", "during") ? i + 1 : i;
        boolean intake = tokens.is(start, "intake");
        int amountAt = intake ? start + 1 : start;
        AmountParser.Range on = amounts.range(amountAt);
        boolean implicitOne = on == null && tokens.is(amountAt, "day", "week", "month")
                && tokens.is(amountAt + 1, "on");                                  // "week on week off"
        if (on == null && !implicitOne || on != null && on.whole() < 0) {
            return null;
        }
        int count = implicitOne ? 1 : on.whole();
        int name = implicitOne ? amountAt : tokens.skip(on.next(), "consecutive", "straight");
        int unit = SigVocabulary.DAYS_IN.getOrDefault(tokens.at(name).word(), 0);
        if (unit == 0) {
            return count < 1 ? null : inEveryPeriod(count, 0, name);
        }
        int onDays = count == 0 ? 0 : SigText.safeMultiplyDays(count, unit);
        if (onDays < 0) {
            return null;
        }
        boolean after = tokens.is(name + 1, "on", "intake");
        if (after || intake) {
            return withRest(onDays, unit, after ? name + 2 : name + 1);
        }
        if (count < 1) {
            return null;
        }
        PhraseMatch<Schedule> worn = tokens.is(name + 1, "in") ? withRest(onDays, unit, name + 2) : null;
        return worn == null ? inEveryPeriod(count, unit, name + 1) : worn;         // "3 weeks in, 1 week out"
    }

    /**
     * {@code 5 days every 28 days}, {@code 21 consecutive days out of 28},
     * {@code 3 out of 4 weeks}: one unit may be left out.
     */
    private PhraseMatch<Schedule> inEveryPeriod(int count, int unit, int i) {
        int countedDays = unit > 0 ? SigText.safeMultiplyDays(count, unit) : -1;
        ScheduleParser.Period repeated = countedDays > 0 ? repeatedEvery(i) : null;
        if (repeated != null && repeated.days() > countedDays && (!tokens.is(tokens.skip(i, ",", "("), "repeat")
                || cycles(repeated.next()) != null || tokens.is(repeated.next(), "x", "for"))) {
            return new PhraseMatch<>(Schedule.daysOf(countedDays, repeated.days()), repeated.next());
        }
        int at = tokens.skip(i, ",");
        boolean part = tokens.is(at, "out") && tokens.is(at + 1, "of") || tokens.is(at, "of")
                && tokens.is(at + 1, "every");
        boolean period = part || unit > 0 && tokens.is(at, "every", "of", "in");
        at = tokens.skip(at, "out", "of", "every", "each", "a", "in");
        int length = period && tokens.isNumber(at) ? tokens.at(at).wholeValue() : -1;
        int name = tokens.is(at + 1, "-") ? at + 2 : at + 1;
        int named = SigVocabulary.DAYS_IN.getOrDefault(tokens.at(name).word(), 0);
        int periodUnit = named > 0 || !part || amounts.unit(at + 1) != null ? named : unit;
        int days = SigText.safeMultiplyDays(count, unit > 0 ? unit : periodUnit);
        int periodDays = SigText.safeMultiplyDays(length, periodUnit);
        if (days < 1 || periodDays <= days) {
            return null;
        }
        int next = named == 0 ? at + 1 : tokens.is(name + 1, "cycle", "cycles") ? name + 2 : name + 1;
        return new PhraseMatch<>(Schedule.cycle(days, periodDays), next);
    }

    private PhraseMatch<Schedule> withRest(int days, int unit, int i) {
        int offAt = tokens.skip(i, ",", "and", "then", "than", "with", "/", "&");
        AmountParser.Range off = amounts.range(offAt);
        boolean implicitOne = off == null && tokens.is(offAt, "day", "week", "month")
                && tokens.is(offAt + 1, "off", "break", "pause", "rest", "out");   // "week on week off"
        if (off == null && !implicitOne || off != null && off.whole() < 0) {
            return null;
        }
        int offCount = implicitOne ? 1 : off.whole();
        int unitAt = implicitOne ? offAt : off.next();
        Integer offUnit = SigVocabulary.DAYS_IN.get(tokens.at(unitAt).word());
        int rest = offUnit == null ? unitAt : unitAt + 1;
        if (!tokens.is(rest, "off", "break", "pause", "rest", "out")) {
            return null;
        }
        int offDays = offCount == 0 ? 0 : SigText.safeMultiplyDays(offCount, offUnit == null ? unit : offUnit);
        int periodDays = days < 1 || offDays < 1 ? -1 : SigText.safeAddDays(days, offDays);
        Schedule schedule = periodDays < 1
                ? Schedule.rate(1, 1).doubted(SigDoubt.IMPLAUSIBLE_RATE)
                : Schedule.cycle(days, periodDays);
        return new PhraseMatch<>(schedule, rest + 1);
    }

    /**
     * Reads a number of cycles: {@code x 3 cycles}, {@code repeat for 6 cycles}.
     *
     * @param i int position
     * @return PhraseMatch the number of cycles, or {@code null}
     */
    PhraseMatch<SigPhrase.Cycles> cycles(int i) {
        int at = tokens.is(i, "repeat") ? i + 1 : i;
        at = tokens.skip(at, "for", "x", "a", "total", "of");
        int count = tokens.isNumber(at) ? tokens.at(at).wholeValue() : -1;
        return count > 0 && tokens.is(at + 1, "cycle", "cycles")
                ? new PhraseMatch<>(new SigPhrase.Cycles(count), at + 2) : null;
    }

    /**
     * Reads days without a dose: {@code 7 days off}, {@code off for 7 days}, {@code stop 7 days, x 3 cycles}.
     *
     * @param i int position
     * @return PhraseMatch the days, or {@code null}
     */
    PhraseMatch<SigPhrase.DaysOff> daysOff(int i) {
        if (tokens.is(i, "stop", "pause", "rest", "break", "omit", "skip")) {
            return stopBetweenCycles(i);
        }
        boolean first = tokens.is(i, "off", "out");
        int at = first && tokens.is(i + 1, "for", "x") ? i + 2 : first ? i + 1 : i;
        AmountParser.Range count = amounts.range(at);
        Integer days = count == null ? null : SigVocabulary.DAYS_IN.get(tokens.at(count.next()).word());
        // "1 week patch-free"
        int free = days != null && !first && tokens.is(count.next() + 1, "patch", "pill", "drug", "tablet", "hormone")
                ? tokens.skip(count.next() + 2, "-") : i;
        int totalDays = days == null ? -1 : SigText.safeMultiplyDays(count.whole(), days);
        if (free > i && tokens.is(free, "free") && totalDays > 0) {
            return new PhraseMatch<>(new SigPhrase.DaysOff(totalDays), free + 1);
        }
        if (totalDays < 1 || !first
                && !tokens.is(count.next() + 1, "off", "break", "pause", "rest")) {
            return null;
        }
        return new PhraseMatch<>(new SigPhrase.DaysOff(totalDays), first
                ? count.next() + 1 : count.next() + 2);
    }

    /** {@code stop 7 days, x 3 cycles}: the drug is taken again, or nobody would count the cycles. */
    private PhraseMatch<SigPhrase.DaysOff> stopBetweenCycles(int i) {
        AmountParser.Range count = amounts.range(tokens.skip(i + 1, "for", "x", "of"));
        int days = count == null ? 0 : SigVocabulary.DAYS_IN.getOrDefault(tokens.at(count.next()).word(), 0);
        int totalDays = count == null ? -1 : SigText.safeMultiplyDays(count.whole(), days);
        if (totalDays < 1) {
            return null;
        }
        int next = count.next() + 1;
        int after = tokens.skip(next, ",", ".", ";", "and", "then");
        int repeatCount = tokens.is(after, "repeat")
                ? tokens.skip(after + 1, "the", "this", "same", "cycle", "course") : after;
        boolean repeatsTimes = tokens.is(after, "repeat") && tokens.isNumber(repeatCount)
                && tokens.is(repeatCount + 1, "times", "time");
        boolean again = cycles(after) != null || repeatsTimes
                || tokens.is(after, "repeat", "restart", "resume") && amounts.range(after + 1) == null;
        return again ? new PhraseMatch<>(new SigPhrase.DaysOff(totalDays), next) : null;
    }

    /**
     * Reads a rest after every dose: {@code rest a day after each dose}, {@code wait 2 days between doses}.
     *
     * @param i int position
     * @return PhraseMatch the days between two doses, or {@code null}
     */
    PhraseMatch<SigPhrase.DaysOff> restBetweenDoses(int i) {
        int number = tokens.in(i, REST_LEADERS)
                ? tokens.skip(i + 1, "for", "at", "least") : tokens.size();
        AmountParser.Range count = amounts.range(number);
        int name = count == null ? tokens.skip(number, "a") : count.next();
        int days = SigText.safeMultiplyDays(count == null ? 1 : count.whole(),
                SigVocabulary.DAYS_IN.getOrDefault(tokens.at(name).word(), 0));
        int dose = tokens.skip(name + 2, "each", "every", "any", "the");
        boolean always = tokens.is(name + 1, "between")
                || tokens.is(name + 1, "after") && tokens.is(name + 2, "each", "every", "any");
        return days > 0 && always && tokens.is(dose, "dose", "doses")
                ? new PhraseMatch<>(new SigPhrase.DaysOff(days), dose + 1) : null;
    }

    /**
     * Whether days without a dose stand at a position, after words such as {@code do not take}:
     * {@code on dialysis days}, {@code for 7 days after 21 days on}. {@code For 7 days before surgery} happens once.
     *
     * @param i int position
     * @return boolean {@code true} when days are left out again and again
     */
    boolean isRest(int i) {
        if (uncountedDays(i) > 0) {
            return eventDays(tokens.skip(i, "on", "the")) < 0 || namesEventDays(i);
        }
        AmountParser.Range count = tokens.is(i, "for") ? amounts.range(i + 1) : null;
        int next = count == null ? -1 : count.next() + 1;
        return count != null && SigVocabulary.DAYS_IN.containsKey(tokens.at(next - 1).word())
                && (tokens.isEnd(next) || tokens.endsSentence(next) || tokens.is(next, ",", ")")
                || tokens.is(next, "after") && tokens.isNumber(next + 1));
    }

    // ---- numbered days

    /**
     * Counts the days between numbered days and the ones named before them: 2 in {@code days 1-5 ... days 8-12}, which
     * is a pause, 1 in {@code days 1-3 ... days 5-7} and -1 in {@code days 1-3 ... days 3-7}, where one of the numbers
     * may be a slip.
     *
     * @param i int position
     * @return int the days left out, or {@link #NOT_COUNTED} when no range of days goes before
     */
    int daysLeftOut(int i) {
        NumberedDays days = daysAt(tokens.is(i, "on") ? i + 1 : i);
        NumberedDays before = null;
        for (int at = i - 1; days != null && before == null && at >= 0; at--) {
            before = tokens.is(at, "day", "days") ? daysAt(at) : null;
        }
        return before != null && (days.count() > 1 || before.count() > 1)
                ? days.first() - before.last() - 1 : NOT_COUNTED;
    }

    /**
     * Whether {@code day 1} or {@code day 3} is one of the days of a course that starts on day 1.
     *
     * @param i    int position
     * @param days ExactAmount the length of the course
     * @return boolean {@code true} for {@code day 5} of a course of 7 days
     */
    boolean isDayWithin(int i, ExactAmount days) {
        NumberedDays named = daysAt(i);
        return named != null && !named.coded() && !ExactAmount.of(named.first()).isAbove(days);
    }

    /**
     * Reads the day on which a course starts, after a word such as {@code starting}: {@code on day 3 of the cycle},
     * {@code day 5 of chemo}, {@code on the 14th day of each month}.
     *
     * @param i     int position
     * @param brief boolean whether the course that starts is over before the next cycle. If it is not, it has to follow
     *              how many cycles there are
     * @return int position after it, or -1
     */
    int firstDay(int i, boolean brief) {
        int at = tokens.skip(i, "the");
        NumberedDays day = numbersOfDays(at);
        int next = day != null && day.count() == 1 ? day.next()
                : isOrdinal(at) && tokens.is(at + 1, "day") ? at + 2 : -1;
        if (next < 0 || !tokens.is(next, "of")) {
            return next;
        }
        int cycle = afterNamedCycle(next);
        int event = tokens.skip(next + 1, "the", "your", "her", "his", "next", "menstrual");
        int again = brief ? tokens.skip(event, "each", "every", "a") : event;
        boolean named = tokens.is(again, "cycle", "period", "menses", "menstruation", "chemo", "chemotherapy",
                "treatment", "therapy", "illness") || again > event && tokens.is(again, "month");
        return cycle > 0 ? cycle : named ? again + 1 : -1;
    }

    /**
     * Reads days in a row that are a step of their own: {@code day 1}, {@code days 2 to 5}, {@code days 1 and 2},
     * {@code days 3 to 7 of the cycle}.
     *
     * @param i int position
     * @return PhraseMatch how many days, or {@code null}
     */
    PhraseMatch<Course> numberedDays(int i) {
        NumberedDays days = daysAt(i);
        if (days == null || days.coded() || !days.inARow()) {
            return null;
        }
        int cycle = afterNamedCycle(days.next());
        int count = isLastDay(i) && days.count() == 1 ? days.last() - lastDayBefore(i) : days.count();
        return count < 1 ? null
                : new PhraseMatch<>(Course.of(ExactAmount.of(count), 1), cycle > 0 ? cycle : days.next());
    }

    /** {@code until day 10}, {@code up to day 10}: the days before it are meant as well. */
    boolean isLastDay(int i) {
        return tokens.is(i - 1, "through", "thru", "until", "till", "til")
                || tokens.is(i - 1, "to");
    }

    /** The last of the numbered days that are named before a position, or 0. */
    int lastDayBefore(int i) {
        for (int at = i - 1; at >= 0; at--) {
            NumberedDays before = tokens.is(at, "day", "days") ? numbersOfDays(at) : null;
            if (before != null) {
                return daysAt(at) == null ? before.first() - 1 : before.last();    // "starting day 3, through day 7"
            }
        }
        return 0;
    }

    /**
     * Reads doses on days that are counted from the start of the treatment: {@code on days 1, 8 and 15},
     * {@code on day 1 and again on day 8}, {@code day 0 and day 7}. Of {@code days 1 and 8 of each cycle} nobody knows
     * how many cycles there are.
     *
     * @param i int position
     * @return PhraseMatch the days as one cycle that lasts until the last of them, or {@code null}
     */
    PhraseMatch<Schedule> listedDays(int i) {
        NumberedDays days = daysAt(tokens.skip(i, "on", "the"));
        if (days == null || days.coded() || days.inARow() || days.first() > 1
                || tokens.is(days.next(), "of", "every", "each", "q", "in") || repeatedEvery(days.next()) != null) {
            return null;
        }
        BitSet all = days.numbered();
        return new PhraseMatch<>(Schedule.cycle(days.count(), all.length()).onDays(all), days.next());
    }

    /**
     * Reads doses on some days of a cycle that nobody can count: {@code on days 1 to 14 of each cycle},
     * {@code on D8, D15}, {@code on days 1, 8 and 15}, {@code in weeks 0, 2 and 6}, {@code on dialysis days}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int uncountedDays(int i) {
        int week = weeks.uncounted(i);
        if (week > 0) {
            return week;
        }
        int at = tokens.skip(i, "on", "from", "the");
        NumberedDays days = daysAt(at);
        if (days == null) {
            int event = eventDays(at);
            return event > 0 ? event : ordinalDays(at);
        }
        if (days.coded() && days.count() == 1 && at == i) {
            return -1;                                                             // "D3" may be the vitamin
        }
        if (!days.coded() && days.inARow() && (!tokens.is(days.next(), "of") || afterNamedCycle(days.next()) > 0)) {
            return -1;
        }
        return tokens.is(days.next(), "of")
                ? tokens.skip(days.next() + 1, "each", "every", "the", "a", "your", "her", "menstrual", "chemo",
                "chemotherapy", "treatment")
                + 1 : days.next();
    }

    /** {@code on days 1-21 every 28 days}, {@code D1-21 Q28}, {@code days 1, 8 and 15 of a 28-day cycle}. */
    private PhraseMatch<Schedule> numberedDaysOfCycle(int i) {
        NumberedDays days = daysAt(tokens.is(i, "on") ? i + 1 : i);
        ScheduleParser.Period period = days == null || days.coded() && days.count() == 1
                ? null : repeatedEvery(days.next());
        period = period == null && days != null ? monthlyCycle(days.next()) : period;
        if (period == null || days.last() > period.days() || days.count() == period.days()) {
            return null;
        }
        if (isLastDay(i) && days.count() == 1) {
            return new PhraseMatch<>(Schedule.daysOf(days.last(), period.days()), period.next());   // "until day 21 of"
        }
        Schedule some = Schedule.daysOf(days.count(), period.days());
        boolean first = days.first() <= 1 && days.inARow();
        return new PhraseMatch<>(first ? some : some.onDays(days.numbered()), period.next());
    }

    /** The days on which a dose is taken. {@code starting on day 3} is the first of them, not the only one. */
    private NumberedDays daysAt(int i) {
        NumberedDays days = numbersOfDays(i);
        int before = i - 1;
        while (tokens.is(before, "on", "the")) {
            before--;
        }
        boolean first = days != null && days.count() == 1 && tokens.is(before, "start", "starting", "started", "begin",
                "beginning", "commence", "commencing", "from", "after", "since", "following");
        return first ? null : days;
    }

    /** Numbers in rising order after {@code day}, {@code days} or a {@code D}. A dose that follows is left alone. */
    private NumberedDays numbersOfDays(int i) {
        int start = tokens.skip(i, "menstrual", "cycle");
        boolean words = tokens.is(start, "day", "days") && !tokens.isNumber(start - 1);  // "7 days 2 refills"
        int first = words ? wholeNumberAt(start + 1) : start == i ? codeOfDay(start) : -1;
        if (first < 0 || first > MOST_DAYS_NUMBERED) {                             // some schemas start on day 0
            return null;
        }
        BitSet days = new BitSet();
        days.set(first);
        int last = first;
        int next = words ? start + 2 : start + 1;
        for (int at = nextDay(next, last, tokens.is(start, "days")); at > 0;
                at = nextDay(next, last, tokens.is(start, "days"))) {
            int day = dayAt(at);
            days.set(tokens.in(next, SigVocabulary.RANGE) ? last : day, day + 1);
            last = day;
            next = at + 1;
        }
        return new NumberedDays(days, !words, next);
    }

    /** The position of the next number of a list of days, or -1. */
    private int nextDay(int i, int last, boolean several) {
        int range = tokens.in(i, SigVocabulary.RANGE) ? i + 1 : i;
        int at = tokens.skip(range, ",", "and", "&", "+", "day", "then", "repeat", "again", "on");
        if (at == i || dayAt(at) <= last || dayAt(at) > MOST_DAYS_NUMBERED
                || SigVocabulary.isRefillCount(tokens, at)) {
            return -1;
        }
        PhraseMatch<Schedule> often = schedules.schedule(at + 1);
        boolean dose = amounts.unit(at + 1) != null
                || tokens.is(at + 1, "a", "per") && tokens.is(at + 2, "day")       // "days 1-3, 5 a day"
                || tokens.is(at + 1, "x") && tokens.isNumber(at + 2) && amounts.unit(at + 3) != null
                || tokens.is(i, "+") && tokens.is(at + 1, "on") && tokens.is(at + 2, "day", "days")
                // "1 tab on day 1 and 2 BID", but "2 tabs on days 1 and 2 BID"
                || !several && !tokens.in(i, SigVocabulary.RANGE) && often != null && often.phrase().days() == 1;
        return dose ? -1 : at;
    }

    private int dayAt(int i) {
        return tokens.isNumber(i) ? wholeNumberAt(i) : codeOfDay(i);
    }

    private int wholeNumberAt(int i) {
        return tokens.isNumber(i) ? tokens.at(i).wholeValue() : -1;
    }

    /**
     * Reads {@code each cycle} after a length, when the number of cycles comes next.
     *
     * @param i int position
     * @return int position after the word, or -1
     */
    int inEachCycle(int i) {
        int name = tokens.skip(i, "in", "of", "during", "each", "every", "per", "a", "/", "menstrual", "chemo",
                "chemotherapy", "treatment");
        boolean counted = name > i && tokens.is(name, "cycle") && cycles(tokens.skip(name + 1, ",", ".", ";")) != null;
        return counted ? name + 1 : -1;
    }

    /** The number in {@code D8} and French {@code J8}, or -1. */
    private int codeOfDay(int i) {
        String word = tokens.at(i).word();
        boolean day = word.length() > 1 && (word.charAt(0) == 'd' || word.charAt(0) == 'j')
                && !tokens.is(i - 1, "vitamin", "vit");
        return day ? digits(word.substring(1)) : -1;
    }

    private static int digits(String text) {
        boolean number = !text.isEmpty() && text.length() < 4 && text.chars().allMatch(c -> c >= '0' && c <= '9');
        return number ? Integer.parseInt(text) : -1;
    }

    /**
     * {@code every 28 days}, {@code q3w}, {@code Q28}, {@code of a 4-week cycle}, {@code of each month}: how long it
     * takes until the numbered days come again.
     */
    private ScheduleParser.Period repeatedEvery(int i) {
        int at = tokens.skip(i, ",", "(", "repeat", "repeated", "repeating");
        int number = tokens.skip(at, "q", "every", "each", "of", "per", "a", "the");
        String code = tokens.at(at).word();
        int bare = code.length() > 1 && code.charAt(0) == 'q' ? digits(code.substring(1)) : -1;
        if (bare > 0 || number > at && tokens.isNumber(number)) {
            int length = bare > 0 ? bare : wholeNumberAt(number);
            int after = bare > 0 ? at + 1 : number + 1;
            int name = tokens.is(after, "-") ? after + 1 : after;
            int unit = tokens.is(name, "d") ? 1 : SigVocabulary.DAYS_IN.getOrDefault(tokens.at(name).word(), 0);
            boolean other = tokens.at(name).isWord() && !tokens.is(name, "x", "for", "cycle", "cycles");
            int least = tokens.is(at, "of") ? WEEK : LEAST_BARE_PERIOD;            // "5 days of 7"
            if (unit > 0) {
                int total = SigText.safeMultiplyDays(length, unit);
                return total > 0 ? period(total, name + 1) : null;
            }
            return length < least || length > SigText.MAX_PERIOD_DAYS || other ? null : period(length, after);
        }
        int days = number > at ? SigVocabulary.DAYS_IN.getOrDefault(tokens.at(number).word(), 0) : 0;
        if (days > 0) {
            return period(days, number + 1);
        }
        PhraseMatch<Schedule> named = schedules.schedule(at);
        boolean plain = named != null && named.phrase().isEveryFewDays();
        // "1 tab daily on days 1 to 5, weekly after that": another step
        boolean adverb = at > i && plain && code.charAt(0) != 'q' && named.next() == at + 1
                && !tokens.is(at - 1, "repeat", "repeated", "repeating");           // "x 7 days, repeat monthly"
        return plain && !adverb ? period(named.phrase().days(), named.next()) : null;
    }

    /** {@code of the menstrual cycle x 3 months}: with a length in months, there is one cycle in each. */
    private ScheduleParser.Period monthlyCycle(int i) {
        int name = tokens.is(i, "of")
                ? tokens.skip(i + 1, "the", "your", "her", "each", "every", "a", "menstrual") : tokens.size();
        int length = tokens.skip(name + 1, "x", "for", ",");
        boolean months = tokens.isNumber(length) && tokens.is(length + 1, "month", "months", "mo", "mos");
        return tokens.is(name, "cycle") && months ? new ScheduleParser.Period(DAYS_A_MONTH, name + 1) : null;
    }

    private ScheduleParser.Period period(int days, int next) {
        return new ScheduleParser.Period(days, tokens.is(next, "cycle", "cycles") ? next + 1 : next);
    }

    /**
     * The position after {@code of the cycle}, or -1. After {@code of each cycle} it has to follow how many cycles
     * there are.
     */
    private int afterNamedCycle(int i) {
        int name = tokens.is(i, "of") ? tokens.skip(i + 1, "the", "your", "her", "menstrual", "chemo",
                "chemotherapy", "treatment") : -1;
        if (name < 0) {
            return -1;
        }
        int each = tokens.skip(name, "each", "every", "a", "menstrual", "chemo", "chemotherapy", "treatment");
        boolean counted = each == name || cycles(tokens.skip(each + 1, ",", ".", ";")) != null;
        return tokens.is(each, "cycle") && counted ? each + 1 : -1;
    }

    /**
     * Reads days that go by a name: {@code on gym days}, {@code on only transfusion day},
     * {@code on the same day as methotrexate}. How many of them a course has is not said.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int namedDays(int i) {
        if (!tokens.is(i, "on", "during")
                || tokens.is(i - 1, "start", "starting", "started", "begin", "beginning")) {
            return -1;
        }
        int at = tokens.skip(i + 1, "only", "the", "your", "non", "-");
        boolean named = tokens.is(at, SOME_DAYS) || tokens.isWord(at) && !SigVocabulary.hasMeaning(tokens.at(at).word())
                && !tokens.is(at, ALL_DAYS) && !isOrdinal(at);
        if (!tokens.is(at + 1, "day", "days")) {
            return -1;
        }
        return named ? at + 2 : tokens.is(at, "same") && tokens.is(at + 2, "as") ? at + 3 : -1;
    }

    /** {@code dialysis days}, {@code non-dialysis days}, {@code on days of dialysis}. */
    private int eventDays(int i) {
        if (tokens.is(i - 1, "on", "the") && tokens.is(i, "day", "days") && tokens.is(i + 1, "of")) {
            int event = tokens.skip(i + 2, "your");
            return tokens.in(event, SigVocabulary.EVENT_DAYS) ? event + 1 : -1;
        }
        int at = tokens.skip(i, "your", "non", "-");
        return tokens.in(at, SigVocabulary.EVENT_DAYS) && tokens.is(at + 1, "day", "days") ? at + 2 : -1;
    }

    /**
     * Whether a sentence names days that come again and again because of an event: {@code skip the morning dose on
     * dialysis days}. {@code Hold on sick days} is a precaution.
     *
     * @param i int position the sentence is searched from
     * @return boolean {@code true} when it does
     */
    boolean namesEventDays(int i) {
        boolean named = false;
        for (int at = i; !named && !tokens.isEnd(at) && !tokens.endsSentence(at); at++) {
            int days = tokens.is(at, "on") ? tokens.skip(at + 1, "the") : tokens.size();
            named = eventDays(days) > 0 && !tokens.is(tokens.skip(days, "your"), "sick", "travel");
        }
        return named;
    }

    /** {@code second and third day}. */
    private int ordinalDays(int i) {
        int last = i;
        while (tokens.is(last + 1, ",", "and", "&", "to", "-") && isOrdinal(last + 2)) {
            last += 2;
        }
        return isOrdinal(i) && last > i && tokens.is(last + 1, "day", "days") ? last + 2 : -1;
    }

    private boolean isOrdinal(int i) {
        return tokens.at(i).isWord() && (tokens.at(i).wholeValue() > 0
                || tokens.in(i, SigVocabulary.ORDINALS.keySet()));
    }
}
