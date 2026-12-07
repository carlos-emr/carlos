/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dashboard.display.beans.DrilldownBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.w3c.dom.NodeList;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

public class DisplayDrilldown2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private final DashboardManager dashboardManager = SpringUtils.getBean(DashboardManager.class);
    private ProviderManager2 providerManager = SpringUtils.getBean(ProviderManager2.class);
    private static Logger logger = MiscUtils.getLogger();

    public String execute() {
        if ("getDrilldownBySharedMetricSetName".equals(request.getParameter("method"))) {
            return getDrilldownBySharedMetricSetName();
        }
        return getDrilldown();
    }

    public String getDrilldown() {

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
        if (providerNo == null) {
            drilldown = dashboardManager.getDrilldownData(loggedInInfo, id, "null");
        } else {
            drilldown = dashboardManager.getDrilldownData(loggedInInfo, id, providerNo, "null");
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


    public String getDrilldownBySharedMetricSetName() {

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

        ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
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


        DrilldownBean drilldown = dashboardManager.getDrilldownData(
                loggedInInfo, indicatorTemplate.getId(), providerNo, metricLabel);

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
