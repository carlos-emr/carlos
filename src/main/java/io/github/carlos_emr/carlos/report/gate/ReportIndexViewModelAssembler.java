/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.ReportIndexViewModel.GroupOption;
import io.github.carlos_emr.carlos.report.gate.ReportIndexViewModel.HourOption;
import io.github.carlos_emr.carlos.report.gate.ReportIndexViewModel.ProviderOption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Assembles {@link ReportIndexViewModel} for {@code report/reportindex.jsp}, moving session,
 * privilege, clinic-property, and DAO lookups out of the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class ReportIndexViewModelAssembler {

    private static final int DEFAULT_START_HOUR = 8;
    private static final int DEFAULT_END_HOUR = 20;

    private final MyGroupDao myGroupDao;
    private final ProviderDataDao providerDataDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler.
     *
     * @param myGroupDao          MyGroupDao group choice lookup
     * @param providerDataDao     ProviderDataDao provider choice lookup
     * @param securityInfoManager SecurityInfoManager role-based visibility checks
     */
    public ReportIndexViewModelAssembler(MyGroupDao myGroupDao,
                                         ProviderDataDao providerDataDao,
                                         SecurityInfoManager securityInfoManager) {
        this.myGroupDao = myGroupDao;
        this.providerDataDao = providerDataDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the report index page model for the current user and request locale.
     *
     * @param user    LoggedInInfo authenticated user
     * @param request HttpServletRequest current request
     * @return ReportIndexViewModel prepared view model
     */
    public ReportIndexViewModel assemble(LoggedInInfo user, HttpServletRequest request) {
        boolean showScheduleNav = "1".equals(request.getParameter("scheduleNav"));
        String scheduleNavSuffix = showScheduleNav ? "?scheduleNav=1" : "";
        CarlosProperties properties = CarlosProperties.getInstance();
        String billingRegion = properties.getProperty("billregion", "").trim().toUpperCase(Locale.ROOT);

        HttpSession session = request.getSession(false);
        String curUserNo = user != null && user.getLoggedInProviderNo() != null
                ? user.getLoggedInProviderNo()
                : (session != null && session.getAttribute("user") instanceof String u ? u : "");
        ProviderPreference preference = session != null
                && session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE) instanceof ProviderPreference p
                ? p
                : null;
        String myGroupNo = preference == null ? "" : StringUtils.trimToEmpty(preference.getMyGroupNo());

        boolean isSiteAccessPrivacy = user != null
                && securityInfoManager.hasPrivilege(user, "_site_access_privacy", SecurityInfoManager.READ, null)
                && IsPropertiesOn.isMultisitesEnable();
        boolean isTeamAccessPrivacy = user != null
                && securityInfoManager.hasPrivilege(user, "_team_access_privacy", SecurityInfoManager.READ, null);

        List<GroupOption> groups = new ArrayList<>();
        if (!isTeamAccessPrivacy) {
            for (String reportGroup : myGroupDao.findReportGroups(curUserNo, isSiteAccessPrivacy)) {
                groups.add(new GroupOption("_grp_" + reportGroup, reportGroup, myGroupNo.equals(reportGroup)));
            }
        }

        ProviderDataDao.ReportScope scope = isTeamAccessPrivacy
                ? ProviderDataDao.ReportScope.TEAM
                : isSiteAccessPrivacy
                ? ProviderDataDao.ReportScope.SITE
                : ProviderDataDao.ReportScope.ALL;
        List<ProviderOption> providers = new ArrayList<>();
        for (ProviderDataDao.ReportChoice choice : providerDataDao.findReportChoices(curUserNo, scope)) {
            providers.add(new ProviderOption(
                    choice.providerNo(),
                    choice.lastName() + ", " + choice.firstName(),
                    curUserNo.equals(choice.providerNo())));
        }

        List<HourOption> hours = new ArrayList<>(24);
        for (int hour = 0; hour < 24; hour++) {
            String label = hour < 12 ? (hour + " am") : ((hour == 12 ? hour : hour - 12) + " pm");
            hours.add(new HourOption(String.valueOf(hour), label,
                    hour == DEFAULT_START_HOUR, hour == DEFAULT_END_HOUR));
        }

        GregorianCalendar now = new GregorianCalendar();
        String today = now.get(Calendar.YEAR) + "-" + (now.get(Calendar.MONTH) + 1) + "-" + now.get(Calendar.DATE);

        int nextRow = 4;
        boolean waitingListEnabled = "true".equals(properties.getProperty("DEMOGRAPHIC_WAITING_LIST"));
        boolean showWaitingList = waitingListEnabled && user != null
                && securityInfoManager.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null);
        int waitingListRowNumber = showWaitingList ? nextRow++ : 0;

        boolean showBillingReport = StringUtils.isNotBlank(billingRegion) && user != null
                && securityInfoManager.hasPrivilege(user, "_admin,_billing", SecurityInfoManager.READ, null);
        int billingReportRowNumber = showBillingReport ? nextRow++ : 0;

        boolean showProgramReport = user != null
                && securityInfoManager.hasPrivilege(user,
                "_program,_admin,_admin.programs,_admin.reporting", SecurityInfoManager.READ, null);
        int programReportRowNumber = showProgramReport ? nextRow : 0;

        String flatpickrLang = ReportCalendarLocale.flatpickrLanguage(request.getLocale());
        return new ReportIndexViewModel(
                showScheduleNav,
                scheduleNavSuffix,
                flatpickrLang,
                today,
                groups,
                providers,
                hours,
                showWaitingList,
                waitingListRowNumber,
                showBillingReport,
                billingReportRowNumber,
                billingRegion,
                curUserNo,
                showProgramReport,
                programReportRowNumber);
    }
}
