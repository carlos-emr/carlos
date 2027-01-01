/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionException.Reason;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentStatusTransitionService.TransitionResult;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

@DisplayName("Legacy schedule")
@Tag("unit")
@Tag("provider")
class ProviderScheduleControllerUnitTest {
    private static final String SCHEDULE = "/provider/providercontrol";
    private static final String DAY_PAGE = "/WEB-INF/jsp/provider/appointmentprovideradminday.jsp";
    private static final String MONTH_PAGE = "/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ScheduleWorkspacePreferenceResolver preferences = mock(ScheduleWorkspacePreferenceResolver.class);
    private final AppointmentStatusTransitionService statuses = mock(AppointmentStatusTransitionService.class);
    private final Map<String, String> parameters = new LinkedHashMap<>();
    private final MockHttpSession session = new MockHttpSession();
    private String method = "GET";
    private PageServletFixture pages;

    @BeforeEach
    void startServlet() {
        for (String object : List.of("_appointment", "_day", "_month")) {
            allow(object, true);
        }
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        when(rights.getRoles(any())).thenReturn(List.of(role("doctor")));
        chooseWorkspace(true);
        PageServletFixture.signIn(session);
        session.setAttribute("userrole", "doctor");
        pages = PageServletFixture.with(rights, ProviderScheduleController.class,
                () -> new ProviderScheduleController(rights, preferences, statuses,
                        mock(ScheduleDayViewModelAssembler.class),
                        mock(ScheduleMonthViewModelAssembler.class)));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
    }

    private void allow(String object, boolean allowed) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(allowed);
    }

    private void chooseWorkspace(boolean chosen) {
        when(preferences.resolve("999998")).thenReturn(new ScheduleWorkspacePreferences(chosen, true, true));
    }

    private static Secuserrole role(String name) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(name);
        role.setActiveyn(1);
        return role;
    }

    private MockHttpServletResponse open() throws Exception {
        return send(SCHEDULE);
    }

    private MockHttpServletResponse send(String address) throws Exception {
        MockHttpServletRequest request = pages.request(method, address);
        request.setSession(session);
        parameters.forEach(request::setParameter);
        return pages.send(request);
    }

    private void ask(String... namesAndValues) {
        parameters.clear();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            parameters.put(namesAndValues[i], namesAndValues[i + 1]);
        }
    }

    private void askForMonth(String... more) {
        ask("displaymode", "month", "dboperation", "searchappointmentmonth", "year", "2026", "month", "12", "day", "1");
        for (int i = 0; i < more.length; i += 2) {
            parameters.put(more[i], more[i + 1]);
        }
    }

    private static void assertShows(String page, MockHttpServletResponse response) {
        assertThat(response.getForwardedUrl()).isEqualTo(page);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private static void assertShowsToday(String viewAll, MockHttpServletResponse response) {
        LocalDate today = LocalDate.now();
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/provider/providercontrol?year=" + today.getYear()
                + "&month=" + today.getMonthValue() + "&day=" + today.getDayOfMonth()
                + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=" + viewAll);
    }

    private void withoutAllProviders(Runnable check) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String saved = properties.getProperty("default_schedule_viewall");
        properties.setProperty("default_schedule_viewall", "false");
        try {
            check.run();
        } finally {
            if (saved == null) {
                properties.remove("default_schedule_viewall");
            } else {
                properties.setProperty("default_schedule_viewall", saved);
            }
        }
    }

    private MockHttpServletResponse openUnchecked() {
        try {
            return open();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    @Nested
    @DisplayName("Sheets")
    class Sheets {

        @BeforeEach
        void keepTheLegacySchedule() {
            chooseWorkspace(false);
        }

        @ParameterizedTest
        @CsvSource({"GET, day, " + DAY_PAGE, "POST, day, " + DAY_PAGE, "HEAD, day, " + DAY_PAGE,
                "GET, month, " + MONTH_PAGE, "POST, month, " + MONTH_PAGE})
        void shouldShowTheSheet_thatTheLinkNames(String sent, String sheet, String page) throws Exception {
            method = sent;
            ask("displaymode", sheet, "year", "2026", "month", "12", "day", "21");

            assertShows(page, open());
        }

        @Test
        void shouldLeadToToday_forAnAddressThatNamesNothing() throws Exception {
            assertShowsToday("1", open());
        }

        @Test
        void shouldLeadToTodayWithoutAllProviders_whenTheClinicOpensItSo() {
            withoutAllProviders(() -> assertShowsToday("0", openUnchecked()));
        }

        @ParameterizedTest
        @ValueSource(strings = {"displaymygroup", "newgroup", "savedemographicaccessory", "encountersingle", "ar1", "week",
                "vary", "unknown", "../../web"})
        void shouldFindNoPage_forAnyOtherName(String sheet) throws Exception {
            ask("displaymode", sheet);

            MockHttpServletResponse response = open();

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getForwardedUrl()).isNull();
        }

        @ParameterizedTest
        @CsvSource({"GET, addstatus", "POST, addstatus", "GET, updatepreference", "POST, updatepreference"})
        void shouldRefuseChanges_atTheAddressOfTheSheets(String sent, String change) throws Exception {
            method = sent;
            ask("displaymode", change, "appointment_no", "11", "provider_no", "101", "status", "", "statusch", "H",
                    "currentstatus", "t");

            assertThat(open().getStatus()).isEqualTo(400);

            verifyNoInteractions(statuses);
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"year,2026", "month,12", "day,21", "displaymode,''", "dboperation,FAKE"})
        void shouldFindNoPage_forADateWithoutASheet(String name, String value) throws Exception {
            ask(name, value);

            assertThat(open().getStatus()).isEqualTo(404);
        }

        @Test
        void shouldLeadAnErClerk_toTheirOwnPage() throws Exception {
            when(rights.getRoles(any())).thenReturn(List.of(role("doctor"), role("er_clerk")));
            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/provider/ViewErClerk");

            chooseWorkspace(true);
            ask("displaymode", "day");
            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/provider/ViewErClerk");
        }

        @Test
        void shouldSignOut_aSessionWithoutARole() throws Exception {
            session.removeAttribute("userrole");

            try (LogCapture log = LogCapture.forLogger(ProviderScheduleController.class)) {
                assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/logoutPage");
                assertThat(log.events()).extracting("level").containsExactly(Level.ERROR);
            }
        }

        @Test
        void shouldSignOut_aLoginWithoutAProviderNumber() throws Exception {
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(new Provider());
            LoggedInInfo.setLoggedInInfoIntoSession(session, user);

            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/logoutPage");

            verifyNoInteractions(preferences);
        }

        /**
         * A logout that lands between LoginFilter and this page is an ordinary sign-out. An ERROR here failed the audit
         * of the server log whenever a teardown logout raced the schedule. The user goes straight to the sign-in page:
         * the logout page would POST with whatever session the browser holds by then and end a sign-in made since in
         * another tab.
         */
        @Test
        void shouldLeadToTheSignInPage_whenTheSessionEndedMeanwhile() throws Exception {
            session.removeAttribute("userrole");
            MockHttpServletRequest request = pages.request("GET", SCHEDULE);
            request.setSession(session);
            request.setRequestedSessionId("FAKE-ended");
            request.setRequestedSessionIdValid(false);

            try (LogCapture log = LogCapture.forLogger(ProviderScheduleController.class)) {
                assertThat(pages.send(request).getRedirectedUrl()).isEqualTo("/carlos/index");
                assertThat(log.events()).extracting("level").containsExactly(Level.INFO);
            }
        }
    }

    @Nested
    @DisplayName("Without the right to the schedule")
    class Refusal {

        @ParameterizedTest
        @CsvSource({"receptionist, active roles lack schedule access, false", "'', no active role assigned, true"})
        void shouldSayWhatIsMissing_onAPageOfItsOwn(String role, String reason, boolean noRole) throws Exception {
            allow("_appointment", false);
            when(rights.getRoles(any())).thenReturn(role.isEmpty() ? List.of() : List.of(role(role)));
            MockHttpServletRequest request = pages.request("GET", SCHEDULE);
            request.setSession(session);
            request.setParameter("displaymode", "day");

            try (LogCapture log = LogCapture.forLogger(ProviderScheduleController.class)) {
                MockHttpServletResponse response = pages.send(request);

                assertThat(response.getStatus()).isEqualTo(403);
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/noScheduleAccess.jsp");
                assertThat(request.getAttribute("noRoleAssigned")).isEqualTo(noRole);
                assertThat(log.events()).singleElement().satisfies(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage()).contains("999998", reason,
                            "missing required sec object (_appointment)");
                });
            }
            verifyNoInteractions(preferences);
        }

        @Test
        void shouldShowNothing_withoutASignIn() throws Exception {
            MockHttpServletResponse response = pages.send(pages.request("GET", SCHEDULE));

            assertThat(response.getStatus()).isNotEqualTo(200);
            assertThat(response.getForwardedUrl()).isNotEqualTo(DAY_PAGE);
            verifyNoInteractions(preferences);
        }
    }

    @Nested
    @DisplayName("Schedule Workspace")
    class Workspace {

        @Test
        @DisplayName("the bare landing opens the workspace with the landing page's viewall default")
        void shouldOpenTheWorkspace_whenLandingAndPreferenceOn() throws Exception {
            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
        }

        @Test
        @DisplayName("an explicit viewall on the bare landing is kept")
        void shouldKeepExplicitViewAll_onLanding() throws Exception {
            ask("viewall", "0");

            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0");
        }

        @Test
        @DisplayName("the previous-week link's negative day opens the same date in the workspace")
        void shouldResolveNegativeDay_beforeRedirect() throws Exception {
            ask("displaymode", "day", "dboperation", "searchappointmentday", "year", "2026", "month", "12", "day", "-1",
                    "weekView", "true", "provider_no", "999998");

            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace"
                    + "?mode=week&year=2026&month=11&day=29&weekView=true&provider_no=999998");
        }

        @ParameterizedTest(name = "providerview={0}")
        @ValueSource(strings = {"999997", "_grp_FAKE Group"})
        @DisplayName("a month that picks one provider or group stays on the legacy month page")
        void shouldShowLegacy_forMonthPickingProviderOrGroup(String providerView) throws Exception {
            askForMonth("providerview", providerView);

            assertShows(MONTH_PAGE, open());
        }

        @ParameterizedTest(name = "mygroup_no={0}, providerview={1}")
        @CsvSource({"FAKE Group,", "FAKE Group,''", "999997,", ".default,"})
        @DisplayName("a month whose site selector named the group stays on the legacy month page")
        void shouldShowLegacy_forMonthNamingGroup(String group, String providerView) throws Exception {
            askForMonth("mygroup_no", group);
            if (providerView != null) {
                parameters.put("providerview", providerView);
            }

            assertShows(MONTH_PAGE, open());
        }

        @ParameterizedTest(name = "{0}, mygroup_no={1}, providerview={2}")
        @CsvSource({"month,FAKE Group,all", "month,'',", "day,FAKE Group,"})
        @DisplayName("a group that the legacy page would not use keeps no one from the workspace")
        void shouldOpenTheWorkspace_whenTheNamedGroupIsNotUsed(String sheet, String group, String providerView)
                throws Exception {
            ask("displaymode", sheet, "dboperation", "searchappointment" + sheet, "year", "2026", "month", "12",
                    "day", "1", "mygroup_no", group);
            if (providerView != null) {
                parameters.put("providerview", providerView);
            }

            assertThat(open().getRedirectedUrl()).startsWith("/carlos/schedule/workspace?mode=" + sheet + "&");
        }

        @ParameterizedTest
        @CsvSource({"all, &providerview=all", "'', ''"})
        @DisplayName("a month of every provider, or with an empty providerview, opens the workspace")
        void shouldOpenTheWorkspace_forAMonthOfNoOneInParticular(String providerView, String carried) throws Exception {
            askForMonth("providerview", providerView);

            assertThat(open().getRedirectedUrl())
                    .isEqualTo("/carlos/schedule/workspace?mode=month&year=2026&month=12&day=1" + carried);
        }

        @Test
        @DisplayName("a month opens the workspace month with its date")
        void shouldOpenTheWorkspace_forAMonth() throws Exception {
            askForMonth();

            assertThat(open().getRedirectedUrl())
                    .isEqualTo("/carlos/schedule/workspace?mode=month&year=2026&month=12&day=1");
        }

        @Test
        @DisplayName("with the preference off the legacy page is shown")
        void shouldShowLegacy_whenPreferenceOff() throws Exception {
            chooseWorkspace(false);
            ask("displaymode", "day");

            assertShows(DAY_PAGE, open());
        }

        @ParameterizedTest(name = "{0}={1}")
        @CsvSource({"displaymode,newgroup", "displaymode,unknown", "year,2026", "displaymode,''", "dboperation,FAKE"})
        @DisplayName("what is no schedule asks for no preference")
        void shouldReadNoPreference_forOtherAddresses(String name, String value) throws Exception {
            ask(name, value);

            assertThat(open().getRedirectedUrl()).isNull();

            verify(preferences, never()).resolve(any());
        }

        @Test
        @DisplayName("a POST stays on the legacy page")
        void shouldShowLegacy_forPost() throws Exception {
            method = "POST";
            ask("displaymode", "day");

            assertShows(DAY_PAGE, open());
        }

        @Test
        @DisplayName("after Open legacy schedule the legacy page's own links stay there, though they do not say so")
        void shouldStayOnLegacy_afterItWasChosen() throws Exception {
            ask("displaymode", "day", "scheduleView", "legacy");
            assertShows(DAY_PAGE, open());

            ask("displaymode", "day", "year", "2026", "month", "12", "day", "22");
            assertShows(DAY_PAGE, open());
            askForMonth();
            assertShows(MONTH_PAGE, open());

            ask();
            assertThat(open().getRedirectedUrl()).as("the schedule asked for afresh")
                    .startsWith("/carlos/schedule/workspace?");
        }

        @Test
        @DisplayName("Open legacy schedule on a month of one provider is remembered like any other")
        void shouldStayOnLegacy_afterItWasChosenForProviderMonth() throws Exception {
            askForMonth("scheduleView", "legacy", "providerview", "999997");

            assertShows(MONTH_PAGE, open());
            assertThat(session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isEqualTo(Boolean.TRUE);

            ask("displaymode", "day", "year", "2026", "month", "12", "day", "22");
            assertShows(DAY_PAGE, open());
        }

        @Test
        @DisplayName("the legacy schedule is remembered only for a GET of a login that opens the workspace")
        void shouldNotRememberLegacy_whenNothingToReturnTo() throws Exception {
            ask("displaymode", "day", "scheduleView", "legacy");
            method = "HEAD";
            open();
            assertThat(session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();

            method = "GET";
            chooseWorkspace(false);
            open();
            assertThat(session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();
        }

        @Test
        @DisplayName("the mobile view stays on the legacy page")
        void shouldShowLegacy_forTheMobileView() throws Exception {
            session.setAttribute("mobileOptimized", "true");
            ask("displaymode", "day");

            assertShows(DAY_PAGE, open());
        }

        @Test
        @DisplayName("the Preferences page offers the workspace to no ER clerk, and to others for the schedule they may read")
        void shouldOfferTheWorkspace_onlyWhereRoutingFollowsIt() throws Exception {
            LoggedInInfo viewer = LoggedInInfo.getLoggedInInfoFromSession(session);
            allow("_month", false);
            assertThat(ScheduleViewRoute.mayOpenWorkspace(rights, viewer, "_day")).isTrue();
            assertThat(ScheduleViewRoute.mayOpenWorkspace(rights, viewer, "_month")).isFalse();

            // Neither schedule opens without the right to read appointments.
            allow("_appointment", false);
            assertThat(ScheduleViewRoute.mayOpenWorkspace(rights, viewer, "_day")).isFalse();
            allow("_appointment", true);

            when(rights.getRoles(any())).thenReturn(List.of(role("doctor"), role("er_clerk")));
            assertThat(ScheduleViewRoute.mayOpenWorkspace(rights, viewer, "_day")).isFalse();

            // Both places ask the same question.
            assertThat(Files.readString(Path.of(
                    "src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderPreferenceViewModelAssembler.java"),
                    StandardCharsets.UTF_8)).contains("ScheduleViewRoute.mayOpenWorkspace(");
        }

        @Test
        @DisplayName("a caller without the day or month schedule privilege stays on the legacy page")
        void shouldShowLegacy_withoutViewPrivilege() throws Exception {
            allow("_day", false);
            ask("displaymode", "day");
            assertShows(DAY_PAGE, open());

            allow("_day", true);
            allow("_month", false);
            askForMonth();
            assertShows(MONTH_PAGE, open());
        }

        @Test
        @DisplayName("a HEAD of the bare landing opens the workspace as its GET does")
        void shouldOpenTheWorkspace_forHead() throws Exception {
            method = "HEAD";

            assertThat(open().getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
        }

        @Test
        @DisplayName("the clinic's default_schedule_viewall=false goes with the bare landing as viewall=0")
        void shouldCarryClinicViewAllOff_onLanding() {
            withoutAllProviders(() -> assertThat(openUnchecked().getRedirectedUrl())
                    .isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0"));
        }
    }

    @Nested
    @DisplayName("Status of an appointment")
    class Status {
        private static final String ADD_STATUS = "/provider/AddStatus";
        private static final String SHEET = "/carlos/provider/providercontrol?year=2026&month=12&day=21&view=0"
                + "&displaymode=day&dboperation=searchappointmentday&viewall=1&x=0&y=120";

        @BeforeEach
        void click() {
            method = "POST";
            ask("appointment_no", "11", "provider_no", "101", "status", "", "statusch", "H", "currentstatus", "t",
                    "year", "2026", "month", "12", "day", "21", "view", "0", "viewall", "1", "x", "0", "y", "120");
            when(statuses.transition(eq(11), eq("101"), eq("t"), eq("H"), eq("999998"), any()))
                    .thenReturn(new TransitionResult("101", "H"));
        }

        @Test
        void shouldStoreTheStatus_andLeadBackToTheSheet() throws Exception {
            assertThat(send(ADD_STATUS).getRedirectedUrl()).isEqualTo(SHEET);

            verify(statuses).transition(11, "101", "t", "H", "999998", LoggedInInfo.getLoggedInInfoFromSession(session));
        }

        /** The client script of CSRFGuard adds its own name to the header that jQuery has set. */
        @ParameterizedTest
        @ValueSource(strings = {"XMLHttpRequest", "XMLHttpRequest, OWASP CSRFGuard Project"})
        void shouldGiveTheAddressAsText_toTheScriptOfTheSheet(String header) throws Exception {
            MockHttpServletRequest request = pages.request("POST", ADD_STATUS);
            request.setSession(session);
            request.addHeader("X-Requested-With", header);
            parameters.forEach(request::setParameter);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(response.getContentAsString()).isEqualTo(SHEET);
        }

        @Test
        void shouldKeepTheView_ofTheSheet() throws Exception {
            parameters.putAll(Map.of("view", "1", "curProvider", "101", "curProviderName", "FAKE Müller & Co",
                    "scheduleView", "legacy", "viewWeek", "1"));

            assertThat(send(ADD_STATUS).getRedirectedUrl())
                    .contains("&view=1&curProvider=101&curProviderName=FAKE+M%C3%BCller+%26+Co&displaymode=day")
                    .endsWith("&scheduleView=legacy&weekView=true&provider_no=101");
        }

        @ParameterizedTest
        @CsvSource({"appointment_no, abc", "appointment_no,", "statusch, H&x=1", "statusch,", "status, 1", "status,",
                "currentstatus,", "provider_no,", "view, 2"})
        void shouldRefuseWhatCannotBeRead_beforeAnythingIsStored(String name, String value) throws Exception {
            if (value == null) {
                parameters.remove(name);
            } else {
                parameters.put(name, value);
            }

            assertThat(send(ADD_STATUS).getStatus()).isEqualTo(400);

            verifyNoInteractions(statuses);
        }

        @ParameterizedTest
        @EnumSource(Reason.class)
        void shouldSayWhyNothingWasStored_withTheStatusOfTheAnswer(Reason reason) throws Exception {
            when(statuses.transition(eq(11), any(), any(), any(), any(), any()))
                    .thenThrow(new AppointmentStatusTransitionException(reason, "FAKE text of the failure"));

            MockHttpServletResponse response = send(ADD_STATUS);

            assertThat(response.getStatus()).isEqualTo(switch (reason) {
                case APPOINTMENT_NOT_FOUND -> 404;
                case STALE_STATUS, STALE_VERSION -> 409;
                case INVALID_TRANSITION, PROVIDER_MISMATCH -> 400;
            });
            assertThat(response.getContentAsString()).doesNotContain("FAKE text");
        }

        @Test
        void shouldRefuse_whatTheServiceRefuses() throws Exception {
            when(statuses.transition(eq(11), any(), any(), any(), any(), any()))
                    .thenThrow(new RestForbiddenException("FAKE"));

            assertThat(send(ADD_STATUS).getStatus()).isEqualTo(403);
        }

        @ParameterizedTest
        @CsvSource({"GET, true, 405", "HEAD, true, 405", "POST, false, 403"})
        void shouldStoreNothing_byALinkOrWithoutTheRight(String sent, boolean allowed, int status) throws Exception {
            when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(allowed);
            method = sent;

            assertThat(send(ADD_STATUS).getStatus()).isEqualTo(status);

            verifyNoInteractions(statuses);
        }
    }
}
