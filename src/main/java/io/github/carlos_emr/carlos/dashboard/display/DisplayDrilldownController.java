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
import java.io.UncheckedIOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.w3c.dom.NodeList;


@PageController
public class DisplayDrilldownController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final DashboardManager dashboardManager;
    private final ProviderManager2 providerManager;
    private static Logger logger = MiscUtils.getLogger();
    private final ProviderDao providerDao;

    public DisplayDrilldownController(SecurityInfoManager securityInfoManager, DashboardManager dashboardManager,
            ProviderManager2 providerManager, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.dashboardManager = dashboardManager;
        this.providerManager = providerManager;
        this.providerDao = providerDao;
    }

    @RequestMapping(path = "/web/dashboard/display/DrilldownDisplay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/web/dashboard/display/DrilldownDisplay.jsp")
    @Outcome(name = "unauthorized", view = "/WEB-INF/jsp/error/securityError.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/error/failure.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        if ("getDrilldownBySharedMetricSetName".equals(request.getParameter("method"))) {
            return getDrilldownBySharedMetricSetName(request, response);
        }
        return getDrilldown(request, response);
    }

    public String getDrilldown(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            if (loggedInInfo != null && loggedInInfo.getLoggedInProvider() != null) {
                logger.info("Provider " + loggedInInfo.getLoggedInProvider().getProviderNo() + " does not have read permission on _dashboardDrilldown sec object");
            }
            return "unauthorized";
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo,
                "_dxresearch", SecurityInfoManager.WRITE, null)) {
            if (loggedInInfo != null && loggedInInfo.getLoggedInProvider() != null) {
                logger.info("Provider " + loggedInInfo.getLoggedInProvider().getProviderNo() + " does not have write permission on _dxresearch sec object");
            }
            return "unauthorized";
        }

        String indicatorTemplateId = request.getParameter("indicatorTemplateId");

        int id = 0;
        if (indicatorTemplateId != null && !indicatorTemplateId.isEmpty()) {
            try {
                id = Integer.parseInt(indicatorTemplateId);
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
        DrilldownBean drilldown;
        try {
            if (providerNo == null) {
                drilldown = dashboardManager.getDrilldownData(loggedInInfo, id, "null");
            } else {
                drilldown = dashboardManager.getDrilldownData(loggedInInfo, id, providerNo, "null");
            }
        } catch (RuntimeException failure) {
            return answerReportLimit(request, response, failure);
        }

        // something must be returned. If not then something is very wrong.
        if (drilldown == null) {
            return "error";
        }

        Provider preferredProvider = loggedInInfo.getLoggedInProvider();
        if (providerNo != null) {
            preferredProvider = providerManager.getProvider(loggedInInfo, providerNo);
        }

        request.setAttribute("dashboardProviderNo", providerNo);
        request.setAttribute("preferredProvider", preferredProvider);
        request.setAttribute("drilldown", drilldown);
        return SUCCESS;
    }


    public String getDrilldownBySharedMetricSetName(HttpServletRequest request, HttpServletResponse response) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDrilldown", SecurityInfoManager.READ, null)) {
            return "unauthorized";
        }

        String metricSetName = request.getParameter("sharedMetricSetName");

        // Shared outcomes links carry the selection as providerNo. Apply the same
        // request-scoped provider authorization used by regular drilldowns and exports.
        String providerNo;
        try {
            dashboardManager.setRequestedProviderNo(loggedInInfo, request.getParameter("providerNo"));
            providerNo = dashboardManager.getRequestedProviderNo(loggedInInfo);
        } catch (IllegalArgumentException _) {
            return "error";
        }

        String metricLabel = request.getParameter("sharedMetricSetLable");
        if (StringUtils.isBlank(metricLabel)) {
            metricLabel = "null";
        }

        if (providerNo == null || !providerDao.providerExists(providerNo)) {
            return "error";
        }

        List<IndicatorTemplate> sharedIndicatorTemplates = null;
        IndicatorTemplate indicatorTemplate = null;

        if (metricLabel.equals("null")) { //local pie opens drill down list for whole pie, should use shared xml file
            sharedIndicatorTemplates = dashboardManager.getIndicatorLibrary(LoggedInInfo.getLoggedInInfoFromSession(request), true);
            indicatorTemplate = findIndicatorTemplateBySharedMetricSetName(loggedInInfo, sharedIndicatorTemplates, metricSetName);

        } else { //commons dashboard opens drill down list from pie slice, should use not-shared xml file for different metric label
            sharedIndicatorTemplates = dashboardManager.getIndicatorLibrary(LoggedInInfo.getLoggedInInfoFromSession(request), false);
            indicatorTemplate = findIndicatorTemplateBySharedMetricSetNameAndMatricLabel(loggedInInfo, sharedIndicatorTemplates, metricSetName, metricLabel);
        }

        if (indicatorTemplate == null) {
            return "error";
        }


        DrilldownBean drilldown;
        try {
            drilldown = dashboardManager.getDrilldownData(
                    loggedInInfo, indicatorTemplate.getId(), providerNo, metricLabel);
        } catch (RuntimeException failure) {
            return answerReportLimit(request, response, failure);
        }

        // something must be returned. If not then something is very wrong.
        if (drilldown == null) {
            return "error";
        }

        request.setAttribute("dashboardProviderNo", providerNo);
        request.setAttribute("sharedMetricLabel", metricLabel);
        request.setAttribute("preferredProvider", providerManager.getProvider(loggedInInfo, providerNo));
        request.setAttribute("drilldown", drilldown);
        return SUCCESS;
    }


    /**
     * Answers a drilldown whose query a {@code configured_report.*} limit stopped (the drilldown
     * query runs under the reporting row and time limits), and rethrows any other failure.
     *
     * <p>The query handler has already logged the refusal once, as a warning. The container's
     * error page then names the limit and the setting an administrator can raise, instead of a
     * bare server error.</p>
     *
     * @param failure RuntimeException the failure the drilldown query raised
     * @return String {@code NONE} once the limit notice has been sent
     */
    private String answerReportLimit(HttpServletRequest request, HttpServletResponse response,
            RuntimeException failure) {
        ConfiguredReportQuery.LimitExceededException refusal = ReportLimitNotice.find(failure);
        if (refusal == null) {
            throw failure;
        }
        ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
        try {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Dashboard query stopped by a report limit");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return NONE;
    }

    protected IndicatorTemplate findIndicatorTemplateBySharedMetricSetName(LoggedInInfo x, List<IndicatorTemplate> templates, String sharedMetricSetName) {

        for (IndicatorTemplate template : templates) {
            IndicatorTemplateHandler ith = new IndicatorTemplateHandler(x, template.getTemplate().getBytes());

            String metricSetName = null;
            NodeList nl = ith.getIndicatorTemplateDocument().getElementsByTagName("sharedMetricSetName");
            if (nl != null && nl.getLength() > 0) {
                metricSetName = nl.item(0).getTextContent();
            }

            if (sharedMetricSetName.equals(metricSetName)) {
                return template;
            }
        }
        return null;
    }


    protected IndicatorTemplate findIndicatorTemplateBySharedMetricSetNameAndMatricLabel(LoggedInInfo x, List<IndicatorTemplate> templates, String sharedMetricSetName, String metricLabel) {

        for (IndicatorTemplate template : templates) {
            IndicatorTemplateHandler ith = new IndicatorTemplateHandler(x, template.getTemplate().getBytes());

            String metricLabelFromTemplate = ith.getIndicatorTemplateXML().getMetricLabel();

            String metricSetName = null;
            NodeList nl = ith.getIndicatorTemplateDocument().getElementsByTagName("sharedMetricSetName");
            if (nl != null && nl.getLength() > 0) {
                metricSetName = nl.item(0).getTextContent();
            }

            if (sharedMetricSetName.equals(metricSetName)) {
                if (metricLabel.equals(metricLabelFromTemplate)) {
                    return template;
                }
            }
        }
        return null;
    }

}
