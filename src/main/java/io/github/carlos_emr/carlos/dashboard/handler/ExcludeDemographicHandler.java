/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.dashboard.handler;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.dashboard.service.DrilldownPatientsService;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Finds the patients whom an indicator leaves out on the dashboard that is shown.
 *
 * @see DrilldownPatientsService#exclude
 */
public class ExcludeDemographicHandler {

    private final DashboardManager dashboardManager;
    private final DemographicExtDao demographicExtDao;
    private LoggedInInfo loggedInInfo;

    /**
     * Creates an exclusion lookup handler backed by the injected manager and DAO.
     *
     * @param dashboardManager DashboardManager used to resolve the requested provider for the active request
     * @param demographicExtDao DemographicExtDao used to load stored patient exclusion records
     */
    public ExcludeDemographicHandler(DashboardManager dashboardManager, DemographicExtDao demographicExtDao) {
        this.dashboardManager = Objects.requireNonNull(dashboardManager, "dashboardManager");
        this.demographicExtDao = Objects.requireNonNull(demographicExtDao, "demographicExtDao");
    }

    /** @param indicatorName from {@link #nameOf} */
    public List<Integer> getDemoIds(String indicatorName) {
        if (loggedInInfo == null) {
            return List.of();
        }
        String provider = StringUtils.defaultIfEmpty(
                dashboardManager.getRequestedProviderNo(loggedInInfo),
                loggedInInfo.getLoggedInProviderNo());
        Date oldest = DrilldownPatientsService.oldestExclusion();
        return demographicExtDao
                .getDemographicExtByKeyAndValue(DrilldownPatientsService.EXCLUDED_FROM, indicatorName).stream()
                .filter(exclusion -> provider != null && provider.equals(exclusion.getProviderNo()))
                .filter(exclusion -> !exclusion.getDateCreated().before(oldest))
                .map(DemographicExt::getDemographicNo).toList();
    }

    public void setLoggedinInfo(LoggedInInfo loggedInInfo) {
        this.loggedInInfo = loggedInInfo;
    }

    /** The name under which an exclusion is stored, so that it stays with the indicator when its template is loaded anew. */
    public static String nameOf(String name, String category, String subCategory) {
        return name + "|" + category + "|" + subCategory;
    }
}
