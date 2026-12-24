/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The routes between the legacy schedule and the Schedule Workspace (#7452) carry only checked,
 * re-encoded context and never a URL from the request.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleViewRoute")
class ScheduleViewRouteUnitTest {

    /** The date the workspace shows, as its validator read it from the request. */
    private static final LocalDate SHOWN = LocalDate.of(2026, 12, 1);

    @Test
    @DisplayName("a legacy day request becomes a workspace day URL with its date, group and view")
    void shouldCarryContext_toWorkspace() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "21");
        request.setParameter("view", "0");
        request.setParameter("displaymode", "day");
        request.setParameter("dboperation", "searchappointmentday");
        request.setParameter("viewall", "1");
        request.setParameter("site", "FAKE Clinic & Annex");
        request.setParameter("scheduleNav", "1");

        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request, null)).isEqualTo(
                "/carlos/schedule/workspace?mode=day&year=2026&month=12&day=21&view=0&viewall=1"
                        + "&site=FAKE+Clinic+%26+Annex&scheduleNav=1");
    }

    @ParameterizedTest(name = "displaymode={0}, weekView={1} -> {2}")
    @CsvSource(nullValues = "null", value = {
            "null,null,day", "'',null,day", "day,null,day", "day,true,week", "month,null,month",
            "month,true,month", "day,false,day"})
    @DisplayName("the legacy display mode and week flag choose the workspace mode")
    void shouldMapLegacyMode_toWorkspaceMode(String displayMode, String weekView, String mode) {
        assertThat(ScheduleViewRoute.modeForLegacy(displayMode, weekView)).isEqualTo(mode);
    }

    @Test
    @DisplayName("values that do not have their parameter's shape are dropped, not passed along")
    void shouldDropMalformedValues_fromContext() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setParameter("year", "2026<script>");
        request.setParameter("month", "12345");
        request.setParameter("view", "2");
        request.setParameter("viewall", "true");
        request.setParameter("weekView", "yes");
        request.setParameter("provider_no", "999998\" onmouseover=\"x");
        request.setParameter("curProvider", "javascript:alert(1)");
        request.setParameter("providerview", "_grp_FAKE\r\nSet-Cookie: x=y");
        request.setParameter("site", "x".repeat(256));
        request.setParameter("scheduleNav", "2");
        request.setParameter("record", "a/b");
        request.setParameter("module", "../x");
        request.setParameter("redirect", "https://evil.example.test");

        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request, null))
                .isEqualTo("/carlos/schedule/workspace?mode=day");
    }

    private static MockHttpServletRequest legacyDay(String year, String month, String day) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setParameter("displaymode", "day");
        if (year != null) {
            request.setParameter("year", year);
        }
        if (month != null) {
            request.setParameter("month", month);
        }
        if (day != null) {
            request.setParameter("day", day);
        }
        return request;
    }

    @ParameterizedTest(name = "year={0} month={1} day={2} -> {3}")
    @CsvSource(nullValues = "null", value = {
            "2026,12,-1,year=2026&month=11&day=29",
            "2026,12,0,year=2026&month=11&day=30",
            "2026,0,15,year=2025&month=12&day=15",
            "2026,13,1,year=2027&month=1&day=1",
            "2026,1,-30,year=2025&month=12&day=1",
            "null,null,5,year=2026&month=12&day=5",
            "2026<script>,null,-1,year=2026&month=11&day=29"})
    @DisplayName("a legacy link's lenient date travels resolved, as GregorianCalendar reads it")
    void shouldResolveLenientDate_beforeCarrying(String year, String month, String day, String carried) {
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", legacyDay(year, month, day), null,
                LocalDate.of(2026, 12, 21))).isEqualTo("/carlos/schedule/workspace?mode=day&" + carried);
    }

    @ParameterizedTest(name = "today {0}, year={1} month={2} day={3} -> {4}")
    @CsvSource(nullValues = "null", value = {
            "2027-01-31,2027,2,null,2027-02-28",
            "2028-01-30,2028,2,x,2028-02-29",
            "2026-12-31,null,11,null,2026-11-30",
            "2026-08-31,2026,13,null,2027-01-31",
            "2028-02-29,2027,null,null,2027-02-28",
            "2027-01-15,2027,2,null,2027-02-15",
            "2027-01-31,2027,2,31,2027-03-03"})
    @DisplayName("a month asked for without a day stays that month; a day that is given still overflows into the next")
    void shouldStayInRequestedMonth_whenDayIsMissing(LocalDate today, String year, String month, String day,
                                                     LocalDate expected) {
        assertThat(ScheduleViewRoute.lenientDate(year, month, day, today)).isEqualTo(expected);
    }

    @Test
    @DisplayName("the bare landing carries the landing page's viewall; any other request carries only its own")
    void shouldAddLandingViewAll_onlyToBareRequest() {
        MockHttpServletRequest bare = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        MockHttpServletRequest explicit = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        explicit.setParameter("viewall", "0");
        MockHttpServletRequest dated = legacyDay("2026", "12", "21");

        assertThat(ScheduleViewRoute.isLanding(bare)).isTrue();
        assertThat(ScheduleViewRoute.isLanding(dated)).isFalse();
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", bare, "1")).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", bare, "0")).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", bare, null)).isEqualTo("/carlos/schedule/workspace?mode=day");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", bare, "yes")).isEqualTo("/carlos/schedule/workspace?mode=day");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", explicit, "1")).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", dated, "1", LocalDate.of(2026, 12, 21)))
                .isEqualTo("/carlos/schedule/workspace?mode=day&year=2026&month=12&day=21");
    }

    @Test
    @DisplayName("the legacy URL is marked so the routing seam leaves it on the legacy page")
    void shouldMarkLegacyUrl_withScheduleViewLegacy() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        request.setParameter("mode", "month");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("providerview", "_grp_FAKE Group");

        String url = ScheduleViewRoute.legacyUrl("/carlos", request, SHOWN);

        assertThat(url).isEqualTo("/carlos/provider/providercontrol?scheduleView=legacy"
                + "&displaymode=month&dboperation=searchappointmentmonth"
                + "&year=2026&month=12&day=1&providerview=_grp_FAKE+Group");
        MockHttpServletRequest legacy = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        legacy.setParameter(ScheduleViewRoute.VIEW_PARAMETER, "legacy");
        assertThat(ScheduleViewRoute.legacyRequested(legacy)).isTrue();
    }

    @Test
    @DisplayName("a workspace week opens the legacy week view for the same provider")
    void shouldOpenLegacyWeekView_fromWorkspaceWeek() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        request.setParameter("mode", "week");
        request.setParameter("provider_no", "999998");

        assertThat(ScheduleViewRoute.legacyUrl("/carlos", request, SHOWN)).isEqualTo(
                "/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day"
                        + "&dboperation=searchappointmentday&year=2026&month=12&day=1&provider_no=999998&weekView=true");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "999998<"})
    @DisplayName("a week without a usable provider is drawn as the day sheet, and so is its legacy link")
    void shouldOpenLegacyDay_whenWeekNamesNoProvider(String providerNo) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        request.setParameter("mode", "week");
        request.setParameter("provider_no", providerNo);

        assertThat(ScheduleViewRoute.legacyUrl("/carlos", request, SHOWN)).isEqualTo(
                "/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day"
                        + "&dboperation=searchappointmentday&year=2026&month=12&day=1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"month", "day", "timeline"})
    @DisplayName("the legacy link always names the date shown: the legacy month page fails without one")
    void shouldNameDateShown_whenRequestHasNone(String mode) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        request.setParameter("mode", mode);

        assertThat(ScheduleViewRoute.legacyUrl("/carlos", request, SHOWN)).endsWith("&year=2026&month=12&day=1");
    }

    @ParameterizedTest
    @CsvSource({"week,false,&weekView=true", "day,true,''", "month,true,''", "bogus,true,''"})
    @DisplayName("the legacy link's week view follows the workspace mode, never a weekView the request carries")
    void shouldFollowMode_forLegacyWeekView(String mode, String weekView, String expected) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        request.setParameter("mode", mode);
        request.setParameter("weekView", weekView);
        request.setParameter("provider_no", "999998");

        String url = ScheduleViewRoute.legacyUrl("/carlos", request, SHOWN);

        assertThat(url).endsWith("&provider_no=999998" + expected);
        assertThat(url.split("weekView", -1)).hasSize(expected.isEmpty() ? 1 : 2);
    }

    @Test
    @DisplayName("an unknown workspace mode falls back to the day view")
    void shouldFallBackToDay_forUnknownMode() {
        assertThat(ScheduleViewRoute.mode("timeline")).isEqualTo("timeline");
        assertThat(ScheduleViewRoute.mode("month")).isEqualTo("month");
        assertThat(ScheduleViewRoute.mode("Day")).isEqualTo("day");
        assertThat(ScheduleViewRoute.mode(null)).isEqualTo("day");
        assertThat(ScheduleViewRoute.mode("day;drop")).isEqualTo("day");
    }

    @Test
    @DisplayName("a request without the legacy marker is not a legacy request")
    void shouldNotTreatOtherValues_asLegacyRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        assertThat(ScheduleViewRoute.legacyRequested(request)).isFalse();
        request.setParameter(ScheduleViewRoute.VIEW_PARAMETER, "LEGACY");
        assertThat(ScheduleViewRoute.legacyRequested(request)).isFalse();
    }

    @Test
    @DisplayName("the timeline is kept when the workspace asks for the schedule again, and only for a day")
    void shouldKeepTimeline_forDay() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setParameter("displaymode", "day");
        request.setParameter("mode", "timeline");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request, null)).contains("?mode=timeline");

        request.setParameter("displaymode", "month");
        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request, null)).contains("?mode=month");
    }

    @Test
    @DisplayName("the legacy address names a zoomed provider, encoded, and is unchanged without one")
    void shouldAddProviderName_whenZoomed() {
        assertThat(ScheduleViewRoute.withProviderName("/carlos/x?a=1", "FAKE & Co")).isEqualTo("/carlos/x?a=1&curProviderName=FAKE+%26+Co");
        assertThat(ScheduleViewRoute.withProviderName("/carlos/x?a=1", "")).isEqualTo("/carlos/x?a=1");
        assertThat(ScheduleViewRoute.withProviderName("/carlos/x?a=1", null)).isEqualTo("/carlos/x?a=1");
    }
}
