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

import java.util.List;

/**
 * View model for the Schedule Setting entry page ({@code scheduletemplatesetting.jsp}).
 *
 * @param showGlobalSettings     {@code true} when Holiday and Template Code Setting links should be shown
 * @param holidaySettingUrl      path (below context path) opening Holiday Setting for today's date
 * @param templateCodeSettingUrl path (below context path) opening Template Code Setting
 * @param providers              providers available in both selectors
 * @since 2026-12-31
 */
public record ScheduleTemplateSettingViewModel(
        boolean showGlobalSettings,
        String holidaySettingUrl,
        String templateCodeSettingUrl,
        List<ProviderOption> providers) {

    /** Creates a view model with an immutable copy of the provider list. */
    public ScheduleTemplateSettingViewModel {
        providers = List.copyOf(providers);
    }

    /**
     * One provider option in the Schedule Setting dropdowns.
     *
     * @param providerNo    provider number
     * @param formattedName display name
     */
    public record ProviderOption(String providerNo, String formattedName) {
    }
}
