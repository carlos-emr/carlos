/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.IOException;
import java.util.ArrayList;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.DemographicSets;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Creates a saved demographic patient set from posted demographic IDs with POST-only enforcement
 * and an explicit upper bound on set size (source #6660).
 *
 * @since 2005-01-01
 */
@PageController
public class RptCreateDemographicSetController extends PageSupport {

    /** Maximum number of demographic IDs accepted in one demographic set creation request. */
    public static final int MAX_DEMOGRAPHIC_SET_SIZE = 10_000;

    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public RptCreateDemographicSetController() {
    }

    /**
     * Validates HTTP method, {@code _report w} privilege, and bounded set size before persisting.
     *
     * @return {@link #SUCCESS} on creation, or {@link #NONE} when rejected with 400/405
     * @throws IOException if writing an error response fails
     */
    @RequestMapping(path = "/report/CreateDemographicSet", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp")
    public String execute() throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "w", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        String setName = request.getParameter("setName");
        String sizestr = request.getParameter("size");
        int size;
        try {
            if (sizestr == null || sizestr.isBlank()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic set size");
                return NONE;
            }
            size = Integer.parseInt(sizestr.trim());
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic set size");
            return NONE;
        }
        if (size < 0 || size > MAX_DEMOGRAPHIC_SET_SIZE) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                    "Demographic set size must be between 0 and " + MAX_DEMOGRAPHIC_SET_SIZE);
            return NONE;
        }

        ArrayList<String> list = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String demoNo = request.getParameter("demoNo" + i);
            if (demoNo != null && !demoNo.isBlank()) {
                list.add(demoNo.trim());
            }
        }

        if (!list.isEmpty()) {
            DemographicSets demoSet = new DemographicSets();
            demoSet.addDemographicSet(setName, list);
        }
        return SUCCESS;
    }
}
