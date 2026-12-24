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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The doses of a schedule on each day, counted one day after the other. Day 0 is the first day of the course.
 *
 * <p>Each thing the direction says about the days is kept as it was said, so that {@code 5 days a week, 3 weeks on,
 * 1 week off} needs no rule of its own. When it does not say on which days a dose falls, there is a smallest and a
 * largest number.
 *
 * @param cycles   List of int[] doses on each day of a cycle, the longest first; a shorter one starts anew in each
 * @param weekdays Set of DayOfWeek the days of the week with a dose, or empty for all
 * @param some     int doses taken in {@code each} days when nobody says on which of them, or 0
 * @param each     int days in which {@code some} doses are taken, or 1
 * @since 2026-12-24
 */
record Timetable(List<int[]> cycles, Set<DayOfWeek> weekdays, int some, int each) {

    /** Ten years. A longer course or period is a typing mistake, and is not counted day by day. */
    static final ExactAmount LONGEST = ExactAmount.of(3660);

    /**
     * The numbers of doses that the words allow.
     *
     * @param least long the smallest
     * @param most  long the largest
     */
    record Count(long least, long most) {
    }

    /**
     * Combines an outer day pattern with an inner timetable that starts anew in each outer cycle.
     *
     * @param inner Timetable the shorter pattern or daily rate
     * @return Timetable the combined timetable
     */
    Timetable nested(Timetable inner) {
        List<int[]> all = new ArrayList<>(cycles);
        all.addAll(inner.cycles);
        int perDay = inner.cycles.isEmpty() || inner.cycles.getFirst().length == 0 ? 1 : inner.cycles.getFirst()[0];
        return new Timetable(all, weekdays.isEmpty() ? inner.weekdays : weekdays,
                some > 0 ? some * perDay : inner.some, Math.max(each, inner.each));
    }

    /**
     * Counts the doses on some days.
     *
     * @param from  int the first of the days
     * @param to    int the day after the last one
     * @param first DayOfWeek day 0, or {@code null} when it is not known
     * @return Count the smallest and the largest number of doses
     */
    Count between(int from, int to, DayOfWeek first) {
        if (first == null && !weekdays.isEmpty()) {
            List<Count> all = List.of(DayOfWeek.values()).stream().map(day -> between(from, to, day)).toList();
            return new Count(all.stream().mapToLong(Count::least).min().orElse(0),
                    all.stream().mapToLong(Count::most).max().orElse(0));
        }
        long least = 0;
        long most = 0;
        for (int start = from - from % each; start < to; start += each) {
            int inside = 0;
            int outside = 0;
            for (int day = start; day < start + each; day++) {
                int doses = on(day, first);
                inside += day >= from && day < to ? doses : 0;
                outside += day >= from && day < to ? 0 : doses;
            }
            int taken = some > 0 ? Math.min(some, inside + outside) : inside + outside;
            most += Math.min(taken, inside);
            least += Math.max(0, taken - outside);
        }
        return new Count(least, most);
    }

    private int on(int day, DayOfWeek first) {
        int doses = weekdays.isEmpty() || weekdays.contains(first.plus(day)) ? 1 : 0;
        int left = day;
        for (int[] cycle : cycles) {
            left %= cycle.length;
            doses *= cycle[left];
        }
        return doses;
    }

    /**
     * A timetable with one repeating cycle.
     *
     * @param cycle int[] doses on each day of the cycle
     * @return Timetable the timetable
     */
    static Timetable one(int[] cycle) {
        return new Timetable(List.of(cycle), Set.of(), 0, 1);
    }

    /**
     * One dose on each of the first days of a cycle.
     *
     * @param on     int days with a dose
     * @param period int length of the cycle in days
     * @return int[] doses on each day of the cycle
     */
    static int[] first(int on, int period) {
        int[] doses = new int[period];
        Arrays.fill(doses, 0, Math.min(on, period), 1);
        return doses;
    }

    /**
     * The number of days in a saved unit of length: {@code D} -> 1, {@code W} -> 7, {@code M} -> 30, or 0 otherwise.
     *
     * @param durationUnit String saved duration unit code, possibly {@code null}
     * @return int days in the unit, or 0 when unrecognized
     */
    static int daysInUnit(String durationUnit) {
        if (durationUnit == null) {
            return 0;
        }
        return switch (durationUnit.strip().toUpperCase(java.util.Locale.ROOT)) {
            case "D" -> 1;
            case "W" -> 7;
            case "M" -> 30;
            default -> 0;
        };
    }

    /**
     * Doses as far apart as they can be: 3 in 7 days are on days 0, 2 and 4.
     *
     * @param times int administrations in the period
     * @param days  int length of the period in days
     * @return int[] doses on each day of the period
     */
    static int[] evenly(int times, int days) {
        int[] doses = new int[days];
        for (long k = 0; k < times; k++) {
            doses[(int) (k * days / times)]++;
        }
        return doses;
    }
}
