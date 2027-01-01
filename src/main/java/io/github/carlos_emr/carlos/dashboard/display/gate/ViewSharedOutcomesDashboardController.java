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
package io.github.carlos_emr.carlos.dashboard.display.gate;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The page from which the shared outcomes dashboard is opened.
 *
 * @since 2026-01-01
 */
@Controller
public class ViewSharedOutcomesDashboardController {

    private final DashboardManager dashboardManager;

    /**
     * Creates a controller for the shared outcomes dashboard launcher page.
     *
     * @param dashboardManager DashboardManager used to build the encrypted launch URL
     */
    public ViewSharedOutcomesDashboardController(DashboardManager dashboardManager) {
        this.dashboardManager = dashboardManager;
    }

    /**
     * Renders the launcher page with its configured destination origin, launch URL, and local endpoints.
     *
     * @param user    LoggedInInfo current authenticated user
     * @param request HttpServletRequest current servlet request used for the context path
     * @param model   Model view model receiving the {@code page} attribute
     * @return String logical view name for the launcher page
     */
    @GetMapping("/web/dashboard/display/sharedOutcomesDashboard")
    @RequiresPrivilege("_dashboardDisplay")
    public String show(LoggedInInfo user, HttpServletRequest request, Model model) {
        String contextPath = request.getContextPath();
        String launchUrl = dashboardManager.getSharedOutcomesDashboardLaunchURL(user);
        String outcomesHost = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_host");
        model.addAttribute("page", new SharedOutcomesDashboardViewModel(
                launchUrl,
                outcomesHost,
                contextPath + "/web/dashboard/OutcomesDashboard",
                contextPath + "/web/dashboard/display/DrilldownDisplayBySharedMetricSet"));
        return "web/dashboard/display/sharedOutcomesDashboard";
    }
}
