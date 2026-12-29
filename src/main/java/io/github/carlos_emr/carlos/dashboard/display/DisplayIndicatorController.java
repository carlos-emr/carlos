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
package io.github.carlos_emr.carlos.dashboard.display;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;


@PageController
public class DisplayIndicatorController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private static Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final DashboardManager dashboardManager;

    public DisplayIndicatorController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
    }

    @RequestMapping(path = "/web/dashboard/display/DisplayIndicator", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/web/dashboard/display/IndicatorPanel.jsp")
    @Outcome(name = "unauthorized", view = "/WEB-INF/jsp/error/securityError.jsp")
    public String execute() {
        return getIndicator();
    }

    @SuppressWarnings("unused")
    public String getIndicator() {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDisplay", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }

        String indicatorId = request.getParameter("indicatorId");
        int id = 0;
        if (indicatorId != null && !indicatorId.isEmpty()) {
            try {
                id = Integer.parseInt(indicatorId);
            } catch (NumberFormatException _) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        String providerNo;
        try {
            providerNo = dashboardManager.getRequestedProviderNo(loggedInInfo);
        } catch (IllegalArgumentException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        IndicatorBean indicatorPanelBean;
        if (providerNo == null) {
            indicatorPanelBean = dashboardManager.getIndicatorPanel(loggedInInfo, id);
        } else {
            indicatorPanelBean = dashboardManager.getIndicatorPanelForProvider(loggedInInfo, providerNo, id);
        }

        request.setAttribute("indicatorPanel", indicatorPanelBean);

        return SUCCESS;
    }

}
