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

import io.github.carlos_emr.carlos.PMmodule.utility.Utility;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionItem;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Locale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContextHolder;

@Tag("unit")
class ClinicalDatesUnitTest {
    @Test
    void shouldUseCalendarDaysAndMonths_whenDisplayingInfantAge() {
        var birth = Timestamp.valueOf("2026-01-31 13:00:00");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-01-31 00:00:00"), Locale.ENGLISH))
                .isEqualTo("0 days");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-01-30 23:59:59"), Locale.ENGLISH))
                .isEqualTo("Not Born");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Date.valueOf("2026-02-13"), Locale.FRENCH))
                .isEqualTo("13 jours");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Date.valueOf("2026-02-14"), Locale.FRENCH))
                .isEqualTo("2 semaines");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-04-10 00:00:00"), Locale.ENGLISH))
                .isEqualTo("9 weeks");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-05-30 00:00:00"), Locale.FRENCH))
                .isEqualTo("3 mois");
        assertThat(UtilDateUtilities.calcAgeAtDate(birth, Timestamp.valueOf("2026-05-31 00:00:00"), Locale.ENGLISH))
                .isEqualTo("4 months");
    }

    @Test
    void shouldUseTheRequestLocaleAndLocalDay_whenFormattingProgramManagementAges() {
        var birth = Timestamp.valueOf("2026-01-31 13:00:00");
        var previous = LocaleContextHolder.getLocaleContext();
        try {
            LocaleContextHolder.setLocale(Locale.FRENCH);
            assertThat(Utility.calcAgeAtDate(birth, Date.valueOf("2026-01-31"))).isEqualTo("0 jours");
            assertThat(Utility.calcAgeAtDate(birth, Date.valueOf("2026-01-30"), Locale.ENGLISH)).isEqualTo("Not Born");
            assertThat(Utility.calcAgeAtDate(null, birth)).isNull();
            assertThat(Utility.calcAgeAtDate(birth, null)).isNotNull();
        } finally {
            LocaleContextHolder.setLocaleContext(previous);
        }
    }

    @Test
    void shouldReturnToTheOriginalAnniversary_afterShortMonths() {
        var start = Timestamp.valueOf("2026-01-31 12:00:00");
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-02-28 12:00:00"))).isOne();
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-03-31 11:59:59"))).isOne();
        assertThat(UtilDateUtilities.getNumMonths(start, Timestamp.valueOf("2026-03-31 12:00:00"))).isEqualTo(2);
        assertThat(io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities.getNumMonths(
                start, Timestamp.valueOf("2026-03-31 11:59:59"))).isOne();
        var leap = Timestamp.valueOf("2020-02-29 00:00:00");
        assertThat(UtilDateUtilities.getNumMonths(leap, Timestamp.valueOf("2024-02-28 00:00:00"))).isEqualTo(47);
        assertThat(UtilDateUtilities.getNumMonths(leap, Timestamp.valueOf("2024-02-29 00:00:00"))).isEqualTo(48);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-01-31, 2026-01-31,  0, 0 days",
            "2026-02-01, 2026-03-01,  1, 4 weeks",
            "2026-01-31, 2026-02-27,  0, 3 weeks",
            "2026-01-31, 2026-02-28,  1, 4 weeks",
            "2026-01-31, 2026-03-01,  1, 4 weeks",
            "2026-01-31, 2026-03-28,  1, 8 weeks",
            "2026-01-31, 2026-03-30,  1, 8 weeks",
            "2026-01-31, 2026-03-31,  2, 8 weeks",
            "2026-01-31, 2026-04-01,  2, 8 weeks",
            "2026-01-31, 2026-04-11,  2, 2 months",
            "2026-05-01, 2026-07-30,  2, 2 months",
            "2023-12-31, 2026-03-01, 26, 2 years",
            "2020-02-29, 2023-02-28, 36, 3 years",
            "2020-02-29, 2024-02-28, 47, 3 years",
            "2020-02-29, 2024-02-29, 48, 4 years",
            "2020-02-29, 2024-03-01, 48, 4 years",
            "2024-05-01, 2026-04-30, 23, 23 months",
            "2024-05-01, 2026-05-01, 24, 2 years",
            "2024-05-01, 2026-05-02, 24, 2 years"
    })
    void shouldAgreeOnCompletedMonths_whenDisplayingAgeAndReportingChildImmunizations(
            LocalDate birth, LocalDate visit, int months, String display) {
        var dob = Date.valueOf(birth);
        var asOf = Date.valueOf(visit);
        assertThat(UtilDateUtilities.calcAgeAtDate(dob, asOf, Locale.ENGLISH)).isEqualTo(display);
        assertThat(io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities.calcAgeAtDate(dob, asOf))
                .isEqualTo(UtilDateUtilities.calcAgeAtDate(dob, asOf));
        assertThat(io.github.carlos_emr.carlos.PMmodule.utility.UtilDateUtilities.getNumMonths(dob, asOf))
                .isEqualTo(months);

        var prevention = new Prevention("F", dob);
        prevention.addPreventionItem(new PreventionItem("FAKE", asOf));
        assertThat(prevention.getAgeInMonthsLastPreventionTypeGiven("FAKE")).isEqualTo(months);

        // ChildImmunizationReport reads the date from the demographic, not from the dose.
        var patient = new Demographic();
        patient.setYearOfBirth(Integer.toString(birth.getYear()));
        patient.setMonthOfBirth(Integer.toString(birth.getMonthValue()));
        patient.setDateOfBirth(Integer.toString(birth.getDayOfMonth()));
        assertThat(DemographicData.getAgeInMonthsAsOf(patient, asOf)).isEqualTo(months);
        // ReportBuilder and the chart header display this age.
        assertThat(patient.getAgeAsOf(asOf, Locale.ENGLISH)).isEqualTo(display);
    }

    @Test
    void shouldIncludeTimedReadingsThroughMidnight_whenFilteringByDay() {
        var end = UtilDateUtilities.endOfDay(java.sql.Date.valueOf("2026-03-08"));
        assertThat(end.getTime()).isEqualTo(Timestamp.valueOf("2026-03-09 00:00:00").getTime() - 1);
        assertThat(UtilDateUtilities.endOfDay(null)).isNull();
    }
}
