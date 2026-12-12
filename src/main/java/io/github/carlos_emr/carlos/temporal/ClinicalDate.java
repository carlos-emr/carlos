/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Optional;

/**
 * A known calendar value at the precision supplied by its source.
 * A caller must establish the meaning of placeholders before constructing a value.
 * Calendar bounds follow the proleptic Gregorian calendar used by CDS.
 */
public sealed interface ClinicalDate {
    /** Finest calendar component supplied by the source. */
    enum Precision {
        /** Calendar year only. */
        YEAR,
        /** Year and month. */
        MONTH,
        /** Complete calendar date. */
        DAY
    }

    /**
     * Retain a year without selecting a month or day.
     * @param year source year
     * @return a calendar value with year precision
     * @throws NullPointerException if the input is null
     * @throws IllegalArgumentException if the year is outside 1 through 9999
     */
    static ClinicalDate of(Year year) {
        return new YearOnly(year);
    }

    /**
     * Retain a year and month without selecting a day.
     * @param month source month
     * @return a calendar value with month precision
     * @throws NullPointerException if the input is null
     * @throws IllegalArgumentException if the year is outside 1 through 9999
     */
    static ClinicalDate of(YearMonth month) {
        return new MonthOnly(month);
    }

    /**
     * Preserve an exact date without adding a clock.
     * @param day source day
     * @return a calendar value with day precision
     * @throws NullPointerException if the input is null
     * @throws IllegalArgumentException if the year is outside 1 through 9999
     */
    static ClinicalDate of(LocalDate day) {
        return new Day(day);
    }

    /** {@return the finest known calendar component} */
    default Precision precision() {
        return switch (this) {
            case YearOnly _ -> Precision.YEAR;
            case MonthOnly _ -> Precision.MONTH;
            case Day _ -> Precision.DAY;
        };
    }

    /** {@return the known day, or empty for year and month values even if stored as January 1} */
    default Optional<LocalDate> exactDate() {
        return this instanceof Day(LocalDate value) ? Optional.of(value) : Optional.empty();
    }

    /** {@return inclusive bounds on possible days, equal for a known day} */
    default DayRange possibleDays() {
        return switch (this) {
            case YearOnly(Year year) -> new DayRange(year.atDay(1), year.atDay(year.length()));
            case MonthOnly(YearMonth month) -> new DayRange(month.atDay(1), month.atEndOfMonth());
            case Day(LocalDate day) -> new DayRange(day, day);
        };
    }

    private static void requireYear(int year) {
        if (year < 1 || year > 9999) {
            throw new IllegalArgumentException("Year outside clinical calendar");
        }
    }

    /**
     * A year with no known month or day.
     * @param value source year
     */
    record YearOnly(Year value) implements ClinicalDate {
        /**
         * Validate the clinical year.
         * @param value source year
         * @throws NullPointerException if the input is null
         * @throws IllegalArgumentException if the year is outside 1 through 9999
         */
        public YearOnly {
            requireYear(value.getValue());
        }

        @Override
        public String toString() {
            return "ClinicalDate[YEAR]";
        }
    }

    /**
     * A calendar month with no known day.
     * @param value source month
     */
    record MonthOnly(YearMonth value) implements ClinicalDate {
        /**
         * Validate the clinical year.
         * @param value source month
         * @throws NullPointerException if the input is null
         * @throws IllegalArgumentException if the year is outside 1 through 9999
         */
        public MonthOnly {
            requireYear(value.getYear());
        }

        @Override
        public String toString() {
            return "ClinicalDate[MONTH]";
        }
    }

    /**
     * An exact calendar day.
     * @param value source day
     */
    record Day(LocalDate value) implements ClinicalDate {
        /**
         * Validate the clinical year.
         * @param value source day
         * @throws NullPointerException if the input is null
         * @throws IllegalArgumentException if the year is outside 1 through 9999
         */
        public Day {
            requireYear(value.getYear());
        }

        @Override
        public String toString() {
            return "ClinicalDate[DAY]";
        }
    }

    /**
     * Inclusive bounds on the source date.
     * @param earliest first possible day
     * @param latest last possible day
     */
    record DayRange(LocalDate earliest, LocalDate latest) {
        /**
         * Check both calendar years and the order of the bounds.
         * @param earliest first possible day
         * @param latest last possible day
         * @throws NullPointerException if either bound is null
         * @throws IllegalArgumentException if a year is outside 1 through 9999 or the bounds are reversed
         */
        public DayRange {
            requireYear(earliest.getYear());
            requireYear(latest.getYear());
            if (earliest.isAfter(latest)) {
                throw new IllegalArgumentException("Reversed clinical date bounds");
            }
        }

        @Override
        public String toString() {
            return "DayRange[protected]";
        }
    }
}
