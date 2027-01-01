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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplatesetting.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link ScheduleTemplateSettingViewModel} for the Schedule Setting entry page.
 *
 * <p>Preserves exact role visibility (issue #4528 and owner-deferred DEF-301): Holiday Setting and
 * Template Code Setting edit install-wide data, so {@code _site_access_privacy} and
 * {@code _team_access_privacy} are intentionally not checked; the links follow
 * {@code _admin.schedule} write access when {@code _admin.schedule.curprovider_only} is absent.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleTemplateSettingViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;

    /**
     * Creates the assembler with privilege and provider lookups.
     *
     * @param securityInfoManager SecurityInfoManager privilege checks
     * @param providerDao         ProviderDao provider lookup
     */
    public ScheduleTemplateSettingViewModelAssembler(SecurityInfoManager securityInfoManager,
                                                     ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
    }

    /**
     * Assembles the Schedule Setting page model for the signed-in user.
     *
     * @param user LoggedInInfo current user
     * @return ScheduleTemplateSettingViewModel prepared display model
     */
    public ScheduleTemplateSettingViewModel assemble(LoggedInInfo user) {
        boolean grantOnlyCurProviderScheduleData = securityInfoManager.hasPrivilege(
                user, "_admin.schedule.curprovider_only", SecurityInfoManager.READ, null);
        boolean canEditGlobalScheduleSettings = securityInfoManager.hasPrivilege(
                user, "_admin.schedule", SecurityInfoManager.WRITE, null);
        boolean showGlobalSettings = canEditGlobalScheduleSettings && !grantOnlyCurProviderScheduleData;

        List<Provider> providers = new ArrayList<>();
        if (grantOnlyCurProviderScheduleData) {
            // Only allow the user to manipulate their own schedule
            Provider current = providerDao.getProvider(user.getLoggedInProviderNo());
            if (current != null) {
                providers.add(current);
            }
        } else {
            List<Provider> active = providerDao.getActiveProviders();
            if (active != null) {
                providers.addAll(active);
            }
        }

        List<ScheduleTemplateSettingViewModel.ProviderOption> options = new ArrayList<>(providers.size());
        for (Provider provider : providers) {
            options.add(new ScheduleTemplateSettingViewModel.ProviderOption(
                    provider.getProviderNo(), provider.getFormattedName()));
        }

        LocalDate today = LocalDate.now();
        String holidaySettingUrl = LocalAddress.of("/schedule/HolidaySetting")
                .with("year", today.getYear())
                .with("month", today.getMonthValue())
                .with("day", today.getDayOfMonth())
                .toString();
        String templateCodeSettingUrl = LocalAddress.of("/schedule/TemplateCodeSetting").toString();

        return new ScheduleTemplateSettingViewModel(
                showGlobalSettings, holidaySettingUrl, templateCodeSettingUrl, options);
    }
}
