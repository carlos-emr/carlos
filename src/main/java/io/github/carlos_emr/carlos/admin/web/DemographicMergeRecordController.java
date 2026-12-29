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
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Security gate for the Demographic Merge Record admin page.
 *
 * <p>Enforces {@code _demographic w} privilege before forwarding to the JSP.
 * Validates search options and obtains a domain-filtered, sorted page before forwarding.
 * The JSP initiates merge/unmerge operations via the separate {@code MergeRecords} action.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class DemographicMergeRecordController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    private final transient DemographicDao demographicDao;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public DemographicMergeRecordController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(DemographicDao.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param demographicDao DemographicDao the injected collaborator
     */
    public DemographicMergeRecordController(SecurityInfoManager securityInfoManager, DemographicDao demographicDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
    }

    @RequestMapping(path = "/admin/DemographicMergeRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/demographicmergerecord.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        DemographicMergeSearch search;
        try {
            search = new DemographicMergeSearch(request.getParameter("search_mode"), request.getParameter("keyword"),
                    request.getParameter("orderby"), integerParameter(request, "limit1", 0),
                    integerParameter(request, "limit2", 10),
                    "demographic_search_merged".equals(request.getParameter("dboperation")));
        } catch (IllegalArgumentException invalidOptions) {
            CurrentRequest.getResponse().sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid patient search options");
            return NONE;
        }
        request.setAttribute("mergeSearch", search);
        request.setAttribute("mergeSearchResults", search.keyword() == null ? java.util.List.of()
                : demographicDao.searchForMerge(search, loggedInInfo.getLoggedInProviderNo(), true));
        return SUCCESS;
    }
    private static int integerParameter(HttpServletRequest request, String name, int fallback) {
        String value = request.getParameter(name);
        return value == null ? fallback : Integer.parseInt(value);
    }

}
