/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.providers.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver.ScheduleWorkspacePreferences;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * The legacy schedule sends a provider who chose the Schedule Workspace there, and only for a plain
 * day or month view (#7452). Every other request renders the legacy page exactly as before.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ViewProviderControl2Action workspace routing")
class ViewProviderControlWorkspaceRoutingUnitTest {

    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo viewer;
    private ScheduleWorkspacePreferenceResolver preferences;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute("user", "999998");
        response = new MockHttpServletResponse();
        security = mock(SecurityInfoManager.class);
        viewer = mock(LoggedInInfo.class);
        preferences = mock(ScheduleWorkspacePreferenceResolver.class);
        when(viewer.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(viewer, "_appointment", "r", null)).thenReturn(true);
        when(security.hasPrivilege(viewer, "_day", "r", null)).thenReturn(true);
        when(security.hasPrivilege(viewer, "_month", "r", null)).thenReturn(true);
        when(security.getRoles(viewer)).thenReturn(List.of(role("doctor")));
        when(preferences.resolve("999998")).thenReturn(new ScheduleWorkspacePreferences(true, true, true));

        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContext.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(viewer);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletActionContext.close();
    }

    private static Secuserrole role(String name) {
        Secuserrole role = new Secuserrole();
        role.setRoleName(name);
        role.setActiveyn(1);
        return role;
    }

    private String execute() throws Exception {
        return new ViewProviderControl2Action(security, preferences).execute();
    }

    @Test
    @DisplayName("the bare landing opens the workspace with the landing page's viewall default")
    void shouldRedirectToWorkspace_whenLandingAndPreferenceOn() throws Exception {
        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        // default_schedule_viewall is unset in the test properties: the legacy landing adds viewall=1.
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
    }

    @Test
    @DisplayName("an explicit viewall on the bare landing is kept")
    void shouldKeepExplicitViewAll_onLanding() throws Exception {
        request.setParameter("viewall", "0");

        execute();

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0");
    }

    @Test
    @DisplayName("the previous-week link's negative day opens the same date in the workspace")
    void shouldResolveNegativeDay_beforeRedirect() throws Exception {
        request.setParameter("displaymode", "day");
        request.setParameter("dboperation", "searchappointmentday");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "-1");
        request.setParameter("weekView", "true");
        request.setParameter("provider_no", "999998");

        execute();

        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/schedule/workspace?mode=week&year=2026&month=11&day=29&weekView=true&provider_no=999998");
    }

    @ParameterizedTest(name = "providerview={0}")
    @ValueSource(strings = {"999997", "_grp_FAKE Group"})
    @DisplayName("a month that picks one provider or group stays on the legacy month page")
    void shouldRenderLegacy_forMonthPickingProviderOrGroup(String providerView) throws Exception {
        request.setParameter("displaymode", "month");
        request.setParameter("dboperation", "searchappointmentmonth");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("providerview", providerView);

        assertThat(execute()).isNotEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "mygroup_no={0}, providerview={1}")
    @CsvSource({"FAKE Group,", "FAKE Group,''", "999997,", ".default,"})
    @DisplayName("a month whose site selector named the group stays on the legacy month page")
    void shouldRenderLegacy_forMonthNamingGroup(String group, String providerView) throws Exception {
        request.setParameter("displaymode", "month");
        request.setParameter("dboperation", "searchappointmentmonth");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("mygroup_no", group);
        if (providerView != null) {
            request.setParameter("providerview", providerView);
        }

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "{0}, mygroup_no={1}, providerview={2}")
    @CsvSource({"month,FAKE Group,all", "month,'',", "day,FAKE Group,"})
    @DisplayName("a group that the legacy page would not use keeps no one from the workspace")
    void shouldRedirect_whenNamedGroupIsNotUsed(String view, String group, String providerView) throws Exception {
        request.setParameter("displaymode", view);
        request.setParameter("dboperation", "searchappointment" + view);
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("mygroup_no", group);
        if (providerView != null) {
            request.setParameter("providerview", providerView);
        }

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).startsWith("/carlos/schedule/workspace?mode=" + view + "&");
    }

    @Test
    @DisplayName("a month of all providers opens the workspace month of all providers")
    void shouldRedirectMonth_forAllProviders() throws Exception {
        request.setParameter("displaymode", "month");
        request.setParameter("dboperation", "searchappointmentmonth");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("providerview", "all");

        execute();

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/schedule/workspace?mode=month&year=2026&month=12&day=1&providerview=all");
    }

    @Test
    @DisplayName("a month request carries its date to the workspace month view")
    void shouldRedirectMonth_withDate() throws Exception {
        request.setParameter("displaymode", "month");
        request.setParameter("dboperation", "searchappointmentmonth");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/schedule/workspace?mode=month&year=2026&month=12&day=1");
    }

    @Test
    @DisplayName("with the preference off the legacy page renders and nothing else is read")
    void shouldRenderLegacy_whenPreferenceOff() throws Exception {
        when(preferences.resolve("999998")).thenReturn(new ScheduleWorkspacePreferences(false, true, false));

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "displaymode={0}")
    @ValueSource(strings = {"addstatus", "updatepreference", "displaymygroup", "newgroup",
            "savedemographicaccessory", "encountersingle", "ar1", "unknown"})
    @DisplayName("every other display mode stays on the legacy page")
    void shouldRenderLegacy_forOtherDisplayModes(String displayMode) throws Exception {
        request.setParameter("displaymode", displayMode);

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
        verify(preferences, never()).resolve(any());
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({"year,2026", "month,12", "day,21", "displaymode,''", "dboperation,FAKE"})
    @DisplayName("a request that is not the bare landing and names no display mode keeps its legacy 404")
    void shouldRenderLegacy_withoutDisplayMode(String name, String value) throws Exception {
        request.setParameter(name, value);

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
        verify(preferences, never()).resolve(any());
    }

    @Test
    @DisplayName("a POST stays on the legacy page")
    void shouldRenderLegacy_forPost() throws Exception {
        request.setMethod("POST");
        request.setParameter("displaymode", "day");

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("Open legacy schedule (scheduleView=legacy) stays on the legacy page")
    void shouldRenderLegacy_whenLegacyRequested() throws Exception {
        request.setParameter("scheduleView", "legacy");
        request.setParameter("displaymode", "day");

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("after Open legacy schedule the legacy page's own links stay there, though they do not say so")
    void shouldStayOnLegacy_afterItWasChosen() throws Exception {
        request.setParameter("scheduleView", "legacy");
        request.setParameter("displaymode", "day");
        execute();
        request.removeParameter("scheduleView");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "22");

        assertThat(execute()).as("Next day").isEqualTo(ActionSupport.SUCCESS);
        request.setParameter("displaymode", "month");
        assertThat(execute()).as("Month").isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();

        for (String name : List.of("displaymode", "year", "month", "day")) {
            request.removeParameter(name);
        }
        assertThat(execute()).as("the schedule asked for afresh").isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).startsWith("/carlos/schedule/workspace?");
    }

    @Test
    @DisplayName("Open legacy schedule on a month of one provider is remembered like any other")
    void shouldStayOnLegacy_afterItWasChosenForProviderMonth() throws Exception {
        request.setParameter("scheduleView", "legacy");
        request.setParameter("displaymode", "month");
        request.setParameter("providerview", "999997");

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isEqualTo(Boolean.TRUE);

        request.removeParameter("scheduleView");
        request.removeParameter("providerview");
        request.setParameter("displaymode", "day");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "22");
        assertThat(execute()).as("the day link of that month").isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("the legacy schedule is remembered only for a GET of a login that opens the workspace")
    void shouldNotRememberLegacy_whenNothingToReturnTo() throws Exception {
        request.setParameter("scheduleView", "legacy");
        request.setParameter("displaymode", "day");
        request.setMethod("HEAD");
        execute();
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();

        request.setMethod("GET");
        when(preferences.resolve("999998")).thenReturn(new ScheduleWorkspacePreferences(false, true, true));
        execute();
        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();
    }

    @Test
    @DisplayName("the mobile and archive views stay on the legacy page")
    void shouldRenderLegacy_forMobileAndArchiveViews() throws Exception {
        request.getSession().setAttribute("mobileOptimized", "true");
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

        request.getSession().removeAttribute("mobileOptimized");
        request.getSession().setAttribute("archiveView", "true");
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("an ER clerk keeps the legacy landing (which sends them to the ER clerk page)")
    void shouldRenderLegacy_forErClerk() throws Exception {
        when(security.getRoles(viewer)).thenReturn(List.of(role("er_clerk")));

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("the Preferences page offers the workspace to no ER clerk, and to others for the schedule they may read")
    void shouldOfferWorkspace_onlyWhereRoutingFollowsIt() throws Exception {
        when(security.hasPrivilege(viewer, "_month", "r", null)).thenReturn(false);
        assertThat(ViewProviderControl2Action.mayOpenWorkspace(security, viewer, "_day")).isTrue();
        assertThat(ViewProviderControl2Action.mayOpenWorkspace(security, viewer, "_month")).isFalse();

        // Neither schedule opens without the right to read appointments.
        when(security.hasPrivilege(viewer, "_appointment", "r", null)).thenReturn(false);
        assertThat(ViewProviderControl2Action.mayOpenWorkspace(security, viewer, "_day")).isFalse();
        when(security.hasPrivilege(viewer, "_appointment", "r", null)).thenReturn(true);

        when(security.getRoles(viewer)).thenReturn(List.of(role("doctor"), role("er_clerk")));
        assertThat(ViewProviderControl2Action.mayOpenWorkspace(security, viewer, "_day")).isFalse();

        // Both places ask the same question.
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp"), java.nio.charset.StandardCharsets.UTF_8))
                .contains("ViewProviderControl2Action.mayOpenWorkspace(");
    }

    @Test
    @DisplayName("a caller without the day or month schedule privilege stays on the legacy page")
    void shouldRenderLegacy_withoutViewPrivilege() throws Exception {
        when(security.hasPrivilege(viewer, "_day", "r", null)).thenReturn(false);
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);

        when(security.hasPrivilege(viewer, "_day", "r", null)).thenReturn(true);
        when(security.hasPrivilege(viewer, "_month", "r", null)).thenReturn(false);
        request.setParameter("displaymode", "month");
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("a HEAD of the bare landing opens the workspace as its GET does")
    void shouldRedirectToWorkspace_forHead() throws Exception {
        request.setMethod("HEAD");

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
    }

    @Test
    @DisplayName("the clinic's default_schedule_viewall=false goes with the bare landing as viewall=0")
    void shouldCarryClinicViewAllOff_onLanding() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String saved = properties.getProperty("default_schedule_viewall");
        properties.setProperty("default_schedule_viewall", "false");
        try {
            execute();
        } finally {
            if (saved == null) {
                properties.remove("default_schedule_viewall");
            } else {
                properties.setProperty("default_schedule_viewall", saved);
            }
        }

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=0");
    }

    @Test
    @DisplayName("an empty month providerview is the caller's view")
    void shouldRedirect_whenMonthProviderViewEmpty() throws Exception {
        request.setParameter("displaymode", "month");
        request.setParameter("year", "2026");
        request.setParameter("month", "12");
        request.setParameter("day", "1");
        request.setParameter("providerview", "");
        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/schedule/workspace?mode=month&year=2026&month=12&day=1");
    }

    @Test
    @DisplayName("a session whose login has no record stays on the legacy page")
    void shouldRenderLegacy_withoutLoggedInInfo() throws Exception {
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        when(security.hasPrivilege(null, "_appointment", "r", null)).thenReturn(true);

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
        verify(preferences, never()).resolve(any());
    }

    @Test
    @DisplayName("a refusal without a login record is still answered with the refusal page, and logged")
    void shouldRefuse_withoutLoggedInInfo() throws Exception {
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        when(security.hasPrivilege(null, "_appointment", "r", null)).thenReturn(false);
        when(security.getRoles(null)).thenReturn(List.of(role("receptionist")));

        try (LogCapture capture = LogCapture.forLogger(ViewProviderControl2Action.class)) {
            assertThat(execute()).isEqualTo(ViewProviderControl2Action.NO_SCHEDULE_ACCESS);
            assertThat(capture.events()).anySatisfy(event -> assertThat(event.getMessage().getFormattedMessage())
                    .contains("missing required sec object (_appointment)")
                    .contains("active roles lack schedule access"));
        }
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("a login with no provider number stays on the legacy page")
    void shouldRenderLegacy_withoutProviderNumber() throws Exception {
        when(viewer.getLoggedInProviderNo()).thenReturn(null);

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
        verify(preferences, never()).resolve(any());
    }

    @Test
    @DisplayName("a request with no session is refused as unauthenticated before any workspace choice is read")
    void shouldRefuseUnauthenticated_withoutSession() throws Exception {
        request.setSession(null);

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(String.valueOf(response.getRedirectedUrl())).doesNotContain("/schedule/workspace");
        verify(preferences, never()).resolve(any());
    }

    @Test
    @DisplayName("the action Struts creates takes its privileges and the workspace choice from Spring")
    void shouldReadSpringBeans_whenCreatedByStruts() throws Exception {
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(ScheduleWorkspacePreferenceResolver.class)).thenReturn(preferences);

            assertThat(new ViewProviderControl2Action().execute()).isEqualTo(ActionSupport.NONE);
        }
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/schedule/workspace?mode=day&viewall=1");
    }

    @Test
    @DisplayName("an action built without a resolver (the test constructor) never redirects")
    void shouldRenderLegacy_whenNoResolver() throws Exception {
        assertThat(new ViewProviderControl2Action(security).execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getRedirectedUrl()).isNull();
    }
}
