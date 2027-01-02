/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.Map;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link TabAlertsRefreshViewModelAssembler}. */
@Tag("unit")
@Tag("provider")
@DisplayName("TabAlertsRefreshViewModelAssembler")
class TabAlertsRefreshViewModelAssemblerUnitTest {

    private final ProviderLabRoutingDao labRoutingDao = mock(ProviderLabRoutingDao.class);
    private final MessagingManager messagingManager = mock(MessagingManager.class);
    private final ViewDao viewDao = mock(ViewDao.class);
    private final TicklerManager ticklerManager = mock(TicklerManager.class);
    private final ConsultationRequestDao consultationRequestDao = mock(ConsultationRequestDao.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final TabAlertsRefreshViewModelAssembler assembler = new TabAlertsRefreshViewModelAssembler(
            labRoutingDao, messagingManager, viewDao, ticklerManager, consultationRequestDao, userPropertyDao);

    private static LoggedInInfo loggedIn(String providerNo, String userRole) {
        LoggedInInfo user = mock(LoggedInInfo.class);
        HttpSession session = mock(HttpSession.class);
        when(user.getLoggedInProviderNo()).thenReturn(providerNo);
        when(user.getSession()).thenReturn(session);
        when(session.getAttribute("userrole")).thenReturn(userRole);
        return user;
    }

    private static UserProperty prop(String value) {
        UserProperty property = new UserProperty();
        property.setValue(value);
        return property;
    }

    @Test
    void shouldCountNewLabs_forOscaNewLabTab() {
        LoggedInInfo user = loggedIn("101", "doctor");
        when(labRoutingDao.countByProviderNoAndStatus("101", "N")).thenReturn(4L);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_new_lab", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_new_lab", 4, 0, false));
    }

    @Test
    void shouldCountTotalAndDemographicMessages_forNewMessageTab() {
        LoggedInInfo user = loggedIn("101", "doctor");
        when(messagingManager.getMyInboxMessageCount(user, "101", false)).thenReturn(5);
        when(messagingManager.getMyInboxMessageCount(user, "101", true)).thenReturn(2);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_new_msg", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_new_msg", 5, 2, false));
    }

    @Test
    void shouldUseAssignedToViewPreference_whenCountingTicklers() {
        LoggedInInfo user = loggedIn("101", "doctor");
        View assignedTo = new View();
        assignedTo.setValue("202");
        when(viewDao.getView("tickler", "doctor", "101")).thenReturn(Map.of("assignedTo", assignedTo));
        when(ticklerManager.getActiveTicklerCount(user, "202")).thenReturn(7);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_new_tickler", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_new_tickler", 7, 0, false));
    }

    @Test
    void shouldFallBackToLoggedInProvider_whenTicklerViewPreferenceIsMissing() {
        LoggedInInfo user = loggedIn("101", null);
        when(viewDao.getView("tickler", null, "101")).thenReturn(null);
        when(ticklerManager.getActiveTicklerCount(user, "101")).thenReturn(3);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_new_tickler", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_new_tickler", 3, 0, false));
    }

    @Test
    void shouldCountAllTeamsConsults_whenTeamPreferenceIsAll() {
        LoggedInInfo user = loggedIn("101", "doctor");
        when(userPropertyDao.getProp("101", UserProperty.CONSULTATION_TIME_PERIOD_WARNING)).thenReturn(prop("2"));
        when(userPropertyDao.getProp("101", UserProperty.CONSULTATION_TEAM_WARNING)).thenReturn(prop("-1"));
        when(consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(any(Date.class))).thenReturn(6);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_aged_consults", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_aged_consults", 6, 0, false));
    }

    @Test
    void shouldCountTeamConsults_whenTeamPreferenceNamesOneTeam() {
        LoggedInInfo user = loggedIn("101", "doctor");
        when(userPropertyDao.getProp("101", UserProperty.CONSULTATION_TEAM_WARNING)).thenReturn(prop("FAKE Team"));
        when(consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(any(Date.class), eq("FAKE Team")))
                .thenReturn(2);

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_aged_consults", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_aged_consults", 2, 0, false));
    }

    @Test
    void shouldReturnZeroConsults_whenNoTeamPreferenceIsSet() {
        LoggedInInfo user = loggedIn("101", "doctor");

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_aged_consults", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_aged_consults", 0, 0, false));
        verifyNoInteractions(consultationRequestDao);
    }

    @Test
    void shouldMarkScratchFilled_whenProviderIsSignedIn() {
        LoggedInInfo user = loggedIn("101", "doctor");

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_scratch", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_scratch", 0, 0, true));
    }

    @Test
    void shouldReturnEmptyCounts_whenProviderNumberIsMissing() {
        LoggedInInfo user = loggedIn(null, "doctor");

        TabAlertsRefreshViewModel model = assembler.assemble("oscar_scratch", user);

        assertThat(model).isEqualTo(new TabAlertsRefreshViewModel("oscar_scratch", 0, 0, false));
        verifyNoInteractions(labRoutingDao, messagingManager, viewDao, ticklerManager, consultationRequestDao, userPropertyDao);
    }

    @Test
    void shouldRejectUnknownTab_whenTabIdIsNotSupported() {
        LoggedInInfo user = loggedIn("101", "doctor");

        assertThatThrownBy(() -> assembler.assemble("oscar_unknown", user))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
