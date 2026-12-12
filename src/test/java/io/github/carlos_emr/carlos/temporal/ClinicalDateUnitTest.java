/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class ClinicalDateUnitTest {
    @Test
    void shouldKeepJanuaryFirstDistinct_fromPartialDatesWithTheSameLowerBound() {
        LocalDate first = LocalDate.of(2024, Month.JANUARY, 1);
        ClinicalDate year = ClinicalDate.of(Year.from(first));
        ClinicalDate month = ClinicalDate.of(YearMonth.from(first));
        ClinicalDate day = ClinicalDate.of(first);

        assertEquals(ClinicalDate.Precision.YEAR, year.precision());
        assertEquals(ClinicalDate.Precision.MONTH, month.precision());
        assertEquals(ClinicalDate.Precision.DAY, day.precision());
        assertTrue(year.exactDate().isEmpty());
        assertTrue(month.exactDate().isEmpty());
        assertEquals(Optional.of(first), day.exactDate());
        assertEquals(first, year.possibleDays().earliest());
        assertEquals(LocalDate.of(2024, Month.DECEMBER, 31), year.possibleDays().latest());
        assertEquals(new ClinicalDate.DayRange(first, LocalDate.of(2024, Month.JANUARY, 31)), month.possibleDays());
        assertEquals(new ClinicalDate.DayRange(first, first), day.possibleDays());
        assertNotEquals(year, month);
        assertNotEquals(month, day);
    }

    @Test
    void shouldUseTheActualLastDay_whenFebruaryDiffersByCentury() {
        assertEquals(LocalDate.of(1900, Month.FEBRUARY, 28),
                ClinicalDate.of(YearMonth.of(1900, Month.FEBRUARY)).possibleDays().latest());
        assertEquals(LocalDate.of(2000, Month.FEBRUARY, 29),
                ClinicalDate.of(YearMonth.of(2000, Month.FEBRUARY)).possibleDays().latest());
    }

    @Test
    void shouldPreserveTheClinicalCalendar_beforeSqlStorageChecks() {
        for (var day : List.of(LocalDate.of(1, Month.JANUARY, 1), LocalDate.of(1582, Month.OCTOBER, 10),
                LocalDate.of(9999, Month.DECEMBER, 31))) {
            assertEquals(Optional.of(day), ClinicalDate.of(day).exactDate());
        }
        assertEquals(LocalDate.of(9999, Month.DECEMBER, 31), ClinicalDate.of(Year.of(9999)).possibleDays().latest());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 10000})
    void shouldRejectInvalidClinicalYears_atEveryPrecision(int year) {
        var invalidYear = Year.of(year);
        var invalidMonth = invalidYear.atMonth(Month.JANUARY);
        var invalidDay = invalidMonth.atDay(1);
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(invalidYear));
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(invalidMonth));
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(invalidDay));
    }

    @Test
    void shouldRejectReversedBounds_whenBuildingADayRange() {
        LocalDate day = LocalDate.of(2000, Month.JULY, 4);
        var earlier = day.minusDays(1);
        assertThrows(IllegalArgumentException.class, () -> new ClinicalDate.DayRange(day, earlier));
    }

    @Test
    void shouldOmitCalendarValues_fromDiagnostics() {
        LocalDate day = LocalDate.of(1999, Month.APRIL, 13);
        assertEquals("ClinicalDate[YEAR]", ClinicalDate.of(Year.from(day)).toString());
        assertEquals("ClinicalDate[MONTH]", ClinicalDate.of(YearMonth.from(day)).toString());
        assertEquals("ClinicalDate[DAY]", ClinicalDate.of(day).toString());
        assertEquals("DayRange[protected]", ClinicalDate.of(day).possibleDays().toString());
    }
}
