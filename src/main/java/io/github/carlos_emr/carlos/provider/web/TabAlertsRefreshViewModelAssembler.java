/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/tabAlertsRefresh.jsp,
 * LabTag.java, MsgNewMessageTag.java, TicklerTag.java, ConsultTag.java, and ScratchTag.java.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.Calendar;
import java.util.Date;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Computes the badge counts or icon state shown by {@code provider/tabAlertsRefresh.jsp} for the five schedule menu tabs.
 *
 * @since 2026-12-31
 */
@Service
public class TabAlertsRefreshViewModelAssembler {

    private final ProviderLabRoutingDao labRoutingDao;
    private final MessagingManager messagingManager;
    private final ViewDao viewDao;
    private final TicklerManager ticklerManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates a new assembler.
     *
     * @param labRoutingDao          ProviderLabRoutingDao used to count unacknowledged labs
     * @param messagingManager       MessagingManager used to count unread inbox messages
     * @param viewDao                ViewDao used to read the provider's tickler assignee view preference
     * @param ticklerManager         TicklerManager used to count active ticklers
     * @param consultationRequestDao ConsultationRequestDao used to count aged consultations
     * @param userPropertyDao        UserPropertyDAO used to read consultation warning preferences
     */
    public TabAlertsRefreshViewModelAssembler(
            ProviderLabRoutingDao labRoutingDao,
            MessagingManager messagingManager,
            ViewDao viewDao,
            TicklerManager ticklerManager,
            ConsultationRequestDao consultationRequestDao,
            UserPropertyDAO userPropertyDao) {
        this.labRoutingDao = labRoutingDao;
        this.messagingManager = messagingManager;
        this.viewDao = viewDao;
        this.ticklerManager = ticklerManager;
        this.consultationRequestDao = consultationRequestDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Assembles the alert state for a single validated schedule tab.
     *
     * @param tab  String tab identifier from {@link SchedulePagesController#RIGHTS_OF_TABS}
     * @param user LoggedInInfo the signed-in provider
     * @return TabAlertsRefreshViewModel immutable model for {@code provider/tabAlertsRefresh.jsp}
     * @throws IllegalArgumentException if {@code tab} is not one of the five supported tab identifiers
     */
    public TabAlertsRefreshViewModel assemble(String tab, LoggedInInfo user) {
        String providerNo = user == null ? null : user.getLoggedInProviderNo();
        if (providerNo == null) {
            return new TabAlertsRefreshViewModel(tab, 0, 0, false);
        }
        return switch (tab) {
            case "oscar_new_lab" -> new TabAlertsRefreshViewModel(
                    tab, Math.toIntExact(labRoutingDao.countByProviderNoAndStatus(providerNo, "N")), 0, false);
            case "oscar_new_msg" -> new TabAlertsRefreshViewModel(
                    tab,
                    messagingManager.getMyInboxMessageCount(user, providerNo, false),
                    messagingManager.getMyInboxMessageCount(user, providerNo, true),
                    false);
            case "oscar_new_tickler" -> new TabAlertsRefreshViewModel(
                    tab, countActiveTicklers(user, providerNo), 0, false);
            case "oscar_aged_consults" -> new TabAlertsRefreshViewModel(
                    tab, countAgedConsults(providerNo), 0, false);
            case "oscar_scratch" -> new TabAlertsRefreshViewModel(tab, 0, 0, true);
            default -> throw new IllegalArgumentException("Unknown tab: " + tab);
        };
    }

    private int countActiveTicklers(LoggedInInfo user, String providerNo) {
        String assignedTo = providerNo;
        String userRole = user.getSession() == null ? null : (String) user.getSession().getAttribute("userrole");
        Map<String, View> settingsMap = viewDao.getView("tickler", userRole, providerNo);
        View preference = settingsMap == null ? null : settingsMap.get("assignedTo");
        if (preference != null) {
            String assignedProvider = preference.getValue();
            if (assignedProvider != null && !assignedProvider.isEmpty()) {
                assignedTo = assignedProvider;
            }
        }
        return ticklerManager.getActiveTicklerCount(user, assignedTo);
    }

    private int countAgedConsults(String providerNo) {
        UserProperty periodProp = userPropertyDao.getProp(providerNo, UserProperty.CONSULTATION_TIME_PERIOD_WARNING);
        UserProperty teamProp = userPropertyDao.getProp(providerNo, UserProperty.CONSULTATION_TEAM_WARNING);

        String timePeriod = null;
        if (periodProp != null && periodProp.getValue() != null && !periodProp.getValue().trim().isEmpty()) {
            timePeriod = periodProp.getValue();
        }
        String team = null;
        if (teamProp != null && teamProp.getValue() != null && !teamProp.getValue().trim().isEmpty()) {
            team = teamProp.getValue();
        }

        boolean allTeams = "-1".equals(team);
        if (allTeams) {
            team = null;
        }

        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.MONTH, -ConsultationWarningPeriod.monthsOrDefault(timePeriod));
        Date cutoffDate = cal.getTime();

        if (allTeams) {
            return consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(cutoffDate);
        }
        if (team != null) {
            return consultationRequestDao.getCountReferralsAfterCutOffDateAndNotCompleted(cutoffDate, team);
        }
        return 0;
    }
}
