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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The dashboards of a clinic: a chart for each indicator, and the patients behind a chart.
 *
 * <p>A dashboard counts the patients of the provider who was chosen on its page. The requests that follow carry the
 * choice as {@code dashboardProviderNo}, which {@link DashboardManager#getRequestedProviderNo} reads and checks.</p>
 */
@Controller
public class DashboardController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** Stands for "no label" in the queries of the indicators and in what the shared outcomes dashboard sends. */
    private static final String NO_LABEL = "null";

    private final SecurityInfoManager securityInfoManager;
    private final DashboardManager dashboardManager;
    private final ProviderManager2 providerManager;

    public DashboardController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager,
            ProviderManager2 providerManager) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
        this.providerManager = providerManager;
    }

    @GetOrPostMapping("/web/dashboard/display/DashboardDisplay")
    @RequiresPrivilege("_dashboardDisplay")
    public String show(@RequestParam(defaultValue = "0") Integer dashboardId,
            @RequestParam(required = false) String providerNo, LoggedInInfo user, Model model) {
        String chosen = chosenProvider(user, providerNo);
        if (chosen != null) {
            LOGGER.info("DashboardDisplay of provider_no {} requested by provider_no {}", LogSafe.sanitize(chosen), LogSafe.sanitize(user.getLoggedInProviderNo())); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        }
        DashboardBean dashboard = dashboardManager.getDashboard(user, dashboardId);
        if (dashboard == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("dashboard", dashboard);
        model.addAttribute("dashboardProviderNo", chosen);
        model.addAttribute("preferredProvider", headingProvider(user, chosen));
        if (securityInfoManager.hasPrivilege(user, "_dashboardChgUser", SecurityInfoManager.READ, null)) {
            model.addAttribute("providers", providerManager.getProviders(user, Boolean.TRUE));
        }
        return "web/dashboard/display/DashboardDisplay";
    }

    /** The chart of one indicator, which the script of the dashboard puts in its place on the page. */
    @PostMapping("/web/dashboard/display/DisplayIndicator")
    @RequiresPrivilege("_dashboardDisplay")
    public String showIndicator(@RequestParam Integer indicatorId, LoggedInInfo user, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_dashboardDrilldown)");
        }
        String chosen = chosenProvider(user, null);
        IndicatorBean panel = chosen == null
                ? dashboardManager.getIndicatorPanel(user, indicatorId)
                : dashboardManager.getIndicatorPanelForProvider(user, chosen, indicatorId);
        if (panel == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("indicatorPanel", panel);
        return "web/dashboard/display/IndicatorPanel";
    }

    /** The patients whom an indicator counts, from which some can be picked for a tickler or another change. */
    @GetOrPostMapping(value = "/web/dashboard/display/DrilldownDisplay",
            params = "method!=getDrilldownBySharedMetricSetName")
    @RequiresPrivilege("_dashboardDrilldown")
    public String showDrilldown(@RequestParam Integer indicatorTemplateId, LoggedInInfo user, Model model) {
        if (!securityInfoManager.hasPrivilege(user, "_dxresearch", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_dxresearch)");
        }
        String chosen = chosenProvider(user, null);
        return drilldownPage(dashboardManager.getDrilldownData(user, indicatorTemplateId, chosen, NO_LABEL),
                user, chosen, model);
    }

    /**
     * The patients behind a chart of the shared outcomes dashboard, or behind one slice of it. That dashboard runs
     * outside of CARLOS and knows the name of the metric, not the number of the indicator.
     */
    @GetMapping("/web/dashboard/display/DrilldownDisplayBySharedMetricSet")
    @RequiresPrivilege("_dashboardDrilldown")
    public String showDrilldownBySharedMetricSet(@RequestParam String sharedMetricSetName,
            @RequestParam(required = false) String sharedMetricSetLabel, @RequestParam(required = false) String providerNo,
            LoggedInInfo user, Model model) {
        String chosen = chosenProvider(user, providerNo);
        // "%", all providers, is none that could be shown here.
        if (chosen == null || providerManager.getProvider(user, chosen) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String label = StringUtils.defaultIfBlank(sharedMetricSetLabel, NO_LABEL);
        IndicatorTemplate indicator = dashboardManager.findIndicatorOfMetricSet(user, sharedMetricSetName, label);
        if (indicator == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("sharedMetricLabel", label);
        return drilldownPage(dashboardManager.getDrilldownData(user, indicator.getId(), chosen, label),
                user, chosen, model);
    }

    /** The error page names the report limit that stopped a query, and the setting that raises it. */
    @ExceptionHandler
    public void queryStopped(ConfiguredReportQuery.LimitExceededException refusal, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Dashboard query stopped by a report limit");
    }

    /**
     * Whose patients are counted.
     *
     * @param choice the provider who was just chosen on the page; without one the choice made before stays
     * @return a provider number, {@code %} for all providers, or {@code null} for the provider whom each indicator
     *         counts by itself
     */
    private String chosenProvider(LoggedInInfo user, String choice) {
        try {
            if (StringUtils.isNotBlank(choice)) {
                dashboardManager.setRequestedProviderNo(user, choice);
            }
            return dashboardManager.getRequestedProviderNo(user);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    /** Each indicator has a default provider of its own. The heading of a page without a choice names the user. */
    private Provider headingProvider(LoggedInInfo user, String chosen) {
        return chosen == null || chosen.equals(user.getLoggedInProviderNo())
                ? user.getLoggedInProvider() : providerManager.getProvider(user, chosen);
    }

    private String drilldownPage(DrilldownBean drilldown, LoggedInInfo user, String chosen, Model model) {
        if (drilldown == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("drilldown", drilldown);
        model.addAttribute("dashboardProviderNo", chosen);
        model.addAttribute("preferredProvider", headingProvider(user, chosen));
        return "web/dashboard/display/DrilldownDisplay";
    }
}
