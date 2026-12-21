/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The routes between the legacy schedule and the Schedule Workspace (#7452) carry only checked,
 * re-encoded context and never a URL from the request.
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleViewRoute")
class ScheduleViewRouteUnitTest {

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

        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request)).isEqualTo(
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

        assertThat(ScheduleViewRoute.workspaceUrl("/carlos", request))
                .isEqualTo("/carlos/schedule/workspace?mode=day");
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

        String url = ScheduleViewRoute.legacyUrl("/carlos", request);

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

        assertThat(ScheduleViewRoute.legacyUrl("/carlos", request)).isEqualTo(
                "/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day"
                        + "&dboperation=searchappointmentday&provider_no=999998&weekView=true");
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
}
