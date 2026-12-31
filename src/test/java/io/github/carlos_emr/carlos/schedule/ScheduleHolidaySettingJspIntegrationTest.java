/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import io.github.carlos_emr.carlos.schedule.web.ScheduleHolidaySettingController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The window in which a schedule administrator enters the holidays of the clinic. */
@Tag("integration")
@Tag("schedule")
@DisplayName("Holiday window")
class ScheduleHolidaySettingJspIntegrationTest {
    private static final Map<Date, ScheduleHoliday> STORED = new TreeMap<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        ScheduleHolidayDao holidays = mock(ScheduleHolidayDao.class);
        when(holidays.findAll()).thenAnswer(_ -> List.copyOf(STORED.values()));
        when(holidays.find(any(Object.class))).thenAnswer(call -> STORED.get(call.<Date>getArgument(0)));
        when(holidays.remove(any(Object.class))).thenAnswer(call -> STORED.remove(call.<Date>getArgument(0)) != null);
        doAnswer(call -> {
            ScheduleHoliday holiday = call.getArgument(0);
            return STORED.put((Date) holiday.getId(), holiday);
        }).when(holidays).persist(any(ScheduleHoliday.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/schedule/scheduleholidaysetting.jsp")
                .bean(SecurityInfoManager.class, rights)
                .controller(ScheduleHolidaySettingController.class,
                        () -> new ScheduleHolidaySettingController(new ScheduleHolidayService(holidays)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneHoliday() {
        STORED.clear();
        ScheduleHoliday holiday = new ScheduleHoliday();
        holiday.setId(Date.valueOf("2032-02-09"));
        holiday.setHolidayName("FAKE <holiday>");
        STORED.put(Date.valueOf("2032-02-09"), holiday);
    }

    private static Document open(String query) throws Exception {
        return server.open("/schedule/HolidaySetting?" + query).render(_ -> { }).assertOk().document();
    }

    private static Element day(Document page, String date) {
        return page.selectFirst("input[name=day][value=" + date + "]");
    }

    @Test
    void shouldShowTheDaysOfTheMonth_withTheirHolidays() throws Exception {
        Document page = open("year=2032&month=2&day=1");

        assertThat(page.selectFirst("span.title").text()).isEqualTo("2032-2");
        assertThat(page.select("input[name=day]")).hasSize(29);
        assertThat(day(page, "2032-02-09").parent().attr("bgcolor")).isEqualTo("pink");
        assertThat(day(page, "2032-02-09").parent().text()).contains("9").contains("FAKE <holiday>");
        assertThat(day(page, "2032-02-10").parent().attr("bgcolor")).isEqualTo("ivory");
        assertThat(day(page, "2032-02-01").parent().elementSiblingIndex()).as("a Sunday").isZero();
        assertThat(day(page, "2032-02-29").parent().elementSiblingIndex()).as("a Sunday").isZero();
    }

    @ParameterizedTest
    @CsvSource({"2032, 1, -1, 2031-12", "2031, 12, 1, 2032-1"})
    void shouldLeafThroughTheMonths_overTheEndOfTheYear(int year, int month, int delta, String shown) throws Exception {
        String link = open("year=" + year + "&month=" + month).selectFirst("a[href$=delta=" + delta + "]").attr("href");

        Document page = server.open(link.substring(JspRenderServer.CONTEXT_PATH.length())).render(_ -> { }).assertOk()
                .document();

        assertThat(page.selectFirst("span.title").text()).isEqualTo(shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "pl"})
    void shouldNameTheTickedDays_whenEnterOrSaveIsPressed(String language) throws Exception {
        Document page = server.open("/schedule/HolidaySetting?year=2032&month=2").header("Accept-Language", language)
                .render(_ -> { }).assertOk().document();
        page.selectFirst("input[name=holiday_name]").val("FAKE new");
        day(page, "2032-02-09").attr("checked", true);
        day(page, "2032-02-10").attr("checked", true);

        Document answer = server.press(page.selectFirst("form input[type=submit]")).render(_ -> { }).assertOk().document();

        assertThat(STORED).hasSize(2);
        assertThat(STORED.values()).extracting(ScheduleHoliday::getHolidayName).containsOnly("FAKE new");
        assertThat(answer.selectFirst("span.title").text()).isEqualTo("2032-2");
        assertThat(day(answer, "2032-02-10").parent().text()).contains("FAKE new");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "pl"})
    void shouldRemoveTheHolidays_whenDeleteIsPressed(String language) throws Exception {
        Document page = server.open("/schedule/HolidaySetting?year=2032&month=2").header("Accept-Language", language)
                .render(_ -> { }).assertOk().document();
        day(page, "2032-02-09").attr("checked", true);

        Document answer = server.press(page.selectFirst("[formaction$=Delete]")).render(_ -> { }).assertOk().document();

        assertThat(STORED).isEmpty();
        assertThat(day(answer, "2032-02-09").parent().attr("bgcolor")).isEqualTo("ivory");
    }
}
