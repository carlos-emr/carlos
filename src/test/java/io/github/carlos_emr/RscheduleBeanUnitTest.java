/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers recurring availability, template selection and provider rule snapshots.
 */
@Tag("unit")
@Tag("scheduling")
class RscheduleBeanUnitTest {

    private static final GregorianCalendar ANY_DATE = new GregorianCalendar(2026, 3, 12);

    @ParameterizedTest
    @CsvSource({
            "2028-12-18, true",
            "2028-12-25, false",
            "2029-01-01, true",
            "2029-01-08, false"
    })
    void shouldAlternateWorkingDaysAndTemplates_acrossNewYear(LocalDate monday, boolean weekA) {
        var rule = new RscheduleBean();
        String hoursA = "<MON>FAKE-A</MON><A1>North</A1>";
        String hoursB = "<TUE>FAKE-B</TUE><A2>South</A2>";
        rule.setRscheduleBean("FAKE", "2028-12-18", "2029-02-28", "A", "2", "3", hoursB, hoursA, "FAKE");

        LocalDate tuesday = monday.plusDays(1);
        assertThat(rule.getDateAvail(monday.toString())).isEqualTo(weekA);
        assertThat(rule.getDateAvail(tuesday.toString())).isEqualTo(!weekA);

        LocalDate workingDay = weekA ? monday : tuesday;
        var day = new GregorianCalendar(workingDay.getYear(), workingDay.getMonthValue() - 1, workingDay.getDayOfMonth());
        assertThat(rule.getAvailHour(day)).isEqualTo(weekA ? hoursA : hoursB);
        assertThat(rule.getDateAvailHour(day)).isEqualTo(weekA ? "FAKE-A" : "FAKE-B");
        assertThat(rule.getSiteAvail(day)).isEqualTo(weekA ? "North" : "South");
    }

    @Test
    void shouldSwitchOnSunday_whenCalendarUsesMondayAndClocksChange() {
        var rule = new RscheduleBean();
        rule.sdate = "2028-03-08"; // Wednesday before daylight saving time starts in Toronto
        var day = new GregorianCalendar(TimeZone.getTimeZone("America/Toronto"), Locale.FRANCE);
        day.clear();
        day.set(2028, Calendar.MARCH, 11);

        assertThat(rule.getEvenWeek(day)).isTrue();
        day.add(Calendar.DATE, 1);
        assertThat(rule.getEvenWeek(day)).isFalse();
        day.add(Calendar.DATE, 1);
        assertThat(rule.getEvenWeek(day)).isFalse();
        day.add(Calendar.DATE, 6);
        assertThat(rule.getEvenWeek(day)).isTrue();
    }

    @Test
    void shouldReadAndReplaceProviderRulesWhileACallerHoldsThePublicBeanMonitor() throws Exception {
        var rule = new RscheduleBean();
        rule.active = "D";
        try (var worker = Executors.newSingleThreadExecutor()) {
            synchronized (rule) {
                var result = worker.submit(() -> {
                    rule.setRscheduleBean("A", "2031-05-14", "2031-12-31", "A", "4", "4",
                            "<WED>1300-1400</WED>", "<WED>0800-0900</WED>", "FAKE");
                    var original = rule.snapshotForProvider("A");
                    rule.setRscheduleBean("B", "2031-05-14", "2031-12-31", "1", "4", "",
                            "<WED>1000-1100</WED>", "FAKE");
                    assertThat(rule.snapshotForProvider("A")).isNull();
                    assertThat(rule.snapshotForProvider(null)).isNull();
                    rule.clear();
                    assertThat(rule.snapshotForProvider("B")).isNull();
                    return original;
                });
                var original = result.get(15, TimeUnit.SECONDS);
                assertThat(original.active).isEqualTo("D");
                assertThat(original.getDateAvailHour("2031-05-14")).isEqualTo("0800-0900");
                assertThat(original.getDateAvailHour("2031-05-21")).isEqualTo("1300-1400");
            }
        }
    }

    @Test
    @DisplayName("getDateAvailHour should return empty string when provider_no is null")
    void shouldReturnEmpty_whenProviderNoIsNullOnGetDateAvailHour() {
        RscheduleBean bean = new RscheduleBean();
        bean.provider_no = null;

        assertThat(bean.getDateAvailHour(ANY_DATE)).isEmpty();
    }

    @Test
    @DisplayName("getDateAvailHour should return empty string when provider_no is empty")
    void shouldReturnEmpty_whenProviderNoIsEmptyOnGetDateAvailHour() {
        RscheduleBean bean = new RscheduleBean();
        bean.provider_no = "";

        assertThat(bean.getDateAvailHour(ANY_DATE)).isEmpty();
    }

    @Test
    @DisplayName("getSiteAvail should return empty string when provider_no is null")
    void shouldReturnEmpty_whenProviderNoIsNullOnGetSiteAvail() {
        RscheduleBean bean = new RscheduleBean();
        bean.provider_no = null;

        assertThat(bean.getSiteAvail(ANY_DATE)).isEmpty();
    }

    @Test
    @DisplayName("getSiteAvail should return empty string when provider_no is empty")
    void shouldReturnEmpty_whenProviderNoIsEmptyOnGetSiteAvail() {
        RscheduleBean bean = new RscheduleBean();
        bean.provider_no = "";

        assertThat(bean.getSiteAvail(ANY_DATE)).isEmpty();
    }
}
