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

    /** Validates invariant bounds and defensively copies collection components. */
    Timetable {
        if (each < 1) {
            throw new IllegalArgumentException("each must be at least 1");
        }
        if (some < 0) {
            throw new IllegalArgumentException("some must not be negative");
        }
        cycles = List.copyOf(cycles);
        weekdays = Set.copyOf(weekdays);
    }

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
     * Precomputed prefix sums of a timetable over {@code [0, horizon)} for {@code O(1)} maximum-dose range queries.
     *
     * <p>Implemented as a final class rather than a record because it encapsulates internal {@code long[]} lookup
     * arrays and does not rely on structural value equality.
     */
    static final class Prefix {

        private final long[] dailyPref;
        private final long[] blockCapPref;
        private final int some;
        private final int each;
        private final int horizon;

        Prefix(long[] dailyPref, long[] blockCapPref, int some, int each, int horizon) {
            this.dailyPref = dailyPref;
            this.blockCapPref = blockCapPref;
            this.some = some;
            this.each = each;
            this.horizon = horizon;
        }

        /** Whether daily contributions add up linearly across any integer window. */
        boolean isAdditive() {
            return some == 0;
        }

        /** Administrations scheduled on a single local day {@code day}. */
        long onDay(int day) {
            return day < 0 || day >= horizon ? 0 : dailyPref[day + 1] - dailyPref[day];
        }

        /**
         * Largest number of doses allowed in local day range {@code [from, to)}, matching
         * {@link Timetable#between(int, int, DayOfWeek)} {@code most()}.
         *
         * @param from int inclusive start day
         * @param to   int exclusive end day
         * @return long largest allowed administrations in {@code [from, to)}
         */
        long mostBetween(int from, int to) {
            int lo = Math.max(0, from);
            int hi = Math.min(horizon, to);
            if (lo >= hi) {
                return 0;
            }
            if (some == 0) {
                return dailyPref[hi] - dailyPref[lo];
            }
            int firstBlock = lo / each;
            int lastBlock = (hi - 1) / each;
            if (firstBlock == lastBlock) {
                return Math.min(some, dailyPref[hi] - dailyPref[lo]);
            }
            long firstPart = Math.min(some, dailyPref[(firstBlock + 1) * each] - dailyPref[lo]);
            long middlePart = blockCapPref[lastBlock] - blockCapPref[firstBlock + 1];
            long lastPart = Math.min(some, dailyPref[hi] - dailyPref[lastBlock * each]);
            return firstPart + middlePart + lastPart;
        }
    }

    /**
     * Precomputes prefix sums over {@code [0, horizon)} when {@code first} fixes all weekday occurrences.
     *
     * @param horizon int number of days ({@code 0 .. LONGEST})
     * @param first   DayOfWeek day 0 of this timetable, or {@code null} when unknown
     * @return Prefix precomputed prefix table, or {@code null} if {@code horizon} is out of range or weekdays are unfixed
     */
    Prefix prefix(int horizon, DayOfWeek first) {
        if (horizon < 0 || horizon > LONGEST.wholeValue() || first == null && !weekdays.isEmpty()) {
            return null;
        }
        long[] dailyPref = new long[horizon + 1];
        for (int day = 0; day < horizon; day++) {
            dailyPref[day + 1] = dailyPref[day] + on(day, first);
        }
        if (some <= 0) {
            return new Prefix(dailyPref, new long[0], 0, each, horizon);
        }
        int fullBlocks = horizon / each;
        long[] blockCapPref = new long[fullBlocks + 1];
        for (int b = 0; b < fullBlocks; b++) {
            long blockTotal = dailyPref[(b + 1) * each] - dailyPref[b * each];
            blockCapPref[b + 1] = blockCapPref[b] + Math.min(some, blockTotal);
        }
        return new Prefix(dailyPref, blockCapPref, some, each, horizon);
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
                some > 0 ? Math.multiplyExact(some, perDay) : inner.some, Math.max(each, inner.each));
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
            if (cycle.length == 0) {
                return 0;
            }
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
        return switch (SigText.asciiUpper(durationUnit.strip())) {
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
