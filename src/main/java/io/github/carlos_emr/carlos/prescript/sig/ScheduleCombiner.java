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
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Combines and reconciles {@link Schedule} statements: merging two statements about the same dose
 * ({@link #with}), adding disjoint times or weekdays across two doses of the same size ({@link #and}),
 * resolving remaining weekdays ({@link #remainingDays}), and comparing named times of day
 * ({@link #namesTimesOf}, {@link #union}).
 *
 * <p>Kept strictly above {@link Schedule} so {@link Schedule} stays an immutable value type with no
 * cyclic back-reference.
 *
 * @since 2026-12-25
 */
final class ScheduleCombiner {

    private ScheduleCombiner() {
    }

    /**
     * How often a dose is taken when two doses of one size are written with a schedule each:
     * {@code 1 tab at 8 am and 1 tab at 8 pm} is twice a day.
     *
     * @param first  Schedule schedule of the first dose
     * @param second Schedule schedule of the second dose
     * @return Schedule the combined schedule of both, or {@code null} when it has no code of its own
     */
    static Schedule and(Schedule first, Schedule second) {
        return carryDoubt(combineAnd(first, second), first, second);
    }

    private static Schedule combineAnd(Schedule first, Schedule second) {
        if (first.isMoments() && second.isMoments()
                && union(first.moments(), second.moments()) == null
                && !ScheduleCodes.areApart(first.moments(), second.moments())) {
            return null;                                                           // "at 8 am and in the morning"
        }
        boolean times = first.isMoments() && second.isMoments();
        boolean days = !first.weekdays().isEmpty() && !second.weekdays().isEmpty()
                && first.days() == second.days()
                && first.timesADay() == 1 && second.timesADay() == 1
                && first.times() == first.weekdays().size() && second.times() == second.weekdays().size();
        if (times) {
            Set<DayMoment> all = new LinkedHashSet<>(first.moments());
            return all.addAll(second.moments()) && all.size() == first.moments().size() + second.moments().size()
                    ? Schedule.at(all) : null;
        }
        if (!days) {
            return null;
        }
        Set<DayOfWeek> all = EnumSet.copyOf(first.weekdays());
        all.addAll(second.weekdays());
        if (all.size() != first.weekdays().size() + second.weekdays().size()) {
            return null;
        }
        return switch (first.days()) {
            case ScheduleCodes.WEEK -> Schedule.on(all);
            case 2 * ScheduleCodes.WEEK -> Schedule.onAlternateWeeks(all);
            default -> null;
        };
    }

    /**
     * Whether a second statement names only times that the first already names. Evening and bedtime are
     * one time when each is written once: {@code nightly with supper}.
     *
     * @param first  Schedule the first statement; both name times of day
     * @param second Schedule the second statement; both name times of day
     * @return boolean {@code true} when nothing is added
     */
    static boolean namesTimesOf(Schedule first, Schedule second) {
        return first.moments().containsAll(second.moments())
                || first.moments().size() == 1 && second.moments().size() == 1
                && second.moments().stream().anyMatch(ScheduleCodes::isLate)
                && first.moments().stream().anyMatch(ScheduleCodes::isLate);
    }

    /**
     * Combines two statements about the same dose, returning {@code null} when they contradict each other.
     *
     * @param first  Schedule the first statement
     * @param second Schedule the second statement
     * @return Schedule what both say together, or {@code null} when they contradict each other
     */
    static Schedule with(Schedule first, Schedule second) {
        return carryDoubt(combine(first, second), first, second);
    }

    private static Schedule carryDoubt(Schedule result, Schedule first, Schedule second) {
        if (result == null) {
            return null;
        }
        if (result.doubt() == null) {
            SigDoubt inherited = first.doubt() != null ? first.doubt() : second.doubt();
            if (inherited != null) {
                result = result.doubted(inherited);
            }
        }
        return (first.fromOd() || second.fromOd()) && !result.fromOd() ? result.withFromOd() : result;
    }

    private static Schedule combine(Schedule first, Schedule second) {
        if (first.isEveryFewMinutes() || second.isEveryFewMinutes()) {
            return first.code().equals(second.code()) ? first : null;
        }
        if ((first.parts() != null || second.parts() != null)
                && isDaysOrTimesADay(first) && isDaysOrTimesADay(second)) {
            return withParts(first, second);
        }
        if (first.isMoments() && second.isMoments()) {
            return withMoments(first, second);
        }
        if (first.isDayPattern() || second.isDayPattern()) {
            return withDayPattern(first, second);
        }
        return withUnpatterned(first, second);
    }

    private static Schedule withUnpatterned(Schedule first, Schedule second) {
        if (first.isMoments() || second.isMoments()) {
            return first.isMoments() ? atMoments(second, first.moments()) : atMoments(first, second.moments());
        }
        if (first.isDailyRate() && second.isDailyRate() && first.isHourly() != second.isHourly()) {
            return withHourlyAndCounted(first, second);
        }
        return first.sameRate(second) && first.isOnce() == second.isOnce() ? first : null;
    }

    private static Schedule withMoments(Schedule first, Schedule second) {
        Set<DayMoment> all = union(first.moments(), second.moments());
        if (all == null) {
            return null;
        }
        return all.size() == first.moments().size() ? first : Schedule.at(all);
    }

    private static Schedule withDayPattern(Schedule first, Schedule second) {
        if (first.isDayPattern() && second.isDayPattern()) {
            return withDays(first, second);
        }
        Schedule days = first.isDayPattern() ? first : second;
        Schedule rate = first.isDayPattern() ? second : first;
        if (days.basis() == Schedule.Basis.ALTERNATE_WEEKS && rate.isMoments() && rate.times() == 1) {
            // "every other week at bedtime" is one dose; "qhs every other week" may be every night of that week
            Schedule once = new Schedule(days.code(), days.basis(), 1, days.days(), 1, rate.moments(),
                    Set.of(), null, null, days.doubt());
            return days == first ? once : once.doubted(SigDoubt.SCHEDULES_DIFFER);
        }
        return onDaysOf(days, rate);
    }

    private static Schedule withHourlyAndCounted(Schedule first, Schedule second) {
        Schedule hourly = first.isHourly() ? first : second;
        Schedule counted = first.isHourly() ? second : first;
        // "every 4 hours, 5 times a day", "every 2 hours (8 times daily)": the usual way to leave out the night
        boolean byDay = hourly.hours() <= 4 && counted.times() > 4 && counted.times() < hourly.times();
        if (byDay) {
            return counted;
        }
        return first.sameRate(second) ? first : null;
    }

    /**
     * The times two statements name together. A named part of the day and a time on the clock are one
     * time when the clock falls in that part.
     *
     * @param first  Set of DayMoment times of one statement
     * @param second Set of DayMoment times of the other
     * @return Set of DayMoment all times, or {@code null} when a clock time and a named part cannot be the same
     */
    static Set<DayMoment> union(Set<DayMoment> first, Set<DayMoment> second) {
        return ScheduleCodes.unionMoments(first, second);
    }

    /**
     * The days of the week that other doses leave over.
     *
     * @param otherDays Schedule the {@code OTHER_DAYS} placeholder schedule
     * @param taken     Set of DayOfWeek days named for other doses
     * @return Schedule those days; doubtful when no days were named or the direction counts differently
     */
    static Schedule remainingDays(Schedule otherDays, Set<DayOfWeek> taken) {
        Set<DayOfWeek> rest = EnumSet.allOf(DayOfWeek.class);
        rest.removeAll(taken);
        boolean unclear = taken.isEmpty() || rest.isEmpty()
                || otherDays.times() != 0 && otherDays.times() != rest.size();
        return Schedule.on(rest).doubted(unclear ? SigDoubt.OTHER_DAYS : null);
    }

    private static boolean isDaysOrTimesADay(Schedule schedule) {
        return schedule.isDayPattern() || schedule.days() == 1 && !schedule.isOnce();
    }

    /** {@code BID on weekdays, at 8 am and 8 pm}: days are compared with days, and times a day with times a day. */
    private static Schedule withParts(Schedule first, Schedule second) {
        Schedule firstDays = first.daysOnly();
        Schedule secondDays = second.daysOnly();
        Schedule bothDays;
        if (firstDays == null) {
            bothDays = secondDays;
        } else if (secondDays == null) {
            bothDays = firstDays;
        } else {
            bothDays = withDays(firstDays, secondDays);
        }
        Schedule firstOften = first.often();
        Schedule secondOften = second.often();
        Schedule allOften;
        if (firstOften == null) {
            allOften = secondOften;
        } else if (secondOften == null) {
            allOften = firstOften;
        } else {
            allOften = with(firstOften, secondOften);
        }
        return bothDays == null || allOften == null ? null : onDaysOf(bothDays, allOften);
    }

    /** {@code BID at 8 am and 8 pm}: the times belong to the rate, unless there are more of them. */
    private static Schedule atMoments(Schedule target, Set<DayMoment> named) {
        if (target.isOnce()) {
            return target;
        }
        Set<DayMoment> all = union(target.moments(), named);
        return all == null || all.size() > target.times() && (target.days() == 1 || all.size() > 1) ? null
                : new Schedule(target.code(), target.basis(), target.times(), target.days(), target.timesADay(),
                        ScheduleCodes.ordered(all), target.weekdays(), target.parts(), target.numbered(),
                        target.doubt());
    }

    /** {@code BID on Mon and Thu}, {@code at bedtime every other day}: the rate applies on the days of this pattern. */
    private static Schedule onDaysOf(Schedule days, Schedule rate) {
        if (rate.isOnce()) {
            return null;
        }
        if (rate.days() == 1) {
            boolean interval = days.basis() == Schedule.Basis.DAYS && days.weekdays().isEmpty()
                    && days.times() == 1 && days.days() != ScheduleCodes.WEEK && rate.isRate();
            boolean slip = rate.times() > 1 && days.days() * rate.times() == ScheduleCodes.HOURS_A_DAY;
            if (interval && (rate.times() == 1 || rate.times() == days.days() && days.days() > 2 || slip)) {
                return null;                                                       // "daily every 3 days", "q3d TID"
            }
            boolean weeks = days.basis() == Schedule.Basis.ALTERNATE_WEEKS;
            int on = weeks ? ScheduleCodes.WEEK : days.times();
            String together;
            if (weeks) {
                together = rate.code() + " alternate weeks";
            } else if (rate.times() == 1) {
                together = days.code();
            } else {
                boolean dayInterval = days.basis() == Schedule.Basis.DAYS && days.weekdays().isEmpty()
                        && days.days() != ScheduleCodes.WEEK;
                together = rate.code() + " " + ScheduleCodes.codeAfterRate(
                        dayInterval, days.times(), days.days(), days.code());
            }
            return new Schedule(together, weeks ? Schedule.Basis.CYCLE : days.basis(), on * rate.times(),
                    days.days(), rate.times(), rate.moments(), days.weekdays(),
                    new Schedule.Parts(days, rate), null, days.doubt());
        }
        if (days.sameRate(rate)) {
            // "3 times weekly on Mon, Wed, Fri", "every other day (every 48 hours)"
            // Two named days per fortnight do not amount to a dose every week.
            return days.weekdays().isEmpty() || days.days() == rate.days() ? days : null;
        }
        if (holds(days, rate)) {
            return outside(days, rate);                                            // "weekly for 3 weeks, 1 week off"
        }
        // "every 2 weeks on Monday", and "every 2 weeks (every 15 days)", as some languages count two weeks
        boolean oneOfSeveralWeeks = rate.days() % ScheduleCodes.WEEK == 0 && rate.days() > ScheduleCodes.WEEK
                && rate.times() == 1 && days.times() == 1
                && (days.days() == ScheduleCodes.WEEK || Math.abs(days.days() - rate.days()) == 1);
        if (oneOfSeveralWeeks && !days.weekdays().isEmpty()) {
            return new Schedule(rate.code(), Schedule.Basis.DAYS, 1, rate.days(), 1, Set.of(), days.weekdays(),
                    null, null, rate.doubt());
        }
        return oneOfSeveralWeeks ? rate : null;
    }

    /** Whether another pattern fits into the days in a row with treatment: a week in {@code 3 weeks on, 1 week off}. */
    private static boolean holds(Schedule outer, Schedule shorter) {
        int inARow;
        if (outer.basis() == Schedule.Basis.CYCLE && outer.parts() == null && outer.numbered() == null) {
            inARow = outer.times();
        } else if (outer.basis() == Schedule.Basis.ALTERNATE_WEEKS
                && shorter.times() + shorter.weekdays().size() > 1) {
            inARow = ScheduleCodes.WEEK;
        } else {
            inARow = 0;
        }
        return shorter.days() > 1 && shorter.days() <= inARow;
    }

    /** {@code twice weekly every other week}, {@code every other day, 1 week on, 1 week off}. */
    private static Schedule outside(Schedule outer, Schedule shorter) {
        boolean weeks = outer.basis() == Schedule.Basis.ALTERNATE_WEEKS;
        String together = weeks && !shorter.weekdays().isEmpty() && shorter.times() == 1 ? outer.code()
                : shorter.code() + (weeks ? " alternate weeks" : " " + outer.code());
        Schedule both = new Schedule(together, shorter.basis(), 1, outer.days(), shorter.timesADay(),
                shorter.moments(), shorter.weekdays(), new Schedule.Parts(outer, shorter), null,
                outer.doubt() == null ? shorter.doubt() : outer.doubt());
        int all = (int) both.timetable()
                .between(0, Math.min(outer.days(), Timetable.LONGEST.wholeValue()), null).most();
        return new Schedule(together, shorter.basis(), all, outer.days(), shorter.timesADay(), shorter.moments(),
                shorter.weekdays(), both.parts(), null, both.doubt());
    }

    private static Schedule withDays(Schedule first, Schedule second) {
        if (holds(first, second) || holds(second, first)) {
            return holds(first, second) ? outside(first, second) : outside(second, first);
        }
        boolean sameCount = first.basis() == second.basis()
                && first.times() == second.times() && first.days() == second.days();
        if (sameCount && first.days() == ScheduleCodes.WEEK
                && first.weekdays().isEmpty() != second.weekdays().isEmpty()) {
            return first.weekdays().isEmpty() ? second : first;                    // "5 days a week (Mon to Fri)"
        }
        return sameCount && first.weekdays().equals(second.weekdays()) ? first : null;
    }
}
