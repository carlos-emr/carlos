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
    enum Precision { YEAR, MONTH, DAY }

    static ClinicalDate of(Year year) {
        return new YearOnly(year);
    }

    static ClinicalDate of(YearMonth month) {
        return new MonthOnly(month);
    }

    static ClinicalDate of(LocalDate day) {
        return new Day(day);
    }

    default Precision precision() {
        return switch (this) {
            case YearOnly ignored -> Precision.YEAR;
            case MonthOnly ignored -> Precision.MONTH;
            case Day ignored -> Precision.DAY;
        };
    }

    /** Empty for partial dates, even when the storage anchor happens to be January 1. */
    default Optional<LocalDate> exactDate() {
        return this instanceof Day(LocalDate value) ? Optional.of(value) : Optional.empty();
    }

    /** Both bounds are inclusive. Neither bound is a claim about an unknown day. */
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

    record YearOnly(Year value) implements ClinicalDate {
        public YearOnly {
            requireYear(value.getValue());
        }

        @Override
        public String toString() {
            return "ClinicalDate[YEAR]";
        }
    }

    record MonthOnly(YearMonth value) implements ClinicalDate {
        public MonthOnly {
            requireYear(value.getYear());
        }

        @Override
        public String toString() {
            return "ClinicalDate[MONTH]";
        }
    }

    record Day(LocalDate value) implements ClinicalDate {
        public Day {
            requireYear(value.getYear());
        }

        @Override
        public String toString() {
            return "ClinicalDate[DAY]";
        }
    }

    record DayRange(LocalDate earliest, LocalDate latest) {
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
