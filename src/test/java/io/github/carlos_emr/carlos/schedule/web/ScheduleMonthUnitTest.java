/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.HScheduleDate;
import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.commn.model.Site;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("schedule")
@DisplayName("Month of a provider's schedule")
class ScheduleMonthUnitTest {
    private static final YearMonth FEBRUARY = YearMonth.of(2032, 2);
    /** Works on Mondays, at the site named in A1. */
    private static final RscheduleBean MONDAYS = new RscheduleBean("999997", "2032-01-01", "2032-12-31", "1", "2 ", "",
            "<MON>FAKE early</MON><A1>FAKE Clinic A</A1>", "FAKE");

    private static ScheduleDayViewModel day(int number, Map<String, Object> setByHand, Map<LocalDate, String> holidays,
                                            List<Site> sites) {
        return ScheduleMonth.weeksOf(FEBRUARY, new ScheduleCalendarCache.Month(MONDAYS, setByHand), holidays, sites).stream()
                .flatMap(List::stream).filter(Objects::nonNull).filter(day -> day.number() == number).findFirst().orElseThrow();
    }

    @Test
    void shouldShowTheWorkingDaysOfTheRule_inWhite() {
        assertThat(day(9, Map.of(), Map.of(), null)).isEqualTo(new ScheduleDayViewModel(9, "white", null, "FAKE early", null, null));
        assertThat(day(10, Map.of(), Map.of(), null)).isEqualTo(new ScheduleDayViewModel(10, "navy", null, null, null, null));
    }

    @Test
    void shouldKeepTheTemplate_onAHoliday() {
        Map<LocalDate, String> holidays = Map.of(FEBRUARY.atDay(9), "FAKE holiday");

        assertThat(day(9, Map.of(), holidays, null))
                .isEqualTo(new ScheduleDayViewModel(9, "pink", "FAKE holiday", "FAKE early", null, null));
    }

    @Test
    void shouldPreferWhatWasSetByHand_toRuleAndHoliday() {
        Map<LocalDate, String> holidays = Map.of(FEBRUARY.atDay(9), "FAKE holiday");
        Map<String, Object> setByHand = Map.of("2032-02-09", new HScheduleDate("1", "c", "FAKE text", "FAKE late", "FAKE"),
                "2032-02-16", new HScheduleDate("0", "c", null, null, "FAKE"));

        assertThat(day(9, setByHand, holidays, null))
                .isEqualTo(new ScheduleDayViewModel(9, "gold", "FAKE holiday", "FAKE late", "FAKE text", null));
        assertThat(day(16, setByHand, holidays, null)).isEqualTo(new ScheduleDayViewModel(16, "navy", null, null, null, null));
    }

    @Test
    void shouldNameTheSite_inAClinicWithSeveral() {
        List<Site> sites = List.of(new Site("FAKE Clinic A", "A", "#ffcc00", (byte) 1), new Site("FAKE Clinic B", "B", "#00ccff", (byte) 1));
        Map<String, Object> setByHand = Map.of("2032-02-10", new HScheduleDate("1", "c", "FAKE Clinic B", "FAKE late", "FAKE"),
                "2032-02-11", new HScheduleDate("1", "c", "NONE", "FAKE late", "FAKE"));

        assertThat(day(9, setByHand, Map.of(), sites)).extracting(ScheduleDayViewModel::site, ScheduleDayViewModel::siteColour)
                .containsExactly("A", "#ffcc00");
        assertThat(day(10, setByHand, Map.of(), sites)).extracting(ScheduleDayViewModel::site, ScheduleDayViewModel::siteColour)
                .containsExactly("B", "#00ccff");
        assertThat(day(11, setByHand, Map.of(), sites)).extracting(ScheduleDayViewModel::site, ScheduleDayViewModel::siteColour)
                .as("no site of the clinic").containsExactly("", "white");
    }
}
