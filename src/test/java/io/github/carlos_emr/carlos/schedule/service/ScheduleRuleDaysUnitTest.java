/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import java.sql.Date;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("schedule")
@DisplayName("Dates on which a provider works by a rule")
class ScheduleRuleDaysUnitTest {
    private static final LocalDate SUNDAY = LocalDate.of(2032, 2, 1);

    @Test
    void shouldGiveTheWorkingDaysOfThePeriod_withTemplateAndSite() {
        RscheduleBean rule = new RscheduleBean("999997", "2032-02-01", "2032-02-10", "1", "2 4 ", "",
                "<MON>FAKE early</MON><A1>FAKE site</A1><WED>FAKE late</WED>", "FAKE,Creator");

        assertThat(ScheduleRuleDays.of(rule, SUNDAY, LocalDate.of(2032, 2, 10)))
                .allSatisfy(day -> {
                    assertThat(day.getProviderNo()).isEqualTo("999997");
                    assertThat(day.getCreator()).isEqualTo("FAKE,Creator");
                    assertThat(day.getAvailable()).isEqualTo('1');
                    assertThat(day.getPriority()).isEqualTo('b');
                    assertThat(day.getStatus()).isEqualTo('A');
                })
                .extracting(ScheduleDate::getDate, ScheduleDate::getHour, ScheduleDate::getReason).containsExactly(
                        tuple(Date.valueOf("2032-02-02"), "FAKE early", "FAKE site"),
                        tuple(Date.valueOf("2032-02-04"), "FAKE late", ""),
                        tuple(Date.valueOf("2032-02-09"), "FAKE early", "FAKE site"));
    }

    @Test
    void shouldTakeTheSecondSetOfDays_everyOtherWeek() {
        RscheduleBean rule = new RscheduleBean("999997", "2032-02-01", "2032-02-21", "A", "2 |3 ", "<TUE>FAKE B</TUE>",
                "<MON>FAKE A</MON>", "FAKE,Creator");

        assertThat(ScheduleRuleDays.of(rule, SUNDAY, LocalDate.of(2032, 2, 21)))
                .extracting(ScheduleDate::getDate, ScheduleDate::getHour).containsExactly(
                        tuple(Date.valueOf("2032-02-02"), "FAKE A"), tuple(Date.valueOf("2032-02-10"), "FAKE B"),
                        tuple(Date.valueOf("2032-02-16"), "FAKE A"));
    }

    @Test
    void shouldStopAfterTenYears_forAPeriodWithoutAnEnd() {
        RscheduleBean rule = new RscheduleBean("999997", "2032-02-01", "9999-12-31", "1", "1 2 3 4 5 6 7 ", "", "", "FAKE");

        assertThat(ScheduleRuleDays.of(rule, SUNDAY, LocalDate.of(9999, 12, 31))).hasSize(3650);
    }
}
