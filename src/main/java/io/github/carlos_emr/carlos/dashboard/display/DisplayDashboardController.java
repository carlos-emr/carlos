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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.utility.LogSafe;

@PageController
public class DisplayDashboardController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final DashboardManager dashboardManager;
    private final ProviderManager2 providerManager;
    private static Logger logger = MiscUtils.getLogger();

    public DisplayDashboardController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager,
            ProviderManager2 providerManager) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
        this.providerManager = providerManager;
    }

    @RequestMapping(path = "/web/dashboard/display/DashboardDisplay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/web/dashboard/display/DashboardDisplay.jsp")
    @Outcome(name = "unauthorized", view = "/WEB-INF/jsp/error/securityError.jsp")
    public String execute() throws IOException {
        return getDashboard();
    }

    @SuppressWarnings("unused")
    public String getDashboard() throws IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDisplay", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }
        boolean canChgDashboardUser =
                securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardChgUser", SecurityInfoManager.READ, null);

        String dashboardId = request.getParameter("dashboardId");
        int id = 0;
        if (dashboardId != null && !dashboardId.isEmpty()) {
            try {
                id = Integer.parseInt(dashboardId);
            } catch (NumberFormatException _) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        }

        Provider preferredProvider = loggedInInfo.getLoggedInProvider();
        List<Provider> providers = new ArrayList<Provider>();
        String selectedProvider = request.getParameter("providerNo");
        String requestedProviderNo;
        try {
            if (selectedProvider != null && !selectedProvider.isBlank()) {
                dashboardManager.setRequestedProviderNo(loggedInInfo, selectedProvider);
            }
            requestedProviderNo = dashboardManager.getRequestedProviderNo(loggedInInfo);
        } catch (IllegalArgumentException _) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (requestedProviderNo != null) {
            logger.info("DashboardDisplay of provider_no {} requested by provider_no {}", LogSafe.sanitize(requestedProviderNo), LogSafe.sanitize(loggedInInfo.getLoggedInProviderNo())); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            if (!requestedProviderNo.equals(loggedInInfo.getLoggedInProviderNo())) {
                preferredProvider = providerManager.getProvider(loggedInInfo, requestedProviderNo);
            }
        }

        if (canChgDashboardUser) {
            providers = providerManager.getProviders(loggedInInfo, Boolean.TRUE);
        }

        // The heading provider is also shown when no override was selected. Keep
        // that display default separate from the template's own provider default.
        request.setAttribute("preferredProvider", preferredProvider);
        request.setAttribute("dashboardProviderNo", requestedProviderNo);
        request.setAttribute("providers", providers);

        DashboardBean dashboard = dashboardManager.getDashboard(loggedInInfo, id);
        if (dashboard == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        request.setAttribute("dashboard", dashboard);

        return SUCCESS;
    }
}
