/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("integration")
@Tag("schedule")
@DisplayName("Week setting and calendar of a provider's schedule")
class ScheduleCalendarJspIntegrationTest {
    private static final String PROVIDER = "999997";
    private static final String NAME = "FAKE-O'Neil, Anne & \"Co\"";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        SiteDao sites = mock(SiteDao.class);
        ScheduleTemplateService templates = mock(ScheduleTemplateService.class);
        RSchedule stored = new RSchedule();
        stored.setProviderNo(PROVIDER);
        stored.setsDate(Date.valueOf("2032-02-01"));
        stored.seteDate(Date.valueOf("2032-03-31"));
        stored.setAvailable("1");
        stored.setDayOfWeek("2 ");
        stored.setAvailHour("<MON>FAKE early</MON>");
        RScheduleDao periods = mock(RScheduleDao.class);
        when(periods.search_rschedule_current1(any(), any())).thenReturn(stored);
        when(periods.search_rschedule_future1(any(), any())).thenReturn(List.of(stored));
        ScheduleHolidayService holidays = mock(ScheduleHolidayService.class);
        when(holidays.names()).thenReturn(Map.of(LocalDate.of(2032, 2, 9), "FAKE <holiday>"));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/schedule/scheduletemplateapplying.jsp", "/WEB-INF/jsp/schedule/schedulecreatedate.jsp")
                .grantRole("admin", "x", rights)
                .bean(RScheduleDao.class, periods)
                .bean(ScheduleTemplateDao.class, mock(ScheduleTemplateDao.class))
                .controller(ScheduleTemplateApplyingController.class,
                        () -> new ScheduleTemplateApplyingController(rights, sites, templates))
                .controller(ScheduleCreateDateController.class,
                        () -> new ScheduleCreateDateController(rights, sites, templates, openDays(), holidays))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** The provider set one day by hand, with a template whose name has a sign of HTML in it. */
    private static ScheduleDateDao openDays() {
        ScheduleDate day = new ScheduleDate();
        day.setDate(Date.valueOf("2032-02-16"));
        day.setAvailable('1');
        day.setPriority('c');
        day.setHour("FAKE <late>");
        day.setReason("FAKE & text");
        ScheduleDateDao dates = mock(ScheduleDateDao.class);
        when(dates.search_scheduledate_c(PROVIDER)).thenReturn(List.of(day));
        return dates;
    }

    private static Document weekSetting() throws Exception {
        return server.open("/schedule/TemplateApplying").parameter("provider_no", PROVIDER).parameter("provider_name", NAME)
                .render(request -> {
                    request.getSession().setAttribute("user", "999998");
                    request.getSession().setAttribute("userrole", "admin");
                }).assertOk().document();
    }

    /** From a session in which the calendar of the provider is open. */
    private static Document calendar(String address) throws Exception {
        return server.open(address).render(request -> ScheduleCalendarCache.openMonth(request.getSession(),
                new RscheduleBean(PROVIDER, "2032-02-01", "2032-03-31", "1", "2 ", "", "<MON>FAKE early</MON>", "FAKE"),
                openDays())).assertOk().document();
    }

    private static Document february() throws Exception {
        return calendar("/schedule/CreateDate?provider_no=" + PROVIDER
                + "&provider_name=FAKE-O%27Neil%2C+Anne+%26+%22Co%22&year=2032&month=2");
    }

    private static Element day(Document page, int number) {
        return page.selectFirst("td:has(> a[onclick*='&day=" + number + "&'])");
    }

    @Test
    void shouldSendEveryFieldOfTheWeekSetting_toTheCalendar() throws Exception {
        Element form = weekSetting().expectFirst("form[name=schedule]");

        assertThat(form.attr("action")).isEqualTo("/carlos/schedule/CreateDate");
        assertThat(form.select("input").eachAttr("name")).contains(Arrays.stream(WeekSettingForm.class.getRecordComponents())
                .map(RecordComponent::getName).toArray(String[]::new));
        assertThat(form.select("input[name=templateSelection]").val()).isNotBlank();
        assertThat(form.select("input[name=syear]").val()).isEqualTo("2032");
    }

    @Test
    void shouldAskForTheDeleteOfThePeriod_atItsOwnAddress() throws Exception {
        Document page = weekSetting();

        assertThat(page.select("select[name=select] option[selected]").eachAttr("value")).containsExactly("2032-02-01");
        assertThat(page.select("input[name=command]").attr("onclick")).startsWith("onBtnDelete(");
        assertThat(page.select("script").html()).contains("form.action = \"/carlos/schedule/TemplatePeriodDelete\";");
    }

    @Test
    void shouldShowRuleHolidayAndWhatWasSetByHand_inTheMonth() throws Exception {
        Document page = february();

        assertThat(page.selectFirst("span.title").text()).isEqualTo("2032-2");
        assertThat(page.select("a[onclick*='/schedule/DatePopup']")).hasSize(29);
        assertThat(day(page, 2).attr("bgcolor")).isEqualTo("white");
        assertThat(day(page, 2).text()).contains("FAKE early");
        assertThat(day(page, 3).attr("bgcolor")).isEqualTo("navy");
        assertThat(day(page, 9).attr("bgcolor")).isEqualTo("pink");
        assertThat(day(page, 9).text()).contains("FAKE <holiday>").contains("FAKE early");
        assertThat(day(page, 16).attr("bgcolor")).isEqualTo("gold");
        assertThat(day(page, 16).text()).contains("FAKE <late>").contains("FAKE & text");
        assertThat(day(page, 29).elementSiblingIndex()).as("a Sunday").isZero();
        assertThat(page.body().text()).contains(NAME).contains("2032-02-01 - 2032-03-31");
    }

    @ParameterizedTest
    @CsvSource({"-1, 2032-1", "1, 2032-3"})
    void shouldLeafThroughTheMonths_ofTheSameProvider(int delta, String shown) throws Exception {
        String link = february().selectFirst("a[href$=delta=" + delta + "]").attr("href");

        Document page = calendar(link.substring(JspRenderServer.CONTEXT_PATH.length()));

        assertThat(page.selectFirst("span.title").text()).isEqualTo(shown);
        assertThat(page.body().text()).contains(NAME);
    }

    /** The calendar is the answer to a POST: a reload would apply the week setting again. */
    @Test
    void shouldShowTheMonthAgainWithAGet_forTheWindowOfADate() throws Exception {
        String script = february().select("script").html();

        assertThat(script).containsPattern("function showCalendarMonth\\(\\) \\{\\s+location\\.href = '[^']*CreateDate[^']*';\\s+}")
                .doesNotContain("reload(");
        String address = script.replaceAll("(?s).*location\\.href = '([^']*)'.*", "$1").replace("\\/", "/")
                .replace("\\x26", "&").replace("\\x27", "'");
        assertThat(calendar(address.substring(JspRenderServer.CONTEXT_PATH.length())).selectFirst("span.title").text())
                .isEqualTo("2032-2");
    }
}
