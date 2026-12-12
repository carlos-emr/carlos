/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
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
        LocalDate first = LocalDate.of(2024, 1, 1);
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
        assertEquals(LocalDate.of(2024, 12, 31), year.possibleDays().latest());
        assertEquals(new ClinicalDate.DayRange(first, LocalDate.of(2024, 1, 31)), month.possibleDays());
        assertEquals(new ClinicalDate.DayRange(first, first), day.possibleDays());
        assertNotEquals(year, month);
        assertNotEquals(month, day);
    }

    @Test
    void shouldUseTheActualLastDay_whenFebruaryDiffersByCentury() {
        assertEquals(LocalDate.of(1900, 2, 28), ClinicalDate.of(YearMonth.of(1900, 2)).possibleDays().latest());
        assertEquals(LocalDate.of(2000, 2, 29), ClinicalDate.of(YearMonth.of(2000, 2)).possibleDays().latest());
    }

    @Test
    void shouldPreserveTheClinicalCalendar_beforeSqlStorageChecks() {
        for (var day : List.of(LocalDate.of(1, 1, 1), LocalDate.of(1582, 10, 10), LocalDate.of(9999, 12, 31))) {
            assertEquals(Optional.of(day), ClinicalDate.of(day).exactDate());
        }
        assertEquals(LocalDate.of(9999, 12, 31), ClinicalDate.of(Year.of(9999)).possibleDays().latest());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 10000})
    void shouldRejectInvalidClinicalYears_atEveryPrecision(int year) {
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(Year.of(year)));
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(YearMonth.of(year, 1)));
        assertThrows(IllegalArgumentException.class, () -> ClinicalDate.of(LocalDate.of(year, 1, 1)));
    }

    @Test
    void shouldRejectReversedBounds_whenBuildingADayRange() {
        LocalDate day = LocalDate.of(2000, 7, 4);
        assertThrows(IllegalArgumentException.class, () -> new ClinicalDate.DayRange(day, day.minusDays(1)));
    }

    @Test
    void shouldOmitCalendarValues_fromDiagnostics() {
        LocalDate day = LocalDate.of(1999, 4, 13);
        assertEquals("ClinicalDate[YEAR]", ClinicalDate.of(Year.from(day)).toString());
        assertEquals("ClinicalDate[MONTH]", ClinicalDate.of(YearMonth.from(day)).toString());
        assertEquals("ClinicalDate[DAY]", ClinicalDate.of(day).toString());
        assertEquals("DayRange[protected]", ClinicalDate.of(day).possibleDays().toString());
    }
}
