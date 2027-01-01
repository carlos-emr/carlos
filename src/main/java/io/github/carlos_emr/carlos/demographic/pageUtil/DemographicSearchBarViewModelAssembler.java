/**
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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/zdemographicfulltitlesearch.jsp and search.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicSearchBarViewModel} for {@code search.jsp},
 * {@code zdemographicfulltitlesearch.jsp}, and {@code demographicsearchresults.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicSearchBarViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates an assembler for the patient search bar.
     *
     * @param securityInfoManager SecurityInfoManager used to check {@code _search.outofdomain}
     */
    public DemographicSearchBarViewModelAssembler(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles the search bar state from the current request and authenticated provider.
     *
     * @param request HttpServletRequest supplying {@code search_mode}, {@code keyword}, and {@code fromMessenger}
     * @param user LoggedInInfo for the authenticated session user
     * @return DemographicSearchBarViewModel ready for rendering
     */
    public DemographicSearchBarViewModel assemble(HttpServletRequest request, LoggedInInfo user) {
        CarlosProperties properties = CarlosProperties.getInstance();
        String searchMode = request.getParameter("search_mode");
        if (StringUtils.isEmpty(searchMode)) {
            searchMode = properties.getProperty("default_search_mode", "search_name");
        }
        String keyword = StringUtils.defaultString(request.getParameter("keyword"));
        boolean fromMessenger = "true".equalsIgnoreCase(request.getParameter("fromMessenger"));
        boolean firstNationsEnabled = "true".equals(properties.getProperty("FIRST_NATIONS_MODULE", "false"));
        boolean canSearchOutOfDomain = user != null
                && securityInfoManager.hasPrivilege(user, "_search.outofdomain", SecurityInfoManager.READ, null);
        boolean showFileImport = "yes".equals(properties.getProperty("SHOW_FILE_IMPORT_SEARCH"));
        return new DemographicSearchBarViewModel(
                searchMode,
                keyword,
                fromMessenger,
                firstNationsEnabled,
                canSearchOutOfDomain,
                showFileImport);
    }
}
