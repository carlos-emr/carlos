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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for demographic search. Replaces the {@code demographiccontrol.jsp}
 * {@code displaymode=Search} and {@code displaymode=Search } (trailing space) routes.
 * Performs security validation, identifies requests for the recent-patient shortcut,
 * and routes to the appropriate result JSP. The target JSPs handle their own data
 * loading via Spring-managed DAOs and Managers.
 *
 * <p>Routes to {@code demographicsearchresults.jsp} for general search, or
 * {@code demographicsearch2apptresults.jsp} for appointment-context search
 * (distinguished by a trailing space in the {@code displaymode} parameter, a
 * convention still used by appointment-context callers).</p>
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicSearchController extends PageSupport {

    static final String RECENT_PATIENTS_ATTRIBUTE = "showRecentPatients";

    private static final Logger logger = MiscUtils.getLogger();

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;

    public DemographicSearchController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates session and demographic read privileges, identifies whether the
     * target view should load recent patients, then routes to the appropriate
     * search results JSP based on the {@code displaymode} parameter.
     *
     * @return {@link #SUCCESS} for general search results, or {@code "apptResults"}
     *         for appointment-context search (when {@code displaymode} is {@code "Search "})
     * @throws SecurityException if the session is missing or the user lacks
     *         {@code _demographic} read privilege
     */
    @RequestMapping(path = "/demographic/DemographicSearch", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicsearchresults.jsp")
    @Outcome(name = "apptResults", view = "/WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicSearchController: missing session");
            throw new SecurityException("missing required session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            logger.warn("DemographicSearchController: provider {} lacks _demographic read privilege",
                    loggedInInfo.getLoggedInProviderNo());
            throw new SecurityException("missing required sec object (_demographic)");
        }

        PatientReadAccess.deniedPatientsFromRequest(request, securityInfoManager, loggedInInfo,
                "_demographic", SecurityInfoManager.READ);
        request.setAttribute(RECENT_PATIENTS_ATTRIBUTE, isRecentPatientsRequest(
                request.getParameter("keyword"), request.getParameter("ptstatus")));

        // "Search " (with trailing space) is set by appointment-context forms
        // (addappointment.jsp, editappointment.jsp, ticklerAdd.jsp, PatientSearch.jsp, etc.)
        // so appointment workflows land on the appointment-specific search results view.
        String displaymode = request.getParameter("displaymode");
        if ("Search ".equals(displaymode)) {
            return "apptResults";
        }
        if (displaymode != null && !"Search".equals(displaymode)) {
            logger.debug("DemographicSearchController: unexpected display mode; using general search");
        }
        return SUCCESS;
    }

    private static boolean isRecentPatientsRequest(String keyword, String patientStatus) {
        // An empty status is the explicit "All" view, so only active/default blank searches use recents.
        boolean activePatients = patientStatus == null || "active".equals(patientStatus);
        return activePatients && keyword != null && keyword.isEmpty();
    }
}
