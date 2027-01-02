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
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the null/empty provider_no contract on {@link RscheduleBean}
 * after the {@code !"".equals(provider_no)} → {@code StringUtils.isNotEmpty(...)}
 * change, which altered the null-handling semantics (previously null fell
 * through; now null short-circuits and returns an empty string).
 */
@Tag("unit")
@Tag("scheduling")
class RscheduleBeanUnitTest {

    private static final GregorianCalendar ANY_DATE = new GregorianCalendar(2026, 3, 12);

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

    private static RscheduleBean alternating(LocalDate first) {
        return new RscheduleBean("999997", first.toString(), "2099-12-31", "A", "2 |3 ", "<TUE>FAKE B</TUE>", "<MON>FAKE A</MON>",
                "FAKE,Creator");
    }

    private static boolean firstWeek(RscheduleBean rule, LocalDate date) {
        return rule.getEvenWeek(new GregorianCalendar(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth()));
    }

    /** The number of the week in the year, as a calendar on the wall counts it in Canada. */
    private static int weekOfTheYear(LocalDate date) {
        Calendar calendar = new GregorianCalendar(Locale.CANADA);
        calendar.set(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
        return calendar.get(Calendar.WEEK_OF_YEAR);
    }

    /** The numbers 1 to 52 change between odd and even without a break; only a week 53 is followed by another odd one. */
    @ParameterizedTest
    @CsvSource({"2020-01-01,2022-12-31", "2021-11-03,2022-12-31", "2023-01-01,2028-12-30", "2024-12-30,2028-12-30",
            "2026-12-27,2028-12-30", "2028-02-29,2028-12-30"})
    void shouldAlternateLikeTheNumbersOfTheWeeks_untilAYearHasAWeekFiftyThree(LocalDate first, LocalDate last) {
        RscheduleBean rule = alternating(first);

        assertThat(first.datesUntil(last.plusDays(1))).allSatisfy(date -> assertThat(firstWeek(rule, date)).as("%s", date)
                .isEqualTo((weekOfTheYear(date) - weekOfTheYear(first)) % 2 == 0));
    }

    @ParameterizedTest
    @CsvSource({"2028-12-04", "2033-12-07", "2022-12-10", "2026-01-01"})
    void shouldAlternateEveryWeek_overEveryNewYear(LocalDate first) {
        RscheduleBean rule = alternating(first);

        assertThat(first.datesUntil(first.plusYears(10))).allSatisfy(date ->
                assertThat(firstWeek(rule, date)).as("%s", date).isNotEqualTo(firstWeek(rule, date.plusWeeks(1))));
    }

    /** A week goes from Sunday to Saturday, whatever the language of the server is. */
    @ParameterizedTest
    @CsvSource({"en-CA", "fr-CA", "fr-FR"})
    void shouldChangeOnSundays_inEveryLanguageOfTheServer(String language) {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag(language));
        try {
            RscheduleBean rule = alternating(LocalDate.of(2028, 12, 20));

            assertThat(LocalDate.of(2028, 12, 20).datesUntil(LocalDate.of(2029, 1, 14)).filter(date -> firstWeek(rule, date)))
                    .containsExactly(LocalDate.of(2028, 12, 20), LocalDate.of(2028, 12, 21), LocalDate.of(2028, 12, 22),
                            LocalDate.of(2028, 12, 23), LocalDate.of(2028, 12, 31), LocalDate.of(2029, 1, 1),
                            LocalDate.of(2029, 1, 2), LocalDate.of(2029, 1, 3), LocalDate.of(2029, 1, 4),
                            LocalDate.of(2029, 1, 5), LocalDate.of(2029, 1, 6));
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void shouldGiveTheTemplateOfTheWeek_onBothSidesOfTheNewYear() {
        RscheduleBean rule = alternating(LocalDate.of(2028, 12, 18));

        assertThat(rule.getDateAvailHour("2028-12-18")).isEqualTo("FAKE A");
        assertThat(rule.getDateAvailHour("2028-12-26")).isEqualTo("FAKE B");
        assertThat(rule.getDateAvailHour("2029-01-01")).isEqualTo("FAKE A");
        assertThat(rule.getDateAvailHour("2029-01-09")).isEqualTo("FAKE B");
        assertThat(rule.getDateAvail("2029-01-01")).isTrue();
        assertThat(rule.getDateAvail("2029-01-02")).isFalse();
    }
}
