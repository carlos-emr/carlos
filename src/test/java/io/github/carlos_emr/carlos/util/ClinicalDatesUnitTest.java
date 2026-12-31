/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.util.Locale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class ClinicalDatesUnitTest {
    @Test
    void shouldUseCalendarDaysAndMonths_whenDisplayingInfantAge() {
        var birth = Timestamp.valueOf("2026-01-31 16:00:00");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-01-31 00:00:00"), Locale.ENGLISH))
                .isEqualTo("0 days");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-01-30 23:59:59"), Locale.ENGLISH))
                .isEqualTo("Not Born");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-04-10 00:00:00"), Locale.ENGLISH))
                .isEqualTo("9 weeks");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-05-30 00:00:00"), Locale.FRENCH))
                .isEqualTo("3 mois");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-05-31 00:00:00"), Locale.ENGLISH))
                .isEqualTo("4 months");
    }

    @Test
    void shouldReturnToTheOriginalAnniversary_afterShortMonths() {
        var start = Timestamp.valueOf("2026-01-31 12:00:00");
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-02-28 12:00:00"))).isOne();
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-03-31 11:59:59"))).isOne();
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-03-31 12:00:00"))).isEqualTo(2);
        var leap = Timestamp.valueOf("2020-02-29 00:00:00");
        assertThat(UtilDateUtilities.getNumMonths(leap, Timestamp.valueOf("2024-02-28 00:00:00"))).isEqualTo(47);
        assertThat(UtilDateUtilities.getNumMonths(leap, Timestamp.valueOf("2024-02-29 00:00:00"))).isEqualTo(48);
    }

    @Test
    void shouldUseTheSameCalendarBoundaries_whenViewingAMonthEndBirthInProgramManagement() {
        var birth = Timestamp.valueOf("2026-01-31 12:00:00");
        var visit = Timestamp.valueOf("2026-05-30 12:00:00");
        assertThat(io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities.calcAgeAtDate(birth, visit))
                .isEqualTo(UtilDateUtilities.calcAgeAtDate(birth, visit));
        assertThat(io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities.getNumMonths(birth, visit))
                .isEqualTo(3);
    }

    @Test
    void shouldIncludeTimedReadingsThroughMidnight_whenFilteringByDay() {
        var end = UtilDateUtilities.endOfDay(java.sql.Date.valueOf("2026-03-08"));
        assertThat(end.getTime()).isEqualTo(Timestamp.valueOf("2026-03-09 00:00:00").getTime() - 1);
        assertThat(UtilDateUtilities.endOfDay(null)).isNull();
    }
}
