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

/**
 * How long something is taken.
 *
 * @param days     ExactAmount length in days
 * @param amount   ExactAmount the written number
 * @param unitDays int days in the written unit: 1, 7, 30 or 365
 * @param counted  Counted what the written number counts
 * @param offset   int elapsed days before an explicitly staggered addition, zero for ordinary steps
 * @since 2026-12-22
 */
record Course(ExactAmount days, ExactAmount amount, int unitDays, Counted counted, int offset) implements SigPhrase {

    Course(ExactAmount days, ExactAmount amount, int unitDays, Counted counted) {
        this(days, amount, unitDays, counted, 0);
    }

    /** Keep the duration and the offset from day one separate for overlapping ranges. */
    Course startingAfter(int elapsedDays) {
        return new Course(days, amount, unitDays, counted, elapsedDays);
    }

    /** What the number of a course counts. */
    enum Counted {
        /** Days, weeks, months or years. */
        TIME,
        /** Elapsed days in one repeated phase, including its days off. */
        REPEATED_PHASE,
        /** Days that each have a dose, as in {@code on day 1}. */
        DAYS_WITH_A_DOSE,
        /** Nights, so that a dose without a schedule is taken at bedtime. */
        NIGHTS,
        /** The number of {@code daily x 30}: 30 days or 30 tablets, which is the same for one tablet a day. */
        DAYS_OR_UNITS
    }

    private static final int DAYS_A_YEAR = 365;
    private static final int DAYS_A_MONTH = 30;
    private static final int MONTHS_A_YEAR = 12;
    private static final int DAYS_A_WEEK = 7;
    private static final int WEEKS_A_YEAR = 52;
    /** Maximum days in 1..12 consecutive Gregorian calendar months (indexed by month count). */
    private static final int[] MAX_DAYS_IN_MONTHS = {0, 31, 62, 92, 123, 153, 184, 215, 245, 276, 306, 337, 366};

    /**
     * What the number under the line of a written length stands for: {@code 10/7} is 10 days, {@code 2/52} is 2 weeks
     * and {@code 3/12} is 3 months.
     *
     * @param parts int the number under the line
     * @return int days in one part, or 0 when the fraction is not a length
     */
    static int daysInPart(int parts) {
        return switch (parts) {
            case DAYS_A_WEEK -> 1;
            case WEEKS_A_YEAR -> DAYS_A_WEEK;
            case MONTHS_A_YEAR -> DAYS_A_MONTH;
            default -> 0;
        };
    }

    /**
     * A course of a number of days, weeks, months or years.
     *
     * @param amount   ExactAmount the written number
     * @param unitDays int days in the written unit
     * @return Course the course
     */
    static Course of(ExactAmount amount, int unitDays) {
        return new Course(amount.times(unitDays), amount, unitDays, Counted.TIME);
    }

    /**
     * How many times a dose is taken in this course. A year holds 12 months and 52 weeks, so that a monthly dose
     * for a year is taken 12 times. 31 days hold one month, and 92 days three.
     *
     * @param schedule Schedule how often the dose is taken
     * @return ExactAmount number of administrations, or {@code null} for an unresolved calendar
     */
    ExactAmount administrations(Schedule schedule) {
        return administrations(schedule, null);
    }

    /** A weekday schedule uses all the calendar days, including the extra day after 52 full weeks. */
    ExactAmount administrations(Schedule schedule, DayOfWeek start) {
        return schedule.doses(lengthFor(schedule), start);
    }

    private ExactAmount lengthFor(Schedule schedule) {
        if (schedule.calendarDependent() || schedule.usesFixedInterval()) {
            return days;
        }
        if (unitDays == DAYS_A_YEAR && schedule.days() % DAYS_A_MONTH == 0) {
            return amount.times(MONTHS_A_YEAR * DAYS_A_MONTH);
        }
        if (unitDays == DAYS_A_YEAR && schedule.days() % DAYS_A_WEEK == 0) {
            return amount.times(WEEKS_A_YEAR * DAYS_A_WEEK);
        }
        int wholeDays = days.wholeValue();
        int months = wholeDays / DAYS_A_MONTH;
        boolean calendarMonths = schedule.days() % DAYS_A_MONTH == 0 && months > 0 && months <= MONTHS_A_YEAR
                && wholeDays <= MAX_DAYS_IN_MONTHS[months];
        return calendarMonths ? ExactAmount.of((long) months * DAYS_A_MONTH) : days;
    }

    /**
     * This course as days that each have a dose.
     *
     * @return Course the same length, taken every day
     */
    Course everyDay() {
        return new Course(days, amount, unitDays, Counted.DAYS_WITH_A_DOSE);
    }

    /**
     * A length of so many days, unless the number counts tablets.
     *
     * @param number ExactAmount the number written without a unit
     * @return Course the course
     */
    static Course ofDaysOrUnits(ExactAmount number) {
        return new Course(number, number, 1, Counted.DAYS_OR_UNITS);
    }

    /**
     * Whether every day of the course has a dose.
     *
     * @return boolean {@code true} after words such as {@code on days 1-5}
     */
    boolean eachDay() {
        return counted == Counted.DAYS_WITH_A_DOSE;
    }

    /**
     * Whether the course was counted in nights.
     *
     * @return boolean {@code true} for {@code x 7 nights}
     */
    boolean nights() {
        return counted == Counted.NIGHTS;
    }

    /**
     * This course counted in nights.
     *
     * @return Course the same length, taken at bedtime unless a schedule says otherwise
     */
    Course byNight() {
        return new Course(days, amount, unitDays, Counted.NIGHTS);
    }
}
