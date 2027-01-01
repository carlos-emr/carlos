/**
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The parts of the legacy schedule need the right to the schedule, and the number on a tab also the right of that tab: the
 * schedule of a receptionist asked for the messages and got the page for an error every time (issue #2689).
 */
@Tag("unit")
@Tag("security")
@DisplayName("The parts of the legacy schedule")
class SchedulePagesControllerUnitTest {

    private static final String TAB = "/provider/ViewTabAlertsRefresh";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TabAlertsRefreshViewModelAssembler tabAlerts = mock(TabAlertsRefreshViewModelAssembler.class);
    private final MainMenuViewModelAssembler mainMenuAssembler = mock(MainMenuViewModelAssembler.class);
    private final ReceptionistFindProviderViewModelAssembler findProviderAssembler =
            mock(ReceptionistFindProviderViewModelAssembler.class);
    private final SchedulePageScriptService schedulePageScript = mock(SchedulePageScriptService.class);
    private final ScheduleDayViewModelAssembler dayAssembler = mock(ScheduleDayViewModelAssembler.class);
    private final ScheduleMonthViewModelAssembler monthAssembler = mock(ScheduleMonthViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, SchedulePagesController.class,
            () -> new SchedulePagesController(
                    rights, tabAlerts, mainMenuAssembler, findProviderAssembler, schedulePageScript,
                    dayAssembler, monthAssembler));

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void allow(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
    }

    private MockHttpServletResponse ask(String tab) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", TAB);
        if (tab != null) {
            request.setParameter("id", tab);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"ViewAppointmentAdminDay, appointmentprovideradminday", "ViewAppointmentAdminMonth, appointmentprovideradminmonth",
            "ViewErClerk, er_clerk", "ViewMainMenu, mainMenu", "ViewReceptionistFindProvider, receptionistfindprovider"})
    void shouldShowThePage_onlyWithTheRightToTheSchedule(String name, String page) throws Exception {
        MockHttpServletResponse refused = pages.send(pages.signedIn("GET", "/provider/" + name));
        assertThat(refused.getStatus()).isEqualTo(403);
        assertThat(refused.getForwardedUrl()).doesNotContain(page);

        allow("_appointment");
        assertThat(pages.send(pages.signedIn("GET", "/provider/" + name)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/provider/" + page + ".jsp");
    }

    @Test
    void shouldServeScheduleScript_onlyWithTheRightToTheSchedule() throws Exception {
        MockHttpServletResponse refused = pages.send(pages.signedIn("GET", "/provider/ViewSchedulePageJs"));
        assertThat(refused.getStatus()).isEqualTo(403);

        allow("_appointment");
        when(schedulePageScript.render(any(), any(), any(), any()))
                .thenReturn("window.carlosSchedulePageConfig = {};\n".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse ok = pages.send(pages.signedIn("GET", "/provider/ViewSchedulePageJs"));
        assertThat(ok.getStatus()).isEqualTo(200);
        assertThat(ok.getContentType()).isEqualTo("application/javascript; charset=UTF-8");
        assertThat(ok.getHeader("Cache-Control")).isEqualTo("private, no-store");
        assertThat(ok.getContentAsString()).contains("window.carlosSchedulePageConfig");
    }

    @Test
    void shouldAllowSignedInUsers_forMainMenuFragmentAndAdministrationGate() throws Exception {
        assertThat(pages.send(pages.request("GET", "/provider/MainMenuFragment")).getStatus()).isEqualTo(403);
        assertThat(pages.send(pages.request("GET", "/provider/AdministrationMenuGate")).getStatus()).isEqualTo(403);

        MainMenuViewModel menuModel = mock(MainMenuViewModel.class);
        when(mainMenuAssembler.assemble(any(), any())).thenReturn(menuModel);
        MockHttpServletRequest menuRequest = pages.signedIn("GET", "/provider/MainMenuFragment");
        MockHttpServletResponse menuResponse = pages.send(menuRequest);
        assertThat(menuResponse.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/mainMenuBody.jsp");
        assertThat(menuRequest.getAttribute("mainMenu")).isSameAs(menuModel);

        when(mainMenuAssembler.canOpenAdministration(any())).thenReturn(true);
        MockHttpServletRequest gateRequest = pages.signedIn("GET", "/provider/AdministrationMenuGate");
        MockHttpServletResponse gateResponse = pages.send(gateRequest);
        assertThat(gateResponse.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/administrationMenuGate.jsp");
        assertThat(gateRequest.getAttribute("canOpenAdministration")).isEqualTo(true);
    }

    @Test
    void shouldRefuseThePage_whenNobodyIsSignedIn() throws Exception {
        allow("_appointment");

        assertThat(pages.send(pages.request("GET", "/provider/ViewAppointmentAdminDay")).getStatus()).isEqualTo(403);
    }

    /** The forms of both schedules post the name. */
    @Test
    void shouldSearchForAProvider_whenTheScheduleSendsItsForm() throws Exception {
        allow("_appointment");
        ReceptionistFindProviderViewModel viewModel = mock(ReceptionistFindProviderViewModel.class);
        when(findProviderAssembler.assemble(anyString(), anyString(), eq(false), eq(false), any(), any(), any(),
                any(), any(), any())).thenReturn(viewModel);

        MockHttpServletRequest request = pages.signedIn("POST", "/provider/ViewReceptionistFindProvider");
        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/provider/receptionistfindprovider.jsp");
        assertThat(request.getAttribute("page")).isSameAs(viewModel);
    }

    @ParameterizedTest(name = "{0} needs {1}")
    @CsvSource({"oscar_new_lab, _appointment.doctorLink", "oscar_new_tickler, _tickler", "oscar_new_msg, _msg",
            "oscar_aged_consults, _con"})
    void shouldCountTheNewItems_onlyWithTheRightOfTheTab(String tab, String right) throws Exception {
        allow("_appointment");
        assertThat(ask(tab).getStatus()).isEqualTo(403);

        allow(right);
        TabAlertsRefreshViewModel model = new TabAlertsRefreshViewModel(tab, 2, 1, false);
        when(tabAlerts.assemble(eq(tab), any())).thenReturn(model);
        MockHttpServletRequest request = pages.signedIn("GET", TAB);
        request.setParameter("id", tab);
        MockHttpServletResponse response = pages.send(request);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/tabAlertsRefresh.jsp");
        assertThat(request.getAttribute("page")).isSameAs(model);
        verify(tabAlerts).assemble(eq(tab), any());
    }

    @Test
    void shouldNeedNoOtherRight_forTheScratchPad() throws Exception {
        allow("_appointment");

        assertThat(ask("oscar_scratch").getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"oscar_unknown", "OSCAR_NEW_MSG", "../tabAlertsRefresh"})
    void shouldAnswerBadRequest_forAnUnknownTab(String tab) throws Exception {
        allow("_appointment");

        assertThat(ask(tab).getStatus()).isEqualTo(400);

        verify(rights, never()).hasPrivilege(any(), eq("_msg"), anyString(), isNull());
        verify(tabAlerts, never()).assemble(any(), any());
    }

    @Test
    void shouldAskForTheRightToTheScheduleFirst_forAnUnknownTab() throws Exception {
        assertThat(ask("bogus").getStatus()).isEqualTo(403);
    }

    @Test
    void shouldKnowTheTabs_thatTheScheduleHas() {
        assertThat(SchedulePagesController.RIGHTS_OF_TABS).containsOnlyKeys(
                "oscar_new_lab", "oscar_new_tickler", "oscar_new_msg", "oscar_aged_consults", "oscar_scratch");
    }
}
