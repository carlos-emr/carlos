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

import java.time.DayOfWeek;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * How often a dose is taken: {@code times} administrations in every {@code days} days.
 *
 * <p>Directions often state the schedule twice ({@code BID in the morning and evening}) or in two
 * parts ({@code BID on Mon, Wed and Fri}). {@link ScheduleCombiner#with} combines two statements
 * and answers {@code null} when they contradict each other, so that nothing is ever counted twice.
 * A schedule in two parts remembers them: whatever is said later is compared with the part it
 * speaks about.
 *
 * @param code      String frequency code saved with the prescription: {@code BID}, {@code Q1Week}
 * @param basis     Basis what the words say
 * @param times     int administrations in each period
 * @param days      int length of the period in days
 * @param timesADay int administrations on a day on which the dose is taken
 * @param moments   Set of DayMoment times of day that are named
 * @param weekdays  Set of DayOfWeek days of the week that are named
 * @param parts     Parts what the schedule was combined from, or {@code null} when it was said in one piece
 * @param numbered  BitSet the days of a cycle that are named by their number, 0 for the first, or {@code null}
 * @param doubt     SigDoubt why the schedule cannot be counted, or {@code null}
 * @param fromOd    boolean whether this schedule came from the abbreviation {@code OD}
 * @since 2026-12-22
 */
record Schedule(String code, Basis basis, int times, int days, int timesADay, Set<DayMoment> moments,
        Set<DayOfWeek> weekdays, Parts parts, BitSet numbered, SigDoubt doubt, boolean fromOd) implements SigPhrase {

    /** Defensively copies the mutable {@link BitSet} component so {@code Schedule} remains deeply immutable. */
    Schedule {
        numbered = numbered == null ? null : (BitSet) numbered.clone();
    }

    Schedule(String code, Basis basis, int times, int days, int timesADay, Set<DayMoment> moments,
            Set<DayOfWeek> weekdays, Parts parts, BitSet numbered, SigDoubt doubt) {
        this(code, basis, times, days, timesADay, moments, weekdays, parts, numbered, doubt, false);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Schedule s
                && Objects.equals(code, s.code) && basis == s.basis && times == s.times && days == s.days
                && timesADay == s.timesADay && Objects.equals(moments, s.moments)
                && Objects.equals(weekdays, s.weekdays) && Objects.equals(parts, s.parts)
                && Objects.equals(numbered, s.numbered) && doubt == s.doubt;
    }

    @Override
    public int hashCode() {
        return Objects.hash(code, basis, times, days, timesADay, moments, weekdays, parts, numbered, doubt);
    }

    /**
     * Returns a defensive copy of the numbered cycle days, or {@code null} when none are named.
     *
     * @return BitSet defensive copy of the numbered cycle days, or {@code null}
     */
    @Override
    public BitSet numbered() {
        return numbered == null ? null : (BitSet) numbered.clone();
    }

    /** What a schedule says. */
    enum Basis {
        /** How many times in a period: {@code BID}, {@code twice weekly}. */
        RATE,
        /** A fixed number of days which would otherwise share a weekly or monthly rate. */
        FIXED_DAYS,
        /** Once every so many hours: {@code every 6 hours}. A rate as well. */
        HOURS,
        /** Every so many minutes, before a procedure or during an attack. Only a number of doses says how long. */
        MINUTES,
        /** At which times of day and nothing else: {@code at bedtime}. */
        MOMENTS,
        /** On which days, once unless a daily rate is added: {@code Mon, Wed, Fri}, {@code every other day}. */
        DAYS,
        /** On the first days of every cycle: {@code 21 days on, 7 days off}. */
        CYCLE,
        /** In every second week. */
        ALTERNATE_WEEKS,
        /** On the days that were not named yet: {@code 2 tabs on all other days}. */
        OTHER_DAYS,
        /** On the days between those of {@code every other day}, when two doses take turns in stated order. */
        DAYS_BETWEEN,
        /** On the days between those of {@code every other day}, when the wording does not say which dose comes first. */
        DAYS_BETWEEN_EITHER,
        /** One administration only: {@code stat}, {@code once}. */
        ONCE
    }

    private static final int WEEK = ScheduleCodes.WEEK;
    private static final int MONTH = ScheduleCodes.MONTH;
    private static final int FOUR_WEEKS = ScheduleCodes.FOUR_WEEKS;
    private static final int HOURS_A_DAY = ScheduleCodes.HOURS_A_DAY;
    private static final int MINUTES_A_DAY = ScheduleCodes.MINUTES_A_DAY;
    /** The code of a dose that is taken once for each event. It is never saved. */
    private static final String FOR_AN_EVENT = "once per event";
    /** Two times on the clock that are closer together than this are one dose, or one of them is a mistake. */
    private static final int SHORTEST_TIME_BETWEEN = 2 * 60;

    /**
     * A schedule in two parts: {@code BID on Mon, Wed and Fri}.
     *
     * @param days  Schedule on which days
     * @param often Schedule how often on such a day
     */
    record Parts(Schedule days, Schedule often) {
    }

    /** A schedule that is said in one piece. */
    private Schedule(String code, Basis basis, int times, int days, int timesADay, Set<DayMoment> moments,
            Set<DayOfWeek> weekdays, SigDoubt doubt) {
        this(code, basis, times, days, timesADay, moments, weekdays, null, null, doubt, false);
    }

    // ---- the kinds of schedule

    /**
     * A number of administrations in each period.
     *
     * @param times int administrations
     * @param days  int length of the period in days
     * @return Schedule the schedule with its saved code
     */
    static Schedule rate(int times, int days) {
        return rate(ScheduleCodes.rateCode(times, days), times, days);
    }

    /**
     * A rate with a code of its own.
     *
     * @param code  String saved code
     * @param times int administrations
     * @param days  int length of the period in days
     * @return Schedule the schedule
     */
    static Schedule rate(String code, int times, int days) {
        return new Schedule(code, Basis.RATE, times, days, times, Set.of(), Set.of(), null);
    }

    /**
     * One administration every so many hours; an interval that does not divide a day is counted
     * over as many days as it needs, so every 36 hours is twice in three days.
     *
     * @param hours int interval, above zero
     * @return Schedule the schedule
     */
    static Schedule everyHours(int hours) {
        if (hours == 24) {
            return new Schedule("OD", Basis.HOURS, 1, 1, 1, Set.of(), Set.of(), null);
        }
        int common = ScheduleCodes.commonDivisor(24, hours);
        int times = 24 / common;
        return new Schedule("Q" + hours + "H", Basis.HOURS, times, hours / common, times, Set.of(), Set.of(), null);
    }

    /**
     * One administration every so many half hours, for {@code every 1.5 hours}.
     *
     * @param halves int interval in half hours, above one
     * @return Schedule the schedule
     */
    static Schedule everyHalfHours(int halves) {
        if (halves % 2 == 0) {
            return everyHours(halves / 2);
        }
        int common = ScheduleCodes.commonDivisor(2 * 24, halves);
        int times = 2 * 24 / common;
        return new Schedule("Q" + halves / 2 + ".5H", Basis.HOURS, times, halves / common, times, Set.of(), Set.of(),
                null);
    }

    /**
     * One administration every so many minutes. Nobody keeps that up for a day, so only a number of doses or hours says
     * how many there are.
     *
     * @param shortest int interval in minutes
     * @param longest  int the longer interval of a range, or the same
     * @return Schedule the schedule
     */
    static Schedule everyMinutes(int shortest, int longest) {
        String interval = longest > shortest ? shortest + "-" + longest : String.valueOf(shortest);
        int common = ScheduleCodes.commonDivisor(MINUTES_A_DAY, shortest);
        int times = MINUTES_A_DAY / common;
        return new Schedule("every " + interval + " minutes", Basis.MINUTES, times, shortest / common, times, Set.of(),
                Set.of(), null);
    }

    /**
     * One administration at each named time of day.
     *
     * @param moments Set of DayMoment the times
     * @return Schedule the schedule
     */
    static Schedule at(Set<DayMoment> moments) {
        return new Schedule(ScheduleCodes.momentsCode(moments), Basis.MOMENTS, moments.size(), 1, moments.size(),
                ScheduleCodes.ordered(moments), Set.of(), null);
    }

    /**
     * One day in every so many days.
     *
     * @param days int 2 for every other day
     * @return Schedule the schedule
     */
    static Schedule everyDays(int days) {
        return switch (days) {
            case 1 -> rate(1, days);
            case WEEK, 2 * WEEK, MONTH, 3 * MONTH -> new Schedule(
                    days % MONTH == 0 ? "every " + days + " days" : ScheduleCodes.rateCode(1, days),
                    Basis.FIXED_DAYS, 1, days, 1, Set.of(), Set.of(), null);
            default -> new Schedule(ScheduleCodes.rateCode(1, days), Basis.DAYS, 1, days, 1, Set.of(), Set.of(), null);
        };
    }

    /**
     * Certain days of the week.
     *
     * @param weekdays Set of DayOfWeek the days
     * @return Schedule the schedule
     */
    static Schedule on(Set<DayOfWeek> weekdays) {
        return new Schedule(ScheduleCodes.daysWeekly(weekdays.size()), Basis.DAYS, weekdays.size(), WEEK, 1, Set.of(),
                ScheduleCodes.ordered(weekdays), null);
    }

    /** Named weekdays in a fortnight. Retain the calendar even when the saved code is simply Q2Week. */
    static Schedule onAlternateWeeks(Set<DayOfWeek> weekdays) {
        String code = weekdays.size() == 1 ? "Q2Week" : ScheduleCodes.daysWeekly(weekdays.size()) + " alternate weeks";
        return new Schedule(code, Basis.DAYS, weekdays.size(), 2 * WEEK, 1, Set.of(),
                ScheduleCodes.ordered(weekdays), null);
    }

    /**
     * A number of days in each week, without saying which.
     *
     * @param count int days
     * @return Schedule the schedule; doubtful when a week has fewer days
     */
    static Schedule daysAWeek(int count) {
        int clamped = Math.clamp(count, 1, WEEK);
        return new Schedule(ScheduleCodes.daysWeekly(count), Basis.DAYS, clamped, WEEK, 1, Set.of(), Set.of(),
                count < 1 || count > WEEK ? SigDoubt.SCHEDULES_DIFFER : null);
    }

    /**
     * A number of days in each month.
     *
     * @param count int days
     * @return Schedule the schedule
     */
    static Schedule daysAMonth(int count) {
        return new Schedule(ScheduleCodes.daysMonthly(count), Basis.CYCLE, count, MONTH, 1, Set.of(), Set.of(), null);
    }

    /**
     * Treatment on the first days of every cycle.
     *
     * @param on     int days with treatment
     * @param period int length of the cycle in days
     * @return Schedule the schedule
     */
    static Schedule cycle(int on, int period) {
        return new Schedule(ScheduleCodes.cycleCode(on, period), Basis.CYCLE, on, period, 1, Set.of(), Set.of(), null);
    }

    /**
     * Treatment on some days of a week, a month or a longer cycle.
     *
     * @param on     int days with treatment
     * @param period int length of the period in days
     * @return Schedule the schedule
     */
    static Schedule daysOf(int on, int period) {
        return switch (period) {
            case WEEK -> daysAWeek(on);
            case MONTH -> daysAMonth(on);
            default -> cycle(on, period);
        };
    }

    /**
     * This cycle with treatment on days that are named by their number: {@code days 1, 8 and 15 of a 28-day cycle}.
     *
     * @param which BitSet the days, 0 for the first day of the cycle
     * @return Schedule the schedule
     */
    Schedule onDays(BitSet which) {
        return new Schedule(code, Basis.CYCLE, times, days, timesADay, moments, weekdays, parts, which, doubt, fromOd);
    }

    /**
     * Every second week.
     *
     * @return Schedule the schedule
     */
    static Schedule alternateWeeks() {
        return new Schedule("Q2Week", Basis.ALTERNATE_WEEKS, 1, 2 * WEEK, 1, Set.of(), Set.of(), null);
    }

    /**
     * All days that were not named for another dose.
     *
     * @param count int how many days the direction says are left, or 0 when it does not say
     * @return Schedule the schedule, to be completed by {@link ScheduleCombiner#remainingDays}
     */
    static Schedule otherDays(int count) {
        return new Schedule("other days", Basis.OTHER_DAYS, count, WEEK, 1, Set.of(), Set.of(), null);
    }

    /**
     * On the days between those of {@code every other day}: the second of two doses that take turns.
     *
     * @return Schedule the schedule
     */
    static Schedule daysBetween() {
        return daysBetween(true);
    }

    /**
     * On the days between those of {@code every other day}: the second of two doses that take turns.
     *
     * @param ordered boolean {@code true} when the wording states which dose starts on day 1
     * @return Schedule the schedule
     */
    static Schedule daysBetween(boolean ordered) {
        return new Schedule("days between", ordered ? Basis.DAYS_BETWEEN : Basis.DAYS_BETWEEN_EITHER,
                1, 2, 1, Set.of(), Set.of(), null);
    }

    /**
     * A single administration.
     *
     * @return Schedule the schedule
     */
    static Schedule once() {
        return onceAfter(1);
    }

    /**
     * One dose for an event: {@code 1 hour before dental work}.
     *
     * @return Schedule the schedule
     */
    static Schedule onceForAnEvent() {
        return once().named(FOR_AN_EVENT);
    }

    /**
     * A single administration some days after the one before: {@code 1 tab in 1 week}.
     *
     * @param days int days between the two, at least 1
     * @return Schedule the schedule
     */
    static Schedule onceAfter(int days) {
        return new Schedule("once", Basis.ONCE, 1, days, 1, Set.of(), Set.of(), null);
    }

    /**
     * This schedule with a reason why it cannot be counted.
     *
     * @param why SigDoubt the reason
     * @return Schedule the doubtful schedule
     */
    Schedule doubted(SigDoubt why) {
        return new Schedule(code, basis, times, days, timesADay, moments, weekdays, parts, numbered, why, fromOd);
    }

    /**
     * This schedule under another saved code.
     *
     * @param other String the code
     * @return Schedule the same schedule
     */
    Schedule named(String other) {
        return new Schedule(other, basis, times, days, timesADay, moments, weekdays, parts, numbered, doubt, fromOd);
    }

    /**
     * Marks this schedule as coming from the abbreviation {@code OD}.
     *
     * @return Schedule this schedule with {@link #fromOd} set
     */
    Schedule withFromOd() {
        return new Schedule(code, basis, times, days, timesADay, moments, weekdays, parts, numbered, doubt, true);
    }

    // ---- questions

    /**
     * Whether the schedule is a plain rate, which a second rate can only repeat or contradict.
     *
     * @return boolean {@code true} for {@link Basis#RATE}, {@link Basis#FIXED_DAYS} and {@link Basis#HOURS}
     */
    boolean isRate() {
        return basis == Basis.RATE || basis == Basis.FIXED_DAYS || isHourly();
    }

    /**
     * Whether the dose is taken every so many hours, day and night.
     *
     * @return boolean {@code true} for {@link Basis#HOURS}
     */
    boolean isHourly() {
        return basis == Basis.HOURS;
    }

    /**
     * The hours between two doses of an hourly schedule.
     *
     * @return int hours, 6 for {@code q6h}
     */
    int hours() {
        return HOURS_A_DAY * days / times;
    }

    /**
     * The minutes between two doses of a schedule in minutes.
     *
     * @return int minutes, 15 for {@code every 15 minutes}
     */
    int minutes() {
        return MINUTES_A_DAY * days / times;
    }

    /**
     * Whether a dose that is said to be taken daily is only taken on some days, once on each of them:
     * {@code daily 3 times a week}, {@code once daily every other day}.
     *
     * @param some Schedule what is written right after this schedule
     * @return boolean {@code true} when the two go together that way
     */
    boolean isOnSomeDays(Schedule some) {
        boolean once = basis == Basis.RATE && days == 1 && times == 1 && moments.isEmpty();
        boolean weekly = some.basis == Basis.RATE && some.days == WEEK && some.times > 1 && some.times < WEEK;
        boolean alternate = some.basis == Basis.DAYS && some.times == 1 && some.days == 2;
        return once && (weekly || alternate);
    }

    /**
     * Whether the dose is taken every so many minutes.
     *
     * @return boolean {@code true} for {@link Basis#MINUTES}
     */
    boolean isEveryFewMinutes() {
        return basis == Basis.MINUTES;
    }

    /**
     * Whether the dose is taken a certain number of times on every day.
     *
     * @return boolean {@code true} for {@code BID} and the like
     */
    boolean isDailyRate() {
        return isRate() && days == 1;
    }

    /**
     * Whether the schedule names nothing but times of day.
     *
     * @return boolean {@code true} for {@link Basis#MOMENTS}
     */
    boolean isMoments() {
        return basis == Basis.MOMENTS;
    }

    /**
     * Whether the dose is taken once for an event that may come back: {@code 1 hour before dental work}.
     *
     * @return boolean {@code true} for a schedule from {@link #onceForAnEvent()}
     */
    boolean isForAnEvent() {
        return isOnce() && code.equals(FOR_AN_EVENT);
    }

    /**
     * Whether there is one dose every day: {@code daily}, {@code at bedtime}.
     *
     * @return boolean {@code true} for one dose a day, with or without a time for it
     */
    boolean isOnceADay() {
        return isOnceADayAtANamedTime() || isDailyRate() && times == 1;
    }

    /**
     * Whether the dose is taken once a day at a time that is named: {@code at bedtime}, {@code daily with supper}.
     *
     * @return boolean {@code true} when one time of day is named and the dose is taken once
     */
    boolean isOnceADayAtANamedTime() {
        return days == 1 && times == 1 && moments.size() == 1 && !isOnce();
    }

    /**
     * The named time without the rate, for {@code once daily in the morning} beside a dose at another time.
     *
     * @return Schedule the time of day, or this schedule when it is not once a day at a named time
     */
    Schedule atItsTime() {
        return isRate() && isOnceADayAtANamedTime() ? (fromOd ? at(moments).withFromOd() : at(moments)) : this;
    }

    /**
     * Whether two schedules apply on the same day: {@code in the morning. At bedtime}. Without {@code and},
     * {@code BID. At bedtime} may as well be two steps of a course.
     *
     * @param other  Schedule schedule of another dose
     * @param joined boolean whether {@code and} connects them, so that one named time is enough
     * @return boolean {@code true} when times are named and none is named by both
     */
    boolean isBeside(Schedule other, boolean joined) {
        boolean named = isMoments() && other.isMoments() || joined && (isMoments() || other.isMoments())
                || !weekdays.isEmpty() && !other.weekdays.isEmpty();
        return named && !isOnce() && !other.isOnce() && Collections.disjoint(moments, other.moments)
                && ScheduleCodes.areApart(moments, other.moments) && Collections.disjoint(weekdays, other.weekdays);
    }

    /**
     * Whether the schedule says on which days the dose is taken.
     *
     * @return boolean {@code true} for weekdays, every other day, cycles and alternate weeks
     */
    boolean isDayPattern() {
        return switch (basis) {
            case DAYS, CYCLE, ALTERNATE_WEEKS, OTHER_DAYS, DAYS_BETWEEN, DAYS_BETWEEN_EITHER -> true;
            default -> false;
        };
    }

    /**
     * Whether this schedule and another one name different times of day for every dose.
     *
     * @param other Schedule the schedule of another dose
     * @return boolean {@code true} for {@code Mon, Wed, Fri in the morning} and {@code Mon, Wed, Fri at bedtime}
     */
    boolean isAtOtherTimesThan(Schedule other) {
        return !moments.isEmpty() && !other.moments.isEmpty() && moments.size() == timesADay
                && other.moments.size() == other.timesADay && Collections.disjoint(moments, other.moments);
    }

    /**
     * Whether this schedule and another one share out the days between them: every other day and the days between,
     * or {@code 6 days a week} and {@code on Sundays}.
     *
     * @param other Schedule the schedule of another dose
     * @return boolean {@code true} when there is one of the two doses every day
     */
    boolean sharesDaysWith(Schedule other) {
        boolean turns = days == 2 && times == 1
                && (other.basis == Basis.DAYS_BETWEEN || other.basis == Basis.DAYS_BETWEEN_EITHER);
        boolean onceEachDay = weekdays.isEmpty() && times > 1 && (basis == Basis.RATE || timesADay == 1);
        return turns || onceEachDay && !other.weekdays.isEmpty() && other.timesADay == 1
                && days == WEEK && other.days == WEEK && times + other.times == WEEK;
    }

    /**
     * Whether there is one administration only.
     *
     * @return boolean {@code true} for {@link Basis#ONCE}
     */
    boolean isOnce() {
        return basis == Basis.ONCE;
    }

    /**
     * Whether all named times come before all times of another schedule: {@code in the morning}, {@code at bedtime}.
     *
     * @param other Schedule the other schedule; both name times of day
     * @return boolean {@code true} when the day reaches this one first
     */
    boolean isEarlierInTheDay(Schedule other) {
        return moments.stream().allMatch(first -> other.moments.stream()
                .allMatch(second -> first.usualMinute() < second.usualMinute()));
    }

    /**
     * How often the dose is taken on a day on which it is taken: {@code BID} of {@code BID on weekdays}.
     *
     * @return Schedule that part, the schedule itself when it has no days, or {@code null} when it only has days
     */
    Schedule often() {
        return parts != null ? parts.often.often() : isDayPattern() ? null : this;
    }

    /**
     * The day-pattern part of this schedule, or {@code null} when this schedule has no day pattern.
     *
     * @return Schedule the day pattern part, or {@code null}
     */
    Schedule daysOnly() {
        return parts != null ? parts.days : isDayPattern() ? this : null;
    }

    /**
     * Whether times of day are named beside a number of times a day, and fewer of them: {@code BID at bedtime}. In
     * {@code every 12 hours at 8 am} the time on the clock says when the first dose is taken.
     *
     * @return boolean {@code true} when the two contradict each other
     */
    boolean namesTooFewTimes() {
        Schedule often = often();
        boolean fewer = often != null && often.isDailyRate() && !often.moments.isEmpty()
                && often.moments.size() < often.times;
        return fewer && !(often.isHourly() && often.moments.stream().allMatch(DayMoment.Clock.class::isInstance));
    }

    /**
     * Whether two times on the clock are less than two hours apart: {@code at 8 am and 9 am}.
     *
     * @return boolean {@code true} when they may be one dose, or a mistake
     */
    boolean namesTimesTooClose() {
        Schedule often = often();
        List<Integer> clock = often == null ? List.of() : often.moments.stream()
                .filter(DayMoment.Clock.class::isInstance).map(moment -> moment.usualMinute() % MINUTES_A_DAY).sorted()
                .toList();
        for (int k = 0; k < clock.size() && clock.size() > 1; k++) {
            int next = k + 1 < clock.size() ? clock.get(k + 1) : clock.getFirst() + MINUTES_A_DAY;
            if (next - clock.get(k) < SHORTEST_TIME_BETWEEN) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the dose is taken during a part of a cycle of some weeks: {@code 21 days on, 7 days off},
     * {@code weekly for 3 weeks, 1 week off}.
     *
     * @return boolean {@code true} for a cycle of three weeks or more
     */
    boolean isCycleOfWeeks() {
        return days >= 3 * WEEK && days % WEEK == 0 && times > 1;
    }

    /**
     * Whether this is one of the two meanings of {@code biweekly}: {@code every 2 weeks}, {@code twice a week},
     * {@code on Mondays and Thursdays}.
     *
     * @return boolean {@code true} for a clear schedule that settles the word beside it
     */
    boolean saysWhatBiweeklyIs() {
        return doubt == null && (times == 2 && days == WEEK || times == 1 && days == 2 * WEEK);
    }

    /**
     * Whether another schedule comes to as many administrations over time.
     *
     * @param other Schedule schedule to compare with
     * @return boolean {@code true} when the rates are equal
     */
    boolean sameRate(Schedule other) {
        return (long) times * other.days == (long) other.times * days;
    }

    /**
     * Whether the schedule names a period of several days and nothing else: {@code weekly}, {@code every 28 days}. With
     * numbered days beside it, it is the length of a cycle.
     *
     * @return boolean {@code true} when a dose is taken once in that period
     */
    boolean isEveryFewDays() {
        return (basis == Basis.RATE || basis == Basis.FIXED_DAYS || basis == Basis.DAYS || basis == Basis.ALTERNATE_WEEKS)
                && times == 1 && days > 1 && moments.isEmpty() && weekdays.isEmpty();
    }

    /** Fixed intervals cannot absorb extra days at the end of a calendar month or year. */
    boolean usesFixedInterval() {
        return basis == Basis.FIXED_DAYS || isHourly() || basis == Basis.DAYS && isEveryFewDays();
    }

    /**
     * Whether the time between two doses is longer than the course, so that one of the two must be wrong:
     * {@code every 2 weeks x 7 days}. Four weeks are a month.
     *
     * @param course ExactAmount length of the course in days
     * @return boolean {@code true} when the course ends before a second dose could be due
     */
    boolean isLongerThan(ExactAmount course) {
        int shortest = !usesFixedInterval() && days % MONTH == 0 ? days / MONTH * FOUR_WEEKS : days;
        return isEveryFewDays() && ExactAmount.of(shortest).isAbove(course);
    }

    /** A weekday list or a restriction like {@code 5 days per week}, distinct from a regular interval. */
    boolean calendarDependent() {
        return !weekdays.isEmpty() || timetable().some() > 0;
    }

    /**
     * The day-by-day timetable of this schedule.
     *
     * @return Timetable its doses on each day
     */
    Timetable timetable() {
        if (days <= 0 || ExactAmount.of(days).isAbove(Timetable.LONGEST)) {
            return Timetable.one(new int[] {1});                                   // never counted: see doses()
        }
        if (parts != null) {
            Schedule pattern = parts.days;
            Timetable outer = pattern.basis == Basis.ALTERNATE_WEEKS
                    ? Timetable.one(Timetable.first(WEEK, days)) : pattern.timetable();
            return outer.nested(parts.often.timetable());
        }
        if (!weekdays.isEmpty()) {
            return new Timetable(List.of(Timetable.first(WEEK, days)), weekdays, 0, 1);
        }
        return switch (basis) {
            case CYCLE -> Timetable.one(numbered == null ? Timetable.first(times, days)
                    : numbered.stream().collect(() -> new int[days], (all, day) -> all[day] = 1, (a, b) -> { }));
            case DAYS_BETWEEN, DAYS_BETWEEN_EITHER -> Timetable.one(new int[] {0, 1});
            case DAYS -> days == WEEK ? new Timetable(List.of(), Set.of(), times, WEEK)
                    : Timetable.one(Timetable.evenly(times, days));
            default -> Timetable.one(Timetable.evenly(times, days));
        };
    }

    /**
     * How often a dose is taken in a course.
     *
     * @param length ExactAmount length of the course in days
     * @param first  DayOfWeek the first day, or {@code null} when it is not known
     * @return ExactAmount the number of doses, or {@code null} when the words leave it open
     */
    ExactAmount doses(ExactAmount length, DayOfWeek first) {
        if (isHourly() || days == 1) {
            return atARate(length);
        }
        if (days <= 0 || length.isAbove(Timetable.LONGEST) || ExactAmount.of(days).isAbove(Timetable.LONGEST)) {
            return null;
        }
        int countDays = length.ceilingUnits();
        // of "every 2 weeks on Monday x 15 days" or "Mon, Wed and Fri every other week x 3 weeks" the cycle phase is open
        boolean partOfWeeks = !weekdays.isEmpty() && days > WEEK && countDays % days > 0;
        boolean partOfDay = !weekdays.isEmpty() && length.wholeValue() < 0;
        boolean unorderedOdd = basis == Basis.DAYS_BETWEEN_EITHER && (length.wholeValue() < 0 || countDays % 2 != 0);
        Timetable.Count count = timetable().between(0, countDays, first);
        return partOfWeeks || partOfDay || unorderedOdd || count.least() < count.most()
                ? null : ExactAmount.of(count.least());
    }

    /**
     * The most doses in a part of the course, wherever the schedule leaves them open.
     *
     * @param length ExactAmount days in the part
     * @param from   int its first day
     * @param first  DayOfWeek day 0 of the course
     * @return ExactAmount the number of doses
     */
    ExactAmount mostInWindow(ExactAmount length, int from, DayOfWeek first) {
        boolean mistake = days <= 0 || length.isAbove(Timetable.LONGEST) || ExactAmount.of(days).isAbove(Timetable.LONGEST);
        return isHourly() || isEveryFewMinutes() || days == 1 || mistake ? atARate(length)
                : ExactAmount.of(timetable().between(from, from + length.ceilingUnits(), first).most());
    }

    /**
     * Precomputed prefix sums for this schedule's multi-day timetable over {@code [0, horizon)}, or {@code null}
     * for hourly/daily schedules or schedules beyond {@link Timetable#LONGEST}.
     *
     * @param horizon int number of local days to cover
     * @param first   DayOfWeek day 0 of this schedule, or {@code null} when unknown
     * @return Timetable.Prefix precomputed prefix table, or {@code null}
     */
    Timetable.Prefix prefix(int horizon, DayOfWeek first) {
        if (isHourly() || isEveryFewMinutes() || days <= 1 || horizon < 0 || horizon > Timetable.LONGEST.wholeValue()
                || ExactAmount.of(days).isAbove(Timetable.LONGEST)) {
            return null;
        }
        return timetable().prefix(horizon, first);
    }

    /** Counts administrations without a starting date. */
    ExactAmount administrations(ExactAmount course) {
        return doses(course, null);
    }

    /** Every 8 hours for 36 hours is 5 doses. A part of a day of a daily rate stays exact, as on the card. */
    private ExactAmount atARate(ExactAmount length) {
        ExactAmount taken = length.times(times).dividedBy(ExactAmount.of(days));
        return isHourly() || isEveryFewMinutes() ? ExactAmount.of(taken.ceilingUnits()) : taken;
    }

    /**
     * Whether a quantity can be converted into a length for this schedule. A single dose has no length, and the days
     * off of a cycle cannot be spread over a quantity.
     *
     * @return boolean {@code true} when it can
     */
    boolean isConvertible() {
        return doubt == null && !isOnce() && !isEveryFewMinutes() && basis != Basis.CYCLE;
    }
}
