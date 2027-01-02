/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModel.HelpNode;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MainMenuViewModelAssembler}.
 */
@Tag("unit")
@Tag("provider")
@Tag("security")
@DisplayName("MainMenuViewModelAssembler")
class MainMenuViewModelAssemblerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final ProviderLabRoutingDao labRoutingDao = mock(ProviderLabRoutingDao.class);
    private final TabAlertsRefreshViewModelAssembler tabAlerts = mock(TabAlertsRefreshViewModelAssembler.class);
    private final ProgramReferralManager programReferralManager = mock(ProgramReferralManager.class);
    private final DashboardManager dashboardManager = mock(DashboardManager.class);
    private final MainMenuViewModelAssembler assembler = new MainMenuViewModelAssembler(
            rights, userPropertyDao, labRoutingDao, tabAlerts, programReferralManager, dashboardManager);

    @ParameterizedTest
    @ValueSource(strings = {
            "_admin", "_admin.flowsheet", "_admin.userAdmin", "_admin.schedule", "_admin.billing",
            "_admin.resource", "_admin.reporting", "_admin.backup", "_admin.messenger", "_admin.eform",
            "_admin.encounter", "_admin.misc", "_admin.fax", "_admin.systemMessage", "_admin.issueEditor",
            "_admin.programs", "_admin.oneid.recovery"
    })
    void shouldGrantAdministrationLink_whenAnySingleAdminObjectIsReadable(String objectName) {
        LoggedInInfo user = signedIn("999998");
        when(rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null)).thenReturn(true);

        assertThat(assembler.canOpenAdministration(user)).isTrue();
    }

    @Test
    void shouldDenyAdministrationLink_whenUserHasNoAdminObjectsOrIsNull() {
        assertThat(assembler.canOpenAdministration(null)).isFalse();
        assertThat(assembler.canOpenAdministration(signedIn("999998"))).isFalse();
    }

    @Test
    void shouldSanitizeHelpHtmlIntoSafeNodeTree_forClinicHelpPanel() {
        UserProperty helpProp = new UserProperty();
        helpProp.setValue("<p><strong>FAKE</strong> <a href=\"https://example.org/guide\">Guide</a>"
                + " <a href=\"javascript:alert(1)\">Bad</a><script>alert(2)</script></p>");
        when(userPropertyDao.getProp("resource_helpHtml")).thenReturn(helpProp);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        request.setContextPath("/carlos");

        MainMenuViewModel model = assembler.assemble(request, signedIn("999998"));

        assertThat(model.helpNodes()).hasSize(1);
        HelpNode paragraph = model.helpNodes().get(0);
        assertThat(paragraph.kind()).isEqualTo("p");
        assertThat(paragraph.children()).anyMatch(node -> "strong".equals(node.kind()));
        assertThat(paragraph.children()).anyMatch(node -> "a".equals(node.kind())
                && "https://example.org/guide".equals(node.href()));
        assertThat(paragraph.children()).noneMatch(node -> "script".equals(node.kind()));
        assertThat(paragraph.children()).noneMatch(node -> node.href().toLowerCase().contains("javascript:"));
    }

    @Test
    void shouldSkipPrivilegedQueries_whenUserLacksTabRights() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/administration");
        request.setContextPath("/carlos");

        MainMenuViewModel model = assembler.assemble(request, signedIn("999998"));

        assertThat(model.adminTabActive()).isTrue();
        assertThat(model.canOpenInbox()).isFalse();
        assertThat(model.canOpenTickler()).isFalse();
        assertThat(model.canOpenMessenger()).isFalse();
        assertThat(model.canOpenPrograms()).isFalse();
        assertThat(model.canOpenDashboards()).isFalse();
        verify(tabAlerts, never()).assemble(any(), any());
        verify(labRoutingDao, never()).existsByProviderNoAndStatus(any(), any());
        verify(programReferralManager, never()).countPendingWaitlistForProvider(any());
        verify(dashboardManager, never()).getActiveDashboards(any());
    }

    @Test
    void shouldLoadAlertCountsAndDashboards_whenRightsAreGranted() {
        LoggedInInfo user = signedIn("999998");
        when(rights.hasPrivilege(eq(user), eq("_appointment.doctorLink"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(eq(user), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        when(tabAlerts.assemble("oscar_new_lab", user))
                .thenReturn(new TabAlertsRefreshViewModel("oscar_new_lab", 3, 0, false));
        when(tabAlerts.assemble("oscar_new_msg", user))
                .thenReturn(new TabAlertsRefreshViewModel("oscar_new_msg", 4, 2, false));
        when(labRoutingDao.existsByProviderNoAndStatus(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, "N"))
                .thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/web/inboxhub/Inboxhub");
        request.setContextPath("/carlos");
        request.setParameter("scheduleNav", "1");

        MainMenuViewModel model = assembler.assemble(request, user);

        assertThat(model.inboxTabActive()).isTrue();
        assertThat(model.scheduleNavActive()).isTrue();
        assertThat(model.inboxHref()).isEqualTo("/carlos/web/inboxhub/Inboxhub?method=displayInboxForm&scheduleNav=1");
        assertThat(model.newLabCount()).isEqualTo(3);
        assertThat(model.hasUnclaimedLab()).isTrue();
        assertThat(model.newMessageCount()).isEqualTo(4);
        assertThat(model.newDemographicMessageCount()).isEqualTo(2);
    }

    @Test
    void shouldFilterUnsafeHelpSchemes_andAllowSafeSchemesAndRelativePaths() {
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("https://example.org/help"))
                .isEqualTo("https://example.org/help");
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("mailto:support@example.invalid"))
                .isEqualTo("mailto:support@example.invalid");
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("/docs/guide")).isEqualTo("/docs/guide");
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("//elsewhere.invalid/x")).isEmpty();
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("javascript:alert(1)")).isEmpty();
        assertThat(MainMenuViewModelAssembler.sanitizeHelpHref("data:text/html,hi")).isEmpty();
        assertThat(MainMenuViewModelAssembler.toHelpNodes(List.of(), 0)).isEmpty();
    }

    private static LoggedInInfo signedIn(String providerNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName("FAKE-First");
        provider.setLastName("FAKE-Last");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        return user;
    }
}
