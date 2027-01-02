/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.HScheduleDate;
import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.service.ScheduleHolidayService;
import io.github.carlos_emr.carlos.schedule.service.ScheduleTemplateService;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import java.sql.Date;
import java.time.YearMonth;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

@Tag("unit")
@Tag("schedule")
@DisplayName("Calendar of a provider's schedule")
class ScheduleCreateDateControllerUnitTest {
    private static final String ADDRESS = "/schedule/CreateDate";
    private static final String PAGE = "/WEB-INF/jsp/schedule/schedulecreatedate.jsp";
    private static final String PROVIDER = "999997";
    private static final String OTHER_PROVIDER = "999996";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SiteDao sites = mock(SiteDao.class);
    private final ScheduleTemplateService templates = mock(ScheduleTemplateService.class);
    private final ScheduleDateDao dates = mock(ScheduleDateDao.class);
    private final MockHttpSession session = new MockHttpSession();
    private PageServletFixture servlet;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        shouldFind(new ScheduleTemplateService.Result(true, false, false));
        servlet = PageServletFixture.with(rights, ScheduleCreateDateController.class,
                () -> new ScheduleCreateDateController(rights, sites, templates, dates,
                        mock(ScheduleHolidayService.class)));
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
    }

    private void shouldFind(ScheduleTemplateService.Result result) {
        when(templates.apply(any(), anyBoolean(), any(), any())).thenReturn(result);
    }

    private static RscheduleBean storedRule(String provider) {
        return new RscheduleBean(provider, "2032-02-01", "2032-03-31", "1", "2 ", "", "<MON>FAKE stored</MON>", "FAKE");
    }

    /** What Next sends for a period of the provider that this session has opened in the week setting. */
    private MockHttpServletRequest weekSetting(RscheduleBean opened) {
        MockHttpServletRequest request = servlet.signedIn("POST", ADDRESS);
        PageServletFixture.signIn(session);
        session.setAttribute("userlastname", "FAKE-Last");
        session.setAttribute("userfirstname", "FAKE-First");
        request.setSession(session);
        request.setParameter("templateSelection", ScheduleCalendarCache.selectTemplate(session, opened.provider_no, opened));
        String[][] fields = {{"provider_no", PROVIDER}, {"provider_name", "FAKE name"}, {"syear", "2032"}, {"smonth", "2"},
            {"sday", "1"}, {"eyear", "2032"}, {"emonth", "02"}, {"eday", "10"}, {"available", "1"}, {"day_of_week", "2 "},
            {"avail_hour", "<MON>FAKE new</MON>"}, {"day_of_weekB", "3 "}, {"avail_hourB", "<TUE>FAKE B</TUE>"}};
        for (String[] field : fields) {
            request.setParameter(field[0], field[1]);
        }
        return request;
    }

    private MockHttpServletRequest month(String provider) {
        MockHttpServletRequest request = servlet.signedIn("GET", ADDRESS);
        PageServletFixture.signIn(session);
        request.setSession(session);
        request.setParameter("provider_no", provider);
        return request;
    }

    private void shouldRefuse(MockHttpServletRequest request, int status, String reason) throws Exception {
        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuseEverybody_whoMayOnlyReadTheSetting(String method) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> "r".equals(call.getArgument(2)));
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setMethod(method);

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates, dates);
    }

    @Test
    void shouldApplyTheWeekSetting_toThePeriodThatWasOpened() throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        ArgumentCaptor<RSchedule> period = ArgumentCaptor.captor();
        ArgumentCaptor<List<ScheduleDate>> days = ArgumentCaptor.captor();
        verify(templates).apply(period.capture(), eq(true), eq(Date.valueOf("2032-03-31")), days.capture());
        assertThat(period.getValue()).extracting(RSchedule::getProviderNo, RSchedule::getsDate, RSchedule::geteDate,
                        RSchedule::getAvailable, RSchedule::getDayOfWeek, RSchedule::getAvailHour, RSchedule::getCreator,
                        RSchedule::getStatus)
                .containsExactly(PROVIDER, Date.valueOf("2032-02-01"), Date.valueOf("2032-02-10"), "1", "2 ",
                        "<MON>FAKE new</MON>", "FAKE-Last,FAKE-First", "A");
        assertThat(days.getValue()).extracting(ScheduleDate::getDate, ScheduleDate::getHour).containsExactly(
                tuple(Date.valueOf("2032-02-02"), "FAKE new"),
                tuple(Date.valueOf("2032-02-09"), "FAKE new"));
        assertThat(request.getAttribute("month")).isEqualTo(YearMonth.now());
        assertThat(ScheduleCalendarCache.openRule(session, PROVIDER).avail_hour).as("the open calendar")
                .isEqualTo("<MON>FAKE new</MON>");
    }

    @Test
    void shouldStoreBothSetsOfDays_whenTheWeeksAlternate() throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setParameter("alternate", "checked");
        request.setParameter("available", "A");

        servlet.send(request);

        ArgumentCaptor<RSchedule> period = ArgumentCaptor.captor();
        verify(templates).apply(period.capture(), anyBoolean(), any(), any());
        assertThat(period.getValue()).extracting(RSchedule::getAvailable, RSchedule::getDayOfWeek, RSchedule::getAvailHourB)
                .containsExactly("A", "2 |3 ", "<TUE>FAKE B</TUE>");
    }

    @Test
    void shouldAddAPeriod_whenItStartsOnAnotherDayThanTheOneThatWasOpened() throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setParameter("sday", "2");
        servlet.send(request);

        verify(templates).apply(any(), eq(false), eq(Date.valueOf("2032-03-31")), any());
    }

    @Test
    void shouldApplyTheFirstPeriodOfAProvider_thatHadNone() throws Exception {
        RscheduleBean none = new RscheduleBean();
        none.provider_no = PROVIDER;
        servlet.send(weekSetting(none));

        verify(templates).apply(any(), eq(false), isNull(), any());
    }

    @Test
    void shouldWarn_whenPeriodsOverlap() throws Exception {
        shouldFind(new ScheduleTemplateService.Result(true, true, false));
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        servlet.send(request);

        assertThat(request.getAttribute("overlaps")).isEqualTo(true);
    }

    @Test
    void shouldApplyNothing_forASettingThatThisSessionHasNotOpened() throws Exception {
        MockHttpServletRequest unknown = weekSetting(storedRule(PROVIDER));
        unknown.setParameter("templateSelection", "FAKE");
        shouldRefuse(unknown, 409, "error.refusal.scheduleTemplateChanged");

        shouldRefuse(weekSetting(storedRule(OTHER_PROVIDER)), 409, "error.refusal.scheduleTemplateChanged");
        verifyNoInteractions(templates, dates);
    }

    @ParameterizedTest
    @CsvSource(value = {"sday,30", "sday,''", "sday,0", "sday,32", "sday,abc", "smonth,0", "smonth,13", "syear,xyz",
            "emonth,13", "eday,abc", "eyear,2031", "available,''", "available,'   '"},
            ignoreLeadingAndTrailingWhitespace = false)
    void shouldApplyNothing_withoutAPeriodFromADateToALaterDate(String field, String value) throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setParameter(field, value);

        shouldRefuse(request, 400, "error.refusal.scheduleDateInvalid");
        verifyNoInteractions(templates, dates);
    }

    @Test
    void shouldApplyNothing_whenDayOfWeekIsMissing() throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.removeParameter("day_of_week");

        shouldRefuse(request, 400, "error.refusal.scheduleDateInvalid");
        verifyNoInteractions(templates, dates);
    }

    @Test
    void shouldRefuseWithConflict_whenPeriodWasNotOpenedEvenWithUnreadableDate() throws Exception {
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setParameter("templateSelection", "FAKE");
        request.setParameter("sday", "abc");

        shouldRefuse(request, 409, "error.refusal.scheduleTemplateChanged");
        verifyNoInteractions(templates, dates);
    }

    @Test
    void shouldRefuseInvalidWeekSetting_withoutTheRightToWrite() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest request = weekSetting(storedRule(PROVIDER));
        request.setParameter("sday", "abc");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(templates, dates);
    }

    @Test
    void shouldEnforceSiteAccess_beforeValidationWhenDateIsUnreadable() throws Exception {
        when(rights.hasPrivilege(any(), eq("_site_access_privacy"), eq("r"), isNull())).thenReturn(true);
        Site clinicA = new Site("Clinic A", "A", "#ffffff", (byte) 1);
        clinicA.setSiteId(1);
        Site clinicB = new Site("Clinic B", "B", "#eeeeee", (byte) 1);
        clinicB.setSiteId(2);
        when(sites.getActiveSitesByProviderNo("999998")).thenReturn(List.of(clinicA));
        when(sites.getActiveSitesByProviderNo(OTHER_PROVIDER)).thenReturn(List.of(clinicB));
        MockHttpServletRequest request = weekSetting(storedRule(OTHER_PROVIDER));
        request.setParameter("provider_no", OTHER_PROVIDER);
        request.setParameter("sday", "abc");

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            assertThat(servlet.send(request).getStatus()).isEqualTo(403);
        }
        verifyNoInteractions(templates, dates);
    }

    @ParameterizedTest
    @CsvSource({"false, false, 400, error.refusal.scheduleDateIncomplete", "true, true, 409, error.refusal.scheduleTemplateChanged"})
    void shouldKeepTheOpenCalendar_whenNothingWasApplied(boolean providerFound, boolean stale, int status, String reason)
            throws Exception {
        shouldFind(new ScheduleTemplateService.Result(providerFound, false, stale));

        shouldRefuse(weekSetting(storedRule(PROVIDER)), status, reason);

        assertThat(ScheduleCalendarCache.openRule(session, PROVIDER)).isNull();
    }

    @Test
    void shouldShowAMonthOfTheOpenCalendar_withoutApplyingAnything() throws Exception {
        ScheduleCalendarCache.openMonth(session, storedRule(PROVIDER), dates);
        session.setAttribute("scheduleDateBean", new Hashtable<>(Map.of("2032-02-29",
                new HScheduleDate("1", "c", null, null, "FAKE"))));
        MockHttpServletRequest request = month(PROVIDER);
        request.setParameter("year", "2031");
        request.setParameter("month", "12");
        request.setParameter("delta", "2");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("month")).isEqualTo(YearMonth.of(2032, 2));
        @SuppressWarnings("unchecked")
        List<List<ScheduleDayViewModel>> weeks = (List<List<ScheduleDayViewModel>>) request.getAttribute("weeks");
        assertThat(weeks.getFirst().get(1).template()).isEqualTo("FAKE stored");
        assertThat(weeks.getLast().getFirst()).isEqualTo(new ScheduleDayViewModel(29, "gold", null, null, null, null));
        verifyNoInteractions(templates);
    }

    @Test
    void shouldNotShowTheMonthOfOneProvider_inTheCalendarOfAnother() throws Exception {
        ScheduleCalendarCache.openMonth(session, storedRule(PROVIDER), dates);

        shouldRefuse(month(OTHER_PROVIDER), 409, "error.refusal.scheduleCalendarChanged");
    }
}
