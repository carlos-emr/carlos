/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * A Schedule Workspace read is checked in a fixed order before anything is loaded (#7452): the
 * method (405), the session, {@code _appointment r}, the view's parameters (400) and then the view's
 * own object ({@code _day r} or {@code _month r}). The events range is exact and bounded; the page
 * reads the legacy navigation's lenient date.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceRequestValidator")
class ScheduleWorkspaceRequestValidatorUnitTest {

    private SecurityInfoManager security;
    private ScheduleWorkspaceRequestValidator validator;
    private LoggedInInfo info;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        validator = new ScheduleWorkspaceRequestValidator(security, ScheduleWorkspaceFixtures.utcClock());
        info = loggedIn(SELF);
        response = new MockHttpServletResponse();
    }

    private MockHttpServletRequest get(String... parameters) {
        MockHttpServletRequest request = ScheduleWorkspaceFixtures.request("GET", info);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    private void grantAll() {
        grant(security, "_appointment", "r");
        grant(security, "_day", "r");
        grant(security, "_month", "r");
    }

    @Nested
    @DisplayName("events range")
    class Range {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH", "OPTIONS"})
        @DisplayName("a method other than GET or HEAD is 405 with an Allow header, before the session is read")
        void shouldRefuseMethod_whenNotGetOrHead(String method) throws Exception {
            MockHttpServletRequest request = ScheduleWorkspaceFixtures.request(method, info);
            request.setParameter("mode", "day");

            assertThat(validator.validateRange(request, response)).isEmpty();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(security);
        }

        @Test
        @DisplayName("HEAD is a read like GET")
        void shouldAcceptHead_asRead() throws Exception {
            grantAll();
            MockHttpServletRequest request = ScheduleWorkspaceFixtures.request("HEAD", info);
            request.setParameter("mode", "day");
            request.setParameter("start", "2026-12-21");
            request.setParameter("end", "2026-12-22");

            assertThat(validator.validateRange(request, response)).isPresent();
        }

        @Test
        @DisplayName("a request without a session is refused as a security failure")
        void shouldThrow_whenNoSession() {
            MockHttpServletRequest request = ScheduleWorkspaceFixtures.request("GET", null);

            assertThatThrownBy(() -> validator.validateRange(request, response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing session");
            verifyNoInteractions(security);
        }

        @Test
        @DisplayName("a session that holds no provider is refused as no session")
        void shouldThrow_whenSessionHoldsNoProvider() {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/schedule/workspace/events");
            request.setSession(new MockHttpSession());

            assertThatThrownBy(() -> validator.validateRange(request, response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing session");
        }

        @Test
        @DisplayName("an ER clerk, whose schedule never opens here, reads no range whatever else the role may read")
        void shouldRefuse_forErClerk() {
            grantAll();
            ScheduleWorkspaceFixtures.erClerk(security);

            assertThatThrownBy(() -> validator.validateRange(
                    get("mode", "day", "start", "2026-12-21", "end", "2026-12-22"), response))
                    .isInstanceOf(SecurityException.class).hasMessageContaining("er_clerk");
        }

        @Test
        @DisplayName("without _appointment read the request fails before its parameters are read")
        void shouldThrow_whenAppointmentReadMissing() {
            assertThatThrownBy(() -> validator.validateRange(get("mode", "bogus"), response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_appointment)");
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @ParameterizedTest(name = "mode={0} needs {1}")
        @CsvSource({"day,_day,2026-12-22", "week,_day,2026-12-28", "timeline,_day,2026-12-22",
                "month,_month,2027-01-11"})
        @DisplayName("each view needs its own object, named in the paren form")
        void shouldThrow_whenViewObjectMissing(String mode, String object, String end) {
            grant(security, "_appointment", "r");
            // Grant every view object except the one this view needs.
            grant(security, "_day".equals(object) ? "_month" : "_day", "r");

            assertThatThrownBy(() -> validator.validateRange(get("mode", mode, "start", "2026-12-21", "end", end,
                    "provider_no", SELF), response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + object + ")");
        }

        @Test
        @DisplayName("a valid day range carries the caller, dates, flags and locale")
        void shouldReturnRequest_forValidDayRange() throws Exception {
            grantAll();

            ScheduleWorkspaceRequest request = validator.validateRange(get("mode", "day", "start", "2026-12-21",
                    "end", "2026-12-22", "viewall", "1", "view", "0"), response).orElseThrow();

            assertThat(request.loggedInInfo()).isSameAs(info);
            assertThat(request.mode()).isEqualTo(ScheduleWorkspaceMode.DAY);
            assertThat(request.start()).isEqualTo(TODAY);
            assertThat(request.end()).isEqualTo(TODAY.plusDays(1));
            assertThat(request.days()).isEqualTo(1);
            assertThat(request.viewAll()).isTrue();
            assertThat(request.zoomed()).isFalse();
            assertThat(request.weekProvider()).isNull();
            assertThat(request.allProviders()).isFalse();
            assertThat(request.locale()).isEqualTo(Locale.ENGLISH);
            assertThat(request.providerNo()).isEqualTo(SELF);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @ParameterizedTest(name = "{0} reads {1}")
        @CsvSource(delimiter = '|', value = {"fr-CA,en;q=0.5|fr-CA", "de-DE,de;q=0.9,fr;q=0.8|fr", "de-DE|en", "|en"})
        @DisplayName("the words are in the first of the browser's languages there is a translation for, as the top menu's are")
        void shouldChooseLanguage_fromBrowserPreferences(String accepted, String expected) throws Exception {
            grantAll();
            MockHttpServletRequest range = get("mode", "day", "start", "2026-12-21", "end", "2026-12-22");
            MockHttpServletRequest page = get();
            for (MockHttpServletRequest request : List.of(range, page)) {
                // The fixture's own English would come first.
                request.removeHeader("Accept-Language");
                if (accepted != null) {
                    request.addHeader("Accept-Language", accepted);
                }
            }

            assertThat(validator.validateRange(range, response).orElseThrow().locale().toLanguageTag()).isEqualTo(expected);
            assertThat(validator.validatePage(page, response).orElseThrow().locale().toLanguageTag()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(nullValues = "null", value = {
                "missing mode,null,2026-12-21,2026-12-22",
                "unknown mode,Day,2026-12-21,2026-12-22",
                "missing start,day,null,2026-12-22",
                "short start,day,2026-1-21,2026-12-22",
                "impossible date,day,2026-02-30,2026-03-01",
                "year before 1900,day,1899-12-31,1900-01-01",
                "week before 1900,week,1899-12-24,1899-12-31",
                "year after 2999,day,3000-01-01,3000-01-02",
                "end equals start,day,2026-12-21,2026-12-21",
                "end before start,day,2026-12-22,2026-12-21",
                "two days in day view,day,2026-12-21,2026-12-23",
                "two days in timeline,timeline,2026-12-21,2026-12-23",
                "eight days in week,week,2026-12-21,2026-12-29",
                "43 days in month,month,2026-12-01,2027-01-13"})
        @DisplayName("a malformed or over-wide range is 400 and no view privilege is asked")
        void shouldAnswerBadRequest_forMalformedRange(String label, String mode, String start, String end)
                throws Exception {
            grantAll();
            MockHttpServletRequest request = get("provider_no", SELF);
            if (mode != null) {
                request.setParameter("mode", mode);
            }
            if (start != null) {
                request.setParameter("start", start);
            }
            request.setParameter("end", end);

            assertThat(validator.validateRange(request, response)).isEmpty();
            assertThat(response.getStatus()).isEqualTo(400);
            verify(security, never()).hasPrivilegeOrThrow(any(), eq("_day"), any(), isNull());
            verify(security, never()).hasPrivilegeOrThrow(any(), eq("_month"), any(), isNull());
        }

        @ParameterizedTest(name = "{0}: {1} days")
        @CsvSource({"day,1", "timeline,1", "week,7", "month,42"})
        @DisplayName("a range of exactly the view's widest span is accepted")
        void shouldAcceptRange_atViewMaximum(String mode, int days) throws Exception {
            grantAll();
            LocalDate start = LocalDate.of(2026, 11, 30);

            Optional<ScheduleWorkspaceRequest> request = validator.validateRange(get("mode", mode,
                    "start", start.toString(), "end", start.plusDays(days).toString(), "provider_no", SELF), response);

            assertThat(request).isPresent();
            assertThat(request.get().days()).isEqualTo(days);
        }

        @ParameterizedTest(name = "{0}: {1} to {2}")
        @CsvSource({"day,2999-12-31,3000-01-01", "week,2999-12-29,3000-01-05", "month,2999-12-01,3000-01-12"})
        @DisplayName("the last supported day can be read, though the range's exclusive end lies after it")
        void shouldAcceptRange_endingAfterLastSupportedYear(String mode, String start, String end) throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", mode, "start", start, "end", end, "provider_no", SELF),
                    response)).isPresent();
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @ParameterizedTest(name = "{0}: {1} to {2}")
        @CsvSource({"day,1900-01-01,1900-01-02", "week,1899-12-31,1900-01-07", "month,1899-12-31,1900-02-04"})
        @DisplayName("the first supported month and week can be read, though their first row begins in the year before")
        void shouldAcceptRange_startingInTheFirstSupportedRow(String mode, String start, String end) throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", mode, "start", start, "end", end, "provider_no", SELF),
                    response)).isPresent();
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("a zoom names its provider; a zoom without one, or an unknown view flag, is 400")
        void shouldValidateZoom_forViewParameter() throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "view", "1", "curProvider", "999997"), response).orElseThrow().zoomProvider()).isEqualTo("999997");

            MockHttpServletResponse noProvider = new MockHttpServletResponse();
            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "view", "1"), noProvider)).isEmpty();
            assertThat(noProvider.getStatus()).isEqualTo(400);

            MockHttpServletResponse badProvider = new MockHttpServletResponse();
            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "view", "1", "curProvider", "999997\" onclick=\"x"), badProvider)).isEmpty();
            assertThat(badProvider.getStatus()).isEqualTo(400);

            MockHttpServletResponse badFlag = new MockHttpServletResponse();
            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "view", "2"), badFlag)).isEmpty();
            assertThat(badFlag.getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("a week names its provider; a week without one is 400")
        void shouldRequireProvider_forWeekRange() throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", "week", "start", "2026-12-21", "end", "2026-12-28",
                    "provider_no", "999997"), response).orElseThrow().weekProvider()).isEqualTo("999997");

            MockHttpServletResponse missing = new MockHttpServletResponse();
            assertThat(validator.validateRange(get("mode", "week", "start", "2026-12-21", "end", "2026-12-28"),
                    missing)).isEmpty();
            assertThat(missing.getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("a provider_no outside the week view is not a week provider")
        void shouldIgnoreProvider_outsideWeekRange() throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "provider_no", "999997"), response).orElseThrow().weekProvider()).isNull();
        }

        @Test
        @DisplayName("viewall takes only 0 or 1")
        void shouldRefuseViewAll_whenNotFlag() throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "viewall", "true"), response)).isEmpty();
            assertThat(response.getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("providerview=all is All providers in the month view only; anything else is 400")
        void shouldReadAllProviders_onlyInMonth() throws Exception {
            grantAll();

            assertThat(validator.validateRange(get("mode", "month", "start", "2026-11-30", "end", "2027-01-11",
                    "providerview", "all"), response).orElseThrow().allProviders()).isTrue();
            assertThat(validator.validateRange(get("mode", "day", "start", "2026-12-21", "end", "2026-12-22",
                    "providerview", "all"), new MockHttpServletResponse()).orElseThrow().allProviders()).isFalse();
            assertThat(validator.validateRange(get("mode", "month", "start", "2026-11-30", "end", "2027-01-11",
                    "providerview", ""), new MockHttpServletResponse()).orElseThrow().allProviders()).isFalse();

            MockHttpServletResponse group = new MockHttpServletResponse();
            assertThat(validator.validateRange(get("mode", "month", "start", "2026-11-30", "end", "2027-01-11",
                    "providerview", "_grp_FAKE Group"), group)).isEmpty();
            assertThat(group.getStatus()).isEqualTo(400);
        }
    }

    @Nested
    @DisplayName("page")
    class Page {

        @Test
        @DisplayName("a POST to the page is 405 with an Allow header")
        void shouldRefuseMethod_whenPost() throws Exception {
            assertThat(validator.validatePage(ScheduleWorkspaceFixtures.request("POST", info), response)).isEmpty();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(security);
        }

        @Test
        @DisplayName("the page without a session is a security failure")
        void shouldThrow_whenNoSession() {
            assertThatThrownBy(() -> validator.validatePage(ScheduleWorkspaceFixtures.request("GET", null), response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing session");
        }

        @Test
        @DisplayName("an ER clerk is sent to that role's own page, as from the legacy schedule address")
        void shouldRedirect_forErClerk() throws Exception {
            grantAll();
            ScheduleWorkspaceFixtures.erClerk(security);

            assertThat(validator.validatePage(get(), response)).isEmpty();
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/provider/ViewErClerk");
        }

        @Test
        @DisplayName("the page without _appointment read names the object")
        void shouldThrow_whenAppointmentReadMissing() {
            assertThatThrownBy(() -> validator.validatePage(get(), response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_appointment)");
        }

        @Test
        @DisplayName("no parameters open today's day sheet for the caller's group")
        void shouldDefaultToTodayDay_whenNoParameters() throws Exception {
            grantAll();

            ScheduleWorkspaceRequest page = validator.validatePage(get(), response).orElseThrow();

            assertThat(page.mode()).isEqualTo(ScheduleWorkspaceMode.DAY);
            assertThat(page.start()).isEqualTo(TODAY);
            assertThat(page.end()).isEqualTo(TODAY.plusDays(1));
            assertThat(page.zoomProvider()).isNull();
            assertThat(page.weekProvider()).isNull();
            assertThat(page.viewAll()).isFalse();
        }

        @Test
        @DisplayName("a week without a provider is the day sheet, as on the legacy page")
        void shouldFallBackToDay_whenWeekHasNoProvider() throws Exception {
            grant(security, "_appointment", "r");
            grant(security, "_day", "r");

            ScheduleWorkspaceRequest page = validator.validatePage(get("mode", "week"), response).orElseThrow();

            assertThat(page.mode()).isEqualTo(ScheduleWorkspaceMode.DAY);
            assertThat(page.weekProvider()).isNull();
        }

        @Test
        @DisplayName("a week with a provider keeps it; another view drops provider_no")
        void shouldKeepWeekProvider_onlyInWeek() throws Exception {
            grantAll();

            ScheduleWorkspaceRequest week = validator.validatePage(get("mode", "week", "provider_no", "999997"),
                    response).orElseThrow();
            ScheduleWorkspaceRequest day = validator.validatePage(get("mode", "day", "provider_no", "999997"),
                    response).orElseThrow();

            assertThat(week.mode()).isEqualTo(ScheduleWorkspaceMode.WEEK);
            assertThat(week.weekProvider()).isEqualTo("999997");
            assertThat(day.weekProvider()).isNull();
        }

        @Test
        @DisplayName("an unknown mode opens the day sheet; a malformed zoom provider is dropped, not refused")
        void shouldFallBack_whenPageParametersMalformed() throws Exception {
            grantAll();

            ScheduleWorkspaceRequest page = validator.validatePage(get("mode", "agenda", "view", "1",
                    "curProvider", "../999997", "viewall", "yes"), response).orElseThrow();

            assertThat(page.mode()).isEqualTo(ScheduleWorkspaceMode.DAY);
            assertThat(page.zoomProvider()).isNull();
            assertThat(page.viewAll()).isFalse();
            assertThat(response.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("a zoomed page names its provider")
        void shouldCarryZoomProvider_whenViewIsOne() throws Exception {
            grantAll();

            assertThat(validator.validatePage(get("view", "1", "curProvider", "999997"), response).orElseThrow()
                    .zoomProvider()).isEqualTo("999997");
        }

        @Test
        @DisplayName("the month page needs _month and the day page _day")
        void shouldThrow_whenPageViewObjectMissing() {
            grant(security, "_appointment", "r");
            grant(security, "_day", "r");

            assertThatThrownBy(() -> validator.validatePage(get("mode", "month"), response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_month)");

            SecurityInfoManager dayless = mock(SecurityInfoManager.class);
            grant(dayless, "_appointment", "r");
            grant(dayless, "_month", "r");
            ScheduleWorkspaceRequestValidator other = new ScheduleWorkspaceRequestValidator(dayless,
                    ScheduleWorkspaceFixtures.utcClock());
            assertThatThrownBy(() -> other.validatePage(get("mode", "timeline"), response))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_day)");
        }

        @Test
        @DisplayName("providerview=all is All providers in the month page only")
        void shouldReadAllProviders_onlyInMonthPage() throws Exception {
            grantAll();

            assertThat(validator.validatePage(get("mode", "month", "providerview", "all"), response).orElseThrow()
                    .allProviders()).isTrue();
            assertThat(validator.validatePage(get("mode", "day", "providerview", "all"), response).orElseThrow()
                    .allProviders()).isFalse();
        }

        @ParameterizedTest(name = "year={0} month={1} day={2} -> {3}")
        @CsvSource(nullValues = "null", value = {
                "2026,3,15,2026-03-15",
                "2026,3,0,2026-02-28",
                "2024,3,0,2024-02-29",
                "2026,1,0,2025-12-31",
                "2026,13,1,2027-01-01",
                "2026,12,32,2027-01-01",
                "2026,0,1,2025-12-01",
                "null,null,null,2026-12-21",
                "null,6,null,2026-06-21",
                "x,6,1,2026-06-01",
                "1899,6,1,2026-12-21",
                "3000,6,1,2026-12-21",
                "2999,12,9999,2026-12-21",
                "12345,6,1,2026-06-01",
                "2026,12,-1,2026-11-29",
                "2026,-1,1,2025-11-01",
                "2026,1,-9999,1998-08-16"})
        @DisplayName("the legacy year, month and day resolve leniently, falling back to today")
        void shouldResolveLeniently_forLegacyDate(String year, String month, String day, String expected) {
            assertThat(validator.lenientDate(year, month, day)).isEqualTo(LocalDate.parse(expected));
        }

        @Test
        @DisplayName("the page reads the legacy date parameters")
        void shouldReadLegacyDate_forPage() throws Exception {
            grantAll();

            ScheduleWorkspaceRequest page = validator.validatePage(get("year", "2026", "month", "3", "day", "0"),
                    response).orElseThrow();

            assertThat(page.start()).isEqualTo(LocalDate.of(2026, 2, 28));
            assertThat(page.end()).isEqualTo(LocalDate.of(2026, 3, 1));
        }
    }
}
