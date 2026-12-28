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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Saved frequency-code formatting and day-moment comparison helpers shared by {@link Schedule} and
 * {@link ScheduleCombiner}.
 *
 * <p>Operates strictly on primitives and {@link DayMoment} values so {@link Schedule} can depend on
 * this helper without introducing a dependency cycle.
 *
 * @since 2026-12-25
 */
final class ScheduleCodes {

    static final int WEEK = 7;
    static final int MONTH = 30;
    static final int FOUR_WEEKS = 28;
    static final int HOURS_A_DAY = 24;
    static final int MINUTES_A_DAY = 24 * 60;

    private ScheduleCodes() {
    }

    /**
     * Formats a rate of {@code times} administrations per {@code days} days into its canonical saved frequency code.
     *
     * @param times int administrations per period
     * @param days  int period length in days
     * @return String saved frequency code (e.g. {@code OD}, {@code BID}, {@code Q1Week}, {@code twice weekly})
     */
    static String rateCode(int times, int days) {
        if (times == 1) {
            return switch (days) {
                case 1 -> "OD";
                case WEEK -> "Q1Week";
                case 2 * WEEK -> "Q2Week";
                case MONTH -> "Q1Month";
                case 90 -> "Q3Month";
                default -> "every " + days + " days";
            };
        }
        return switch (days) {
            case 1 -> times == 2 ? "BID" : times == 3 ? "TID" : times == 4 ? "QID" : times + " times daily";
            case WEEK -> times == 2 ? "twice weekly" : times + " times weekly";
            case MONTH -> times + " times monthly";
            default -> times + " times every " + days + " days";
        };
    }

    /**
     * Formats named times of day into a saved frequency code. One named time has its own code ({@code QAM},
     * {@code QPM}, {@code QHS}); several times a day are saved as a daily count because 2026.08 has no code for them.
     *
     * @param moments Set of DayMoment named times of day
     * @return String saved frequency code
     */
    static String momentsCode(Set<DayMoment> moments) {
        DayMoment only = moments.size() == 1 ? moments.iterator().next() : null;
        if (only == DayMoment.Part.MORNING) {
            return "QAM";
        }
        if (only == DayMoment.Part.EVENING) {
            return "QPM";
        }
        if (only == DayMoment.Part.BEDTIME) {
            return "QHS";
        }
        return rateCode(moments.size(), 1);
    }

    /**
     * Formats a weekly day count ({@code Q1Week} or {@code N days weekly}).
     *
     * @param count int treatment days per week
     * @return String saved frequency code
     */
    static String daysWeekly(int count) {
        return count == 1 ? "Q1Week" : count + " days weekly";
    }

    /**
     * Formats a monthly day count ({@code Q1Month} or {@code N days monthly}).
     *
     * @param count int treatment days per month
     * @return String saved frequency code
     */
    static String daysMonthly(int count) {
        return count == 1 ? "Q1Month" : count + " days monthly";
    }

    /**
     * Formats a cycle code ({@code every N days} or {@code M days of N}).
     *
     * @param on     int days with treatment
     * @param period int length of the cycle in days
     * @return String saved frequency code
     */
    static String cycleCode(int on, int period) {
        return on == 1 ? "every " + period + " days" : on + " days of " + period;
    }

    /**
     * Formats the days portion appended after a daily rate ({@code BID 1 day weekly}), avoiding two adjacent rates
     * such as {@code BID Q1Week}.
     *
     * @param dayInterval boolean {@code true} for a bare day interval (e.g. {@code every 2 days})
     * @param times       int active days per period
     * @param days        int period length in days
     * @param code        String the base code of the day pattern
     * @return String suffix to follow a daily rate code
     */
    static String codeAfterRate(boolean dayInterval, int times, int days, String code) {
        if (times != 1 || dayInterval) {
            return code;
        }
        if (days == WEEK) {
            return "1 day weekly";
        }
        if (days == MONTH) {
            return "1 day monthly";
        }
        return "1 day of " + days;
    }

    /**
     * Combines the times of day named by two statements. A clock time and a named part of the day merge into one time
     * when every clock time falls in a named part and every named part admits a clock time.
     *
     * @param first  Set of DayMoment times of one statement
     * @param second Set of DayMoment times of the other statement
     * @return Set of DayMoment combined times, or {@code null} when clock times and named parts contradict each other
     */
    static Set<DayMoment> unionMoments(Set<DayMoment> first, Set<DayMoment> second) {
        boolean clocksFirst = first.stream().anyMatch(DayMoment.Clock.class::isInstance);
        boolean clocksSecond = second.stream().anyMatch(DayMoment.Clock.class::isInstance);
        if (first.isEmpty() || second.isEmpty() || clocksFirst == clocksSecond) {
            Set<DayMoment> all = new LinkedHashSet<>(first);
            all.addAll(second);
            return all;
        }
        Set<DayMoment> clocks = clocksFirst ? first : second;
        Set<DayMoment> parts = clocksFirst ? second : first;
        boolean everyClock = clocks.stream()
                .allMatch(clock -> parts.stream().anyMatch(part -> isSameTime(clock, part)));
        boolean everyPart = parts.stream()
                .allMatch(part -> clocks.stream().anyMatch(clock -> isSameTime(clock, part)));
        return everyClock && everyPart ? clocks : null;
    }

    /**
     * Whether a clock time falls inside a named part of the day.
     *
     * @param clock DayMoment candidate clock time
     * @param part  DayMoment candidate named part of day
     * @return boolean {@code true} when {@code part} admits {@code clock}
     */
    static boolean isSameTime(DayMoment clock, DayMoment part) {
        return clock instanceof DayMoment.Clock time && part instanceof DayMoment.Part name && name.admits(time);
    }

    /**
     * Whether two sets of day moments have no clock-vs-part overlap ({@code in the morning} vs {@code 2 pm}).
     *
     * @param first  Set of DayMoment first moment set
     * @param second Set of DayMoment second moment set
     * @return boolean {@code true} when no clock time in either set falls inside a named part of the other
     */
    static boolean areApart(Set<DayMoment> first, Set<DayMoment> second) {
        return first.stream().noneMatch(one -> second.stream()
                .anyMatch(other -> isSameTime(one, other) || isSameTime(other, one)));
    }

    /**
     * Whether a moment is evening or bedtime (treated as one late time when each is written once).
     *
     * @param moment DayMoment moment to inspect
     * @return boolean {@code true} for {@link DayMoment.Part#EVENING} or {@link DayMoment.Part#BEDTIME}
     */
    static boolean isLate(DayMoment moment) {
        return moment == DayMoment.Part.EVENING || moment == DayMoment.Part.BEDTIME;
    }

    /**
     * Greatest common divisor of two non-negative integers.
     *
     * @param a int first operand
     * @param b int second operand
     * @return int greatest common divisor
     */
    static int commonDivisor(int a, int b) {
        return b == 0 ? a : commonDivisor(b, a % b);
    }

    /**
     * Returns an unmodifiable set preserving insertion order.
     *
     * @param values Set of T input set
     * @param <T>    element type
     * @return Set of T unmodifiable insertion-ordered copy
     */
    static <T> Set<T> ordered(Set<T> values) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(values));
    }
}
